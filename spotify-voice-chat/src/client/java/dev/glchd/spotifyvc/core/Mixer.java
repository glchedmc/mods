package dev.glchd.spotifyvc.core;

/** Mixes music frames into the outgoing Simple Voice Chat microphone frame. */
public final class Mixer {
	public enum Mode { MIX_WITH_MIC, MUSIC_ONLY }

	private Mixer() {
	}

	/** Soft clip: linear below the knee, smooth tanh knee above it, never exceeds full scale. */
	public static short softClip(double x) {
		double a = Math.abs(x) / 32768.0;
		final double knee = 0.8;
		if (a > knee) {
			a = knee + (1 - knee) * Math.tanh((a - knee) / (1 - knee));
		}
		double y = Math.signum(x) * a * 32768.0;
		return (short) Math.max(-32768, Math.min(32767, Math.round(y)));
	}

	/**
	 * Produces the outgoing frame.
	 * @param mic microphone frame (may be null when SVC is not transmitting the mic, e.g. voice activation idle / muted)
	 * @param music music frame
	 * @param volumePercent music volume 0..200
	 * @param mode mix mode
	 * @param ducking lower music while the mic is active (mix mode only)
	 * @param micActive whether the player is currently talking
	 * @param duckLevel music gain multiplier while ducked (0..1)
	 */
	public static short[] mix(short[] mic, short[] music, int len, double volumePercent, Mode mode, boolean ducking, boolean micActive, double duckLevel) {
		short[] out = new short[len];
		double g = Math.max(0, Math.min(200, volumePercent)) / 100.0;
		if (mode == Mode.MIX_WITH_MIC && ducking && micActive) {
			g *= Math.max(0, Math.min(1, duckLevel));
		}
		for (int i = 0; i < len; i++) {
			double m = music == null ? 0 : music[i] * g;
			double v = (mode == Mode.MUSIC_ONLY || mic == null) ? m : mic[i] + m;
			out[i] = softClip(v);
		}
		return out;
	}
}
