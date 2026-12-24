package dev.glchd.mobguesswho.core;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Settings and persistent stats in config/mobguesswho.json. */
public final class GwConfig {
	public boolean enabled = true;
	public String difficulty = "NORMAL";
	public boolean manualFlip = false;
	public boolean sounds = true;
	public boolean allowChallenges = true;
	public boolean animateMobs = true;
	public String whisper = "msg";

	// Stats
	public int gamesPlayed = 0;
	public int wins = 0;
	public int losses = 0;
	public int aiWins = 0;
	public int onlineWins = 0;
	public int onlineLosses = 0;
	public int currentStreak = 0;
	public int bestStreak = 0;
	public int fewestQuestionsToWin = 0;
	/** Players discovered (pi/po) to have Mob Guess Who installed. */
	public List<String> knownPlayers = new ArrayList<>();

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	public GuessAi.Difficulty difficultyEnum() {
		return GuessAi.Difficulty.fromString(difficulty);
	}

	public void recordResult(boolean won, boolean online, int questions) {
		gamesPlayed++;
		if (won) {
			wins++;
			if (online) {
				onlineWins++;
			} else {
				aiWins++;
			}
			currentStreak++;
			bestStreak = Math.max(bestStreak, currentStreak);
			if (questions > 0 && (fewestQuestionsToWin == 0 || questions < fewestQuestionsToWin)) {
				fewestQuestionsToWin = questions;
			}
		} else {
			losses++;
			if (online) {
				onlineLosses++;
			}
			currentStreak = 0;
		}
	}

	public void resetStats() {
		gamesPlayed = 0;
		wins = 0;
		losses = 0;
		aiWins = 0;
		onlineWins = 0;
		onlineLosses = 0;
		currentStreak = 0;
		bestStreak = 0;
		fewestQuestionsToWin = 0;
	}

	private transient Set<String> knownCache;

	public boolean knows(String name) {
		if (knownCache == null) {
			knownCache = new LinkedHashSet<>();
			for (String k : knownPlayers) {
				knownCache.add(k.toLowerCase(Locale.ROOT));
			}
		}
		return knownCache.contains(name.toLowerCase(Locale.ROOT));
	}

	public void markKnown(String name) {
		if (!knows(name)) {
			knownPlayers.add(name);
			knownCache.add(name.toLowerCase(Locale.ROOT));
		}
	}

	public void sanitize() {
		difficulty = difficultyEnum().name();
		if (whisper == null || !whisper.matches("[a-z]{1,12}")) {
			whisper = "msg";
		}
		if (knownPlayers == null) {
			knownPlayers = new ArrayList<>();
		}
		knownCache = null;
		gamesPlayed = Math.max(0, gamesPlayed);
		wins = Math.max(0, wins);
		losses = Math.max(0, losses);
		if (wins + losses > gamesPlayed) {
			gamesPlayed = wins + losses;
		}
		currentStreak = Math.max(0, currentStreak);
		bestStreak = Math.max(currentStreak, Math.max(0, bestStreak));
		fewestQuestionsToWin = Math.max(0, fewestQuestionsToWin);
	}

	public static GwConfig load(Path file) {
		GwConfig c = null;
		try {
			if (Files.exists(file)) {
				c = GSON.fromJson(Files.readString(file, StandardCharsets.UTF_8), GwConfig.class);
			}
		} catch (Exception e) {
			c = null;
		}
		if (c == null) {
			c = new GwConfig();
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
