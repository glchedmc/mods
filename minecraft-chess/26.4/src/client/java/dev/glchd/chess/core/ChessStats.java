package dev.glchd.chess.core;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Rating, record, streaks, head-to-head and match history. Plain fields so Gson can save it. */
public final class ChessStats {
	public int rating = Elo.START;
	public int peakRating = Elo.START;
	public int wins, losses, draws;
	/** Positive = win streak, negative = losing streak. */
	public int streak;
	public int bestStreak;
	public Map<String, HeadToHead> h2h = new LinkedHashMap<>();
	public List<Match> history = new ArrayList<>();

	public static final int MAX_HISTORY = 200;

	public static final class HeadToHead {
		public String name;
		public int wins, losses, draws;

		public String line() {
			return wins + "-" + losses + "-" + draws;
		}
	}

	public static final class Match {
		public String opponent;
		public String mode;
		/** "W", "L" or "D". */
		public String result;
		public String reason;
		public int moves;
		public String timeControl;
		public int eloDelta;
		public int ratingAfter;
		public boolean rated;
		public long date;
		public String color;
	}

	public int games() {
		return wins + losses + draws;
	}

	public double winRate() {
		int g = games();
		return g == 0 ? 0 : wins * 100.0 / g;
	}

	/**
	 * Records a finished game. score: 1 win, 0.5 draw, 0 loss. Unrated games (local 2-player) only go into history.
	 * Returns the Elo change.
	 */
	public int record(String opponent, String mode, double score, String reason, int moves, String timeControl, int opponentRating, boolean rated, long date, String color) {
		int delta = 0;
		if (rated) {
			delta = Elo.delta(rating, opponentRating, score);
			rating = Math.max(100, rating + delta);
			peakRating = Math.max(peakRating, rating);
			if (score >= 1) {
				wins++;
				streak = streak > 0 ? streak + 1 : 1;
			} else if (score <= 0) {
				losses++;
				streak = streak < 0 ? streak - 1 : -1;
			} else {
				draws++;
				streak = 0;
			}
			bestStreak = Math.max(bestStreak, streak);
			HeadToHead h = h2h.computeIfAbsent(opponent.toLowerCase(Locale.ROOT), k -> new HeadToHead());
			h.name = opponent;
			if (score >= 1) {
				h.wins++;
			} else if (score <= 0) {
				h.losses++;
			} else {
				h.draws++;
			}
		}
		Match m = new Match();
		m.opponent = opponent;
		m.mode = mode;
		m.result = score >= 1 ? "W" : score <= 0 ? "L" : "D";
		m.reason = reason;
		m.moves = moves;
		m.timeControl = timeControl;
		m.eloDelta = delta;
		m.ratingAfter = rating;
		m.rated = rated;
		m.date = date;
		m.color = color;
		history.add(0, m);
		while (history.size() > MAX_HISTORY) {
			history.remove(history.size() - 1);
		}
		return delta;
	}

	public HeadToHead against(String name) {
		return h2h.get(name.toLowerCase(Locale.ROOT));
	}

	public void sanitize() {
		if (h2h == null) {
			h2h = new LinkedHashMap<>();
		}
		if (history == null) {
			history = new ArrayList<>();
		}
		history.removeIf(m -> m == null || m.result == null);
		if (rating <= 0) {
			rating = Elo.START;
		}
		peakRating = Math.max(peakRating, rating);
	}
}
