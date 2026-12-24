package dev.glchd.iceboatracing.core;

import java.util.ArrayList;
import java.util.List;

/** Personal-best ghost recording: time-stamped boat poses, sampled at 20 Hz, with interpolated playback. */
public final class Ghost {
	public final List<Double> t = new ArrayList<>();
	public final List<Double> xs = new ArrayList<>();
	public final List<Double> ys = new ArrayList<>();
	public final List<Double> hs = new ArrayList<>();
	public double finishTime = -1;

	public void add(double time, double x, double y, double heading) {
		if (!t.isEmpty() && time < t.get(t.size() - 1)) {
			return;
		}
		t.add(time);
		xs.add(x);
		ys.add(y);
		hs.add(heading);
	}

	public int size() {
		return t.size();
	}

	public boolean isEmpty() {
		return t.isEmpty();
	}

	public void clear() {
		t.clear();
		xs.clear();
		ys.clear();
		hs.clear();
		finishTime = -1;
	}

	public Ghost copy() {
		Ghost g = new Ghost();
		g.t.addAll(t);
		g.xs.addAll(xs);
		g.ys.addAll(ys);
		g.hs.addAll(hs);
		g.finishTime = finishTime;
		return g;
	}

	/** Pose at race time {@code time}: {x, y, heading, finished?1:0}. Holds the last pose after the ghost finishes. */
	public double[] poseAt(double time) {
		int n = t.size();
		if (n == 0) {
			return null;
		}
		if (time <= t.get(0)) {
			return new double[]{xs.get(0), ys.get(0), hs.get(0), 0};
		}
		if (time >= t.get(n - 1)) {
			return new double[]{xs.get(n - 1), ys.get(n - 1), hs.get(n - 1), 1};
		}
		int lo = 0, hi = n - 1;
		while (hi - lo > 1) {
			int mid = (lo + hi) >>> 1;
			if (t.get(mid) <= time) lo = mid;
			else hi = mid;
		}
		double span = t.get(hi) - t.get(lo);
		double f = span < 1e-9 ? 0 : (time - t.get(lo)) / span;
		double dh = hs.get(hi) - hs.get(lo);
		while (dh > Math.PI) dh -= 2 * Math.PI;
		while (dh < -Math.PI) dh += 2 * Math.PI;
		return new double[]{xs.get(lo) + (xs.get(hi) - xs.get(lo)) * f, ys.get(lo) + (ys.get(hi) - ys.get(lo)) * f, hs.get(lo) + dh * f, 0};
	}

	/** Compact text form: "finish;t,x,y,h;t,x,y,h;..." with 2-decimal values. */
	public String encode() {
		StringBuilder sb = new StringBuilder();
		sb.append(Math.round(finishTime * 1000));
		for (int i = 0; i < t.size(); i++) {
			sb.append(';').append(Math.round(t.get(i) * 1000)).append(',')
				.append(Math.round(xs.get(i) * 100)).append(',')
				.append(Math.round(ys.get(i) * 100)).append(',')
				.append(Math.round(hs.get(i) * 1000));
		}
		return sb.toString();
	}

	public static Ghost decode(String s) {
		Ghost g = new Ghost();
		if (s == null || s.isEmpty()) {
			return g;
		}
		try {
			String[] parts = s.split(";");
			g.finishTime = Long.parseLong(parts[0]) / 1000.0;
			for (int i = 1; i < parts.length; i++) {
				String[] v = parts[i].split(",");
				if (v.length != 4) continue;
				g.t.add(Long.parseLong(v[0]) / 1000.0);
				g.xs.add(Long.parseLong(v[1]) / 100.0);
				g.ys.add(Long.parseLong(v[2]) / 100.0);
				g.hs.add(Long.parseLong(v[3]) / 1000.0);
			}
		} catch (RuntimeException e) {
			return new Ghost();
		}
		return g;
	}
}
