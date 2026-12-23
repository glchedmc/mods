package dev.glchd.spotifyvc.core;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.DataLine;
import javax.sound.sampled.Mixer;
import javax.sound.sampled.TargetDataLine;

/**
 * Captures 48 kHz 16-bit audio from a loopback input device (BlackHole, VB-Cable, Stereo Mix, PulseAudio monitor...)
 * on a daemon thread and feeds mono samples into a ring buffer. Also hosts the test chime / WAV injection.
 */
public final class LoopbackAudioCapture {
	public interface Log {
		void log(String msg);
	}

	public static final class Device {
		public final String name;
		public final Mixer.Info info;

		Device(String name, Mixer.Info info) {
			this.name = name;
			this.info = info;
		}
	}

	private final RingBuffer music;
	private final RingBuffer test;
	private final Log log;
	private volatile TargetDataLine line;
	private volatile Thread thread;
	private volatile String currentDevice = "";
	private volatile String status = "Idle";
	private volatile boolean running;
	private volatile double level;
	private volatile long generation;

	public LoopbackAudioCapture(RingBuffer music, RingBuffer test, Log log) {
		this.music = music;
		this.test = test;
		this.log = log;
	}

	private static AudioFormat fmt(int channels) {
		return new AudioFormat(AudioFormat.Encoding.PCM_SIGNED, Pcm.SAMPLE_RATE, 16, channels, channels * 2, Pcm.SAMPLE_RATE, false);
	}

	/** Lists input devices that can capture 48 kHz 16-bit audio (mono or stereo), loopback devices first. */
	public static List<Device> listDevices() {
		List<Device> all = new ArrayList<>();
		for (Mixer.Info mi : AudioSystem.getMixerInfo()) {
			try {
				Mixer m = AudioSystem.getMixer(mi);
				boolean ok = m.isLineSupported(new DataLine.Info(TargetDataLine.class, fmt(1)))
					|| m.isLineSupported(new DataLine.Info(TargetDataLine.class, fmt(2)))
					|| m.getTargetLineInfo().length > 0;
				if (ok && m.getTargetLineInfo().length > 0) {
					String name = mi.getName();
					if (mi.getDescription() != null && !mi.getDescription().isBlank() && !name.toLowerCase().contains(mi.getDescription().toLowerCase())) {
						// keep short name
					}
					all.add(new Device(name, mi));
				}
			} catch (Throwable ignored) {
			}
		}
		List<String> names = new ArrayList<>();
		for (Device d : all) {
			names.add(d.name);
		}
		List<Device> sorted = new ArrayList<>();
		for (int i : DeviceRank.order(names)) {
			sorted.add(all.get(i));
		}
		return sorted;
	}

	public static boolean anyLoopback(List<Device> devices) {
		for (Device d : devices) {
			if (DeviceRank.isLoopback(d.name)) {
				return true;
			}
		}
		return false;
	}

	public String currentDevice() {
		return currentDevice;
	}

	public String status() {
		return status;
	}

	public boolean isCapturing() {
		return running && line != null;
	}

	public double level() {
		return level;
	}

	/** Starts (or restarts) capture from the named device; empty name = best loopback device, if any. */
	public synchronized void start(String preferred) {
		stop();
		List<Device> devices = listDevices();
		Device pick = null;
		if (preferred != null && !preferred.isBlank()) {
			for (Device d : devices) {
				if (d.name.equals(preferred)) {
					pick = d;
					break;
				}
			}
			if (pick == null) {
				status = "Device not found: " + preferred;
			}
		}
		if (pick == null && (preferred == null || preferred.isBlank())) {
			List<String> names = new ArrayList<>();
			for (Device d : devices) {
				names.add(d.name);
			}
			int b = DeviceRank.bestLoopback(names);
			if (b >= 0) {
				pick = devices.get(b);
			} else {
				status = "No loopback device found";
				return;
			}
		}
		if (pick == null) {
			return;
		}
		final Device dev = pick;
		final long gen = ++generation;
		Thread t = new Thread(() -> run(dev, gen), "Spotify VC audio capture");
		t.setDaemon(true);
		t.setPriority(Thread.MAX_PRIORITY - 1);
		running = true;
		thread = t;
		t.start();
	}

	private void run(Device dev, long gen) {
		TargetDataLine l = null;
		int channels = 1;
		try {
			Mixer m = AudioSystem.getMixer(dev.info);
			for (int ch : new int[]{1, 2}) {
				try {
					l = (TargetDataLine) m.getLine(new DataLine.Info(TargetDataLine.class, fmt(ch)));
					l.open(fmt(ch), Pcm.FRAME * ch * 2 * 4);
					channels = ch;
					break;
				} catch (Exception e) {
					l = null;
				}
			}
			if (l == null) {
				status = "Cannot open " + dev.name + " at 48 kHz";
				running = false;
				return;
			}
			if (gen != generation) {
				l.close();
				return;
			}
			line = l;
			currentDevice = dev.name;
			status = "Capturing from " + dev.name + (channels == 2 ? " (stereo)" : "");
			log.log("Spotify VC capturing from " + dev.name + " (" + channels + " ch)");
			l.start();
			byte[] bytes = new byte[Pcm.FRAME * channels * 2];
			short[] mono = new short[Pcm.FRAME];
			while (running && gen == generation) {
				int n = l.read(bytes, 0, bytes.length);
				if (n <= 0) {
					continue;
				}
				int frames = Pcm.bytesToMono(bytes, n, channels, mono);
				music.push(mono, 0, frames);
				level = Pcm.rms(mono, frames);
			}
		} catch (Throwable t) {
			status = "Capture error: " + t.getClass().getSimpleName();
			log.log("Spotify VC capture error: " + t);
		} finally {
			if (l != null) {
				try {
					l.stop();
					l.close();
				} catch (Throwable ignored) {
				}
			}
			if (gen == generation) {
				line = null;
				running = false;
				level = 0;
			}
		}
	}

	public synchronized void stop() {
		generation++;
		running = false;
		TargetDataLine l = line;
		line = null;
		if (l != null) {
			try {
				l.stop();
				l.close();
			} catch (Throwable ignored) {
			}
		}
		Thread t = thread;
		thread = null;
		if (t != null) {
			t.interrupt();
		}
		level = 0;
	}

	/** Pushes the built-in test chime into the test ring (mixed into VC regardless of broadcast state). */
	public void playChime() {
		test.clear();
		test.push(Pcm.chime());
	}

	/** Plays a local WAV file into the test ring on a background thread. Returns an error message or null. */
	public String playWav(String path) {
		if (path == null || path.isBlank()) {
			return "No WAV file set";
		}
		File f = new File(path.trim());
		if (!f.isFile()) {
			return "File not found: " + path;
		}
		Thread t = new Thread(() -> {
			try (AudioInputStream in0 = AudioSystem.getAudioInputStream(f)) {
				AudioFormat src = in0.getFormat();
				AudioFormat dst = fmt(src.getChannels() >= 2 ? 2 : 1);
				try (AudioInputStream in = AudioSystem.isConversionSupported(dst, src) ? AudioSystem.getAudioInputStream(dst, in0) : in0) {
					AudioFormat af = in.getFormat();
					int ch = af.getChannels();
					if (af.getSampleSizeInBits() != 16) {
						log.log("WAV must be 16-bit");
						return;
					}
					test.clear();
					byte[] buf = new byte[Pcm.FRAME * ch * 2 * 2];
					short[] mono = new short[Pcm.FRAME * 2];
					int n;
					while ((n = in.read(buf)) > 0) {
						int frames = Pcm.bytesToMono(buf, n, ch, mono);
						// simple resample if not 48k: nearest-neighbour
						if (Math.abs(af.getSampleRate() - Pcm.SAMPLE_RATE) > 1) {
							double ratio = af.getSampleRate() / Pcm.SAMPLE_RATE;
							int outN = (int) (frames / ratio);
							short[] rs = new short[outN];
							for (int i = 0; i < outN; i++) {
								rs[i] = mono[Math.min(frames - 1, (int) (i * ratio))];
							}
							pushPaced(rs, outN);
						} else {
							pushPaced(mono, frames);
						}
					}
				}
			} catch (Exception e) {
				log.log("WAV playback failed: " + e);
			}
		}, "Spotify VC wav test");
		t.setDaemon(true);
		t.start();
		return null;
	}

	private void pushPaced(short[] s, int n) throws InterruptedException {
		int off = 0;
		while (off < n) {
			int chunk = Math.min(Pcm.FRAME * 2, n - off);
			while (test.free() < chunk) {
				Thread.sleep(10);
			}
			test.push(s, off, chunk);
			off += chunk;
		}
	}
}
