package dev.glchd.wrapped.client;

import dev.glchd.wrapped.core.MinecraftScanner;
import java.io.IOException;
import java.nio.file.AccessDeniedException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * macOS privacy (TCC): folders like Documents, Desktop, Downloads and parts of Library need the user's permission.
 * Wrapped never asked for it and skipped folders it could not read without saying so. This checks those folders
 * (which makes macOS show its own "allow access" question the first time), and can open the right System Settings pane.
 */
public final class MacPermissions {
	private static volatile List<String> blocked = List.of();
	private static volatile boolean probed;
	private static volatile boolean probing;
	private static volatile String lastOpenError;

	private MacPermissions() {
	}

	public static boolean isMac() {
		return System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("mac");
	}

	/** Folders that are protected on macOS and can hold Minecraft data. */
	public static List<Path> protectedFolders() {
		Path home = Paths.get(System.getProperty("user.home", "."));
		List<Path> out = new ArrayList<>();
		for (String n : new String[] {"Documents", "Desktop", "Downloads"}) {
			out.add(home.resolve(n));
		}
		out.add(home.resolve("Library").resolve("Application Support"));
		return out;
	}

	/** Tries to list each protected folder. Runs off the game thread: macOS may wait for the user's answer. */
	public static void probeAsync(Runnable after) {
		if (!isMac() || probing) {
			return;
		}
		probing = true;
		Thread t = new Thread(() -> {
			Set<String> bad = new LinkedHashSet<>();
			try {
				for (Path p : protectedFolders()) {
					if (!Files.isDirectory(p)) {
						continue;
					}
					try (DirectoryStream<Path> ds = Files.newDirectoryStream(p)) {
						ds.iterator().hasNext();
					} catch (AccessDeniedException e) {
						bad.add(p.toString());
					} catch (IOException | SecurityException e) {
						if (e instanceof SecurityException) {
							bad.add(p.toString());
						}
					}
				}
			} finally {
				blocked = List.copyOf(bad);
				probed = true;
				probing = false;
				if (after != null) {
					after.run();
				}
			}
		}, "Minecraft Wrapped permission check");
		t.setDaemon(true);
		t.start();
	}

	public static boolean probed() {
		return probed;
	}

	/** Protected folders that could not be read, plus any folder the last scan was refused. */
	public static List<String> blockedFolders() {
		Set<String> all = new LinkedHashSet<>(blocked);
		MinecraftScanner.Progress p = WrappedManager.progress();
		all.addAll(p.denied);
		return new ArrayList<>(all);
	}

	/** True on macOS when something looks blocked, so the permission help should be shown. */
	public static boolean needsHelp() {
		return isMac() && !blockedFolders().isEmpty();
	}

	public static String shortList() {
		List<String> b = blockedFolders();
		List<String> names = new ArrayList<>();
		for (String s : b) {
			Path p = Paths.get(s);
			names.add(p.getFileName() == null ? s : p.getFileName().toString());
			if (names.size() == 4) {
				break;
			}
		}
		return String.join(", ", names) + (b.size() > 4 ? ", ..." : "");
	}

	/** "Grant Mac Permission": touch the protected folders so macOS asks, then check again. */
	public static void requestAccess(Runnable after) {
		probeAsync(after);
	}

	public static boolean openFullDiskAccess() {
		return open("x-apple.systempreferences:com.apple.preference.security?Privacy_AllFiles");
	}

	public static boolean openFilesAndFolders() {
		return open("x-apple.systempreferences:com.apple.preference.security?Privacy_FilesAndFolders");
	}

	private static boolean open(String url) {
		if (!isMac()) {
			return false;
		}
		try {
			new ProcessBuilder("open", url).start();
			lastOpenError = null;
			return true;
		} catch (IOException | SecurityException e) {
			lastOpenError = e.toString();
			WrappedClient.LOGGER.warn("Could not open macOS System Settings", e);
			return false;
		}
	}

	public static String lastOpenError() {
		return lastOpenError;
	}

	/** The program macOS asks about is the Java that runs the game (or the launcher that starts it). */
	public static String javaHint() {
		String home = System.getProperty("java.home", "Java");
		return "In System Settings turn on the app that runs Minecraft (your launcher, e.g. Saturn Client), or this Java: " + home;
	}
}
