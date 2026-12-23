package dev.glchd.chess.core;

/** Chess clock settings. */
public enum TimeControl {
	UNTIMED("u", "Untimed", 0, 0), BULLET_1_0("b1", "Bullet 1+0", 60_000, 0), BLITZ_3_2("z3", "Blitz 3+2", 180_000, 2_000),
	BLITZ_5_0("z5", "Blitz 5+0", 300_000, 0), RAPID_10_0("r10", "Rapid 10+0", 600_000, 0);

	public final String id;
	public final String label;
	public final long baseMs;
	public final long incMs;

	TimeControl(String id, String label, long baseMs, long incMs) {
		this.id = id;
		this.label = label;
		this.baseMs = baseMs;
		this.incMs = incMs;
	}

	public boolean timed() {
		return baseMs > 0;
	}

	public static TimeControl byId(String id) {
		for (TimeControl t : values()) {
			if (t.id.equals(id)) {
				return t;
			}
		}
		return null;
	}

	public static String format(long ms) {
		if (ms < 0) {
			ms = 0;
		}
		long s = ms / 1000;
		if (ms < 10_000) {
			return String.format(java.util.Locale.ROOT, "0:%02d.%d", s, (ms % 1000) / 100);
		}
		return String.format(java.util.Locale.ROOT, "%d:%02d", s / 60, s % 60);
	}
}
