package dev.glchd.redstonepinball.core;

/**
 * Online 1v1 Score Battle state (pure Java): both players play a full 3-ball game on the same table from a shared seed.
 * Live score / ball sync from the opponent, finish reports and the winner comparison.
 */
public final class PinballMatch {
	public final String opponent;
	public final String gameId;
	public final long seed;
	public final PinballTable mine;

	public long oppScore;
	public int oppBall = 1;
	public boolean oppMultiball;
	public boolean oppDone;
	public boolean oppLeft;
	public boolean meReported;
	public boolean recorded;
	/** 1 = I won, -1 = opponent won, 0 = draw, 2 = undecided. */
	public int result = 2;

	public PinballMatch(String opponent, String gameId, long seed) {
		this.opponent = opponent;
		this.gameId = gameId;
		this.seed = seed;
		this.mine = new PinballTable(new java.util.Random(seed));
		this.mine.newGame();
	}

	public static long parseSeed(String s) {
		try {
			return Long.parseLong(s) & Long.MAX_VALUE;
		} catch (NumberFormatException e) {
			return 1L;
		}
	}

	/** pr:<score>:<ball>:<multiball> */
	public void opponentProgress(long score, int ball, boolean multiball) {
		if (score >= 0) oppScore = Math.max(oppScore, score);
		if (ball >= 1) oppBall = Math.min(PinballTable.BALLS_PER_GAME, ball);
		oppMultiball = multiball;
	}

	/** fn:<score> */
	public void opponentFinished(long score) {
		oppDone = true;
		oppMultiball = false;
		if (score >= 0) oppScore = Math.max(oppScore, score);
	}

	public boolean meDone() {
		return mine.phase == PinballTable.Phase.GAME_OVER;
	}

	public boolean bothDone() {
		return meDone() && (oppDone || oppLeft);
	}

	/** Winner comparison: higher score wins; an opponent who left forfeits. */
	public static int compare(long myScore, long oppScore, boolean oppLeft) {
		if (oppLeft) return 1;
		return Long.compare(myScore, oppScore);
	}

	public int decide() {
		if (result == 2 && bothDone()) result = compare(mine.score, oppScore, oppLeft);
		return result;
	}
}
