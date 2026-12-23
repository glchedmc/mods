package dev.glchd.santasleigh.core;

/**
 * Pure-Java flyby scheduler: decides when automatic flybys start, tracks the active flyby and handles
 * manual triggers (Fly Now! / /santasleigh fly). The client feeds it ticks, clock time and the anchor.
 */
public final class FlightController {
	/** Result of a manual trigger. */
	public enum Trigger { STARTED, RESTARTED, DISABLED }

	private boolean active;
	private double elapsed; // seconds
	private SleighMath.Flight flight;
	private long waitTicks;
	private boolean scheduled;
	private boolean jingled;
	private long counter;

	public boolean active() {
		return active;
	}

	public SleighMath.Flight flight() {
		return flight;
	}

	public double elapsed() {
		return elapsed;
	}

	public long waitTicks() {
		return waitTicks;
	}

	public boolean scheduled() {
		return scheduled;
	}

	private SleighMath.Flight plan(SleighConfig c, double ax, double ay, double az, double headingDeg) {
		// Alternate sides a little so passes are not identical; deterministic from a counter.
		counter++;
		double lateral = ((counter % 3) - 1) * 14.0;
		double h = headingDeg + ((counter % 5) - 2) * 17.0;
		return new SleighMath.Flight(ax, ay, az, h, lateral, SleighMath.BASE_HEIGHT + c.heightOffset, c.speed, c.scale);
	}

	private void start(SleighConfig c, double ax, double ay, double az, double headingDeg) {
		flight = plan(c, ax, ay, az, headingDeg);
		active = true;
		elapsed = 0;
		jingled = false;
	}

	/** Manual trigger. Works in daytime, but not while the mod is disabled. */
	public Trigger flyNow(SleighConfig c, double ax, double ay, double az, double headingDeg) {
		if (!c.enabled) {
			return Trigger.DISABLED;
		}
		boolean was = active;
		start(c, ax, ay, az, headingDeg);
		return was ? Trigger.RESTARTED : Trigger.STARTED;
	}

	/**
	 * Advance one game tick (1/20 s). Returns true if an automatic flyby started this tick.
	 * The timer only counts down while automatic flybys are allowed (enabled, and night if night-only).
	 */
	public boolean tick(SleighConfig c, long clockTime, double ax, double ay, double az, double headingDeg) {
		if (active) {
			elapsed += 0.05;
			if (elapsed >= SleighMath.durationSeconds(flight.speed(), flight.scale())) {
				active = false;
				flight = null;
				scheduled = false; // next interval starts after the flyby ends
			}
		}
		if (!c.enabled) {
			if (active) {
				active = false;
				flight = null;
			}
			scheduled = false;
			return false;
		}
		if (active) {
			return false;
		}
		if (!scheduled) {
			waitTicks = SleighMath.intervalTicks(c.frequencyMinutes);
			scheduled = true;
		}
		if (!SleighMath.autoAllowed(c.enabled, c.nightOnly, clockTime)) {
			return false;
		}
		if (waitTicks > 0) {
			waitTicks--;
		}
		if (waitTicks <= 0) {
			start(c, ax, ay, az, headingDeg);
			scheduled = false;
			return true;
		}
		return false;
	}

	/** Progress 0..1 of the active flyby, including a partial tick fraction (0..1). */
	public double progress(double partial) {
		if (!active) {
			return 0;
		}
		return SleighMath.progress(elapsed + partial * 0.05, flight.speed(), flight.scale());
	}

	/** True once, when the active flyby passes its midpoint (used for the jingle). */
	public boolean jingleDue() {
		if (active && !jingled && progress(0) >= 0.5) {
			jingled = true;
			return true;
		}
		return false;
	}

	public void reset() {
		active = false;
		flight = null;
		scheduled = false;
	}
}
