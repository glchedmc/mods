package dev.glchd.chess.core;

/** Two-sided chess clock with increment. Time is passed in explicitly so it is easy to test. */
public final class ChessClock {
	private final TimeControl tc;
	private final long[] left = new long[2];
	private int running = -1;
	private long since;

	public ChessClock(TimeControl tc) {
		this.tc = tc;
		left[0] = left[1] = tc.baseMs;
	}

	public TimeControl control() {
		return tc;
	}

	public void start(int side, long now) {
		running = side;
		since = now;
	}

	public void stop(long now) {
		settle(now);
		running = -1;
	}

	public int running() {
		return running;
	}

	private void settle(long now) {
		if (running >= 0) {
			left[running] -= Math.max(0, now - since);
			since = now;
		}
	}

	/** The mover finished their move: add the increment and start the other clock. */
	public void press(int mover, long now) {
		settle(now);
		if (left[mover] > 0) {
			left[mover] += tc.incMs;
		}
		running = mover ^ 1;
		since = now;
	}

	public long left(int side, long now) {
		long l = left[side];
		if (side == running) {
			l -= Math.max(0, now - since);
		}
		return l;
	}

	/** Overwrites a side's remaining time (online sync from the opponent's own clock). */
	public void set(int side, long ms, long now) {
		settle(now);
		left[side] = ms;
	}

	/** The side whose flag fell, or -1. */
	public int flagged(long now) {
		if (!tc.timed() || running < 0) {
			return -1;
		}
		return left(running, now) <= 0 ? running : -1;
	}
}
