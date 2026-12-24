package dev.glchd.ingametrivia.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/**
 * One trivia round: question order, shuffled answers, countdown timer, Kahoot-style speed points, streak multipliers,
 * lifelines (50/50 and Skip) and the reveal phase. Pure Java and clock-driven from outside, so it is unit-testable.
 */
public final class TriviaGame {
	public enum Mode {
		QUICK10("Quick 10"), ENDLESS("Endless Streak"), PRACTICE("Category Practice"), ONLINE("Online 1v1 Battle");
		public final String label;
		Mode(String label) { this.label = label; }
	}

	public enum Phase { ASKING, REVEAL, OVER }

	/** 1000 base + up to 500 speed bonus, like a TV quiz countdown. */
	public static final int BASE = 500;
	public static final int SPEED_BONUS = 500;
	public static final int QUICK_COUNT = 10;
	public static final int PRACTICE_COUNT = 10;
	/** Reveal stays on screen this long before auto-advancing (the player can also press Next). */
	public static final long REVEAL_MS = 4500;

	private final Mode mode;
	private final long seed;
	private final long timerMs;
	private final List<QuestionBank.Question> questions;
	private final List<QuestionBank.Question> pool;
	private final List<int[]> orders = new ArrayList<>();
	private final List<Boolean> results = new ArrayList<>();
	private final List<Integer> gained = new ArrayList<>();

	private int index;
	private Phase phase = Phase.ASKING;
	private long questionStart;
	private long revealedAt;
	private int chosen = -1;       // display slot chosen, -1 none
	private boolean lastCorrect;
	private boolean lastTimedOut;
	private boolean lastSkipped;
	private int lastPoints;
	private int lastMultiplier = 1;
	private int score;
	private int streak;
	private int bestStreak;
	private int correct;
	private int answered;
	private boolean fiftyUsed;
	private boolean skipUsed;
	private final boolean[] hidden = new boolean[4];
	private long frozenRemaining = -1;
	/** When false the reveal waits for the player to press Next. */
	public boolean autoAdvance = true;

	public TriviaGame(Mode mode, long seed, int timerSeconds, List<QuestionBank.Question> pool, int count) {
		this.mode = mode;
		this.seed = seed;
		this.timerMs = Math.max(5, timerSeconds) * 1000L;
		this.pool = new ArrayList<>(pool);
		this.questions = new ArrayList<>(QuestionBank.pick(pool, seed, count));
		for (int i = 0; i < questions.size(); i++) orders.add(shuffledOrder(seed, i));
	}

	static int[] shuffledOrder(long seed, int i) {
		List<Integer> l = new ArrayList<>(List.of(0, 1, 2, 3));
		Collections.shuffle(l, new Random(seed * 31 + i * 7919L + 17));
		int[] o = new int[4];
		for (int k = 0; k < 4; k++) o[k] = l.get(k);
		return o;
	}

	public Mode mode() { return mode; }
	public long seed() { return seed; }
	public long timerMs() { return timerMs; }
	public Phase phase() { return phase; }
	public int index() { return index; }
	public int total() { return questions.size(); }
	public int score() { return score; }
	public int streak() { return streak; }
	public int bestStreak() { return bestStreak; }
	public int correct() { return correct; }
	public int answered() { return answered; }
	public int chosen() { return chosen; }
	public boolean lastCorrect() { return lastCorrect; }
	public boolean lastTimedOut() { return lastTimedOut; }
	public boolean lastSkipped() { return lastSkipped; }
	public int lastPoints() { return lastPoints; }
	public int lastMultiplier() { return lastMultiplier; }
	public boolean isOver() { return phase == Phase.OVER; }
	public boolean fiftyUsed() { return fiftyUsed; }
	public boolean skipUsed() { return skipUsed; }
	public boolean hidden(int slot) { return hidden[slot]; }
	public List<Boolean> results() { return results; }
	public QuestionBank.Question current() { return questions.get(Math.min(index, questions.size() - 1)); }

	/** Displayed option text for slot 0..3 of the current question. */
	public String option(int slot) {
		return current().options().get(orders.get(index)[slot]);
	}

	/** Display slot that holds the correct answer for the current question. */
	public int correctSlot() {
		int[] o = orders.get(index);
		for (int k = 0; k < 4; k++) if (o[k] == 0) return k;
		return 0;
	}

	public void start(long now) {
		questionStart = now;
	}

	public long remainingMs(long now) {
		if (phase != Phase.ASKING) return frozenRemaining < 0 ? 0 : frozenRemaining;
		return Math.max(0, timerMs - (now - questionStart));
	}

	public float remainingFraction(long now) {
		return Math.max(0f, Math.min(1f, remainingMs(now) / (float) timerMs));
	}

	/** Streak multiplier for a correct answer that makes the streak {@code streakAfter}: 2x, 3x, capped at 4x. */
	public static int multiplier(int streakAfter) {
		if (streakAfter >= 4) return 4;
		if (streakAfter == 3) return 3;
		if (streakAfter == 2) return 2;
		return 1;
	}

	/** Points for a correct answer after {@code elapsedMs} of a {@code timerMs} question, times the streak multiplier. */
	public static int points(long elapsedMs, long timerMs, int streakAfter) {
		double frac = Math.max(0.0, Math.min(1.0, elapsedMs / (double) Math.max(1, timerMs)));
		int raw = BASE + (int) Math.round(SPEED_BONUS * (1.0 - frac));
		return raw * multiplier(streakAfter);
	}

	/** Advances timers: timeout while asking, auto-next after the reveal. Returns true if the phase changed. */
	public boolean tick(long now) {
		if (phase == Phase.ASKING && now - questionStart >= timerMs) {
			finishAnswer(-1, now, true, false);
			return true;
		}
		if (phase == Phase.REVEAL && autoAdvance && now - revealedAt >= REVEAL_MS) {
			next(now);
			return true;
		}
		return false;
	}

	/** Player picks a displayed slot. Returns true if accepted. */
	public boolean answer(int slot, long now) {
		if (phase != Phase.ASKING || slot < 0 || slot > 3 || hidden[slot]) return false;
		if (now - questionStart >= timerMs) {
			finishAnswer(-1, now, true, false);
			return false;
		}
		finishAnswer(slot, now, false, false);
		return true;
	}

	private void finishAnswer(int slot, long now, boolean timeout, boolean skipped) {
		frozenRemaining = Math.max(0, timerMs - (now - questionStart));
		chosen = slot;
		lastTimedOut = timeout;
		lastSkipped = skipped;
		lastCorrect = !timeout && !skipped && slot == correctSlot();
		if (skipped) {
			lastPoints = 0;
			lastMultiplier = multiplier(streak);
		} else {
			answered++;
			if (lastCorrect) {
				streak++;
				bestStreak = Math.max(bestStreak, streak);
				correct++;
				lastMultiplier = multiplier(streak);
				lastPoints = points(now - questionStart, timerMs, streak);
				score += lastPoints;
			} else {
				streak = 0;
				lastMultiplier = 1;
				lastPoints = 0;
			}
			results.add(lastCorrect);
			gained.add(lastPoints);
		}
		revealedAt = now;
		phase = Phase.REVEAL;
	}

	/** 50/50 lifeline (solo only): hides two wrong answers. */
	public boolean useFifty(long now) {
		if (mode == Mode.ONLINE || fiftyUsed || phase != Phase.ASKING) return false;
		fiftyUsed = true;
		List<Integer> wrong = new ArrayList<>();
		for (int k = 0; k < 4; k++) if (k != correctSlot()) wrong.add(k);
		Collections.shuffle(wrong, new Random(seed + index));
		hidden[wrong.get(0)] = true;
		hidden[wrong.get(1)] = true;
		return true;
	}

	/** Skip lifeline (solo only): reveals the answer without scoring and without breaking the streak. */
	public boolean useSkip(long now) {
		if (mode == Mode.ONLINE || skipUsed || phase != Phase.ASKING) return false;
		skipUsed = true;
		finishAnswer(-1, now, false, true);
		return true;
	}

	public long revealedAt() { return revealedAt; }

	/** Leaves the reveal and moves to the next question (or ends the round). */
	public void next(long now) {
		if (phase != Phase.REVEAL) return;
		boolean endlessOver = mode == Mode.ENDLESS && !lastCorrect && !lastSkipped;
		if (endlessOver || index + 1 >= questions.size()) {
			if (mode == Mode.ENDLESS && !endlessOver) {
				extendEndless();
			} else {
				phase = Phase.OVER;
				return;
			}
		}
		index++;
		chosen = -1;
		java.util.Arrays.fill(hidden, false);
		frozenRemaining = -1;
		questionStart = now;
		phase = Phase.ASKING;
	}

	private void extendEndless() {
		// Reshuffle the pool with a new derived seed and append, skipping the question just shown.
		List<QuestionBank.Question> more = QuestionBank.pick(pool, seed + 1000L * (questions.size() + 1), 0);
		String lastId = current().id();
		int start = questions.size();
		for (QuestionBank.Question q : more) {
			if (q.id().equals(lastId) && more.size() > 1) continue;
			questions.add(q);
		}
		if (questions.size() == start) questions.addAll(more);
		for (int i = start; i < questions.size(); i++) orders.add(shuffledOrder(seed, i));
	}

	/** Accuracy 0..100 of answered questions. */
	public int accuracy() {
		return answered == 0 ? 0 : (int) Math.round(100.0 * correct / answered);
	}
}
