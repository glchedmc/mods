package dev.glchd.replaystudio.audio;

import dev.glchd.replaystudio.Config;
import dev.glchd.replaystudio.ReplayStudio;
import dev.glchd.replaystudio.core.AudioPcm;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.DataLine;
import javax.sound.sampled.TargetDataLine;
import net.minecraft.client.Minecraft;
import net.minecraft.client.sounds.AudioStream;
import org.jspecify.annotations.Nullable;

/**
 * Rolling audio capture for clips and recordings. Three stems, all on the System.nanoTime() clock:
 * game audio (software mix of every Minecraft sound the client plays, tapped through mixins), Simple Voice Chat
 * (incoming + outgoing voice, via the optional voicechat plugin) and your own microphone (optional, Java Sound).
 */
public final class AudioCapture {
	public static final int RATE = AudioPcm.RATE;
	private static final long EPOCH = System.nanoTime();
	private static final double KEEP_SECONDS = 150;

	public static final AudioPcm.Ring GAME = new AudioPcm.Ring(2, KEEP_SECONDS, EPOCH);
	public static final AudioPcm.Ring VOICE = new AudioPcm.Ring(1, KEEP_SECONDS, EPOCH);
	public static final AudioPcm.Ring MIC = new AudioPcm.Ring(1, KEEP_SECONDS, EPOCH);

	private static final Map<Object, Pcm> BUFFERS = Collections.synchronizedMap(new java.util.WeakHashMap<>());
	private static final Map<Object, Voice> VOICES = Collections.synchronizedMap(new IdentityHashMap<>());
	private static final Set<String> VOICE_PLAYERS = ConcurrentHashMap.newKeySet();
	private static volatile double lx, ly, lz, fx, fy, fz = 1;
	private static volatile boolean voicechatSeen;
	private static volatile long gameMixedUntil = System.nanoTime();
	private static volatile String micStatus = "off";
	private static @Nullable Thread mixer;
	private static @Nullable Thread micThread;
	private static volatile boolean micWanted;

	private AudioCapture() {
	}

	public record Pcm(float[] samples, int channels, int rate, int frames) {
	}

	static final class Voice {
		@Nullable Pcm pcm;
		@Nullable StreamTap tap;
		int streamRead; // frames of the tap already rendered
		double pos; // static: source frame position
		long lastNanos;
		float volume = 1f, pitch = 1f;
		boolean looping, relative, attenuation, playing, paused;
		float maxDistance = 16f;
		double x, y, z;
		boolean dead;
	}

	static final class StreamTap {
		final List<float[]> chunks = Collections.synchronizedList(new ArrayList<>());
		volatile int frames;
		final int channels, rate;

		StreamTap(int channels, int rate) {
			this.channels = channels;
			this.rate = rate;
		}

		void add(float[] f) {
			chunks.add(f);
			frames += f.length / channels;
			// bound memory: keep at most ~10 minutes
			while (frames > RATE * 600 && chunks.size() > 1) {
				float[] rm = chunks.remove(0);
				frames -= rm.length / channels;
				streamReadBase += rm.length / channels;
			}
		}

		volatile int streamReadBase;

		float[] flatten() {
			synchronized (chunks) {
				float[] all = new float[frames * channels];
				int o = 0;
				for (float[] c : chunks) {
					System.arraycopy(c, 0, all, o, c.length);
					o += c.length;
				}
				return all;
			}
		}
	}

	// ------------------------------------------------------------------------------------------ lifecycle
	public static synchronized void start() {
		if (mixer != null) return;
		mixer = new Thread(AudioCapture::mixLoop, "Replay Studio game audio mixer");
		mixer.setDaemon(true);
		mixer.start();
	}

	public static boolean voicechatSeen() {
		return voicechatSeen;
	}

	public static String micStatus() {
		return micStatus;
	}

	public static List<String> voicePlayers() {
		return new ArrayList<>(VOICE_PLAYERS);
	}

	private static boolean active() {
		Config c = Config.get();
		return c.enabled && c.recordAudio && (c.clipBuffer || c.recordAudioAlways);
	}

	private static void mixLoop() {
		while (true) {
			try {
				Thread.sleep(20);
				long now = System.nanoTime();
				if (active() && Config.get().recordGameAudio) {
					mixGame(now);
				} else {
					synchronized (VOICES) {
						for (Voice v : VOICES.values()) v.lastNanos = now;
					}
					gameMixedUntil = now;
				}
				updateMic();
			} catch (InterruptedException e) {
				return;
			} catch (Throwable t) {
				ReplayStudio.LOG.debug("audio mixer: {}", t.toString());
			}
		}
	}

	// ------------------------------------------------------------------------------------------ game audio
	public static void onBufferCreated(Object buffer, @Nullable ByteBuffer data, AudioFormat format) {
		try {
			if (data == null) return;
			int bits = format.getSampleSizeInBits();
			if (bits != 8 && bits != 16) return;
			int ch = Math.max(1, format.getChannels());
			float[] s = AudioPcm.decode(data, bits, ch);
			BUFFERS.put(buffer, new Pcm(s, ch, (int) format.getSampleRate(), s.length / ch));
		} catch (Throwable ignored) {
		}
	}

	public static void onAttachStatic(Object channel, Object buffer) {
		Voice v = voice(channel);
		synchronized (v) {
			v.pcm = BUFFERS.get(buffer);
			v.tap = null;
			v.pos = 0;
			v.lastNanos = System.nanoTime();
		}
	}

	public static AudioStream onAttachStream(Object channel, AudioStream stream) {
		try {
			AudioFormat f = stream.getFormat();
			StreamTap tap = new StreamTap(Math.max(1, f.getChannels()), (int) f.getSampleRate());
			Voice v = voice(channel);
			synchronized (v) {
				v.tap = tap;
				v.pcm = null;
				v.streamRead = 0;
				v.lastNanos = System.nanoTime();
			}
			return new TappedStream(stream, tap);
		} catch (Throwable t) {
			return stream;
		}
	}

	private static Voice voice(Object channel) {
		synchronized (VOICES) {
			Voice v = VOICES.get(channel);
			if (v == null) {
				v = new Voice();
				v.lastNanos = System.nanoTime();
				VOICES.put(channel, v);
			}
			return v;
		}
	}

	public static void onPlay(Object channel) {
		Voice v = VOICES.get(channel);
		if (v == null) return;
		synchronized (v) {
			if (!v.playing) v.pos = v.tap == null ? 0 : v.pos;
			v.playing = true;
			v.paused = false;
			v.lastNanos = System.nanoTime();
		}
	}

	public static void onStop(Object channel) {
		Voice v = VOICES.get(channel);
		if (v == null) return;
		synchronized (v) {
			advance(v, System.nanoTime());
			v.playing = false;
			v.pos = 0;
		}
	}

	public static void onPause(Object channel, boolean paused) {
		Voice v = VOICES.get(channel);
		if (v == null) return;
		synchronized (v) {
			advance(v, System.nanoTime());
			v.paused = paused;
		}
	}

	public static void onDestroy(Object channel) {
		Voice v = VOICES.remove(channel);
		if (v != null) v.dead = true;
	}

	public static void onVolume(Object channel, float vol) {
		Voice v = voice(channel);
		synchronized (v) {
			advance(v, System.nanoTime());
			v.volume = vol;
		}
	}

	public static void onPitch(Object channel, float pitch) {
		Voice v = voice(channel);
		synchronized (v) {
			advance(v, System.nanoTime());
			v.pitch = Math.max(0.05f, pitch);
		}
	}

	public static void onLooping(Object channel, boolean loop) {
		Voice v = voice(channel);
		synchronized (v) {
			v.looping = loop;
		}
	}

	public static void onPosition(Object channel, double x, double y, double z) {
		Voice v = voice(channel);
		synchronized (v) {
			v.x = x;
			v.y = y;
			v.z = z;
		}
	}

	public static void onRelative(Object channel, boolean rel) {
		Voice v = voice(channel);
		synchronized (v) {
			v.relative = rel;
		}
	}

	public static void onAttenuation(Object channel, boolean linear, float maxDistance) {
		Voice v = voice(channel);
		synchronized (v) {
			advance(v, System.nanoTime());
			v.attenuation = linear;
			v.maxDistance = maxDistance;
		}
	}

	public static void listener(double x, double y, double z, double ffx, double ffy, double ffz) {
		lx = x;
		ly = y;
		lz = z;
		fx = ffx;
		fy = ffy;
		fz = ffz;
	}

	/** Advances a static voice's source cursor to {@code now} without rendering (used when parameters change while inactive). */
	private static void advance(Voice v, long now) {
		v.lastNanos = Math.max(v.lastNanos, Math.min(now, v.lastNanos));
	}

	private static void mixGame(long now) {
		long from = gameMixedUntil;
		if (now - from > 2_000_000_000L) from = now - 2_000_000_000L;
		int outFrames = (int) (GAME.frameAt(now) - GAME.frameAt(from));
		if (outFrames <= 0) return;
		float[] mix = new float[outFrames * 2];
		List<Voice> list;
		synchronized (VOICES) {
			list = new ArrayList<>(VOICES.values());
		}
		double dt = outFrames / (double) RATE;
		for (Voice v : list) {
			synchronized (v) {
				if (!v.playing || v.paused) continue;
				float gain = v.volume;
				float gl = gain, gr = gain;
				if (v.attenuation && !v.relative) {
					double dx = v.x - lx, dy = v.y - ly, dz = v.z - lz;
					gain *= AudioPcm.attenuation(Math.sqrt(dx * dx + dy * dy + dz * dz), v.maxDistance);
					float[] p = AudioPcm.pan(lx, ly, lz, fx, fy, fz, v.x, v.y, v.z);
					gl = gain * p[0];
					gr = gain * p[1];
				} else {
					gl = gain;
					gr = gain;
				}
				if (v.tap != null) {
					StreamTap tap = v.tap;
					float[] src = tap.flatten();
					int base = tap.streamReadBase;
					int total = src.length / tap.channels;
					double step = tap.rate / (double) RATE * v.pitch;
					// render from streamRead
					double p = v.streamRead;
					float[] r = AudioPcm.renderStereo(src, tap.channels, p, step, outFrames, gl, gr, false);
					v.streamRead = (int) Math.min(total, Math.floor(p + step * outFrames));
					addInto(mix, r);
					// drop consumed chunks lazily: nothing, bounded by add()
					if (base < 0) v.streamRead = 0;
				} else if (v.pcm != null) {
					Pcm pcm = v.pcm;
					double step = pcm.rate() / (double) RATE * v.pitch;
					float[] r = AudioPcm.renderStereo(pcm.samples(), pcm.channels(), v.pos, step, outFrames, gl, gr, v.looping && v.tap == null);
					v.pos += step * outFrames;
					if (!v.looping && v.pos >= pcm.frames()) {
						v.playing = false;
						v.pos = 0;
					} else if (v.looping && pcm.frames() > 0) {
						v.pos %= pcm.frames();
					}
					addInto(mix, r);
				}
			}
		}
		GAME.mixAt(GAME.frameAt(from), mix, outFrames, 1f);
		gameMixedUntil = from + Math.round(outFrames * 1e9 / RATE);
		if (dt < 0) return;
	}

	private static void addInto(float[] mix, float[] r) {
		int n = Math.min(mix.length, r.length);
		for (int i = 0; i < n; i++) mix[i] += r[i];
	}

	static final class TappedStream implements AudioStream {
		private final AudioStream in;
		private final StreamTap tap;

		TappedStream(AudioStream in, StreamTap tap) {
			this.in = in;
			this.tap = tap;
		}

		@Override
		public AudioFormat getFormat() {
			return in.getFormat();
		}

		@Override
		public ByteBuffer read(int size) throws java.io.IOException {
			ByteBuffer b = in.read(size);
			if (b != null && b.remaining() > 0) {
				try {
					AudioFormat f = in.getFormat();
					int bits = f.getSampleSizeInBits();
					if (bits == 8 || bits == 16) tap.add(AudioPcm.decode(b, bits, Math.max(1, f.getChannels())));
				} catch (Throwable ignored) {
				}
			}
			return b;
		}

		@Override
		public void close() throws java.io.IOException {
			in.close();
		}
	}

	// ------------------------------------------------------------------------------------------ voice chat
	/** Incoming or outgoing Simple Voice Chat frame: 16-bit 48 kHz mono. */
	public static void voiceFrame(short[] pcm, @Nullable String player) {
		voicechatSeen = true;
		Config c = Config.get();
		if (pcm == null || pcm.length == 0 || !c.enabled || !c.recordAudio || !c.recordVoiceChat) return;
		float[] f = new float[pcm.length];
		for (int i = 0; i < pcm.length; i++) f[i] = pcm[i] / 32768f;
		VOICE.addEndingAt(System.nanoTime(), f, pcm.length, 1f);
		if (player != null && !player.isBlank()) VOICE_PLAYERS.add(player);
	}

	// ------------------------------------------------------------------------------------------ microphone
	private static void updateMic() {
		boolean want = Config.get().enabled && Config.get().recordAudio && Config.get().recordOwnMic;
		if (want && !micWanted) {
			micWanted = true;
			micThread = new Thread(AudioCapture::micLoop, "Replay Studio microphone");
			micThread.setDaemon(true);
			micThread.start();
		} else if (!want && micWanted) {
			micWanted = false;
		}
	}

	private static void micLoop() {
		TargetDataLine line = null;
		try {
			AudioFormat fmt = new AudioFormat(RATE, 16, 1, true, false);
			DataLine.Info info = new DataLine.Info(TargetDataLine.class, fmt);
			if (!AudioSystem.isLineSupported(info)) {
				micStatus = "microphone format not supported";
				micWanted = false;
				return;
			}
			line = (TargetDataLine) AudioSystem.getLine(info);
			line.open(fmt, RATE / 10 * 2);
			line.start();
			micStatus = "recording";
			byte[] buf = new byte[RATE / 50 * 2];
			while (micWanted) {
				int n = line.read(buf, 0, buf.length);
				if (n <= 0) continue;
				int frames = n / 2;
				float[] f = AudioPcm.decode(java.util.Arrays.copyOf(buf, frames * 2), 16, 1);
				MIC.putAt(MIC.frameAt(System.nanoTime()) - frames, f, frames);
			}
		} catch (Throwable t) {
			micStatus = "microphone unavailable: " + t.getMessage();
		} finally {
			if (line != null) {
				try {
					line.stop();
					line.close();
				} catch (Throwable ignored) {
				}
			}
			if (!micStatus.startsWith("microphone")) micStatus = "off";
			micWanted = false;
		}
	}

	// ------------------------------------------------------------------------------------------ slicing
	/** Audio for a clip covering [fromNanos, toNanos]. */
	public static final class ClipAudio {
		public float[] game = new float[0]; // stereo
		public float[] voice = new float[0]; // mono
		public float[] mic = new float[0]; // mono
		public boolean hasGame, hasVoice, hasMic;

		public float[] mix() {
			Config c = Config.get();
			float[] vs = AudioPcm.monoToStereo(voice);
			float[] ms = AudioPcm.monoToStereo(mic);
			return AudioPcm.mixStereo(new float[][] {game, vs, ms},
				new float[] {c.recordGameAudio ? c.gameVolume : 0f, c.recordVoiceChat ? c.voiceVolume : 0f, c.recordOwnMic ? c.micVolume : 0f});
		}
	}

	public static ClipAudio slice(long fromNanos, long toNanos) {
		Config c = Config.get();
		ClipAudio a = new ClipAudio();
		if (!c.enabled || !c.recordAudio) return a;
		if (c.recordGameAudio) {
			a.game = GAME.slice(fromNanos, toNanos);
			a.hasGame = !AudioPcm.silent(a.game);
		}
		if (c.recordVoiceChat) {
			a.voice = VOICE.slice(fromNanos, toNanos);
			a.hasVoice = !AudioPcm.silent(a.voice);
		}
		if (c.recordOwnMic) {
			a.mic = MIC.slice(fromNanos, toNanos);
			a.hasMic = !AudioPcm.silent(a.mic);
		}
		return a;
	}

	public static String debugStatus() {
		Minecraft mc = Minecraft.getInstance();
		return (mc == null ? "" : "") + "game voices " + VOICES.size();
	}
}
