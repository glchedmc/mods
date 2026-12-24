package dev.glchd.mobtycoon.core;

/** Online 1v1 Tycoon Sprint: both players start fresh from 0 emeralds with the shared bonus-event seed, 180 seconds. */
public final class Sprint {
	public static final double DURATION = 180;

	public final Tycoon run;
	public final long seed;
	public double elapsed;
	public boolean finished;

	public Sprint(long seed) {
		this.seed = seed;
		this.run = new Tycoon(seed);
	}

	public double remaining() {
		return Math.max(0, DURATION - elapsed);
	}

	/** Advances the sprint; returns Tycoon event flags. Stops exactly at 180 s. */
	public int tick(double dt) {
		if (finished || !(dt > 0)) {
			return 0;
		}
		double left = DURATION - elapsed;
		double step = Math.min(dt, left);
		int ev = 0;
		// tycoon ticks are capped at 5 s, so split long steps
		while (step > 0) {
			double s = Math.min(step, 1.0);
			ev |= run.tick(s);
			elapsed += s;
			step -= s;
		}
		if (elapsed >= DURATION - 1e-9) {
			elapsed = DURATION;
			finished = true;
		}
		return ev;
	}

	public double netWorth() {
		return run.netWorth();
	}

	/** 1 = me wins, -1 = opponent wins, 0 = tie. */
	public static int compare(double mine, double theirs) {
		double eps = Math.max(1e-6, Math.max(Math.abs(mine), Math.abs(theirs)) * 1e-9);
		if (Math.abs(mine - theirs) <= eps) {
			return 0;
		}
		return mine > theirs ? 1 : -1;
	}
}
