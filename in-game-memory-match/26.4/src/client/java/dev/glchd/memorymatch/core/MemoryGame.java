package dev.glchd.memorymatch.core;

/**
 * Solo memory match board: flip two cards per move, matches stay face-up, mismatches peek for 0.75 s and flip back.
 * Consecutive matches build a combo streak (x2, x3, ...); each match scores 100 x combo. The timer starts on the first flip.
 */
public final class MemoryGame {
	public static final long PEEK_MS = 750;
	public static final int MATCH_POINTS = 100;

	public enum Result { IGNORED, FIRST, MATCH, MISMATCH }

	public final MemoryDeck.BoardSize size;
	public final MemoryDeck.Theme theme;
	public final long seed;
	public final String[] deck;
	public final boolean[] matched;
	/** Currently face-up (includes matched cards). */
	public final boolean[] up;

	public int first = -1;
	public int second = -1;
	public long mismatchAt = -1;
	public int moves;
	public int pairsFound;
	public int combo;
	public int bestCombo;
	public int score;
	public long startedAt = -1;
	public long finishedAt = -1;
	/** Incremented whenever a card changes face, so the UI can start flip animations. */
	public int revision;

	public MemoryGame(MemoryDeck.BoardSize size, MemoryDeck.Theme theme, long seed) {
		this.size = size;
		this.theme = theme;
		this.seed = seed;
		this.deck = MemoryDeck.build(size, theme, seed);
		this.matched = new boolean[deck.length];
		this.up = new boolean[deck.length];
	}

	public boolean over() {
		return pairsFound == size.pairs();
	}

	public boolean peeking() {
		return mismatchAt >= 0;
	}

	/** True if the local player may flip this card right now. */
	public boolean canFlip(int idx) {
		return idx >= 0 && idx < deck.length && !over() && !peeking() && !up[idx] && !matched[idx] && second < 0;
	}

	public Result flip(int idx, long now) {
		settle(now);
		if (!canFlip(idx)) {
			return Result.IGNORED;
		}
		if (startedAt < 0) {
			startedAt = now;
		}
		up[idx] = true;
		revision++;
		if (first < 0) {
			first = idx;
			return Result.FIRST;
		}
		second = idx;
		moves++;
		if (deck[first].equals(deck[second])) {
			matched[first] = matched[second] = true;
			pairsFound++;
			combo++;
			bestCombo = Math.max(bestCombo, combo);
			score += MATCH_POINTS * combo;
			first = second = -1;
			if (over()) {
				finishedAt = now;
			}
			return Result.MATCH;
		}
		combo = 0;
		mismatchAt = now;
		return Result.MISMATCH;
	}

	/** Flips a mismatched pair back after the peek time. Returns true if a pair was flipped back. */
	public boolean settle(long now) {
		if (mismatchAt >= 0 && now - mismatchAt >= PEEK_MS) {
			up[first] = false;
			up[second] = false;
			first = second = -1;
			mismatchAt = -1;
			revision++;
			return true;
		}
		return false;
	}

	public long elapsedMs(long now) {
		if (startedAt < 0) {
			return 0;
		}
		return (finishedAt >= 0 ? finishedAt : now) - startedAt;
	}

	/** Index of the partner card of idx (the other card with the same face), or -1. */
	public int partner(int idx) {
		for (int i = 0; i < deck.length; i++) {
			if (i != idx && deck[i].equals(deck[idx])) {
				return i;
			}
		}
		return -1;
	}
}
