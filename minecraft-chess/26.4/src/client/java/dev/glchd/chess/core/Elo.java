package dev.glchd.chess.core;

/** Standard Elo rating maths (K = 32). */
public final class Elo {
	public static final int START = 1200;
	public static final int K = 32;

	private Elo() {
	}

	/** Expected score of a player rated ra against rb. */
	public static double expected(int ra, int rb) {
		return 1.0 / (1.0 + Math.pow(10.0, (rb - ra) / 400.0));
	}

	/** Rating change for a score of 1 (win), 0.5 (draw) or 0 (loss). */
	public static int delta(int ra, int rb, double score) {
		return (int) Math.round(K * (score - expected(ra, rb)));
	}
}
