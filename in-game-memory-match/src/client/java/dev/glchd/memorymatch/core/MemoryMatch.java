package dev.glchd.memorymatch.core;

import java.util.ArrayDeque;
import java.util.Deque;

/**
 * Online 1v1 turn-based memory match on a shared seeded board.
 * On your turn you flip two cards; a match scores a pair and you go again, a mismatch passes the turn after the peek.
 * The player who finds more pairs when the board is cleared wins.
 *
 * Remote flips arrive over chat and may arrive while the previous mismatch is still peeking, so they are queued and
 * applied in order as soon as the board allows it.
 */
public final class MemoryMatch {
	public final String opponent;
	public final String gameId;
	public final boolean host;
	public final MemoryGame board;
	/** true = my turn. The host goes first. */
	public boolean myTurn;
	public int myPairs;
	public int oppPairs;
	public boolean oppLeft;
	public boolean recorded;
	public boolean rematchAskedByMe;
	public boolean rematchAskedByThem;
	/** Who flipped the most recent pair: 1 me, -1 opponent, 0 none. */
	public int lastActor;
	public MemoryGame.Result lastResult = MemoryGame.Result.IGNORED;
	/** Card flipped by the current turn's first flip, for highlighting. */
	public int lastFlipped = -1;
	private boolean mismatchByMe;
	private final Deque<Integer> remoteQueue = new ArrayDeque<>();

	public MemoryMatch(String opponent, String gameId, boolean host, MemoryDeck.BoardSize size, MemoryDeck.Theme theme, long seed) {
		this.opponent = opponent;
		this.gameId = gameId;
		this.host = host;
		this.board = new MemoryGame(size, theme, seed);
		this.myTurn = host;
	}

	public boolean over() {
		return board.over() || oppLeft;
	}

	public boolean myTurnNow(long now) {
		update(now);
		return myTurn && !over() && !board.peeking() && board.second < 0;
	}

	public boolean canFlip(int idx, long now) {
		return myTurnNow(now) && board.canFlip(idx);
	}

	/** Local player flips a card. Returns IGNORED when it is not allowed. */
	public MemoryGame.Result flipMine(int idx, long now) {
		if (!canFlip(idx, now)) {
			return MemoryGame.Result.IGNORED;
		}
		return apply(idx, true, now);
	}

	/** Opponent flipped a card (synced live). Invalid or out-of-turn flips are ignored. */
	public boolean flipTheirs(int idx, long now) {
		if (over() || idx < 0 || idx >= board.deck.length) {
			return false;
		}
		remoteQueue.add(idx);
		update(now);
		return true;
	}

	private MemoryGame.Result apply(int idx, boolean mine, long now) {
		boolean wasFirst = board.first < 0;
		MemoryGame.Result r = board.flip(idx, now);
		if (r == MemoryGame.Result.IGNORED) {
			return r;
		}
		lastActor = mine ? 1 : -1;
		lastResult = r;
		lastFlipped = idx;
		if (r == MemoryGame.Result.MATCH) {
			if (mine) {
				myPairs++;
			} else {
				oppPairs++;
			}
			// match: same player goes again
		} else if (r == MemoryGame.Result.MISMATCH) {
			mismatchByMe = mine;
		} else if (wasFirst) {
			// first card of the turn: turn stays
		}
		return r;
	}

	/** Advances peek timers and applies queued remote flips. Call every frame/tick. */
	public void update(long now) {
		if (board.settle(now)) {
			// mismatch: turn passes to the other player
			// if I made the mismatch, it becomes the opponent's turn; otherwise mine
			myTurn = !mismatchByMe;
		}
		int guard = 0;
		while (!remoteQueue.isEmpty() && !over() && !board.peeking() && guard++ < 100) {
			int idx = remoteQueue.peek();
			if (myTurn || !board.canFlip(idx)) {
				// not the opponent's turn or an invalid card: drop it
				remoteQueue.poll();
				continue;
			}
			remoteQueue.poll();
			apply(idx, false, now);
		}
	}

	public void opponentLeft() {
		oppLeft = true;
	}

	/** 1 = I won, -1 = I lost, 0 = tie, 2 = not finished. */
	public int result() {
		if (oppLeft && !board.over()) {
			return 1;
		}
		if (!board.over()) {
			return 2;
		}
		return Integer.compare(myPairs, oppPairs);
	}

	public String resultText() {
		return switch (result()) {
			case 1 -> oppLeft ? "You win - " + opponent + " left." : "You win!";
			case -1 -> "You lose.";
			case 0 -> "It's a tie!";
			default -> "";
		};
	}

	public static long parseSeed(String s) {
		try {
			return Long.parseLong(s);
		} catch (NumberFormatException e) {
			return 1L;
		}
	}
}
