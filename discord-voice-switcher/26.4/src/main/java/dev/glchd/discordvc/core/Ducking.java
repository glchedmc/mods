package dev.glchd.discordvc.core;

/** Decides when one voice channel's output should be lowered because the other one is talking. */
public final class Ducking {
	private long lastActive = Long.MIN_VALUE / 2;
	private float gain = 1f;
	private long lastUpdate;

	/** Call when the "other side" is heard talking. */
	public void markActive(long nowMs) {
		lastActive = nowMs;
	}

	public boolean ducked(long nowMs, int holdMs) {
		return nowMs - lastActive <= holdMs;
	}

	/**
	 * Smooth gain 0..1 for the side being ducked. amountPct 0..100 = how much to lower.
	 * Moves toward the target over ~150 ms so it does not click.
	 */
	public float gain(long nowMs, boolean enabled, double amountPct, int holdMs) {
		float target = enabled && ducked(nowMs, holdMs) ? (float) (1.0 - Math.max(0, Math.min(100, amountPct)) / 100.0) : 1f;
		long dt = lastUpdate == 0 ? 20 : Math.max(0, Math.min(500, nowMs - lastUpdate));
		lastUpdate = nowMs;
		float step = dt / 150f;
		if (gain < target) {
			gain = Math.min(target, gain + step);
		} else if (gain > target) {
			gain = Math.max(target, gain - step);
		}
		return gain;
	}

	public float currentGain() {
		return gain;
	}

	public void reset() {
		lastActive = Long.MIN_VALUE / 2;
		gain = 1f;
	}
}
