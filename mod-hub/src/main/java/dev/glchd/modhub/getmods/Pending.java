package dev.glchd.modhub.getmods;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import dev.glchd.modhub.ModHubClient;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

/**
 * Changes that only take effect after a restart. Fabric can't load or unload mods while the game runs, and on Windows
 * a loaded jar is locked, so removals and replacements are staged here (config/mod_hub/pending.json) and applied when
 * the game exits. Replacements are written as "name.jar.pending" (Fabric ignores that), so even if the game crashes
 * before exiting, the old version keeps working and two copies of a mod never load together.
 */
public final class Pending {
	public static final class Replacement {
		public String pending;
		public String target;
		public String label;

		public Replacement() {
		}

		public Replacement(String pending, String target, String label) {
			this.pending = pending;
			this.target = target;
			this.label = label;
		}
	}

	public static final class State {
		public List<String> removals = new ArrayList<>();
		public List<Replacement> replacements = new ArrayList<>();
		public List<String> installed = new ArrayList<>();
	}

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static State state;
	private static boolean hookAdded;

	private Pending() {
	}

	private static Path file() {
		return GetModsConfig.dir().resolve("pending.json");
	}

	public static synchronized State state() {
		if (state == null) {
			try {
				if (Files.exists(file())) {
					state = GSON.fromJson(Files.readString(file()), State.class);
				}
			} catch (Exception ignored) {
			}
			if (state == null) {
				state = new State();
			}
			if (state.removals == null) {
				state.removals = new ArrayList<>();
			}
			if (state.replacements == null) {
				state.replacements = new ArrayList<>();
			}
			if (state.installed == null) {
				state.installed = new ArrayList<>();
			}
		}
		return state;
	}

	private static synchronized void save() {
		try {
			Files.createDirectories(GetModsConfig.dir());
			Files.writeString(file(), GSON.toJson(state()));
		} catch (Exception e) {
			ModHubClient.LOGGER.warn("Get Mods: couldn't save pending changes", e);
		}
	}

	/** Called once at startup: forget finished work, clean leftover temp files, and arm the on-exit step. */
	public static synchronized void startup() {
		State s = state();
		Path d = ModsFolder.dir();
		s.installed.clear(); // installed jars are live now
		s.removals.removeIf(f -> !Files.exists(d.resolve(f)));
		s.replacements.removeIf(r -> !Files.exists(d.resolve(r.pending)));
		if (Files.isDirectory(d)) {
			try (Stream<Path> files = Files.list(d)) {
				files.filter(p -> p.getFileName().toString().startsWith(".modhub-dl-")).forEach(p -> {
					try {
						Files.deleteIfExists(p);
					} catch (Exception ignored) {
					}
				});
			} catch (Exception ignored) {
			}
		}
		save();
		armExitHook();
	}

	public static synchronized void armExitHook() {
		if (!hookAdded) {
			hookAdded = true;
			Runtime.getRuntime().addShutdownHook(new Thread(Pending::applyOnExit, "mod_hub-get-mods-apply"));
		}
	}

	public static synchronized boolean isStagedForRemoval(String file) {
		return state().removals.contains(file);
	}

	public static synchronized void stageRemoval(String file) {
		if (!state().removals.contains(file)) {
			state().removals.add(file);
		}
		save();
	}

	public static synchronized void unstageRemoval(String file) {
		state().removals.remove(file);
		save();
	}

	public static synchronized void stageReplacement(String pendingFile, String target, String oldFile, String label) {
		state().replacements.add(new Replacement(pendingFile, target, label));
		if (oldFile != null && !state().removals.contains(oldFile)) {
			state().removals.add(oldFile);
		}
		save();
	}

	public static synchronized void noteInstalled(String label) {
		state().installed.add(label);
		save();
	}

	public static synchronized int count() {
		State s = state();
		return s.installed.size() + s.replacements.size() + (int) s.removals.stream()
			.filter(f -> s.replacements.stream().noneMatch(r -> f.equals(r.target))).count();
	}

	/** One plain line per change, for the badge tooltip and the restart card. */
	public static synchronized List<String> lines() {
		State s = state();
		List<String> out = new ArrayList<>();
		for (String i : s.installed) {
			out.add("+ " + i);
		}
		for (Replacement r : s.replacements) {
			out.add("↻ " + (r.label == null ? r.target : r.label));
		}
		for (String f : s.removals) {
			out.add("− remove " + f);
		}
		return out;
	}

	/** Runs in a JVM shutdown hook. Deletes staged removals and moves staged replacements into place. */
	public static synchronized void applyOnExit() {
		State s = state();
		Path d = ModsFolder.dir();
		List<String> leftDel = new ArrayList<>();
		List<String[]> leftMove = new ArrayList<>();
		for (String f : new ArrayList<>(s.removals)) {
			try {
				Files.deleteIfExists(d.resolve(f));
				s.removals.remove(f);
			} catch (Exception e) {
				leftDel.add(d.resolve(f).toString());
			}
		}
		for (Replacement r : new ArrayList<>(s.replacements)) {
			Path from = d.resolve(r.pending);
			Path to = d.resolve(r.target);
			if (!Files.exists(from)) {
				s.replacements.remove(r);
				continue;
			}
			if (Files.exists(to) && leftDel.contains(to.toString())) {
				leftMove.add(new String[] {from.toString(), to.toString()});
				continue;
			}
			try {
				Files.move(from, to, StandardCopyOption.REPLACE_EXISTING);
				s.replacements.remove(r);
			} catch (Exception e) {
				leftMove.add(new String[] {from.toString(), to.toString()});
			}
		}
		save();
		if ((!leftDel.isEmpty() || !leftMove.isEmpty()) && System.getProperty("os.name", "").toLowerCase(Locale.ROOT).startsWith("windows")) {
			// Windows keeps loaded jars locked until Java exits: finish with a tiny detached cmd that waits a few seconds.
			StringBuilder cmd = new StringBuilder("ping -n 6 127.0.0.1 >nul");
			for (String f : leftDel) {
				cmd.append(" & del /f /q \"").append(f).append('"');
			}
			for (String[] m : leftMove) {
				cmd.append(" & move /y \"").append(m[0]).append("\" \"").append(m[1]).append('"');
			}
			try {
				new ProcessBuilder("cmd", "/c", cmd.toString()).start();
			} catch (Exception ignored) {
			}
		}
	}
}
