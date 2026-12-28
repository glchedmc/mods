package dev.glchd.replaystudio.core;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

/**
 * Finds music tracks (.mp3, .wav, .ogg, .m4a, .flac, .aac) in the game's replaystudio/music folder, ~/.saturn/music
 * (including ~/.saturn/music/custom, where Saturn mirrors online / iTunes preview downloads) and Saturn's own app-data
 * music folder (built-in tracks and tracks imported from disk in Saturn), including its custom/ subfolder.
 */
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

	/** Saturn's Electron userData music folders ("Saturn Client", plus "Saturn Lite"), per OS. */
	public static List<Path> saturnAppMusic() {
		String home = System.getProperty("user.home", ".");
		Path h = Path.of(home.isBlank() ? "." : home);
		List<Path> roots = new ArrayList<>();
		String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
		if (os.contains("mac") || os.contains("darwin")) {
			roots.add(h.resolve("Library").resolve("Application Support"));
		} else if (os.contains("win")) {
			String appData = System.getenv("APPDATA");
			roots.add(appData != null && !appData.isBlank() ? Path.of(appData) : h.resolve("AppData").resolve("Roaming"));
		} else {
			String xdg = System.getenv("XDG_CONFIG_HOME");
			roots.add(xdg != null && !xdg.isBlank() ? Path.of(xdg) : h.resolve(".config"));
		}
		// also probe the other layouts so portable / unusual installs are still found
		roots.add(h.resolve("Library").resolve("Application Support"));
		roots.add(h.resolve(".config"));
		List<Path> out = new ArrayList<>();
		for (Path r : roots) {
			for (String app : new String[] {"Saturn Client", "Saturn Lite"}) {
				Path d = r.resolve(app).resolve("music");
				if (!out.contains(d)) out.add(d);
			}
		}
		return out;
	}

	public static List<Track> scan(Path gameMusic) {
		List<Track> out = new ArrayList<>();
		scanDir(gameMusic, "Studio", out);
		scanDir(saturnMusic(), "Saturn", out);
		for (Path d : saturnAppMusic()) {
			if (Files.isDirectory(d)) scanExisting(d, "Saturn", out);
		}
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

	/** Like scanDir, but never creates the folder (Saturn owns its app-data folders). */
	static void scanExisting(Path dir, String source, List<Track> out) {
		if (dir == null || !Files.isDirectory(dir)) return;
		try (Stream<Path> s = Files.walk(dir, 3)) {
			s.filter(Files::isRegularFile).filter(p -> isAudio(p.getFileName().toString())).sorted().forEach(p -> {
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
