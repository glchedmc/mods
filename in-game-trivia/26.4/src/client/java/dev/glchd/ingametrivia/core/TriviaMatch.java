package dev.glchd.ingametrivia.core;

import java.util.List;

/** Online 1v1 battle state: both players answer the same 10 questions (shared seed), tracking the opponent's progress. */
public final class TriviaMatch {
	public static final int QUESTIONS = 10;
	public final String opponent;
	public final String gameId;
	public final long seed;
	public final TriviaGame mine;

	/** Opponent result per question: null = not answered yet, true/false. */
	public final Boolean[] oppResults = new Boolean[QUESTIONS];
	public int oppScore;
	public int oppAnswered;
	public boolean oppDone;
	public boolean oppLeft;
	public boolean recorded;

	public TriviaMatch(String opponent, String gameId, long seed, int timerSeconds) {
		this.opponent = opponent;
		this.gameId = gameId;
		this.seed = seed;
		List<QuestionBank.Question> pool = QuestionBank.get().all();
		this.mine = new TriviaGame(TriviaGame.Mode.ONLINE, seed, timerSeconds, pool, QUESTIONS);
	}

	/** go arguments from the host: seed, timer seconds. */
	public static long parseSeed(String s) {
		try {
			return Long.parseLong(s);
		} catch (NumberFormatException e) {
			return 1L;
		}
	}

	public void opponentAnswered(int q, boolean correct, int score) {
		if (q < 0 || q >= QUESTIONS || oppResults[q] != null) return;
		oppResults[q] = correct;
		oppAnswered++;
		oppScore = Math.max(oppScore, score);
	}

	public void opponentFinished(int score) {
		oppDone = true;
		oppScore = Math.max(oppScore, score);
	}

	public boolean meDone() {
		return mine.isOver();
	}

	public boolean bothDone() {
		return meDone() && (oppDone || oppLeft);
	}

	/** 1 = I won, -1 = opponent won, 0 = draw. */
	public int result() {
		if (oppLeft) return 1;
		return Integer.compare(mine.score(), oppScore);
	}
}
