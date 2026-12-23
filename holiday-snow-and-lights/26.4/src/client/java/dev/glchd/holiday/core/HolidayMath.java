package dev.glchd.holiday.core;

/** Deterministic hashing, bulb placement, twinkle and palettes. Pure Java. */
public final class HolidayMath {
	private HolidayMath() {
	}

	public static final int CLASSIC_RED = 0xFF2D3C;
	public static final int CLASSIC_GREEN = 0x2FBF5A;
	public static final int GOLD = 0xFFD24A;
	public static final int ICE_BLUE = 0x7FD4FF;
	public static final int WARM_WHITE = 0xFFF1C9;

	/** 64-bit mix (SplitMix64 finalizer) of a block position and a salt. */
	public static long hash(int x, int y, int z, long salt) {
		long h = x * 0x9E3779B97F4A7C15L ^ y * 0xC2B2AE3D27D4EB4FL ^ z * 0x165667B19E3779F9L ^ salt * 0xD6E8FEB86659FD93L;
		h ^= h >>> 30;
		h *= 0xBF58476D1CE4E5B9L;
		h ^= h >>> 27;
		h *= 0x94D049BB133111EBL;
		h ^= h >>> 31;
		return h;
	}

	/** Uniform value in [0, 1) from a hash. */
	public static double unit(long h) {
		return (h >>> 11) * 0x1.0p-53;
	}

	public enum Target { LEAVES, LANTERN, FENCE, LOG }

	/**
	 * Bulb offset from the block's minimum corner, in blocks. Leaves get bulbs on the outer
	 * surface (slightly outside the block), lanterns a small ornament hanging just below,
	 * fences a bulb on top of the post, logs ornaments on the bark.
	 */
	public static double[] bulbOffset(int x, int y, int z, Target t) {
		double a = unit(hash(x, y, z, 1));
		double b = unit(hash(x, y, z, 2));
		int side = (int) (unit(hash(x, y, z, 3)) * 4) & 3;
		return switch (t) {
			case LEAVES -> {
				double face = (unit(hash(x, y, z, 4)) < 0.5) ? -0.04 : 1.04;
				yield switch (side) {
					case 0 -> new double[]{face, 0.15 + 0.7 * a, 0.15 + 0.7 * b};
					case 1 -> new double[]{0.15 + 0.7 * a, face, 0.15 + 0.7 * b};
					default -> new double[]{0.15 + 0.7 * a, 0.15 + 0.7 * b, face};
				};
			}
			case LANTERN -> new double[]{0.5, -0.18, 0.5};
			case FENCE -> new double[]{0.5, 1.08, 0.5};
			case LOG -> {
				double face = a < 0.5 ? -0.06 : 1.06;
				yield (side & 1) == 0 ? new double[]{face, 0.2 + 0.6 * b, 0.3 + 0.4 * a} : new double[]{0.3 + 0.4 * a, 0.2 + 0.6 * b, face};
			}
		};
	}

	/** Whether this block gets a bulb at the given density (0.25..2). Leaves are sparse, fences every other post-ish. */
	public static boolean hasBulb(int x, int y, int z, Target t, double density) {
		double base = switch (t) {
			case LEAVES -> 0.22;
			case LANTERN -> 1.0;
			case FENCE -> 0.5;
			case LOG -> 0.12;
		};
		return unit(hash(x, y, z, 7)) < Math.min(1.0, base * density);
	}

	/** Palette for a preset (0 classic, 1 winter frost, 2 warm gold, 3 custom). */
	public static int[] palette(int preset, int[] custom) {
		return switch (preset) {
			case 1 -> new int[]{ICE_BLUE, 0xFFFFFF, 0xB9A6FF, 0xC9F1FF, 0x5AB8FF};
			case 2 -> new int[]{GOLD, 0xFFB347, WARM_WHITE, 0xFFE08A, 0xFF9A3C};
			case 3 -> custom.clone();
			default -> new int[]{CLASSIC_RED, CLASSIC_GREEN, GOLD, ICE_BLUE, WARM_WHITE};
		};
	}

	/** Bulb colour: each bulb keeps its own palette colour, chosen by position. */
	public static int bulbColor(int x, int y, int z, int[] palette) {
		return palette[(int) Math.floorMod(hash(x, y, z, 11), palette.length)];
	}

	/** Twinkle brightness 0.35..1, each bulb with its own phase and rate. time is in seconds. */
	public static float twinkle(int x, int y, int z, double time, double speed) {
		double phase = unit(hash(x, y, z, 13)) * Math.PI * 2;
		double rate = 1.2 + 1.6 * unit(hash(x, y, z, 17));
		double s = 0.5 + 0.5 * Math.sin(time * speed * rate + phase);
		double shaped = s * s * (3 - 2 * s);
		return (float) (0.35 + 0.65 * shaped);
	}

	/** Note-block pitch for a semitone offset from F#4 (note 12 = 1.0). */
	public static float notePitch(int semitonesFromFs4) {
		return (float) Math.pow(2.0, semitonesFromFs4 / 12.0);
	}
}
