package dev.glchd.replaystudio.core;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** A replay loaded into memory: per-tick camera/time/weather plus each entity's change-only state history. */
public final class ReplayData {
	public Map<String, String> meta = new LinkedHashMap<>();
	public double ox, oy, oz;
	public int ticks;
	public float[] cam = new float[0]; // 6 per tick: x y z (relative) yaw pitch fov
	public long[] day = new long[0];
	public float[] rain = new float[0], thunder = new float[0];
	public final Map<Integer, Ent> ents = new LinkedHashMap<>();
	public final List<Marker> markers = new ArrayList<>();
	public boolean truncated;

	public record Marker(int tick, String label) {
	}

	public static final class Ent {
		public int id;
		public String type = "";
		public long uuidM, uuidL;
		public String name = "";
		public int spawn, remove = Integer.MAX_VALUE;
		public int[] ticks = new int[8];
		public List<Snap> snaps = new ArrayList<>();
		public int n;

		void add(int tick, Snap s) {
			if (n > 0 && ticks[n - 1] == tick) {
				snaps.set(n - 1, s);
				return;
			}
			if (n == ticks.length) {
				ticks = java.util.Arrays.copyOf(ticks, n * 2);
			}
			ticks[n++] = tick;
			snaps.add(s);
		}

		public boolean isPlayer() {
			return type.equals("minecraft:player");
		}

		public boolean alive(double t) {
			return n > 0 && t >= spawn && t < remove;
		}

		/** State at fractional tick t (held between changes, blended over the tick before a change). */
		public Snap at(double t) {
			if (n == 0) {
				return null;
			}
			int lo = 0, hi = n - 1;
			if (t <= ticks[0]) {
				return snaps.get(0);
			}
			while (lo < hi) {
				int mid = (lo + hi + 1) >>> 1;
				if (ticks[mid] <= t) {
					lo = mid;
				} else {
					hi = mid - 1;
				}
			}
			if (lo + 1 < n) {
				double next = ticks[lo + 1];
				if (next - t < 1.0) {
					return Snap.lerp(snaps.get(lo), snaps.get(lo + 1), (float) (1.0 - (next - t)));
				}
			}
			return snaps.get(lo);
		}
	}

	void ensure(int tick) {
		if (tick + 1 > day.length) {
			int cap = Math.max(64, Math.max(tick + 1, day.length * 2));
			cam = java.util.Arrays.copyOf(cam, cap * 6);
			day = java.util.Arrays.copyOf(day, cap);
			rain = java.util.Arrays.copyOf(rain, cap);
			thunder = java.util.Arrays.copyOf(thunder, cap);
		}
	}

	private int clampTick(double t) {
		return Math.max(0, Math.min(ticks - 1, (int) Math.floor(t)));
	}

	/** Recorded camera at t in world coordinates: x y z yaw pitch fov. */
	public double[] camera(double t) {
		if (ticks == 0) {
			return new double[] {ox, oy, oz, 0, 0, 70};
		}
		int a = clampTick(t), b = Math.min(ticks - 1, a + 1);
		double f = Math.max(0, Math.min(1, t - a));
		double[] o = new double[6];
		for (int i = 0; i < 6; i++) {
			double va = cam[a * 6 + i], vb = cam[b * 6 + i];
			if (i == 3) {
				double d = vb - va;
				d = d - 360 * Math.floor((d + 180) / 360);
				vb = va + d;
			}
			o[i] = va + (vb - va) * f;
		}
		o[0] += ox;
		o[1] += oy;
		o[2] += oz;
		return o;
	}

	public long dayAt(double t) {
		return ticks == 0 ? 0 : day[clampTick(t)];
	}

	public float rainAt(double t) {
		return ticks == 0 ? 0 : rain[clampTick(t)];
	}

	public float thunderAt(double t) {
		return ticks == 0 ? 0 : thunder[clampTick(t)];
	}

	public List<Ent> players() {
		List<Ent> l = new ArrayList<>();
		for (Ent e : ents.values()) {
			if (e.isPlayer() && e.n > 0) {
				l.add(e);
			}
		}
		return l;
	}
}
