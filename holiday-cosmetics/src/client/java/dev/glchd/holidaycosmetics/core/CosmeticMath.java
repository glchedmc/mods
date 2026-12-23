package dev.glchd.holidaycosmetics.core;

/**
 * Pure-Java maths for Holiday Cosmetics: cosmetic bitmask, presets, halo rotation, wing flap and trail density.
 * No Minecraft classes, so ./selftest.sh can check it directly.
 */
public final class CosmeticMath {
	public static final int SANTA_HAT = 1;
	public static final int ANTLERS = 1 << 1;
	public static final int FROST_HALO = 1 << 2;
	public static final int CANDY_WINGS = 1 << 3;
	public static final int SCARF = 1 << 4;
	public static final int SNOW_TRAIL = 1 << 5;
	public static final int CHRISTMAS_SWEATER = 1 << 6;
	public static final int ALL = 0x7F;
	public static final int COUNT = 7;
	public static final String[] NAMES = {
		"Santa Hat", "Reindeer Antlers", "Frost Halo", "Candy Cane Wings", "Festive Scarf", "Snowflake Trail", "Christmas Sweater"
	};
	public static final String[] PRESETS = {"santa", "reindeer", "angel", "all", "off"};
	public static final String[] PRESET_LABELS = {"Santa", "Reindeer", "Winter Angel", "All On", "All Off"};

	private CosmeticMath() {
	}

	/** Bitmask for a preset name, or -1 if unknown. */
	public static int presetMask(String preset) {
		if (preset == null) {
			return -1;
		}
		return switch (preset.trim().toLowerCase(java.util.Locale.ROOT)) {
			case "santa" -> SANTA_HAT | CHRISTMAS_SWEATER | SCARF;
			case "reindeer" -> ANTLERS | CHRISTMAS_SWEATER | SCARF;
			case "angel", "winter angel", "winterangel" -> FROST_HALO | CANDY_WINGS | SNOW_TRAIL;
			case "all", "all on", "allon" -> ALL;
			case "off", "all off", "alloff", "none" -> 0;
			default -> -1;
		};
	}

	public static int count(int mask) {
		return Integer.bitCount(mask & ALL);
	}

	public static String describe(int mask) {
		mask &= ALL;
		if (mask == 0) {
			return "None";
		}
		StringBuilder sb = new StringBuilder();
		for (int i = 0; i < COUNT; i++) {
			if ((mask & (1 << i)) != 0) {
				if (sb.length() > 0) {
					sb.append(", ");
				}
				sb.append(NAMES[i]);
			}
		}
		return sb.toString();
	}

	public static double clamp(double v, double lo, double hi, double def) {
		if (Double.isNaN(v) || Double.isInfinite(v)) {
			return def;
		}
		return Math.max(lo, Math.min(hi, v));
	}

	/** Halo rotation in degrees at a given time (seconds), wrapped to [0, 360). */
	public static double haloAngle(double timeSeconds, double speed) {
		double a = (timeSeconds * 45.0 * speed) % 360.0;
		return a < 0 ? a + 360.0 : a;
	}

	/** Gentle halo bob (blocks) at a given time. */
	public static double haloBob(double timeSeconds) {
		return Math.sin(timeSeconds * 2.0) * 0.025;
	}

	/**
	 * Wing flap angle in degrees. Idle wings sway slowly; moving or jumping flaps faster and wider.
	 * {@code activity} is 0 (standing) .. 1 (sprinting / flying), {@code airborne} adds a jump flap.
	 */
	public static double wingFlap(double timeSeconds, double activity, boolean airborne) {
		activity = clamp(activity, 0, 1, 0);
		double freq = 2.2 + 7.0 * activity + (airborne ? 3.0 : 0.0);
		double amp = 8.0 + 22.0 * activity + (airborne ? 10.0 : 0.0);
		return Math.sin(timeSeconds * freq) * amp;
	}

	/** Activity level from horizontal speed (blocks/tick): walking ~0.1-0.2, sprinting ~0.28. */
	public static double activity(double horizontalSpeed, boolean sprinting, boolean flying) {
		double a = horizontalSpeed / 0.28;
		if (sprinting) {
			a = Math.max(a, 0.8);
		}
		if (flying) {
			a = Math.max(a, 0.9);
		}
		return clamp(a, 0, 1, 0);
	}

	/** Snowflakes to spawn per tick for the trail, given density (0.25..3) and how fast the player moves. */
	public static int trailParticles(double density, double horizontalSpeed, boolean sprinting, boolean flying, double roll) {
		if (horizontalSpeed < 0.02 && !flying) {
			return 0;
		}
		double rate = (0.35 + 1.6 * clamp(horizontalSpeed / 0.3, 0, 1.5, 0)) * clamp(density, 0.25, 3.0, 1.0);
		if (sprinting || flying) {
			rate *= 1.3;
		}
		int n = (int) Math.floor(rate);
		if (roll < rate - n) {
			n++;
		}
		return Math.min(n, 8);
	}

	/** Stripe index color for candy-cane stripes: even = primary, odd = accent. */
	public static boolean stripeIsAccent(int index) {
		return Math.floorMod(index, 2) == 1;
	}
}
