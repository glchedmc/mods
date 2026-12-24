package dev.glchd.oceanbattleship.core;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/** Settings and persistent stats in config/oceanbattleship.json. */
public final class BattleshipConfig {
	public static final int DEF_OCEAN = 0x1B5E8C;
	public static final int DEF_HIT = 0xFF6A2A;
	public static final int DEF_SHIP = 0xB07A45;

	public boolean enabled = true;
	public String difficulty = "MEDIUM";
	public boolean salvoMode = false;
	public boolean sounds = true;

	public int oceanColor = DEF_OCEAN;
	public int hitColor = DEF_HIT;
	public int shipColor = DEF_SHIP;

	// Stats
	public int gamesPlayed = 0;
	public int wins = 0;
	public int losses = 0;
	public int currentStreak = 0;
	public int bestStreak = 0;
	public int fewestShotsToWin = 0; // 0 = no win yet
	public long totalShots = 0;
	public long totalHits = 0;

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	public Difficulty difficultyEnum() {
		return Difficulty.fromString(difficulty);
	}

	public void setDifficulty(Difficulty d) {
		difficulty = d.name();
	}

	/** Records a finished match. */
	public void recordResult(boolean won, int shots, int hits) {
		gamesPlayed++;
		totalShots += Math.max(0, shots);
		totalHits += Math.max(0, Math.min(shots, hits));
		if (won) {
			wins++;
			currentStreak++;
			bestStreak = Math.max(bestStreak, currentStreak);
			if (shots > 0 && (fewestShotsToWin == 0 || shots < fewestShotsToWin)) {
				fewestShotsToWin = shots;
			}
		} else {
			losses++;
			currentStreak = 0;
		}
	}

	public double accuracyPercent() {
		return totalShots <= 0 ? 0.0 : 100.0 * totalHits / totalShots;
	}

	public void resetStats() {
		gamesPlayed = 0;
		wins = 0;
		losses = 0;
		currentStreak = 0;
		bestStreak = 0;
		fewestShotsToWin = 0;
		totalShots = 0;
		totalHits = 0;
	}

	public void sanitize() {
		difficulty = difficultyEnum().name();
		oceanColor &= 0xFFFFFF;
		hitColor &= 0xFFFFFF;
		shipColor &= 0xFFFFFF;
		gamesPlayed = Math.max(0, gamesPlayed);
		wins = Math.max(0, wins);
		losses = Math.max(0, losses);
		if (wins + losses > gamesPlayed) gamesPlayed = wins + losses;
		currentStreak = Math.max(0, currentStreak);
		bestStreak = Math.max(currentStreak, Math.max(0, bestStreak));
		fewestShotsToWin = Math.max(0, fewestShotsToWin);
		totalShots = Math.max(0, totalShots);
		totalHits = Math.max(0, Math.min(totalShots, totalHits));
	}

	public static BattleshipConfig load(Path file) {
		BattleshipConfig c = null;
		try {
			if (Files.exists(file)) {
				c = GSON.fromJson(Files.readString(file, StandardCharsets.UTF_8), BattleshipConfig.class);
			}
		} catch (Exception e) {
			c = null;
		}
		if (c == null) c = new BattleshipConfig();
		c.sanitize();
		return c;
	}

	public void save(Path file) throws Exception {
		sanitize();
		if (file.getParent() != null) Files.createDirectories(file.getParent());
		Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
		Files.writeString(tmp, GSON.toJson(this), StandardCharsets.UTF_8);
		Files.move(tmp, file, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
	}
}
