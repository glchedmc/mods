package dev.glchd.ingamewordle.core;

import java.util.ArrayList;
import java.util.List;

/**
 * Online Race state (pure Java). Both players solve the same secret word. Only tile colours (never letters) are
 * shared: each row is 5 digits, 0 = gray, 1 = yellow, 2 = green. A finished player reports guesses used
 * (1-6) or 7 when they ran out of guesses.
 */
public final class WordleRace {
	public static final int UNDECIDED = 0, ME = 1, OPPONENT = 2, DRAW = 3;

	public final String opponent;
	public final String gameId;
	public final int wordIndex;
	public final WordleGame mine;
	public final List<String> opponentRows = new ArrayList<>();
	/** 0 = still playing, 1-6 = solved in that many guesses, 7 = failed. */
	public int myResult;
	public int opponentResult;
	public boolean opponentLeft;
	public boolean reported;

	public WordleRace(String opponent, String gameId, int wordIndex, String word) {
		this.opponent = opponent;
		this.gameId = gameId;
		this.wordIndex = wordIndex;
		this.mine = new WordleGame(WordleMode.UNLIMITED, word, null, 0);
	}

	public static String encodeRow(TileState[] row) {
		StringBuilder sb = new StringBuilder();
		for (TileState t : row) {
			sb.append(t == TileState.CORRECT ? '2' : t == TileState.PRESENT ? '1' : '0');
		}
		return sb.toString();
	}

	public static boolean validRow(String s) {
		return s != null && s.matches("[012]{5}");
	}

	public void opponentRow(int row, String colors) {
		if (!validRow(colors) || row < 0 || row >= WordleGame.MAX_GUESSES) {
			return;
		}
		while (opponentRows.size() <= row) {
			opponentRows.add(null);
		}
		opponentRows.set(row, colors);
	}

	public static String colorsOf(String target, String guess) {
		return encodeRow(WordleEngine.evaluate(target, guess));
	}

	/** My result code once my board is finished (0 while playing). */
	public int computeMyResult() {
		if (!mine.isFinished()) {
			return 0;
		}
		return mine.isWon() ? mine.guesses().size() : 7;
	}

	public boolean bothDone() {
		return myResult > 0 && (opponentResult > 0 || opponentLeft);
	}

	/**
	 * Winner: if the opponent left, I win. Otherwise once both finished: a solver beats a failure; if both solved,
		 * fewer guesses wins; equal results draw.
		 */
	public int winner() {
		if (myResult == 0) {
			return UNDECIDED;
		}
		if (opponentLeft && opponentResult == 0) {
			return ME;
		}
		if (opponentResult == 0) {
			return UNDECIDED;
		}
		boolean meSolved = myResult <= 6, opSolved = opponentResult <= 6;
		if (meSolved && !opSolved) {
			return ME;
		}
		if (opSolved && !meSolved) {
			return OPPONENT;
		}
		if (myResult < opponentResult) {
			return ME;
		}
		if (opponentResult < myResult) {
			return OPPONENT;
		}
		return DRAW;
	}

	public static int wordIndexFor(String gameId, int size) {
		return Math.floorMod(gameId.hashCode() * 31 + 7, Math.max(1, size));
	}
}
