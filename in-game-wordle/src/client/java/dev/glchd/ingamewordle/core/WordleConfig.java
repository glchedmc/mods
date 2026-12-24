package dev.glchd.ingamewordle.core;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/** Settings, persistent stats, streaks, and Daily board state in config/ingamewordle.json. */
public final class WordleConfig {
	public static final int DEF_CORRECT = 0x538D4E;
	public static final int DEF_PRESENT = 0xB59F3B;
	public static final int DEF_ABSENT  = 0x3A3A44;
	public static final int HC_CORRECT  = 0xF5793A;
	public static final int HC_PRESENT  = 0x85C0F9;

	public boolean enabled = true;
	public boolean hardMode = false;
	public boolean highContrast = false;
	public boolean soundEffects = true;
	public boolean showStatsOnFinish = true;
	public String lastMode = "DAILY";

	public int correctColor = DEF_CORRECT;
	public int presentColor = DEF_PRESENT;
	public int absentColor = DEF_ABSENT;

	// Persistent stats
	public int played = 0;
	public int wins = 0;
	public int currentStreak = 0;
	public int maxStreak = 0;
	public int[] guessDistribution = new int[6];

	// Daily board state (persists today's progress so closing & reopening resumes)
	public DailyState daily = new DailyState();

	public static final class DailyState {
		public String date = "";
		public String target = "";
		public List<String> guesses = new ArrayList<>();
		public boolean finished = false;
		public boolean won = false;
		public boolean recorded = false;
	}

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	public WordleMode lastModeEnum() {
		return WordleMode.fromString(lastMode);
	}

	public int effectiveCorrectColor() {
		return highContrast ? HC_CORRECT : correctColor;
	}

	public int effectivePresentColor() {
		return highContrast ? HC_PRESENT : presentColor;
	}

	public int effectiveAbsentColor() {
		return absentColor;
	}

	public int winPercent() {
		if (played <= 0) return 0;
		return (int) Math.round(100.0 * wins / played);
	}

	/** Record a finished game into persistent stats & streaks. */
	public void recordResult(WordleMode mode, LocalDate today, boolean won, int guessCount) {
		if (mode == WordleMode.DAILY) {
			String iso = today.toString();
			if (iso.equals(daily.date) && daily.recorded) {
				return; // already recorded today's daily
			}
			daily.date = iso;
			daily.finished = true;
			daily.won = won;
			daily.recorded = true;
		}
		played++;
		if (won) {
			wins++;
			currentStreak++;
			if (currentStreak > maxStreak) {
				maxStreak = currentStreak;
			}
			int idx = Math.max(0, Math.min(5, guessCount - 1));
			guessDistribution[idx]++;
		} else {
			currentStreak = 0;
		}
	}

	/** Sync in-progress or finished Daily game state into config for persistence. */
	public void saveDailyProgress(WordleGame game) {
		if (game == null || game.mode() != WordleMode.DAILY || game.dailyDate() == null) return;
		String iso = game.dailyDate().toString();
		boolean wasRecorded = iso.equals(daily.date) && daily.recorded;
		daily.date = iso;
		daily.target = game.target();
		daily.guesses = new ArrayList<>(game.guesses());
		daily.finished = game.isFinished();
		daily.won = game.isWon();
		daily.recorded = wasRecorded;
	}

	public boolean hasDailyFor(LocalDate today, String expectedTarget) {
		return daily != null
			&& today.toString().equals(daily.date)
			&& expectedTarget.equalsIgnoreCase(daily.target);
	}

	public void resetStats() {
		played = 0;
		wins = 0;
		currentStreak = 0;
		maxStreak = 0;
		guessDistribution = new int[6];
	}

	public void sanitize() {
		correctColor &= 0xFFFFFF;
		presentColor &= 0xFFFFFF;
		absentColor &= 0xFFFFFF;
		lastMode = WordleMode.fromString(lastMode).name();
		played = Math.max(0, played);
		wins = Math.max(0, Math.min(played, wins));
		currentStreak = Math.max(0, currentStreak);
		maxStreak = Math.max(currentStreak, maxStreak);
		if (guessDistribution == null || guessDistribution.length != 6) {
			int[] fixed = new int[6];
			if (guessDistribution != null) {
				for (int i = 0; i < Math.min(6, guessDistribution.length); i++) {
					fixed[i] = Math.max(0, guessDistribution[i]);
				}
			}
			guessDistribution = fixed;
		} else {
			for (int i = 0; i < 6; i++) {
				guessDistribution[i] = Math.max(0, guessDistribution[i]);
			}
		}
		if (daily == null) {
			daily = new DailyState();
		}
		if (daily.date == null) daily.date = "";
		if (daily.target == null) daily.target = "";
		if (daily.guesses == null) daily.guesses = new ArrayList<>();
	}

	public static WordleConfig load(Path file) {
		WordleConfig c = null;
		try {
			if (Files.exists(file)) {
				c = GSON.fromJson(Files.readString(file, StandardCharsets.UTF_8), WordleConfig.class);
			}
		} catch (Exception e) {
			c = null;
		}
		if (c == null) {
			c = new WordleConfig();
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
