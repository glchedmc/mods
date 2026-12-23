package dev.glchd.holidaygifts.core;

import java.util.ArrayList;
import java.util.List;

/**
 * Pure-Java maths for the gift wrap: deterministic per-position colours and the ribbon/bow geometry.
 * Boxes are axis-aligned double[6] {x0, y0, z0, x1, y1, z1}.
 */
public final class GiftMath {
	public static final int RIBBON = 0;
	public static final int BOW = 1;

	public record Part(double[] box, int role) {
	}

	private GiftMath() {
	}

	public static long hash(int x, int y, int z, int salt) {
		long h = x * 0x9E3779B97F4A7C15L ^ y * 0xC2B2AE3D27D4EB4FL ^ z * 0x165667B19E3779F9L ^ salt * 0x27D4EB2F165667C5L;
		h ^= h >>> 30;
		h *= 0xBF58476D1CE4E5B9L;
		h ^= h >>> 27;
		h *= 0x94D049BB133111EBL;
		h ^= h >>> 31;
		return h;
	}

	/** HSV (h in turns, s, v in 0..1) to 0xRRGGBB. */
	public static int hsv(double h, double s, double v) {
		h = h - Math.floor(h);
		double c = v * s;
		double x = c * (1 - Math.abs((h * 6) % 2 - 1));
		double m = v - c;
		double r, g, b;
		int i = (int) Math.floor(h * 6) % 6;
		switch (i) {
			case 0 -> { r = c; g = x; b = 0; }
			case 1 -> { r = x; g = c; b = 0; }
			case 2 -> { r = 0; g = c; b = x; }
			case 3 -> { r = 0; g = x; b = c; }
			case 4 -> { r = x; g = 0; b = c; }
			default -> { r = c; g = 0; b = x; }
		}
		return ((int) Math.round((r + m) * 255) << 16) | ((int) Math.round((g + m) * 255) << 8) | (int) Math.round((b + m) * 255);
	}

	/**
	 * Ribbon and bow colours (0xRRGGBB) for a container at (x, y, z). Deterministic, so colours never flicker.
	 * Returns {ribbon, bow}.
	 */
	public static int[] colors(int preset, int x, int y, int z) {
		return switch (Math.floorMod(preset, 4)) {
			case 1 -> new int[]{0x1F7A3D, 0xD6DCE3};
			case 2 -> new int[]{0x5FB8F0, 0xF4FAFF};
			case 3 -> {
				double hue = (hash(x, y, z, 7) >>> 11) / (double) (1L << 53);
				yield new int[]{hsv(hue, 0.80, 0.95), hsv(hue + 0.5, 0.35, 1.0)};
			}
			default -> new int[]{0xC8202F, 0xF2C14E};
		};
	}

	/** ARGB with the given alpha (0..1) applied to an 0xRRGGBB colour. */
	public static int argb(int rgb, double alpha) {
		int a = (int) Math.round(Math.max(0, Math.min(1, alpha)) * 255);
		return (a << 24) | (rgb & 0xFFFFFF);
	}

	/**
	 * Gift geometry for a container occupying the box (x0..z1): two crossing ribbon bands around it
	 * (running over the top and down the sides) and, if bow is true, a bow with knot, two loops and two tails on top.
	 * w = ribbon width in blocks.
	 */
	public static List<Part> geometry(double x0, double y0, double z0, double x1, double y1, double z1, double w, boolean bow) {
		List<Part> out = new ArrayList<>();
		double e = 0.006; // sit just outside the container surface to avoid z-fighting
		double cx = (x0 + x1) / 2, cz = (z0 + z1) / 2;
		double hw = w / 2;
		double top = y1 + e;
		// band running along Z (thin in X)
		out.add(new Part(new double[]{cx - hw, y0 - e, z0 - e, cx + hw, top, z1 + e}, RIBBON));
		// band running along X (thin in Z)
		out.add(new Part(new double[]{x0 - e, y0 - e, cz - hw, x1 + e, top, cz + hw}, RIBBON));
		if (!bow) {
			return out;
		}
		double s = Math.max(0.7, Math.min(1.6, w / 0.14)); // bow scales with ribbon width
		double by = top; // bow sits on the ribbon
		double knot = 0.055 * s;
		double knotH = 0.07 * s;
		out.add(new Part(new double[]{cx - knot, by, cz - knot, cx + knot, by + knotH, cz + knot}, BOW));
		// loops: flattened boxes either side of the knot, with a hollow-looking inner step
		double loopLen = 0.20 * s, loopW = 0.075 * s, loopH = 0.055 * s;
		double gap = knot * 0.8;
		for (int sgn = -1; sgn <= 1; sgn += 2) {
			double a = cx + sgn * gap, b = cx + sgn * (gap + loopLen);
			double lx0 = Math.min(a, b), lx1 = Math.max(a, b);
			out.add(new Part(new double[]{lx0, by + 0.012 * s, cz - loopW, lx1, by + 0.012 * s + loopH, cz + loopW}, BOW));
			// raised outer tip to suggest a loop
			double tipA = cx + sgn * (gap + loopLen * 0.62), tipB = b;
			out.add(new Part(new double[]{Math.min(tipA, tipB), by + 0.012 * s + loopH, cz - loopW * 0.9, Math.max(tipA, tipB), by + 0.012 * s + loopH + 0.03 * s, cz + loopW * 0.9}, BOW));
		}
		// tails hanging down the front/back of the knot onto the lid
		double tailW = 0.04 * s, tailLen = 0.17 * s;
		for (int sgn = -1; sgn <= 1; sgn += 2) {
			double a = cz + sgn * knot * 0.6, b = cz + sgn * (knot * 0.6 + tailLen);
			out.add(new Part(new double[]{cx - tailW + sgn * 0.02 * s, by + 0.004, Math.min(a, b), cx + tailW + sgn * 0.02 * s, by + 0.022 * s, Math.max(a, b)}, BOW));
		}
		return out;
	}

	/** Glow shell around a part: expanded by g blocks on every side. */
	public static double[] glowBox(double[] b, double g) {
		return new double[]{b[0] - g, b[1] - g, b[2] - g, b[3] + g, b[4] + g, b[5] + g};
	}
}
