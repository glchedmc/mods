package dev.glchd.ingamewordle.core;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Stateful 6x5 Wordle board session. Pure Java. */
public final class WordleGame {
	public static final int MAX_GUESSES = 6;
	public static final int WORD_LENGTH = 5;

	public enum SubmitStatus {
		ACCEPTED, WON, LOST, TOO_SHORT, NOT_IN_LIST, HARD_MODE_VIOLATION, ALREADY_OVER
	}

	public record SubmitResult(SubmitStatus status, String message) {}

	private static final String[] WIN_PRAISE = {
		"Genius!", "Magnificent!", "Impressive!", "Splendid!", "Great!", "Phew!"
	};

	private final WordleMode mode;
	private final String target;
	private final LocalDate dailyDate;
	private final int dailyNumber;
	private final List<String> guesses = new ArrayList<>();
	private final List<TileState[]> states = new ArrayList<>();
	private final StringBuilder current = new StringBuilder();
	private boolean finished;
	private boolean won;

	// UI animation timestamps (epoch ms)
	private long lastRevealMs;
	private int lastRevealedRow = -1;
	private long lastShakeMs;
	private long lastPopMs;
	private int lastPopCol = -1;

	public WordleGame(WordleMode mode, String target, LocalDate dailyDate, int dailyNumber) {
		this.mode = mode;
		this.target = target.toUpperCase(Locale.ROOT);
		this.dailyDate = dailyDate;
		this.dailyNumber = dailyNumber;
	}

	public WordleMode mode() { return mode; }
	public String target() { return target; }
	public LocalDate dailyDate() { return dailyDate; }
	public int dailyNumber() { return dailyNumber; }
	public List<String> guesses() { return Collections.unmodifiableList(guesses); }
	public List<TileState[]> states() { return Collections.unmodifiableList(states); }
	public String currentInput() { return current.toString(); }
	public int currentRow() { return guesses.size(); }
	public boolean isFinished() { return finished; }
	public boolean isWon() { return won; }
	public long lastRevealMs() { return lastRevealMs; }
	public int lastRevealedRow() { return lastRevealedRow; }
	public long lastShakeMs() { return lastShakeMs; }
	public long lastPopMs() { return lastPopMs; }
	public int lastPopCol() { return lastPopCol; }

	public boolean typeLetter(char c) {
		if (finished || current.length() >= WORD_LENGTH) return false;
		char u = Character.toUpperCase(c);
		if (u < 'A' || u > 'Z') return false;
		current.append(u);
		lastPopCol = current.length() - 1;
		lastPopMs = System.currentTimeMillis();
		return true;
	}

	public boolean backspace() {
		if (finished || current.isEmpty()) return false;
		current.deleteCharAt(current.length() - 1);
		return true;
	}

	public SubmitResult submit(WordLists lists, boolean hardMode) {
		if (finished) {
			return new SubmitResult(SubmitStatus.ALREADY_OVER, null);
		}
		if (current.length() < WORD_LENGTH) {
			lastShakeMs = System.currentTimeMillis();
			return new SubmitResult(SubmitStatus.TOO_SHORT, "Not enough letters");
		}
		String guess = current.toString();
		if (!lists.isValidGuess(guess, mode)) {
			lastShakeMs = System.currentTimeMillis();
			return new SubmitResult(SubmitStatus.NOT_IN_LIST, "Not in word list");
		}
		if (hardMode && !guesses.isEmpty()) {
			String err = WordleEngine.validateHardMode(guesses, states, guess);
			if (err != null) {
				lastShakeMs = System.currentTimeMillis();
				return new SubmitResult(SubmitStatus.HARD_MODE_VIOLATION, "Hard Mode: " + err);
			}
		}

		TileState[] eval = WordleEngine.evaluate(target, guess);
		guesses.add(guess);
		states.add(eval);
		current.setLength(0);
		lastRevealedRow = guesses.size() - 1;
		lastRevealMs = System.currentTimeMillis();

		if (guess.equals(target)) {
			finished = true;
			won = true;
			String praise = WIN_PRAISE[Math.min(guesses.size() - 1, WIN_PRAISE.length - 1)];
			return new SubmitResult(SubmitStatus.WON, praise);
		}
		if (guesses.size() >= MAX_GUESSES) {
			finished = true;
			won = false;
			return new SubmitResult(SubmitStatus.LOST, "The word was " + target);
		}
		return new SubmitResult(SubmitStatus.ACCEPTED, null);
	}

	/** Restore previously saved guesses (used when resuming today's Daily board). */
	public void restoreGuesses(List<String> savedGuesses) {
		guesses.clear();
		states.clear();
		current.setLength(0);
		finished = false;
		won = false;
		lastRevealedRow = -1;
		if (savedGuesses == null) return;
		for (String raw : savedGuesses) {
			if (guesses.size() >= MAX_GUESSES) break;
			if (raw == null) continue;
			String g = raw.trim().toUpperCase(Locale.ROOT);
			if (!WordLists.isStrictFiveLetters(g)) continue;
			TileState[] eval = WordleEngine.evaluate(target, g);
			guesses.add(g);
			states.add(eval);
			if (g.equals(target)) {
				finished = true;
				won = true;
				break;
			}
		}
		if (!won && guesses.size() >= MAX_GUESSES) {
			finished = true;
		}
	}

	public Map<Character, TileState> keyboardStates() {
		return WordleEngine.keyboardStates(guesses, states);
	}

	public String shareText(boolean hardMode, boolean highContrast) {
		return WordleEngine.formatShareText(mode, dailyDate, dailyNumber, states, won, hardMode, highContrast);
	}
}
