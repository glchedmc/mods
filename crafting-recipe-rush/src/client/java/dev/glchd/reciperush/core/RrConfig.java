package dev.glchd.reciperush.core;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/** Persistent settings and best scores / streaks in config/reciperush.json (pure Java). */
public final class RrConfig {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	public boolean enabled = true;
	/** Difficulty filter for Speedrun & Endless: -1 = all, 0 = Easy, 1 = Medium, 2 = Hard. */
	public int difficulty = -1;
	public boolean soundEffects = true;
	/** Shows a faint ghost of the recipe layout (shaped) or the ingredient list (shapeless) next to the target. */
	public boolean showHints = false;
	/** Palette distractors (extra wrong ingredients) in Medium/Hard recipes. */
	public boolean distractors = true;

	public int bestSpeedrun;
	public int bestEndlessStreak;
	public int bestHardcoreStreak;
	public int totalCrafted;
	public int gamesPlayed;
	public int onlineWins;
	public int onlineLosses;
	public int onlineDraws;
	/** Last solo mode played (0 speedrun, 1 endless, 2 hardcore). */
	public int lastMode;

	public void sanitize() {
		if (difficulty < -1 || difficulty > 2) {
			difficulty = -1;
		}
		if (lastMode < 0 || lastMode > 2) {
			lastMode = 0;
		}
		bestSpeedrun = Math.max(0, bestSpeedrun);
		bestEndlessStreak = Math.max(0, bestEndlessStreak);
		bestHardcoreStreak = Math.max(0, bestHardcoreStreak);
		totalCrafted = Math.max(0, totalCrafted);
		gamesPlayed = Math.max(0, gamesPlayed);
		onlineWins = Math.max(0, onlineWins);
		onlineLosses = Math.max(0, onlineLosses);
		onlineDraws = Math.max(0, onlineDraws);
	}

	public void resetStats() {
		bestSpeedrun = 0;
		bestEndlessStreak = 0;
		bestHardcoreStreak = 0;
		totalCrafted = 0;
		gamesPlayed = 0;
		onlineWins = 0;
		onlineLosses = 0;
		onlineDraws = 0;
	}

	public String difficultyName() {
		return difficulty < 0 ? "All" : RecipeBook.TIER_NAMES[difficulty];
	}

	public static RrConfig load(Path file) {
		RrConfig c = null;
		try {
			if (Files.exists(file)) {
				c = GSON.fromJson(Files.readString(file, StandardCharsets.UTF_8), RrConfig.class);
			}
		} catch (Exception e) {
			c = null;
		}
		if (c == null) {
			c = new RrConfig();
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
