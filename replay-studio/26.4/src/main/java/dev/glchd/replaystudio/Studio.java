package dev.glchd.replaystudio;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;
import net.minecraft.client.Minecraft;

/** Folders, file names and the system ffmpeg. */
public final class Studio {
	private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss");
	private static volatile String ffmpeg;
	private static volatile String ffmpegStatus = "Looking for ffmpeg...";
	private static volatile boolean probed;

	private Studio() {
	}

	public static Path root() {
		return Minecraft.getInstance().gameDirectory.toPath().resolve("replaystudio");
	}

	private static Path dir(String name) {
		Path p = root().resolve(name);
		try {
			Files.createDirectories(p);
		} catch (Exception ignored) {
		}
		return p;
	}

	public static Path clips() {
		return dir("clips");
	}

	public static Path replays() {
		return dir("replays");
	}

	public static Path renders() {
		return dir("renders");
	}

	public static Path thumbs() {
		return dir(".thumbs");
	}

	public static Path thumbFor(Path file) {
		return thumbs().resolve(file.getParent().getFileName() + "_" + file.getFileName() + ".png");
	}

	public static String stamp() {
		return LocalDateTime.now().format(STAMP);
	}

	public static String safe(String s) {
		String t = s == null ? "" : s.replaceAll("[^A-Za-z0-9._-]+", "_");
		return t.length() > 40 ? t.substring(0, 40) : t;
	}

	public static Path unique(Path dir, String base, String ext) {
		Path p = dir.resolve(base + ext);
		int i = 2;
		while (Files.exists(p)) {
			p = dir.resolve(base + "_" + i++ + ext);
		}
		return p;
	}

	public static void open(Path p) {
		try {
			Ver.openPath(p);
		} catch (Throwable t) {
			Hud.toast("Could not open " + p.getFileName(), Hud.BAD);
		}
	}

	// ---------------------------------------------------------------------------------------- ffmpeg
	public static String ffmpeg() {
		if (!probed) {
			probe();
		}
		return ffmpeg;
	}

	public static boolean hasFfmpeg() {
		return ffmpeg() != null;
	}

	public static String ffmpegStatus() {
		ffmpeg();
		return ffmpegStatus;
	}

	/** Finds ffmpeg (config path, PATH, then the usual Homebrew/Linux/Windows places) and checks that it runs. */
	public static synchronized void probe() {
		probed = true;
		ffmpeg = null;
		List<String> cands = new ArrayList<>();
		String custom = Config.get().ffmpegPath.trim();
		if (!custom.isEmpty()) {
			cands.add(custom);
		}
		boolean win = System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");
		String exe = win ? "ffmpeg.exe" : "ffmpeg";
		String path = System.getenv("PATH");
		if (path != null) {
			for (String d : path.split(File.pathSeparator)) {
				if (!d.isBlank()) {
					cands.add(Path.of(d, exe).toString());
				}
			}
		}
		cands.add("/opt/homebrew/bin/ffmpeg");
		cands.add("/usr/local/bin/ffmpeg");
		cands.add("/usr/bin/ffmpeg");
		cands.add("C:\\ffmpeg\\bin\\ffmpeg.exe");
		for (String c : cands) {
			try {
				Path p = Path.of(c);
				if (!Files.isRegularFile(p) || !Files.isExecutable(p)) {
					continue;
				}
				Process pr = new ProcessBuilder(c, "-hide_banner", "-version").redirectErrorStream(true).start();
				pr.getInputStream().readAllBytes();
				if (pr.waitFor(5, TimeUnit.SECONDS) && pr.exitValue() == 0) {
					ffmpeg = c;
					ffmpegStatus = "ffmpeg found: " + c;
					return;
				}
			} catch (Exception ignored) {
			}
		}
		ffmpegStatus = custom.isEmpty() ? "ffmpeg not found - clips save as JPEG frames (install: brew install ffmpeg)" : "ffmpeg path doesn't run: " + custom;
	}

	public static File ffmpegLog() {
		return root().resolve("ffmpeg.log").toFile();
	}

	public static String fmtTime(double seconds) {
		if (seconds < 0) seconds = 0;
		int m = (int) (seconds / 60);
		double s = seconds - m * 60;
		return String.format(Locale.ROOT, "%d:%05.2f", m, s);
	}

	public static String fmtSize(long b) {
		if (b < 1024 * 1024) return String.format(Locale.ROOT, "%.0f KB", b / 1024.0);
		if (b < 1024L * 1024 * 1024) return String.format(Locale.ROOT, "%.1f MB", b / 1048576.0);
		return String.format(Locale.ROOT, "%.2f GB", b / 1073741824.0);
	}
}
