package dev.glchd.weatherforecast.core;

/** Singleplayer: fires once when the exact countdown to rain/snow starting (or stopping) crosses the warning lead time. */
public final class LeadAlert {
	private int lastTarget = -1; // 0 = start, 1 = stop
	private int lastTicks = Integer.MAX_VALUE;

	public void reset() {
		lastTarget = -1;
		lastTicks = Integer.MAX_VALUE;
	}

	/** Returns true on the tick the countdown crosses leadTicks. target distinguishes "starts" vs "stops". */
	public boolean check(int target, int ticks, int leadTicks) {
		boolean fire = false;
		if (target == lastTarget && lastTicks > leadTicks && ticks <= leadTicks && ticks > 0) {
			fire = true;
		}
		lastTarget = target;
		lastTicks = ticks;
		return fire;
	}
}
