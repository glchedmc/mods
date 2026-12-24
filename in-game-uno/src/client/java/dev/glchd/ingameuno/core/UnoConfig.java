package dev.glchd.ingameuno.core;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/** Settings and persistent stats in config/ingameuno.json. */
public final class UnoConfig {
	public boolean enabled = true;
	public boolean stackDraw = false;
	public boolean drawUntilPlayable = false;
	public boolean unoPenalty = true;
	public boolean soundEffects = true;
	/** 0 = Slow, 1 = Normal, 2 = Fast */
	public int aiSpeed = 1;
	/** 0 = Casual, 1 = Smart */
	public int aiDifficulty = 1;

	// Persistent stats
	public int gamesPlayed = 0;
	public int wins = 0;
	public int currentStreak = 0;
	public int bestStreak = 0;
	public int totalCardsPlayed = 0;
	public int unosCalled = 0;

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	public UnoRules rules() {
		return new UnoRules(stackDraw, drawUntilPlayable, unoPenalty);
	}

	public UnoAi.Speed speed() {
		return UnoAi.Speed.values()[Math.max(0, Math.min(2, aiSpeed))];
	}

	public UnoAi.Difficulty difficulty() {
		return aiDifficulty == 0 ? UnoAi.Difficulty.CASUAL : UnoAi.Difficulty.SMART;
	}

	/** Record a finished match. */
	public void recordGame(boolean won, int cardsPlayed, int unos) {
		gamesPlayed++;
		if (won) {
			wins++;
			currentStreak++;
			bestStreak = Math.max(bestStreak, currentStreak);
		} else {
			currentStreak = 0;
		}
		totalCardsPlayed += Math.max(0, cardsPlayed);
		unosCalled += Math.max(0, unos);
	}

	public int winPercent() {
		return gamesPlayed == 0 ? 0 : Math.round(100f * wins / gamesPlayed);
	}

	public void resetStats() {
		gamesPlayed = 0;
		wins = 0;
		currentStreak = 0;
		bestStreak = 0;
		totalCardsPlayed = 0;
		unosCalled = 0;
	}

	public void sanitize() {
		aiSpeed = Math.max(0, Math.min(2, aiSpeed));
		aiDifficulty = Math.max(0, Math.min(1, aiDifficulty));
		gamesPlayed = Math.max(0, gamesPlayed);
		wins = Math.max(0, Math.min(gamesPlayed, wins));
		currentStreak = Math.max(0, currentStreak);
		bestStreak = Math.max(Math.max(0, bestStreak), currentStreak);
		totalCardsPlayed = Math.max(0, totalCardsPlayed);
		unosCalled = Math.max(0, unosCalled);
	}

	public static UnoConfig load(Path file) {
		UnoConfig c = null;
		try {
			if (Files.exists(file)) {
				c = GSON.fromJson(Files.readString(file, StandardCharsets.UTF_8), UnoConfig.class);
			}
		} catch (Exception e) {
			c = null;
		}
		if (c == null) {
			c = new UnoConfig();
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
