package dev.glchd.holidaymusic.core;

/** Minecraft note-block pitch: 2^((note - 12) / 12), note 0-24, clamped to the valid 0.5..2.0 range. */
public final class Pitch {
	public static final float MIN = 0.5f;
	public static final float MAX = 2.0f;

	private Pitch() {
	}

	public static float of(int semitone) {
		int n = Math.max(0, Math.min(24, semitone));
		float p = (float) Math.pow(2.0, (n - 12) / 12.0);
		return Math.max(MIN, Math.min(MAX, p));
	}
}
