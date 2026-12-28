package dev.glchd.replaystudio.saturn;

import dev.glchd.replaystudio.Config;
import dev.glchd.replaystudio.ReplayStudio;
import dev.glchd.replaystudio.Studio;
import dev.glchd.replaystudio.audio.AudioCapture;
import dev.glchd.replaystudio.core.AudioPcm;
import dev.glchd.replaystudio.core.Pov;
import dev.glchd.replaystudio.core.SaturnMeta;
import dev.glchd.replaystudio.pov.PovCamera;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.storage.LevelResource;
import org.jspecify.annotations.Nullable;

/**
 * Writes clips, recordings, renders and photos with their audio stems and the Saturn sidecar JSON (schemaVersion 2) into
 * {@code <game dir>/replaystudio/clips|renders|photos}, which Saturn's Clips & Photo Studio scans per instance.
 */
public final class SaturnBridge {
	private SaturnBridge() {
	}

	public static Path photos() {
		Path p = Studio.root().resolve("photos");
		try {
			Files.createDirectories(p);
		} catch (Exception ignored) {
		}
		return p;
	}

	public static String worldName() {
		Minecraft mc = Minecraft.getInstance();
		try {
			if (mc.level == null) return "Menus";
			if (mc.getSingleplayerServer() != null) {
				Path root = mc.getSingleplayerServer().getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize();
				return "Singleplayer: " + root.getFileName();
			}
			var s = mc.getCurrentServer();
			return s != null ? "Server: " + s.ip : "Multiplayer";
		} catch (Throwable t) {
			return "";
		}
	}

	public static String stemOf(Path media) {
		String n = media.getFileName().toString();
		if (Files.isDirectory(media)) return n;
		int dot = n.lastIndexOf('.');
		return dot > 0 ? n.substring(0, dot) : n;
	}

	public static void fillCommon(SaturnMeta.Meta m, String kind) {
		m.kind = kind;
		m.mcVersion = ReplayStudio.MC_VERSION;
		m.world = worldName();
		m.povPreset = PovCamera.preset();
		m.povLabel = Pov.LABELS[m.povPreset];
		double[] p = PovCamera.lastPose();
		if (p != null) {
			m.yaw = p[3];
			m.pitch = p[4];
			m.fov = p[6];
			m.distance = p[7];
		} else {
			try {
				m.fov = Minecraft.getInstance().options.fov().get();
			} catch (Throwable ignored) {
			}
		}
	}

	/** Sidecar stem file names: <stem>.game.wav, <stem>.svc.wav, <stem>.mic.wav */
	public static Path stemFile(Path media, String stem) {
		return media.resolveSibling(stemOf(media) + "." + stem + ".wav");
	}

	/**
	 * Saves audio for [fromNanos, toNanos] next to the media: writes .game.wav / .svc.wav (/ .mic.wav) stems, and muxes the
	 * balanced mix into an .mp4 when ffmpeg is available. Returns the audio section for the sidecar.
	 */
	public static void attachAudio(Path media, long fromNanos, long toNanos, SaturnMeta.Meta m) {
		Config c = Config.get();
		if (!c.enabled || !c.recordAudio) return;
		try {
			AudioCapture.ClipAudio a = AudioCapture.slice(fromNanos, toNanos);
			boolean video = !Files.isDirectory(media) && media.toString().toLowerCase(Locale.ROOT).endsWith(".mp4");
			m.hasAudio = true;
			List<Path> mixInputs = new ArrayList<>();
			Path mixWav = media.resolveSibling(stemOf(media) + ".mix.wav");
			float[] mix = a.mix();
			boolean any = a.hasGame || a.hasVoice || a.hasMic;
			if (c.keepAudioStems || !video) {
				if (a.game.length > 0) {
					Path f = stemFile(media, "game");
					AudioPcm.writeWav(f, a.game, 2, AudioPcm.RATE);
					m.tracks.add(new SaturnMeta.Track("game", "Game Audio", null, f.getFileName().toString(), 2));
				}
				if (a.voice.length > 0) {
					Path f = stemFile(media, "svc");
					AudioPcm.writeWav(f, a.voice, 1, AudioPcm.RATE);
					SaturnMeta.Track t = new SaturnMeta.Track("voice", "Simple Voice Chat", null, f.getFileName().toString(), 1);
					t.players = AudioCapture.voicePlayers();
					m.tracks.add(t);
				}
				if (a.mic.length > 0) {
					Path f = stemFile(media, "mic");
					AudioPcm.writeWav(f, a.mic, 1, AudioPcm.RATE);
					m.tracks.add(new SaturnMeta.Track("mic", "Your Microphone", null, f.getFileName().toString(), 1));
				}
			}
			m.hasGameAudio = a.hasGame;
			m.hasVoiceChat = a.hasVoice;
			if (video && any && Studio.ffmpeg() != null) {
				AudioPcm.writeWav(mixWav, mix, 2, AudioPcm.RATE);
				mixInputs.add(mixWav);
				if (mux(media, mixWav)) {
					m.muxed = true;
					int idx = 0;
					for (SaturnMeta.Track t : m.tracks) t.streamIndex = idx++;
					if (m.tracks.isEmpty()) {
						SaturnMeta.Track t = new SaturnMeta.Track("mix", "Clip Audio", 0, null, 2);
						m.tracks.add(t);
					}
				}
			}
			Files.deleteIfExists(mixWav);
		} catch (Throwable t) {
			ReplayStudio.LOG.warn("Replay Studio: audio save failed", t);
		}
	}

	/** Adds (or replaces) the audio track of an mp4 with the mixed wav. Video is copied, audio encoded to AAC. */
	static boolean mux(Path mp4, Path wav) {
		String ff = Studio.ffmpeg();
		if (ff == null) return false;
		Path tmp = mp4.resolveSibling(stemOf(mp4) + ".muxing.mp4");
		try {
			List<String> args = List.of(ff, "-hide_banner", "-loglevel", "error", "-y", "-i", mp4.toString(), "-i", wav.toString(),
				"-map", "0:v:0", "-map", "1:a:0", "-c:v", "copy", "-c:a", "aac", "-b:a", "192k", "-shortest", "-movflags", "+faststart", tmp.toString());
			Process p = new ProcessBuilder(args).redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.appendTo(Studio.ffmpegLog())).start();
			if (!p.waitFor(10, TimeUnit.MINUTES) || p.exitValue() != 0 || !Files.exists(tmp) || Files.size(tmp) == 0) {
				p.destroyForcibly();
				Files.deleteIfExists(tmp);
				return false;
			}
			Files.move(tmp, mp4, StandardCopyOption.REPLACE_EXISTING);
			return true;
		} catch (Exception e) {
			try {
				Files.deleteIfExists(tmp);
			} catch (Exception ignored) {
			}
			return false;
		}
	}

	public static void writeSidecar(Path media, SaturnMeta.Meta m) {
		try {
			SaturnMeta.write(media, m);
		} catch (Exception e) {
			ReplayStudio.LOG.warn("Replay Studio: sidecar write failed", e);
		}
	}

	/** Reads width/height/duration of a media file with ffprobe/ffmpeg; falls back to defaults. */
	public static double[] probe(Path media) {
		double[] r = {0, 0, 0};
		try {
			if (Files.isDirectory(media)) {
				try (Stream<Path> s = Files.list(media)) {
					Path first = s.filter(f -> f.toString().endsWith(".jpg") || f.toString().endsWith(".png")).sorted().findFirst().orElse(null);
					if (first != null) {
						var img = javax.imageio.ImageIO.read(first.toFile());
						if (img != null) {
							r[0] = img.getWidth();
							r[1] = img.getHeight();
						}
					}
					try (Stream<Path> s2 = Files.list(media)) {
						long n = s2.filter(f -> f.toString().endsWith(".jpg") || f.toString().endsWith(".png")).count();
						r[2] = n / 30.0;
					}
				}
				return r;
			}
			String ff = Studio.ffmpeg();
			if (ff == null) return r;
			Process p = new ProcessBuilder(ff, "-hide_banner", "-i", media.toString()).redirectErrorStream(true).start();
			String out = new String(p.getInputStream().readAllBytes());
			p.waitFor(20, TimeUnit.SECONDS);
			var m = java.util.regex.Pattern.compile("Video:.*?(\\d{2,5})x(\\d{2,5})").matcher(out);
			if (m.find()) {
				r[0] = Integer.parseInt(m.group(1));
				r[1] = Integer.parseInt(m.group(2));
			}
			var d = java.util.regex.Pattern.compile("Duration: (\\d+):(\\d+):([\\d.]+)").matcher(out);
			if (d.find()) r[2] = Integer.parseInt(d.group(1)) * 3600 + Integer.parseInt(d.group(2)) * 60 + Double.parseDouble(d.group(3));
		} catch (Exception ignored) {
		}
		return r;
	}

	/**
	 * "Send to Saturn Studio": makes sure the media has a sidecar (creating one if missing) and updates caption/category/title.
	 * Saturn scans replaystudio/clips, renders and photos itself, so this just refreshes the metadata in place.
	 */
	public static String send(Path media, String kind, @Nullable String caption, @Nullable String category, @Nullable String title) {
		try {
			Path sc = SaturnMeta.sidecarFor(media);
			String json = Files.exists(sc) ? Files.readString(sc) : null;
			SaturnMeta.Meta m = new SaturnMeta.Meta();
			fillCommon(m, kind);
			if (json != null) {
				m.caption = str(json, "caption", "");
				m.category = str(json, "category", m.category);
				m.title = str(json, "title", "");
			}
			if (caption != null) m.caption = caption;
			if (category != null) m.category = category;
			if (title != null) m.title = title;
			if (m.title.isBlank()) m.title = stemOf(media).replace('_', ' ');
			if (json != null && json.contains("\"schemaVersion\": 2")) {
				// keep existing dimensions/audio by patching text fields only
				String patched = json;
				patched = setStr(patched, "caption", m.caption);
				patched = setStr(patched, "category", SaturnMeta.category(m.category));
				patched = setStr(patched, "title", m.title);
				Files.writeString(sc, patched);
			} else {
				double[] pr = probe(media);
				m.width = (int) pr[0];
				m.height = (int) pr[1];
				m.aspect = SaturnMeta.aspectOf(m.width, m.height);
				if (!kind.equals("photo") && pr[2] > 0) m.duration = pr[2];
				addExistingStems(media, m);
				SaturnMeta.write(media, m);
			}
			return "Sent to Saturn Studio: " + media.getFileName();
		} catch (Exception e) {
			return "Could not send to Saturn: " + e.getMessage();
		}
	}

	static void addExistingStems(Path media, SaturnMeta.Meta m) {
		for (String[] s : new String[][] {{"game", "Game Audio", "2"}, {"svc", "Simple Voice Chat", "1"}, {"mic", "Your Microphone", "1"}}) {
			Path f = stemFile(media, s[0]);
			if (Files.exists(f)) {
				m.hasAudio = true;
				String id = s[0].equals("svc") ? "voice" : s[0];
				m.tracks.add(new SaturnMeta.Track(id, s[1], null, f.getFileName().toString(), Integer.parseInt(s[2])));
				if (s[0].equals("game")) m.hasGameAudio = true;
				if (s[0].equals("svc")) m.hasVoiceChat = true;
			}
		}
	}

	public static String str(String json, String key, String def) {
		var m = java.util.regex.Pattern.compile("\"" + key + "\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"").matcher(json);
		return m.find() ? m.group(1).replace("\\\"", "\"").replace("\\\\", "\\") : def;
	}

	static String setStr(String json, String key, String value) {
		var p = java.util.regex.Pattern.compile("(\"" + key + "\"\\s*:\\s*\")(?:[^\"\\\\]|\\\\.)*(\")");
		var m = p.matcher(json);
		if (!m.find()) return json;
		return json.substring(0, m.start()) + m.group(1) + SaturnMeta.escape(value) + m.group(2) + json.substring(m.end());
	}
}
