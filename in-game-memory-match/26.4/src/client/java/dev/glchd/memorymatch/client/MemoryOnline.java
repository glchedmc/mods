package dev.glchd.memorymatch.client;

import dev.glchd.memorymatch.core.MemoryDeck;
import dev.glchd.memorymatch.core.MemoryGame;
import dev.glchd.memorymatch.core.MemoryMatch;

/** Online 1v1 turn-based Memory Match state: the current match, flip syncing over ~mmt1~fl and result recording. */
public final class MemoryOnline {
	public static MemoryMatch match;
	/** Last event for sounds/effects in the screen: 1 local flip, 2 remote flip, 3 match, 4 mismatch, 5 over. */
	public static int event;
	public static long eventAt;
	public static int eventCard = -1;

	private MemoryOnline() {
	}

	static void start(String opponent, String gameId, long seed, int size, int theme, boolean host) {
		MemoryDeck.BoardSize s = size >= 0 && size < 3 ? MemoryDeck.BoardSize.values()[size] : MemoryDeck.BoardSize.NORMAL;
		MemoryDeck.Theme t = theme >= 0 && theme < 3 ? MemoryDeck.Theme.values()[theme] : MemoryDeck.Theme.MOBS;
		match = new MemoryMatch(opponent, gameId, host, s, t, seed);
		note(0, -1);
	}

	public static void note(int e, int card) {
		event = e;
		eventCard = card;
		eventAt = System.currentTimeMillis();
	}

	/** Local player clicked a card. */
	public static MemoryGame.Result flip(int idx) {
		MemoryMatch m = match;
		if (m == null) {
			return MemoryGame.Result.IGNORED;
		}
		long now = System.currentTimeMillis();
		MemoryGame.Result r = m.flipMine(idx, now);
		if (r != MemoryGame.Result.IGNORED) {
			GameNet.send(m.opponent, "fl", m.gameId, Integer.toString(idx));
			note(r == MemoryGame.Result.MATCH ? 3 : r == MemoryGame.Result.MISMATCH ? 4 : 1, idx);
			recordIfFinished(m);
		}
		return r;
	}

	static void remoteFlip(MemoryMatch m, int idx) {
		m.flipTheirs(idx, System.currentTimeMillis());
	}

	public static void tick() {
		MemoryMatch m = match;
		if (m == null) {
			return;
		}
		int before = m.board.revision;
		int pairsBefore = m.myPairs + m.oppPairs;
		boolean peekBefore = m.board.peeking();
		m.update(System.currentTimeMillis());
		if (m.board.revision != before && !peekBefore) {
			// a queued remote flip was applied
			MemoryGame.Result r = m.lastResult;
			note(r == MemoryGame.Result.MATCH ? 3 : r == MemoryGame.Result.MISMATCH ? 4 : 2, m.lastFlipped);
		}
		if (pairsBefore != m.myPairs + m.oppPairs) {
			note(3, m.lastFlipped);
		}
		recordIfFinished(m);
	}

	public static void recordIfFinished(MemoryMatch m) {
		if (m != null && m.over() && !m.recorded) {
			m.recorded = true;
			int r = m.result();
			if (r != 2) {
				MemoryMatchClient.config().recordOnline(r);
				MemoryMatchClient.saveConfig();
			}
			note(5, -1);
		}
	}

	public static void leave() {
		MemoryMatch m = match;
		if (m != null && !m.over()) {
			GameNet.send(m.opponent, "lv", m.gameId);
		}
		match = null;
	}

	public static void disconnected() {
		MemoryMatch m = match;
		if (m != null && !m.over()) {
			m.opponentLeft();
			recordIfFinished(m);
		}
	}

	public static void requestRematch() {
		MemoryMatch m = match;
		if (m == null || !m.over() || m.rematchAskedByMe) {
			return;
		}
		m.rematchAskedByMe = true;
		if (m.rematchAskedByThem) {
			Online.Invite inv = Online.incomingFrom(m.opponent);
			if (inv != null) {
				Online.accept(inv);
				return;
			}
		}
		Online.challenge(m.opponent, true);
	}
}
