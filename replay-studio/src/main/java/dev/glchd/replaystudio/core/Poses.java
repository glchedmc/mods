package dev.glchd.replaystudio.core;

import java.util.ArrayList;
import java.util.List;

/**
 * Quick humanoid pose presets. Values are degrees, 3 per limb (pitch, yaw, roll) in the order of Project.LIMBS.
 * Arms: negative pitch lifts the arm forward/up; positive roll swings the right arm outward (left arm: negative).
 */
public final class Poses {
	public record Key(double dt, double[] v, boolean[] mask) {
	}

	public record Preset(String name, List<Key> keys, double yOffset) {
	}

	private Poses() {
	}

	private static double[] p(double... v) {
		double[] o = new double[18];
		System.arraycopy(v, 0, o, 0, Math.min(18, v.length));
		return o;
	}

	private static boolean[] m(boolean... b) {
		return b;
	}

	public static List<Preset> all() {
		List<Preset> l = new ArrayList<>();
		boolean[] arms = m(false, false, true, true, false, false);
		List<Key> wave = new ArrayList<>();
		for (int i = 0; i <= 4; i++) {
			double roll = i % 2 == 0 ? 150 : 115;
			wave.add(new Key(i * 6, p(0, 0, 0, 0, 0, 0, -10, 0, roll, 0, 0, 0), arms));
		}
		l.add(new Preset("Wave", wave, 0));
		l.add(new Preset("Point", List.of(new Key(0, p(-5, 0, 0, 0, 0, 0, -90, -8, 0, 0, 0, -6), m(true, false, true, true, false, false))), 0));
		l.add(new Preset("Sit", List.of(new Key(0, p(0, 0, 0, 0, 0, 0, -36, 0, 0, -36, 0, 0, -81, 18, 4.5, -81, -18, -4.5), m(false, false, true, true, true, true))), -0.6));
		l.add(new Preset("Hero", List.of(new Key(0, p(-12, 0, 0, 0, 0, 0, -172, 0, 12, 0, 0, -28, 0, 0, 7, 0, 0, -7), m(true, false, true, true, true, true))), 0));
		l.add(new Preset("Neutral", List.of(new Key(0, p(), m(true, true, true, true, true, true))), 0));
		return l;
	}
}
