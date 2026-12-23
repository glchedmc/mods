package dev.glchd.winteraurora.core;

/** Pure-Java aurora maths: palettes, night fade, ribbon wave/geometry and vertex colours (no Minecraft classes). */
public final class AuroraMath {
	/** Vertical bands per ribbon strip (bottom -> top). */
	public static final int BANDS = 6;
	/** Horizontal segments per ribbon. */
	public static final int SEGMENTS = 56;

	private static final int[][] PRESETS = {
		{0x2BFF8F, 0x35E0C8, 0x7F8CFF}, // Emerald Frost: green bottom, teal middle, soft violet tips
		{0x2FE06A, 0xB8F06A, 0xFF3B4A}, // Holiday Red & Green: green bottom, pale lime middle, red tips
		{0x5A6BFF, 0xA45CFF, 0xFF6BD6}, // Arctic Violet: blue bottom, violet middle, pink tips
	};

	private AuroraMath() {
	}

	public static float clamp01(float v) {
		return v < 0 ? 0 : (v > 1 ? 1 : v);
	}

	public static float smoothstep(float a, float b, float x) {
		float t = clamp01((x - a) / (b - a));
		return t * t * (3 - 2 * t);
	}

	/**
	 * Night-sky visibility for a day time (0 = sunrise/6:00, 6000 = noon, 12000 = sunset, 18000 = midnight).
	 * Night only: fades in over dusk (about 12000-13800) and out over dawn (about 22200-24000).
	 */
	public static float nightVisibility(long dayTime, boolean alwaysOn) {
		if (alwaysOn) {
			return 1f;
		}
		long t = Math.floorMod(dayTime, 24000L);
		if (t < 12000) {
			return 0f;
		}
		if (t < 13800) {
			return smoothstep(12000, 13800, t);
		}
		if (t < 22200) {
			return 1f;
		}
		return 1f - smoothstep(22200, 24000, t);
	}

	/** Three palette colours {bottom, middle, top}. */
	public static int[] palette(int preset, int primary, int secondary, int accent) {
		if (preset == 3) {
			return new int[]{primary & 0xFFFFFF, secondary & 0xFFFFFF, accent & 0xFFFFFF};
		}
		return PRESETS[Math.floorMod(preset, PRESETS.length)].clone();
	}

	public static int mix(int a, int b, float t) {
		t = clamp01(t);
		int r = Math.round((a >> 16 & 255) + ((b >> 16 & 255) - (a >> 16 & 255)) * t);
		int g = Math.round((a >> 8 & 255) + ((b >> 8 & 255) - (a >> 8 & 255)) * t);
		int bl = Math.round((a & 255) + ((b & 255) - (a & 255)) * t);
		return r << 16 | g << 8 | bl;
	}

	/** Colour along the curtain height h (0 = bottom edge, 1 = top edge). */
	public static int heightColor(int[] pal, float h) {
		h = clamp01(h);
		return h < 0.5f ? mix(pal[0], pal[1], h * 2f) : mix(pal[1], pal[2], (h - 0.5f) * 2f);
	}

	/** Horizontal offset of a ribbon's centre line (blocks), as a function of the along-ribbon coordinate s and time. */
	public static double wave(int ribbon, double s, double time, double speed) {
		double t = time * speed;
		double ph = ribbon * 1.7;
		return 7.0 * Math.sin(s * 0.045 + t * 0.35 + ph)
			+ 3.0 * Math.sin(s * 0.11 - t * 0.52 + ph * 2.0)
			+ 1.2 * Math.sin(s * 0.23 + t * 0.8 + ph * 0.5);
	}

	/** Slow sideways drift of a whole ribbon (blocks). */
	public static double drift(int ribbon, double time, double speed) {
		return 6.0 * Math.sin(time * speed * 0.07 + ribbon * 2.1);
	}

	/** Height of the ribbon's bottom edge above the camera (blocks). */
	public static double baseHeight(int ribbon, double s, double time, double speed) {
		return 26.0 + ribbon * 5.0 + 4.0 * Math.sin(s * 0.03 + time * speed * 0.2 + ribbon);
	}

	/** Curtain height (blocks) at s. */
	public static double curtainHeight(int ribbon, double s, double time, double speed) {
		return 30.0 + 8.0 * Math.sin(s * 0.05 - time * speed * 0.3 + ribbon * 0.9) + 3.0 * Math.sin(s * 0.17 + time * speed * 0.6);
	}

	/** Vertical ray-like brightness streaks, 0..1. */
	public static float rays(int ribbon, double s, double time, double speed) {
		double t = time * speed;
		double a = Math.sin(s * 0.9 + ribbon * 3.0 + t * 0.9) * 0.5 + 0.5;
		double b = Math.sin(s * 2.3 - t * 0.6 + ribbon) * 0.5 + 0.5;
		return (float) (0.55 + 0.3 * a + 0.15 * b);
	}

	/** Slow shimmer of the whole ribbon, 0.75..1. */
	public static float shimmer(int ribbon, double time, double speed) {
		return (float) (0.875 + 0.125 * Math.sin(time * speed * 0.45 + ribbon * 1.3));
	}

	/** Fade at the ribbon ends, 0..1 (u = 0..1 along the ribbon). */
	public static float endFade(double u) {
		return smoothstep(0f, 0.18f, (float) u) * (1f - smoothstep(0.82f, 1f, (float) u));
	}

	/** Brightness profile up the curtain, 0..1 (h = 0 bottom edge .. 1 top edge): soft bottom, bright lower band, fading tips. */
	public static float heightProfile(float h) {
		h = clamp01(h);
		float rise = smoothstep(0f, 0.12f, h);
		float fall = (float) Math.pow(1f - h, 1.35);
		return rise * fall;
	}

	/** Alpha (0..255) of a vertex at (u along, h up) for the given visibility. */
	public static int vertexAlpha(int ribbon, double s, double u, float h, double time, double speed, float visibility, double intensity) {
		float a = heightProfile(h) * endFade(u) * rays(ribbon, s, time, speed) * shimmer(ribbon, time, speed) * clamp01(visibility) * (float) intensity;
		return Math.max(0, Math.min(255, Math.round(a * 200f)));
	}
}
