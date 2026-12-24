package dev.glchd.iceboatracing.core;

import java.util.ArrayList;
import java.util.List;

/**
 * Track geometry: a closed centre-line built from hand-placed control points with a Catmull-Rom spline, sampled every
 * ~0.75 blocks. Drivable area = main corridor (ice) + packed-snow shoulders + snow-wall barriers, plus an optional
 * shortcut lane (Glacier Circuit). All queries are pure and deterministic.
 */
public final class Track {
	public static final int FROZEN_RIVER = 0;
	public static final int NETHER_HIGHWAY = 1;
	public static final int GLACIER_CIRCUIT = 2;
	public static final int COUNT = 3;
	public static final String[] NAMES = {"Frozen River", "Nether Highway", "Glacier Circuit"};
	public static final String[] DESCRIPTIONS = {
		"Flowing sweeping curves on wide blue ice - learn your drift lines.",
		"Narrow basalt tunnel with 90 degree hairpins and boost straights.",
		"Technical S-curves, a split shortcut lane, a chicane and a fast final straight."
	};
	public static final int LAPS = 3;
	public static final double SHOULDER = 3.0;
	public static final double WALL = 2.5;
	public static final double BOAT_RADIUS = 0.85;
	private static final double STEP = 0.75;

	public enum Surface { ICE, SNOW, WALL, OUTSIDE }

	/** Nearest point on the track. */
	public static final class Hit {
		public double dist;        // distance to nearest centre-line (main or shortcut)
		public double s;           // progress along the MAIN loop in blocks (shortcut points are mapped onto the main loop)
		public double tx, ty;      // unit tangent of the nearest lane
		public double nx, ny;      // unit normal (left of tangent)
		public double halfWidth;
		public double qx, qy;      // nearest point on the lane centre-line
		public boolean shortcut;
		public Surface surface;
	}

	public static final class Pad {
		public final double x, y, tx, ty, halfLen, halfWid;
		public Pad(double x, double y, double tx, double ty, double halfLen, double halfWid) {
			this.x = x; this.y = y; this.tx = tx; this.ty = ty; this.halfLen = halfLen; this.halfWid = halfWid;
		}
		public boolean contains(double px, double py) {
			double dx = px - x, dy = py - y;
			double along = dx * tx + dy * ty;
			double side = dx * -ty + dy * tx;
			return Math.abs(along) <= halfLen && Math.abs(side) <= halfWid;
		}
	}

	public final int id;
	public final String name;
	public final double halfWidth;
	public final double[] xs, ys, ss; // samples, ss cumulative distance
	public final double length;
	public final int sampleCount;
	public final double startS;
	public final double startX, startY, startAngle;
	public final double[] gateS;      // gates in lap order: checkpoints..., finish (finish = startS)
	public final List<Pad> pads = new ArrayList<>();
	// shortcut lane (null when none)
	public final double[] cutXs, cutYs;
	public final double cutHalfWidth;
	public final double cutEntryS, cutExitS;

	private static final Track[] CACHE = new Track[COUNT];

	public static synchronized Track get(int id) {
		id = Math.floorMod(id, COUNT);
		if (CACHE[id] == null) {
			CACHE[id] = build(id);
		}
		return CACHE[id];
	}

	private Track(int id, double halfWidth, double[][] ctrl, double startFrac, int checkpoints, double[][] cutCtrl, double cutHalf, double[][] padDefs) {
		this.id = id;
		this.name = NAMES[id];
		this.halfWidth = halfWidth;
		List<double[]> pts = sampleClosed(ctrl);
		int n = pts.size();
		xs = new double[n];
		ys = new double[n];
		ss = new double[n + 1];
		for (int i = 0; i < n; i++) {
			xs[i] = pts.get(i)[0];
			ys[i] = pts.get(i)[1];
		}
		for (int i = 0; i < n; i++) {
			int j = (i + 1) % n;
			ss[i + 1] = ss[i] + Math.hypot(xs[j] - xs[i], ys[j] - ys[i]);
		}
		length = ss[n];
		sampleCount = n;
		startS = wrapS(startFrac * length);
		double[] p = pointAt(startS);
		double[] t = tangentAt(startS);
		startX = p[0];
		startY = p[1];
		startAngle = Math.atan2(t[1], t[0]);
		gateS = new double[checkpoints + 1];
		for (int k = 1; k <= checkpoints; k++) {
			gateS[k - 1] = wrapS(startS + length * k / (checkpoints + 1.0));
		}
		gateS[checkpoints] = startS;
		if (cutCtrl != null) {
			List<double[]> c = sampleOpen(cutCtrl);
			cutXs = new double[c.size()];
			cutYs = new double[c.size()];
			for (int i = 0; i < c.size(); i++) {
				cutXs[i] = c.get(i)[0];
				cutYs[i] = c.get(i)[1];
			}
			cutHalfWidth = cutHalf;
			cutEntryS = nearestMainS(cutXs[0], cutYs[0]);
			cutExitS = nearestMainS(cutXs[cutXs.length - 1], cutYs[cutYs.length - 1]);
		} else {
			cutXs = null;
			cutYs = null;
			cutHalfWidth = 0;
			cutEntryS = cutExitS = 0;
		}
		for (double[] d : padDefs) {
			double s = wrapS(startS + d[0] * length);
			double[] pp = pointAt(s);
			double[] tt = tangentAt(s);
			double off = d[1] * halfWidth;
			pads.add(new Pad(pp[0] - tt[1] * off, pp[1] + tt[0] * off, tt[0], tt[1], d[2], Math.min(halfWidth - 0.5, d[3])));
		}
	}

	private static Track build(int id) {
		switch (id) {
			case FROZEN_RIVER -> {
				double[][] ctrl = {{30, 95}, {80, 40}, {170, 28}, {240, 60}, {300, 40}, {380, 70}, {400, 140}, {350, 190}, {370, 250},
					{300, 285}, {230, 250}, {160, 285}, {90, 260}, {40, 200}, {60, 150}};
				// pad defs: fraction after start, lateral offset (fraction of half width), half length, half width
				double[][] pads = {{0.12, 0, 3.0, 4.0}, {0.45, 0, 3.0, 4.0}, {0.78, 0, 3.0, 4.0}};
				return new Track(id, 11.0, ctrl, 0.0, 4, null, 0, pads);
			}
			case NETHER_HIGHWAY -> {
				double[][] ctrl = {{50, 50}, {130, 46}, {210, 50}, {290, 46}, {350, 50}, {366, 66}, {366, 120}, {366, 170}, {350, 186},
					{300, 186}, {290, 196}, {290, 236}, {300, 246}, {350, 246}, {366, 262}, {366, 320}, {350, 336}, {280, 336},
					{210, 332}, {140, 336}, {70, 336}, {46, 320}, {46, 250}, {50, 190}, {46, 120}, {46, 66}};
				double[][] pads = {{0.05, 0, 3.5, 3.0}, {0.30, 0, 3.0, 3.0}, {0.55, 0, 3.5, 3.0}, {0.80, 0, 3.5, 3.0}};
				return new Track(id, 6.5, ctrl, 0.02, 5, null, 0, pads);
			}
			default -> {
				double[][] ctrl = {{40, 200}, {44, 120}, {90, 60}, {160, 50}, {210, 90}, {250, 60}, {320, 50}, {380, 90}, {392, 160},
					{350, 200}, {380, 250}, {340, 300}, {270, 290}, {230, 250}, {190, 300}, {120, 310}, {60, 270}};
				double[][] cut = {{392, 160}, {420, 200}, {380, 250}};
				double[][] pads = {{0.08, 0, 3.0, 3.5}, {0.40, 0, 3.0, 3.5}, {0.86, 0, 3.5, 4.0}};
				return new Track(id, 8.0, ctrl, 0.0, 5, cut, 4.0, pads);
			}
		}
	}

	// ------------------------------------------------------------------ spline sampling
	private static double[] cr(double[] p0, double[] p1, double[] p2, double[] p3, double t) {
		double t2 = t * t, t3 = t2 * t;
		double[] r = new double[2];
		for (int k = 0; k < 2; k++) {
			r[k] = 0.5 * ((2 * p1[k]) + (-p0[k] + p2[k]) * t + (2 * p0[k] - 5 * p1[k] + 4 * p2[k] - p3[k]) * t2 + (-p0[k] + 3 * p1[k] - 3 * p2[k] + p3[k]) * t3);
		}
		return r;
	}

	private static List<double[]> sampleClosed(double[][] c) {
		List<double[]> dense = new ArrayList<>();
		int n = c.length;
		for (int i = 0; i < n; i++) {
			double[] p0 = c[(i - 1 + n) % n], p1 = c[i], p2 = c[(i + 1) % n], p3 = c[(i + 2) % n];
			for (int k = 0; k < 24; k++) {
				dense.add(cr(p0, p1, p2, p3, k / 24.0));
			}
		}
		return resample(dense, true);
	}

	private static List<double[]> sampleOpen(double[][] c) {
		List<double[]> dense = new ArrayList<>();
		int n = c.length;
		for (int i = 0; i < n - 1; i++) {
			double[] p1 = c[i], p2 = c[i + 1];
			double[] p0 = i > 0 ? c[i - 1] : new double[]{2 * p1[0] - p2[0], 2 * p1[1] - p2[1]};
			double[] p3 = i + 2 < n ? c[i + 2] : new double[]{2 * p2[0] - p1[0], 2 * p2[1] - p1[1]};
			for (int k = 0; k < 24; k++) {
				dense.add(cr(p0, p1, p2, p3, k / 24.0));
			}
		}
		dense.add(c[n - 1]);
		return resample(dense, false);
	}

	/** Even arc-length resampling at STEP. */
	private static List<double[]> resample(List<double[]> dense, boolean closed) {
		List<double[]> src = new ArrayList<>(dense);
		if (closed) {
			src.add(dense.get(0));
		}
		double total = 0;
		for (int i = 1; i < src.size(); i++) {
			total += Math.hypot(src.get(i)[0] - src.get(i - 1)[0], src.get(i)[1] - src.get(i - 1)[1]);
		}
		int count = Math.max(8, (int) Math.round(total / STEP));
		double step = closed ? total / count : total / count;
		List<double[]> out = new ArrayList<>();
		int seg = 1;
		double acc = 0;
		int want = closed ? count : count + 1;
		for (int k = 0; k < want; k++) {
			double target = k * step;
			while (seg < src.size() - 1) {
				double len = Math.hypot(src.get(seg)[0] - src.get(seg - 1)[0], src.get(seg)[1] - src.get(seg - 1)[1]);
				if (acc + len >= target) break;
				acc += len;
				seg++;
			}
			double len = Math.hypot(src.get(seg)[0] - src.get(seg - 1)[0], src.get(seg)[1] - src.get(seg - 1)[1]);
			double t = len < 1e-9 ? 0 : (target - acc) / len;
			t = Math.max(0, Math.min(1, t));
			out.add(new double[]{src.get(seg - 1)[0] + (src.get(seg)[0] - src.get(seg - 1)[0]) * t, src.get(seg - 1)[1] + (src.get(seg)[1] - src.get(seg - 1)[1]) * t});
		}
		return out;
	}

	// ------------------------------------------------------------------ queries
	public double wrapS(double s) {
		s %= length;
		return s < 0 ? s + length : s;
	}

	/** Signed forward distance from a to b along the loop, in (-length/2, length/2]. */
	public double forwardDelta(double a, double b) {
		double d = wrapS(b - a);
		return d > length / 2 ? d - length : d;
	}

	public double[] pointAt(double s) {
		s = wrapS(s);
		int i = indexOfS(s);
		int j = (i + 1) % sampleCount;
		double segLen = ss[i + 1] - ss[i];
		double t = segLen < 1e-9 ? 0 : (s - ss[i]) / segLen;
		return new double[]{xs[i] + (xs[j] - xs[i]) * t, ys[i] + (ys[j] - ys[i]) * t};
	}

	public double[] tangentAt(double s) {
		s = wrapS(s);
		int i = indexOfS(s);
		int j = (i + 1) % sampleCount;
		double dx = xs[j] - xs[i], dy = ys[j] - ys[i];
		double l = Math.hypot(dx, dy);
		return l < 1e-9 ? new double[]{1, 0} : new double[]{dx / l, dy / l};
	}

	int indexOfS(double s) {
		int lo = 0, hi = sampleCount;
		while (lo < hi) {
			int mid = (lo + hi) >>> 1;
			if (ss[mid + 1] <= s) lo = mid + 1;
			else hi = mid;
		}
		return Math.min(lo, sampleCount - 1);
	}

	private double nearestMainS(double x, double y) {
		Hit h = new Hit();
		nearestMain(x, y, h);
		return h.s;
	}

	private void nearestMain(double x, double y, Hit h) {
		double best = Double.MAX_VALUE;
		int bi = 0;
		double bt = 0;
		for (int i = 0; i < sampleCount; i++) {
			int j = (i + 1) % sampleCount;
			double ax = xs[i], ay = ys[i], bx = xs[j], by = ys[j];
			double dx = bx - ax, dy = by - ay;
			double l2 = dx * dx + dy * dy;
			double t = l2 < 1e-12 ? 0 : ((x - ax) * dx + (y - ay) * dy) / l2;
			t = Math.max(0, Math.min(1, t));
			double qx = ax + dx * t, qy = ay + dy * t;
			double d = Math.hypot(x - qx, y - qy);
			if (d < best) {
				best = d;
				bi = i;
				bt = t;
			}
		}
		int j = (bi + 1) % sampleCount;
		double dx = xs[j] - xs[bi], dy = ys[j] - ys[bi];
		double l = Math.hypot(dx, dy);
		h.dist = best;
		h.qx = xs[bi] + (xs[j] - xs[bi]) * bt;
		h.qy = ys[bi] + (ys[j] - ys[bi]) * bt;
		h.s = wrapS(ss[bi] + bt * (ss[bi + 1] - ss[bi]));
		h.tx = l < 1e-9 ? 1 : dx / l;
		h.ty = l < 1e-9 ? 0 : dy / l;
		h.nx = -h.ty;
		h.ny = h.tx;
		h.halfWidth = halfWidth;
		h.shortcut = false;
	}

	/** Nearest lane (main loop or shortcut). */
	public Hit nearest(double x, double y) {
		Hit h = new Hit();
		nearestMain(x, y, h);
		if (cutXs != null) {
			double best = Double.MAX_VALUE;
			int bi = 0;
			double bt = 0, total = 0, acc = 0;
			double[] cum = new double[cutXs.length];
			for (int i = 1; i < cutXs.length; i++) {
				cum[i] = cum[i - 1] + Math.hypot(cutXs[i] - cutXs[i - 1], cutYs[i] - cutYs[i - 1]);
			}
			total = cum[cutXs.length - 1];
			for (int i = 0; i < cutXs.length - 1; i++) {
				double ax = cutXs[i], ay = cutYs[i], dx = cutXs[i + 1] - ax, dy = cutYs[i + 1] - ay;
				double l2 = dx * dx + dy * dy;
				double t = l2 < 1e-12 ? 0 : ((x - ax) * dx + (y - ay) * dy) / l2;
				t = Math.max(0, Math.min(1, t));
				double d = Math.hypot(x - ax - dx * t, y - ay - dy * t);
				if (d < best) {
					best = d;
					bi = i;
					bt = t;
				}
			}
			// use shortcut only when clearly inside its lane and not on the main ice
			if (best + 0.01 < h.dist && best <= cutHalfWidth + SHOULDER + WALL && h.dist > halfWidth - 1.0) {
				double dx = cutXs[bi + 1] - cutXs[bi], dy = cutYs[bi + 1] - cutYs[bi];
				double l = Math.hypot(dx, dy);
				double along = cum[bi] + bt * (cum[bi + 1] - cum[bi]);
				double span = forwardDelta(cutEntryS, cutExitS);
				if (span < 0) span += length;
				h.dist = best;
				h.qx = cutXs[bi] + (cutXs[bi + 1] - cutXs[bi]) * bt;
				h.qy = cutYs[bi] + (cutYs[bi + 1] - cutYs[bi]) * bt;
				h.s = wrapS(cutEntryS + span * (total < 1e-9 ? 0 : along / total));
				h.tx = l < 1e-9 ? 1 : dx / l;
				h.ty = l < 1e-9 ? 0 : dy / l;
				h.nx = -h.ty;
				h.ny = h.tx;
				h.halfWidth = cutHalfWidth;
				h.shortcut = true;
			}
		}
		h.surface = surfaceFor(h.dist, h.halfWidth);
		return h;
	}

	public static Surface surfaceFor(double dist, double half) {
		if (dist <= half) return Surface.ICE;
		if (dist <= half + SHOULDER) return Surface.SNOW;
		if (dist <= half + SHOULDER + WALL) return Surface.WALL;
		return Surface.OUTSIDE;
	}

	/** Outer limit of the snow-wall barrier (boat centre may never go beyond this minus its radius). */
	public double barrierLimit(Hit h) {
		return h.halfWidth + SHOULDER + WALL - BOAT_RADIUS;
	}

	public int padAt(double x, double y) {
		for (int i = 0; i < pads.size(); i++) {
			if (pads.get(i).contains(x, y)) return i;
		}
		return -1;
	}

	/** True if the segment p0->p1 crosses gate g, moving forward (along the track direction). */
	public boolean crossesGateForward(int g, double x0, double y0, double x1, double y1) {
		double s = gateS[g];
		double[] c = pointAt(s);
		double[] t = tangentAt(s);
		double nx = -t[1], ny = t[0];
		double a0 = (x0 - c[0]) * t[0] + (y0 - c[1]) * t[1];
		double a1 = (x1 - c[0]) * t[0] + (y1 - c[1]) * t[1];
		if (!(a0 < 0 && a1 >= 0)) {
			return false;
		}
		double f = (a1 - a0) < 1e-12 ? 0 : -a0 / (a1 - a0);
		double cx = x0 + (x1 - x0) * f, cy = y0 + (y1 - y0) * f;
		double side = Math.abs((cx - c[0]) * nx + (cy - c[1]) * ny);
		double reach = halfWidth + SHOULDER + WALL + 1;
		if (cutXs != null) {
			reach += 60; // shortcut lane runs beside the main loop
		}
		return side <= reach && Math.hypot(x1 - x0, y1 - y0) < length / 4;
	}

	public boolean hasShortcut() {
		return cutXs != null;
	}

	/** Grid position for boat k (0..3) on the starting grid behind the start line. */
	public double[] gridPos(int k) {
		double back = 4.0 + (k / 2) * 4.5;
		double s = wrapS(startS - back);
		double[] p = pointAt(s);
		double[] t = tangentAt(s);
		double off = (k % 2 == 0 ? -1 : 1) * Math.min(3.0, halfWidth * 0.35);
		return new double[]{p[0] - t[1] * off, p[1] + t[0] * off, Math.atan2(t[1], t[0])};
	}

	public double[] bounds() {
		double minX = Double.MAX_VALUE, minY = Double.MAX_VALUE, maxX = -Double.MAX_VALUE, maxY = -Double.MAX_VALUE;
		for (int i = 0; i < sampleCount; i++) {
			minX = Math.min(minX, xs[i]);
			maxX = Math.max(maxX, xs[i]);
			minY = Math.min(minY, ys[i]);
			maxY = Math.max(maxY, ys[i]);
		}
		if (cutXs != null) {
			for (int i = 0; i < cutXs.length; i++) {
				minX = Math.min(minX, cutXs[i]);
				maxX = Math.max(maxX, cutXs[i]);
				minY = Math.min(minY, cutYs[i]);
				maxY = Math.max(maxY, cutYs[i]);
			}
		}
		double m = halfWidth + SHOULDER + WALL + 2;
		return new double[]{minX - m, minY - m, maxX + m, maxY + m};
	}
}
