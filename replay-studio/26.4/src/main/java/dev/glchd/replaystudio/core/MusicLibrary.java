package dev.glchd.replaystudio.core;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

/** Finds music tracks (.mp3, .wav, .ogg, .m4a, .flac, .aac) in the game's replaystudio/music and ~/.saturn/music folders. */
public final class MusicLibrary {
	public record Track(Path path, String name, String source) {
	}

	private MusicLibrary() {
	}

	public static boolean isAudio(String name) {
		String n = name.toLowerCase(Locale.ROOT);
		return n.endsWith(".mp3") || n.endsWith(".wav") || n.endsWith(".ogg") || n.endsWith(".m4a") || n.endsWith(".flac") || n.endsWith(".aac");
	}

	public static Path saturnMusic() {
		String home = System.getProperty("user.home", ".");
		return Path.of(home.isBlank() ? "." : home).resolve(".saturn").resolve("music");
	}

	public static List<Track> scan(Path gameMusic) {
		List<Track> out = new ArrayList<>();
		scanDir(gameMusic, "Studio", out);
		scanDir(saturnMusic(), "Saturn", out);
		out.sort(Comparator.comparing(t -> t.name().toLowerCase(Locale.ROOT)));
		return out;
	}

	static void scanDir(Path dir, String source, List<Track> out) {
		if (dir == null) return;
		try {
			Files.createDirectories(dir);
		} catch (Exception ignored) {
		}
		if (!Files.isDirectory(dir)) return;
		try (Stream<Path> s = Files.walk(dir, 3)) {
			s.filter(Files::isRegularFile).filter(p -> isAudio(p.getFileName().toString())).forEach(p -> {
				for (Track t : out) if (t.path().getFileName().equals(p.getFileName())) return;
				String n = p.getFileName().toString().replaceAll("\\.[^.]+$", "");
				out.add(new Track(p, n, source));
			});
		} catch (Exception ignored) {
		}
	}

	public static List<Track> search(List<Track> all, String q) {
		if (q == null || q.isBlank()) return all;
		String k = q.trim().toLowerCase(Locale.ROOT);
		List<Track> out = new ArrayList<>();
		for (Track t : all) if (t.name().toLowerCase(Locale.ROOT).contains(k)) out.add(t);
		return out;
	}
}
