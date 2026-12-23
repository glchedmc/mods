package dev.glchd.santasleigh.core;

/**
 * Pure-Java maths for the sleigh flyby: flight path, sky timing, night check, trail counts and animation.
 * No Minecraft classes, so the self-test can verify it directly.
 *
 * <p>Path: a straight line through a point {@code lateral} blocks to the side of the anchor (the player when the
 * flyby starts), from {@code -halfLength} to {@code +halfLength} along the heading. The sleigh flies at a constant
 * height with a gentle bob, and climbs a little at both ends so it appears to swoop in and away.
 */
public final class SleighMath {
	/** Default height of the sleigh above the player's feet (blocks). */
	public static final double BASE_HEIGHT = 32.0;
	/** Half the length of a flyby path (blocks). */
	public static final double HALF_LENGTH = 150.0;
	/** Blocks per second at speed 1x. */
	public static final double BASE_SPEED = 14.0;
	/** Model units: one block = 16 model pixels at scale 1. */
	public static final double MODEL_PX = 1.0 / 16.0;
	/** Distance from the sleigh origin to the lead reindeer (model pixels, before scale). */
	public static final double LEAD_Z = 54.0;
	/** Distance from the sleigh origin back to the tail of the sleigh (model pixels). */
	public static final double TAIL_Z = -24.0;

	private SleighMath() {
	}

	/** One flyby: anchor, heading (degrees, 0 = +Z, like Minecraft yaw negated), side offset, height and speed. */
	public record Flight(double ax, double ay, double az, double headingDeg, double lateral, double height, double speed, double scale) {
	}

	/** Sleigh position in the world. */
	public record Pos(double x, double y, double z) {
	}

	public static double clamp(double v, double lo, double hi) {
		return Math.max(lo, Math.min(hi, v));
	}

	/** Blocks per second for a speed multiplier. */
	public static double blocksPerSecond(double speed) {
		return BASE_SPEED * SleighConfig.clamp(speed, 0.25, 3.0, 1.0);
	}

	/** Length of the whole path in blocks (a bit longer than 2 * HALF_LENGTH because of the lead reindeer and tail). */
	public static double pathLength(double scale) {
		return 2 * HALF_LENGTH + (LEAD_Z - TAIL_Z) * MODEL_PX * scale;
	}

	/** Seconds a flyby lasts. */
	public static double durationSeconds(double speed, double scale) {
		return pathLength(scale) / blocksPerSecond(speed);
	}

	/** Progress 0..1 of the flyby after {@code elapsed} seconds. */
	public static double progress(double elapsed, double speed, double scale) {
		return clamp(elapsed / durationSeconds(speed, scale), 0, 1);
	}

	/** Distance along the path (from the middle) at progress p: lead reindeer enters at -HALF_LENGTH, tail leaves at +HALF_LENGTH. */
	public static double along(double p, double scale) {
		double lead = LEAD_Z * MODEL_PX * scale;
		double tail = TAIL_Z * MODEL_PX * scale;
		return (-HALF_LENGTH - lead) + p * (2 * HALF_LENGTH + lead - tail);
	}

	/** Extra height near the ends of the path (swoop in / swoop away), 0 in the middle. */
	public static double swoop(double p) {
		double edge = Math.abs(2 * p - 1); // 1 at ends, 0 in middle
		double t = clamp((edge - 0.6) / 0.4, 0, 1);
		return 6.0 * t * t * (3 - 2 * t);
	}

	/** Gentle up/down bob (blocks). */
	public static double bob(double timeSeconds) {
		return Math.sin(timeSeconds * 1.6) * 0.6;
	}

	/** World position of the sleigh origin at progress p and animation time t (seconds). */
	public static Pos position(Flight f, double p, double t) {
		double h = Math.toRadians(f.headingDeg());
		double fx = -Math.sin(h), fz = Math.cos(h);
		double rx = -Math.cos(h), rz = -Math.sin(h);
		double a = along(p, f.scale());
		double x = f.ax() + fx * a + rx * f.lateral();
		double z = f.az() + fz * a + rz * f.lateral();
		double y = f.ay() + f.height() + bob(t) + swoop(p);
		return new Pos(x, y, z);
	}

	/** Minecraft yaw (degrees) for a model whose +Z axis should point along the heading. */
	public static double modelYaw(double headingDeg) {
		return headingDeg;
	}

	/** Slight pitch: nose up while climbing away at the end, nose down while swooping in. */
	public static double pitch(double p) {
		double d = swoop(Math.min(1, p + 0.01)) - swoop(Math.max(0, p - 0.01));
		return clamp(-d * 6.0, -12, 12);
	}

	/** True when the given overworld clock time is night (dusk to dawn, 12500..23500). */
	public static boolean isNight(long clockTime) {
		long t = Math.floorMod(clockTime, 24000L);
		return t >= 12500 && t < 23500;
	}

	/** Whether an automatic flyby may start now. */
	public static boolean autoAllowed(boolean enabled, boolean nightOnly, long clockTime) {
		return enabled && (!nightOnly || isNight(clockTime));
	}

	/** Ticks between automatic flybys. */
	public static long intervalTicks(double frequencyMinutes) {
		return Math.max(1, Math.round(SleighConfig.clamp(frequencyMinutes, 0.5, 60.0, 5.0) * 60.0 * 20.0));
	}

	/** Trail particles to spawn this tick for a density (0..3), using a random roll in [0,1). */
	public static int trailParticles(double density, double roll) {
		double rate = 3.0 * SleighConfig.clamp(density, 0, 3, 1);
		int n = (int) Math.floor(rate);
		if (roll < rate - n) {
			n++;
		}
		return Math.min(n, 9);
	}

	/** Reindeer leg swing angle in degrees (gallop), phase differs per leg. */
	public static double legSwing(double timeSeconds, int leg) {
		double phase = (leg == 0 || leg == 3) ? 0 : Math.PI;
		return Math.sin(timeSeconds * 9.0 + phase) * 32.0;
	}

	/** Reindeer body bob (model pixels). */
	public static double reindeerBob(double timeSeconds, int index) {
		return Math.sin(timeSeconds * 4.5 + index * 0.9) * 0.8;
	}

	/** Rudolph's nose glow pulse 0..1. */
	public static double noseGlow(double timeSeconds) {
		return 0.65 + 0.35 * Math.sin(timeSeconds * 5.0);
	}

	/** Seconds until the next automatic flyby, for display. */
	public static double secondsUntil(long ticksLeft) {
		return Math.max(0, ticksLeft) / 20.0;
	}
}
