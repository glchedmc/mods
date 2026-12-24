package dev.glchd.reciperush.core;

/**
 * Online 1v1 Race state (pure Java). Both players craft the same seeded sequence of recipes.
 * First to 10 wins; otherwise, when 90 s run out, the higher count wins (tie = draw).
 * pr:<solved> shares live progress, fn:<solved>:<elapsedMs> reports a finished player (elapsed = time to reach 10, or 90000).
 */
public final class RrRace {
	public static final int UNDECIDED = 0, ME = 1, OPPONENT = 2, DRAW = 3;

	public final String opponent;
	public final String gameId;
	public final long seed;
	public final RrSession mine;

	public int opponentSolved;
	public boolean opponentDone;
	public long opponentElapsed = RrSession.ONLINE_MS;
	public boolean opponentLeft;
	public boolean reported;
	public boolean recorded;

	public RrRace(String opponent, String gameId, long seed, boolean distractors, long now) {
		this.opponent = opponent;
		this.gameId = gameId;
		this.seed = seed;
		this.mine = new RrSession(RrSession.Mode.ONLINE, seed, -1, distractors, now);
	}

	public void opponentProgress(int n) {
		if (n >= 0 && n <= 200) {
			opponentSolved = Math.max(opponentSolved, n);
		}
	}

	public void opponentFinished(int n, long elapsed) {
		opponentProgress(n);
		opponentDone = true;
		opponentElapsed = Math.max(0, Math.min(RrSession.ONLINE_MS, elapsed));
	}

	public boolean myDone() {
		return mine.over;
	}

	public boolean bothDone() {
		return myDone() && (opponentDone || opponentLeft);
	}

	public int winner() {
		if (!myDone()) {
			return UNDECIDED;
		}
		if (opponentLeft && !opponentDone) {
			return ME;
		}
		if (!opponentDone) {
			return UNDECIDED;
		}
		boolean meTen = mine.solved >= RrSession.RACE_TARGET;
		boolean opTen = opponentSolved >= RrSession.RACE_TARGET;
		if (meTen || opTen) {
			long myE = meTen ? Math.max(0, mine.finishElapsed()) : Long.MAX_VALUE;
			long opE = opTen ? opponentElapsed : Long.MAX_VALUE;
			if (myE < opE) {
				return ME;
			}
			if (opE < myE) {
				return OPPONENT;
			}
			return DRAW;
		}
		if (mine.solved > opponentSolved) {
			return ME;
		}
		if (opponentSolved > mine.solved) {
			return OPPONENT;
		}
		return DRAW;
	}

	public static long seedFrom(String gameId, String arg) {
		try {
			return Long.parseLong(arg);
		} catch (NumberFormatException e) {
			return RrSession.mix(gameId.hashCode() * 0x9E3779B9L + 11);
		}
	}
}
