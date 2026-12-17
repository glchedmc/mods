package dev.glchd.replaystudio.core;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * A keyframed track of N values over replay time (ticks). Sampled with a non-uniform Catmull-Rom (cubic Hermite) spline,
 * or straight lines for LINEAR; each segment's progress goes through the easing of the keyframe that starts it.
 * Angular dimensions are unwrapped so yaw never spins the long way round.
 */
public final class Channel {
	public static final class Key {
		public double t;
		public double[] v;
		public Ease ease = Ease.SMOOTH;

		public Key() {
		}

		public Key(double t, double[] v, Ease ease) {
			this.t = t;
			this.v = v.clone();
			this.ease = ease;
		}
	}

	public int dims;
	public boolean[] angular;
	public List<Key> keys = new ArrayList<>();

	public Channel() {
	}

	public Channel(int dims, boolean[] angular) {
		this.dims = dims;
		this.angular = angular == null ? new boolean[dims] : angular;
	}

	public boolean isEmpty() {
		return keys == null || keys.isEmpty();
	}

	public void sort() {
		keys.sort(Comparator.comparingDouble(k -> k.t));
	}

	/** Index of a key within tol ticks of t, or -1. */
	public int find(double t, double tol) {
		for (int i = 0; i < keys.size(); i++) {
			if (Math.abs(keys.get(i).t - t) <= tol) {
				return i;
			}
		}
		return -1;
	}

	/** Adds a key at t, replacing one that is already there (within half a tick). */
	public Key put(double t, double[] v, Ease ease) {
		int i = find(t, 0.5);
		if (i >= 0) {
			Key k = keys.get(i);
			k.v = v.clone();
			return k;
		}
		Key k = new Key(t, v, ease);
		keys.add(k);
		sort();
		return k;
	}

	private static double wrapNear(double a, double ref) {
		double d = a - ref;
		d = d - 360.0 * Math.floor((d + 180.0) / 360.0);
		return ref + d;
	}

	public double[] sample(double t) {
		double[] out = new double[dims];
		if (isEmpty()) {
			return out;
		}
		int n = keys.size();
		if (n == 1 || t <= keys.get(0).t) {
			return keys.get(0).v.clone();
		}
		if (t >= keys.get(n - 1).t) {
			return keys.get(n - 1).v.clone();
		}
		int i = 0;
		while (i < n - 2 && keys.get(i + 1).t <= t) {
			i++;
		}
		Key k1 = keys.get(i), k2 = keys.get(i + 1);
		Key k0 = i > 0 ? keys.get(i - 1) : null;
		Key k3 = i + 2 < n ? keys.get(i + 2) : null;
		double span = Math.max(1e-9, k2.t - k1.t);
		double e = k1.ease.apply((t - k1.t) / span);
		boolean linear = k1.ease == Ease.LINEAR || k1.ease == Ease.HOLD;
		for (int d = 0; d < dims; d++) {
			double p1 = k1.v[d];
			double p2 = k2.v[d];
			boolean ang = angular != null && d < angular.length && angular[d];
			if (ang) {
				p2 = wrapNear(p2, p1);
			}
			if (linear) {
				out[d] = p1 + (p2 - p1) * e;
				continue;
			}
			double p0 = k0 == null ? p1 - (p2 - p1) : (ang ? wrapNear(k0.v[d], p1) : k0.v[d]);
			double p3 = k3 == null ? p2 + (p2 - p1) : (ang ? wrapNear(k3.v[d], p2) : k3.v[d]);
			double t0 = k0 == null ? k1.t - span : k0.t;
			double t3 = k3 == null ? k2.t + span : k3.t;
			// tangents for the non-uniform spacing, scaled to this segment
			double m1 = (p2 - p0) / Math.max(1e-9, k2.t - t0) * span;
			double m2 = (p3 - p1) / Math.max(1e-9, t3 - k1.t) * span;
			double u = e, u2 = u * u, u3 = u2 * u;
			out[d] = (2 * u3 - 3 * u2 + 1) * p1 + (u3 - 2 * u2 + u) * m1 + (-2 * u3 + 3 * u2) * p2 + (u3 - u2) * m2;
		}
		return out;
	}
}
