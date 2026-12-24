package dev.glchd.ingametrivia.core;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

/** Settings, persistent stats and high scores in config/ingametrivia.json. */
public final class TriviaConfig {
	public boolean enabled = true;
	public boolean soundEffects = true;
	/** Seconds per question: 10, 15, 20 or 30. */
	public int timerSeconds = 15;
	/** 0 = Mixed, 1 = Easy, 2 = Medium, 3 = Hard. */
	public int difficulty = 0;
	/** Bit mask of enabled categories for Quick 10 and Endless. */
	public int categoryMask = QuestionBank.ALL_CATEGORIES;
	public boolean autoAdvance = true;
	public String lastMode = "QUICK10";

	// Stats
	public int gamesPlayed = 0;
	public int questionsAnswered = 0;
	public int questionsCorrect = 0;
	public int bestQuickScore = 0;
	public int bestEndlessStreak = 0;
	public int bestEndlessScore = 0;
	public int bestPracticeScore = 0;
	public int bestOnlineScore = 0;
	public int onlineWins = 0;
	public int onlineLosses = 0;
	public int onlineDraws = 0;
	public int longestStreak = 0;
	public Map<String, int[]> categoryStats = new LinkedHashMap<>();

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	public static final int[] TIMER_CHOICES = {10, 15, 20, 30};

	public TriviaGame.Mode lastModeEnum() {
		try {
			TriviaGame.Mode m = TriviaGame.Mode.valueOf(lastMode);
			return m == TriviaGame.Mode.ONLINE ? TriviaGame.Mode.QUICK10 : m;
		} catch (Exception e) {
			return TriviaGame.Mode.QUICK10;
		}
	}

	public int accuracy() {
		return questionsAnswered == 0 ? 0 : (int) Math.round(100.0 * questionsCorrect / questionsAnswered);
	}

	/** Records a finished solo round. */
	public void recordSolo(TriviaGame g) {
		gamesPlayed++;
		questionsAnswered += g.answered();
		questionsCorrect += g.correct();
		longestStreak = Math.max(longestStreak, g.bestStreak());
		switch (g.mode()) {
			case QUICK10 -> bestQuickScore = Math.max(bestQuickScore, g.score());
			case ENDLESS -> {
				bestEndlessScore = Math.max(bestEndlessScore, g.score());
				bestEndlessStreak = Math.max(bestEndlessStreak, g.bestStreak());
			}
			case PRACTICE -> bestPracticeScore = Math.max(bestPracticeScore, g.score());
			default -> { }
		}
	}

	public void recordCategory(QuestionBank.Category c, boolean correct) {
		int[] s = categoryStats.computeIfAbsent(c.name(), k -> new int[2]);
		if (s.length != 2) { s = new int[2]; categoryStats.put(c.name(), s); }
		s[0]++;
		if (correct) s[1]++;
	}

	public String categorySummary(QuestionBank.Category c) {
		int[] s = categoryStats.get(c.name());
		if (s == null || s.length != 2 || s[0] == 0) return "no answers yet";
		return s[1] + "/" + s[0] + " (" + Math.round(100.0 * s[1] / s[0]) + "%)";
	}

	/** Records an online battle result: 1 win, -1 loss, 0 draw. */
	public void recordOnline(int result, int score) {
		gamesPlayed++;
		bestOnlineScore = Math.max(bestOnlineScore, score);
		if (result > 0) onlineWins++;
		else if (result < 0) onlineLosses++;
		else onlineDraws++;
	}

	public void resetStats() {
		gamesPlayed = questionsAnswered = questionsCorrect = 0;
		bestQuickScore = bestEndlessStreak = bestEndlessScore = bestPracticeScore = bestOnlineScore = 0;
		onlineWins = onlineLosses = onlineDraws = longestStreak = 0;
		categoryStats = new LinkedHashMap<>();
	}

	public void sanitize() {
		boolean ok = false;
		for (int t : TIMER_CHOICES) if (t == timerSeconds) ok = true;
		if (!ok) timerSeconds = 15;
		difficulty = Math.max(0, Math.min(3, difficulty));
		categoryMask &= QuestionBank.ALL_CATEGORIES;
		if (categoryMask == 0) categoryMask = QuestionBank.ALL_CATEGORIES;
		if (categoryStats == null) categoryStats = new LinkedHashMap<>();
		gamesPlayed = Math.max(0, gamesPlayed);
		questionsAnswered = Math.max(0, questionsAnswered);
		questionsCorrect = Math.max(0, Math.min(questionsAnswered, questionsCorrect));
	}

	public static TriviaConfig load(Path file) {
		TriviaConfig c = null;
		try {
			if (Files.exists(file)) c = GSON.fromJson(Files.readString(file, StandardCharsets.UTF_8), TriviaConfig.class);
		} catch (Exception e) {
			c = null;
		}
		if (c == null) c = new TriviaConfig();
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
