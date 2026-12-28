package dev.glchd.replaystudio.core;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

/**
 * Mixes a chosen music track with the Game Audio, Simple Voice Chat and mic stems (each with its own volume),
 * starting the music at a chosen offset. Uses ffmpeg when available (handles mp3/ogg/m4a and muxes into mp4),
 * otherwise a pure-Java WAV mixer.
 */
public final class MusicMix {
	public static final class Choice {
		public Path music; // null = no music
		public float musicVolume = 0.6f;
		public double offsetSec = 0;
		public float gameVolume = 1f;
		public float voiceVolume = 1f;
		public float micVolume = 1f;

		public boolean active() {
			return music != null;
		}
	}

	private MusicMix() {
	}

	/** Resamples interleaved audio to 48 kHz stereo. */
	public static float[] toStereo48k(float[] src, int ch, int rate) {
		if (src.length == 0) return src;
		float[] stereo;
		if (ch == 1) stereo = AudioPcm.monoToStereo(src);
		else if (ch == 2) stereo = src;
		else {
			int frames = src.length / ch;
			stereo = new float[frames * 2];
			for (int i = 0; i < frames; i++) {
				stereo[i * 2] = src[i * ch];
				stereo[i * 2 + 1] = src[i * ch + 1];
			}
		}
		if (rate == AudioPcm.RATE || rate <= 0) return stereo;
		int inFrames = stereo.length / 2;
		int outFrames = (int) Math.round(inFrames * (double) AudioPcm.RATE / rate);
		float[] out = new float[outFrames * 2];
		double step = rate / (double) AudioPcm.RATE;
		for (int i = 0; i < outFrames; i++) {
			double pos = i * step;
			int a = (int) pos, b = Math.min(inFrames - 1, a + 1);
			float f = (float) (pos - a);
			a = Math.min(a, inFrames - 1);
			for (int c = 0; c < 2; c++) out[i * 2 + c] = stereo[a * 2 + c] * (1 - f) + stereo[b * 2 + c] * f;
		}
		return out;
	}

	/** Decodes any audio file to 48 kHz stereo floats. WAV is read directly; other formats need ffmpeg. */
	public static float[] decode(Path file, String ffmpeg) throws IOException {
		String n = file.getFileName().toString().toLowerCase(Locale.ROOT);
		if (n.endsWith(".wav") && ffmpeg == null) {
			int[] info = new int[2];
			float[] d = AudioPcm.readWav(file, info);
			return toStereo48k(d, Math.max(1, info[0]), info[1]);
		}
		if (ffmpeg == null) {
			if (n.endsWith(".wav")) {
				int[] info = new int[2];
				float[] d = AudioPcm.readWav(file, info);
				return toStereo48k(d, Math.max(1, info[0]), info[1]);
			}
			throw new IOException("ffmpeg is needed to read " + file.getFileName());
		}
		Path tmp = Files.createTempFile("rs-music-", ".wav");
		try {
			run(List.of(ffmpeg, "-hide_banner", "-loglevel", "error", "-y", "-i", file.toString(), "-vn", "-ac", "2", "-ar", "48000", "-c:a", "pcm_s16le", tmp.toString()));
			int[] info = new int[2];
			float[] d = AudioPcm.readWav(tmp, info);
			return toStereo48k(d, Math.max(1, info[0]), info[1]);
		} finally {
			Files.deleteIfExists(tmp);
		}
	}

	static boolean run(List<String> args) throws IOException {
		try {
			Process p = new ProcessBuilder(args).redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
			if (!p.waitFor(10, TimeUnit.MINUTES)) {
				p.destroyForcibly();
				return false;
			}
			return p.exitValue() == 0;
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			return false;
		}
	}

	/**
	 * Pure-Java mix: stems are 48 kHz (game stereo, voice/mic mono or stereo). Music starts at offsetSec into the track.
	 * Output length follows the longest stem, or the music if there are no stems.
	 */
	public static float[] mix(float[] game, float[] voice, int voiceCh, float[] mic, int micCh, float[] musicStereo, Choice c, int fallbackFrames) {
		float[] v = voice == null ? new float[0] : voiceCh == 1 ? AudioPcm.monoToStereo(voice) : voice;
		float[] m = mic == null ? new float[0] : micCh == 1 ? AudioPcm.monoToStereo(mic) : mic;
		float[] g = game == null ? new float[0] : game;
		int frames = Math.max(g.length / 2, Math.max(v.length / 2, m.length / 2));
		if (frames == 0) frames = fallbackFrames;
		float[] out = new float[Math.max(0, frames) * 2];
		add(out, g, c.gameVolume, 0);
		add(out, v, c.voiceVolume, 0);
		add(out, m, c.micVolume, 0);
		if (musicStereo != null && c.active()) {
			int skip = (int) Math.round(Math.max(0, c.offsetSec) * AudioPcm.RATE) * 2;
			if (skip < musicStereo.length) {
				float[] rest = java.util.Arrays.copyOfRange(musicStereo, skip, musicStereo.length);
				add(out, rest, c.musicVolume, 0);
			}
		}
		AudioPcm.limit(out);
		return out;
	}

	static void add(float[] dst, float[] src, float gain, int dstOffsetFrames) {
		int n = Math.min(dst.length, src.length + dstOffsetFrames * 2);
		for (int i = dstOffsetFrames * 2; i < n; i++) dst[i] += src[i - dstOffsetFrames * 2] * gain;
	}

	/**
	 * Builds the publish file: mixes stems + music and muxes into a copy of the video (video stream copied).
	 * Returns {@code media} unchanged when nothing needs mixing. Photos are returned unchanged.
	 */
	public static Path prepare(Path media, Choice c, String ffmpeg, Path workDir) throws IOException {
		String name = media.getFileName().toString().toLowerCase(Locale.ROOT);
		boolean video = name.endsWith(".mp4") || name.endsWith(".mov") || name.endsWith(".mkv") || name.endsWith(".webm");
		if (!video || Files.isDirectory(media)) return media;
		String stem = name.replaceAll("\\.[^.]+$", "");
		Path dir = media.getParent();
		Path game = dir.resolve(stem + ".game.wav"), voice = dir.resolve(stem + ".svc.wav"), mic = dir.resolve(stem + ".mic.wav");
		boolean hasStems = Files.exists(game) || Files.exists(voice) || Files.exists(mic);
		boolean rebalance = Math.abs(c.gameVolume - 1f) > 1e-3 || Math.abs(c.voiceVolume - 1f) > 1e-3 || Math.abs(c.micVolume - 1f) > 1e-3;
		if (!c.active() && !(hasStems && rebalance)) return media;
		Files.createDirectories(workDir);
		String ext = name.substring(name.lastIndexOf('.'));
		Path out = workDir.resolve(stem + "_publish" + ext);

		if (ffmpeg != null) {
			List<String> a = new ArrayList<>(List.of(ffmpeg, "-hide_banner", "-loglevel", "error", "-y", "-i", media.toString()));
			List<String> filters = new ArrayList<>();
			List<String> labels = new ArrayList<>();
			int idx = 1;
			if (hasStems) {
				if (Files.exists(game)) {
					a.addAll(List.of("-i", game.toString()));
					filters.add("[" + idx + ":a]volume=" + fmt(c.gameVolume) + ",aresample=48000[g]");
					labels.add("[g]");
					idx++;
				}
				if (Files.exists(voice)) {
					a.addAll(List.of("-i", voice.toString()));
					filters.add("[" + idx + ":a]volume=" + fmt(c.voiceVolume) + ",aresample=48000,aformat=channel_layouts=stereo[v]");
					labels.add("[v]");
					idx++;
				}
				if (Files.exists(mic)) {
					a.addAll(List.of("-i", mic.toString()));
					filters.add("[" + idx + ":a]volume=" + fmt(c.micVolume) + ",aresample=48000,aformat=channel_layouts=stereo[m]");
					labels.add("[m]");
					idx++;
				}
			} else {
				filters.add("[0:a]volume=" + fmt(c.gameVolume) + ",aresample=48000[g]");
				labels.add("[g]");
			}
			if (c.active()) {
				if (c.offsetSec > 0) a.addAll(List.of("-ss", fmt(c.offsetSec)));
				a.addAll(List.of("-i", c.music.toString()));
				filters.add("[" + idx + ":a]volume=" + fmt(c.musicVolume) + ",aresample=48000,aformat=channel_layouts=stereo[mu]");
				labels.add("[mu]");
			}
			String fc = String.join(";", filters) + ";" + String.join("", labels) + "amix=inputs=" + labels.size() + ":duration=first:dropout_transition=0:normalize=0,alimiter=limit=0.95[aout]";
			a.addAll(List.of("-filter_complex", fc, "-map", "0:v:0", "-map", "[aout]", "-c:v", "copy", "-c:a", "aac", "-b:a", "192k", "-shortest", "-movflags", "+faststart", out.toString()));
			if (run(a) && Files.exists(out) && Files.size(out) > 0) return out;
			Files.deleteIfExists(out);
			if (!hasStems) return media;
		}
		// Java fallback: mix stems to WAV, then mux if ffmpeg exists; without ffmpeg upload original.
		if (ffmpeg == null || !hasStems) return media;
		float[] g = readStem(game), v = readStem(voice), m = readStem(mic);
		int[] vi = new int[2], mi = new int[2];
		float[] vr = Files.exists(voice) ? AudioPcm.readWav(voice, vi) : new float[0];
		float[] mr = Files.exists(mic) ? AudioPcm.readWav(mic, mi) : new float[0];
		float[] music = c.active() ? decode(c.music, ffmpeg) : null;
		float[] mixed = mix(g, vr, Math.max(1, vi[0]), mr, Math.max(1, mi[0]), music, c, 0);
		Path wav = workDir.resolve(stem + "_mix.wav");
		AudioPcm.writeWav(wav, mixed, 2, AudioPcm.RATE);
		boolean ok = run(List.of(ffmpeg, "-hide_banner", "-loglevel", "error", "-y", "-i", media.toString(), "-i", wav.toString(), "-map", "0:v:0", "-map", "1:a:0",
			"-c:v", "copy", "-c:a", "aac", "-b:a", "192k", "-shortest", out.toString()));
		Files.deleteIfExists(wav);
		return ok ? out : media;
	}

	static float[] readStem(Path p) throws IOException {
		if (!Files.exists(p)) return new float[0];
		int[] info = new int[2];
		float[] d = AudioPcm.readWav(p, info);
		return toStereo48k(d, Math.max(1, info[0]), info[1]);
	}

	static String fmt(double d) {
		return String.format(Locale.ROOT, "%.3f", d);
	}
}
