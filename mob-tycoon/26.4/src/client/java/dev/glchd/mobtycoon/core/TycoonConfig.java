package dev.glchd.mobtycoon.core;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** Settings, stats and the persistent solo tycoon save in config/mobtycoon.json. */
public final class TycoonConfig {
	public boolean enabled = true;
	public boolean soundEffects = true;
	public boolean floatingNumbers = true;
	/** true = 1.23M style, false = full numbers with separators. */
	public boolean shortNumbers = true;
	public boolean allowChallenges = true;
	/** 0 = /msg, 1 = /tell, 2 = /w */
	public int whisperCmd = 0;
	public List<String> knownPlayers = new ArrayList<>();

	public int sprintsPlayed = 0;
	public int sprintWins = 0;
	public double bestSprintWorth = 0;

	/** The solo tycoon. Online sprints never write here. */
	public Save solo = new Save();
	/** Wall-clock millis when the game was last saved (for offline earnings). */
	public long lastSavedMs = 0;

	public static final class Save {
		public double emeralds;
		public double runEarned;
		public double totalEarned;
		public int[] workers = new int[WorkerKind.values().length];
		public int pickaxe;
		public int stars;
		public long clicks;
		public long goldenCaught;
		public int prestiges;
		public int buyMode;
	}

	private static final String[] WHISPER_CMDS = {"msg", "tell", "w"};
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	public String whisper() {
		return WHISPER_CMDS[Math.floorMod(whisperCmd, WHISPER_CMDS.length)];
	}

	public boolean knows(String name) {
		for (String s : knownPlayers) {
			if (s.equalsIgnoreCase(name)) {
				return true;
			}
		}
		return false;
	}

	public void markKnown(String name) {
		if (!knows(name) && knownPlayers.size() < 500) {
			knownPlayers.add(name);
		}
	}

	public void store(Tycoon t) {
		if (solo == null) {
			solo = new Save();
		}
		solo.emeralds = t.emeralds;
		solo.runEarned = t.runEarned;
		solo.totalEarned = t.totalEarned;
		solo.workers = t.workers.clone();
		solo.pickaxe = t.pickaxe;
		solo.stars = t.stars;
		solo.clicks = t.clicks;
		solo.goldenCaught = t.goldenCaught;
		solo.prestiges = t.prestiges;
		solo.buyMode = t.buyMode;
	}

	public void restore(Tycoon t) {
		if (solo == null) {
			solo = new Save();
		}
		t.emeralds = solo.emeralds;
		t.runEarned = solo.runEarned;
		t.totalEarned = solo.totalEarned;
		java.util.Arrays.fill(t.workers, 0);
		if (solo.workers != null) {
			System.arraycopy(solo.workers, 0, t.workers, 0, Math.min(solo.workers.length, t.workers.length));
		}
		t.pickaxe = solo.pickaxe;
		t.stars = solo.stars;
		t.clicks = solo.clicks;
		t.goldenCaught = solo.goldenCaught;
		t.prestiges = solo.prestiges;
		t.buyMode = solo.buyMode;
		t.sanitize();
	}

	public void resetSolo() {
		solo = new Save();
	}

	public void sanitize() {
		whisperCmd = Math.floorMod(whisperCmd, WHISPER_CMDS.length);
		if (knownPlayers == null) {
			knownPlayers = new ArrayList<>();
		}
		knownPlayers.removeIf(s -> s == null || !TycoonProtocol.NAME.matcher(s).matches());
		if (solo == null) {
			solo = new Save();
		}
		if (solo.workers == null || solo.workers.length != WorkerKind.values().length) {
			int[] w = new int[WorkerKind.values().length];
			if (solo.workers != null) {
				System.arraycopy(solo.workers, 0, w, 0, Math.min(w.length, solo.workers.length));
			}
			solo.workers = w;
		}
		sprintsPlayed = Math.max(0, sprintsPlayed);
		sprintWins = Math.max(0, Math.min(sprintsPlayed, sprintWins));
	}

	public static TycoonConfig load(Path file) {
		TycoonConfig c = null;
		try {
			if (Files.exists(file)) {
				c = GSON.fromJson(Files.readString(file, StandardCharsets.UTF_8), TycoonConfig.class);
			}
		} catch (Exception e) {
			c = null;
		}
		if (c == null) {
			c = new TycoonConfig();
		}
		c.sanitize();
		return c;
	}

	public void save(Path file) throws Exception {
		sanitize();
		if (file.getParent() != null) {
			Files.createDirectories(file.getParent());
		}
		Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
		Files.writeString(tmp, GSON.toJson(this), StandardCharsets.UTF_8);
		Files.move(tmp, file, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
	}
}
