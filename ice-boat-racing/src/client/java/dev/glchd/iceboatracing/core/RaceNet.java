package dev.glchd.iceboatracing.core;

import java.util.ArrayList;
import java.util.List;

/**
 * Pure helpers for online races: position telemetry ("pos:x:y:ang:lap:vx:vy:flags", values in hundredths / thousandths
 * of a radian) and client-side interpolation of the opponent boat between throttled updates.
 */
public final class RaceNet {
	private RaceNet() {
	}

	public static final int FLAG_FINISHED = 1;
	public static final int FLAG_BOOST = 2;
	public static final int FLAG_DRIFT = 4;

	public static String[] encodePos(double x, double y, double heading, int lap, double vx, double vy, int flags) {
		return new String[]{Long.toString(Math.round(x * 100)), Long.toString(Math.round(y * 100)), Long.toString(Math.round(heading * 1000)),
			Integer.toString(Math.max(0, lap)), Long.toString(Math.round(vx * 100)), Long.toString(Math.round(vy * 100)), Integer.toString(flags)};
	}

	/** Parses telemetry args; null when malformed. */
	public static double[] decodePos(List<String> a) {
		if (a == null || a.size() < 4) {
			return null;
		}
		try {
			double x = Long.parseLong(a.get(0)) / 100.0;
			double y = Long.parseLong(a.get(1)) / 100.0;
			double h = Long.parseLong(a.get(2)) / 1000.0;
			int lap = Integer.parseInt(a.get(3));
			double vx = a.size() > 4 ? Long.parseLong(a.get(4)) / 100.0 : 0;
			double vy = a.size() > 5 ? Long.parseLong(a.get(5)) / 100.0 : 0;
			int flags = a.size() > 6 ? Integer.parseInt(a.get(6)) : 0;
			if (Math.abs(x) > 5000 || Math.abs(y) > 5000 || lap > 99) {
				return null;
			}
			return new double[]{x, y, h, lap, vx, vy, flags};
		} catch (NumberFormatException e) {
			return null;
		}
	}

	/** Finish time packet arg (milliseconds). */
	public static String encodeTime(double seconds) {
		return Long.toString(Math.round(seconds * 1000));
	}

	public static double decodeTime(String s) {
		try {
			long ms = Long.parseLong(s);
			return ms < 0 || ms > 36_000_000L ? -1 : ms / 1000.0;
		} catch (NumberFormatException e) {
			return -1;
		}
	}

	/**
	 * Smooth opponent display: between updates the boat is dead-reckoned with its last velocity and eased toward each
	 * new authoritative sample, so it visibly races alongside you instead of teleporting.
	 */
	public static final class RemoteBoat {
		public double x, y, heading, vx, vy;
		public int lap = 1;
		public int flags;
		public boolean seen;
		private double tx, ty, th;
		private long lastUpdate;
		private final List<double[]> history = new ArrayList<>();

		public void update(double[] p, long nowMs) {
			tx = p[0];
			ty = p[1];
			th = p[2];
			lap = (int) p[3];
			vx = p[4];
			vy = p[5];
			flags = (int) p[6];
			if (!seen || Math.hypot(tx - x, ty - y) > 60) {
				x = tx;
				y = ty;
				heading = th;
			}
			seen = true;
			lastUpdate = nowMs;
			history.add(p);
			while (history.size() > 16) {
				history.remove(0);
			}
		}

		public int updates() {
			return history.size();
		}

		public boolean finished() {
			return (flags & FLAG_FINISHED) != 0;
		}

		/** Advance the displayed pose by dt seconds. */
		public void advance(double dt, long nowMs) {
			if (!seen) {
				return;
			}
			double since = Math.max(0, (nowMs - lastUpdate) / 1000.0);
			// predicted authoritative position: last sample + velocity * time since (capped so a lost opponent stops)
			double lead = Math.min(since, 1.6);
			double px = tx + vx * lead, py = ty + vy * lead;
			double k = 1 - Math.exp(-6.0 * dt);
			x += (px - x) * k;
			y += (py - y) * k;
			double dh = th - heading;
			while (dh > Math.PI) dh -= 2 * Math.PI;
			while (dh < -Math.PI) dh += 2 * Math.PI;
			heading += dh * (1 - Math.exp(-8.0 * dt));
		}
	}
}
