package dev.glchd.redstonepinball.core;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** Settings, persistent stats and high scores in config/redstonepinball.json (pure Java). */
public final class PinballConfig {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	public static final int HIGH_SCORES = 5;

	public boolean enabled = true;
	public boolean soundEffects = true;
	/** Allow W / Up nudges (three nudges in a row tilt the table). */
	public boolean nudgeEnabled = true;

	// Stats
	public long highScore = 0;
	public List<Long> highScores = new ArrayList<>();
	public int gamesPlayed = 0;
	public int bestCombo = 0;
	public int bestMultiball = 0;
	public int bestMultiplier = 1;
	public long totalScore = 0;
	public int onlineWins = 0;
	public int onlineLosses = 0;
	public int onlineDraws = 0;
	public long bestOnlineScore = 0;

	/** Records a finished solo game. Returns true when it is a new high score. */
	public boolean recordGame(long score, int combo, int multiball, int multiplier) {
		gamesPlayed++;
		totalScore += Math.max(0, score);
		bestCombo = Math.max(bestCombo, combo);
		bestMultiball = Math.max(bestMultiball, multiball);
		bestMultiplier = Math.max(bestMultiplier, multiplier);
		boolean best = score > highScore;
		highScore = Math.max(highScore, score);
		if (highScores == null) highScores = new ArrayList<>();
		highScores.add(Math.max(0, score));
		highScores.sort((a, b) -> Long.compare(b, a));
		while (highScores.size() > HIGH_SCORES) highScores.remove(highScores.size() - 1);
		return best;
	}

	/** Records an online score battle: 1 win, -1 loss, 0 draw. */
	public void recordOnline(int result, long score, int combo, int multiball) {
		gamesPlayed++;
		totalScore += Math.max(0, score);
		bestCombo = Math.max(bestCombo, combo);
		bestMultiball = Math.max(bestMultiball, multiball);
		bestOnlineScore = Math.max(bestOnlineScore, score);
		if (result > 0) onlineWins++;
		else if (result < 0) onlineLosses++;
		else onlineDraws++;
	}

	public void resetStats() {
		highScore = 0;
		highScores = new ArrayList<>();
		gamesPlayed = 0;
		bestCombo = bestMultiball = 0;
		bestMultiplier = 1;
		totalScore = 0;
		onlineWins = onlineLosses = onlineDraws = 0;
		bestOnlineScore = 0;
	}

	public void sanitize() {
		if (highScores == null) highScores = new ArrayList<>();
		highScores.removeIf(s -> s == null || s < 0);
		highScores.sort((a, b) -> Long.compare(b, a));
		while (highScores.size() > HIGH_SCORES) highScores.remove(highScores.size() - 1);
		if (!highScores.isEmpty()) highScore = Math.max(highScore, highScores.get(0));
		highScore = Math.max(0, highScore);
		gamesPlayed = Math.max(0, gamesPlayed);
		bestCombo = Math.max(0, bestCombo);
		bestMultiball = Math.max(0, bestMultiball);
		bestMultiplier = Math.max(1, bestMultiplier);
		totalScore = Math.max(0, totalScore);
		onlineWins = Math.max(0, onlineWins);
		onlineLosses = Math.max(0, onlineLosses);
		onlineDraws = Math.max(0, onlineDraws);
		bestOnlineScore = Math.max(0, bestOnlineScore);
	}

	public static PinballConfig load(Path file) {
		PinballConfig c = null;
		try {
			if (Files.exists(file)) c = GSON.fromJson(Files.readString(file, StandardCharsets.UTF_8), PinballConfig.class);
		} catch (Exception e) {
			c = null;
		}
		if (c == null) c = new PinballConfig();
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
