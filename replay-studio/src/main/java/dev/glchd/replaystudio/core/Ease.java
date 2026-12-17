package dev.glchd.replaystudio.core;

/** Easing curves for a keyframe segment (applied to the segment that starts at the keyframe). */
public enum Ease {
	SMOOTH("Smooth"), LINEAR("Linear"), EASE_IN("Ease in"), EASE_OUT("Ease out"), EASE_IN_OUT("In-out"), HOLD("Hold");

	public final String label;

	Ease(String label) {
		this.label = label;
	}

	/** Maps 0..1 to 0..1. SMOOTH keeps u as is because the spline itself is smooth. */
	public double apply(double u) {
		u = Math.max(0, Math.min(1, u));
		return switch (this) {
			case SMOOTH, LINEAR -> u;
			case EASE_IN -> u * u * u;
			case EASE_OUT -> 1 - Math.pow(1 - u, 3);
			case EASE_IN_OUT -> u < 0.5 ? 4 * u * u * u : 1 - Math.pow(-2 * u + 2, 3) / 2;
			case HOLD -> 0;
		};
	}
}
