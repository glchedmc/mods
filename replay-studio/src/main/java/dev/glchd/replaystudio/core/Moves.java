package dev.glchd.replaystudio.core;

import java.util.Random;
import java.util.function.DoubleFunction;

/** One-click camera moves that write ordinary keyframes (so they can be tweaked afterwards). */
public final class Moves {
	private Moves() {
	}

	/** {yaw, pitch} in Minecraft degrees for looking from (x,y,z) at (tx,ty,tz). */
	public static double[] lookAt(double x, double y, double z, double tx, double ty, double tz) {
		double dx = tx - x, dy = ty - y, dz = tz - z;
		double yaw = Math.toDegrees(Math.atan2(dz, dx)) - 90.0;
		double pitch = -Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz)));
		return new double[] {yaw, pitch};
	}

	private static void clearRange(Channel c, double t0, double t1) {
		c.keys.removeIf(k -> k.t >= t0 - 0.01 && k.t <= t1 + 0.01);
	}

	/** Circles (cx,cy,cz) once (or by degrees), starting at startYaw, looking at the centre. */
	public static void orbit(Project p, double t0, double dur, double cx, double cy, double cz, double radius, double height, double startDeg, double degrees,
		double fov) {
		int n = Math.max(4, (int) Math.ceil(Math.abs(degrees) / 45.0));
		clearRange(p.camera, t0, t0 + dur);
		for (int i = 0; i <= n; i++) {
			double a = Math.toRadians(startDeg + degrees * i / n);
			double x = cx + Math.cos(a) * radius, z = cz + Math.sin(a) * radius, y = cy + height;
			double[] yp = lookAt(x, y, z, cx, cy, cz);
			p.camera.put(t0 + dur * i / n, new double[] {x, y, z, yp[0], yp[1], fov}, Ease.SMOOTH);
		}
	}

	/** Follows a target (sampler returns x y z yaw at a time) from behind and above, smoothed, a key every 10 ticks. */
	public static void follow(Project p, double t0, double dur, DoubleFunction<double[]> target, double dist, double height, double fov) {
		clearRange(p.camera, t0, t0 + dur);
		int n = Math.max(2, (int) Math.ceil(dur / 10.0));
		for (int i = 0; i <= n; i++) {
			double t = t0 + dur * i / n;
			double sx = 0, sy = 0, sz = 0, syc = 0, sys = 0;
			int c = 0;
			for (double o = -6; o <= 6; o += 3) {
				double[] s = target.apply(Math.max(t0, Math.min(t0 + dur, t + o)));
				if (s == null) {
					continue;
				}
				sx += s[0];
				sy += s[1];
				sz += s[2];
				syc += Math.cos(Math.toRadians(s[3]));
				sys += Math.sin(Math.toRadians(s[3]));
				c++;
			}
			if (c == 0) {
				continue;
			}
			sx /= c;
			sy /= c;
			sz /= c;
			double yaw = Math.toDegrees(Math.atan2(sys, syc));
			double fx = -Math.sin(Math.toRadians(yaw)), fz = Math.cos(Math.toRadians(yaw));
			double x = sx - fx * dist, y = sy + height, z = sz - fz * dist;
			double[] yp = lookAt(x, y, z, sx, sy + 1.2, sz);
			p.camera.put(t, new double[] {x, y, z, yp[0], yp[1], fov}, Ease.SMOOTH);
		}
	}

	/** Speed ramp: 1x, ease down to slow, hold, ease back to 1x. */
	public static void slowMo(Project p, double t0, double dur, double slow) {
		clearRange(p.speed, t0, t0 + dur);
		p.speed.put(t0, new double[] {1}, Ease.EASE_IN_OUT);
		p.speed.put(t0 + dur * 0.25, new double[] {slow}, Ease.LINEAR);
		p.speed.put(t0 + dur * 0.75, new double[] {slow}, Ease.EASE_IN_OUT);
		p.speed.put(t0 + dur, new double[] {1}, Ease.SMOOTH);
	}

	/** Handheld shake: small smooth wobbles layered on the current path (or the given base pose). */
	public static void shake(Project p, double t0, double dur, double intensity, double[] base, long seed) {
		Random r = new Random(seed);
		Channel src = new Channel(6, p.camera.angular);
		for (Channel.Key k : p.camera.keys) {
			src.keys.add(new Channel.Key(k.t, k.v, k.ease));
		}
		clearRange(p.camera, t0, t0 + dur);
		double step = 3;
		for (double t = t0; t <= t0 + dur + 1e-6; t += step) {
			double[] b = src.isEmpty() ? base.clone() : src.sample(t);
			double edge = Math.min(1, Math.min(t - t0, t0 + dur - t) / 6.0);
			double s = intensity * Math.max(0, edge);
			b[0] += (r.nextDouble() - 0.5) * 0.08 * s;
			b[1] += (r.nextDouble() - 0.5) * 0.08 * s;
			b[2] += (r.nextDouble() - 0.5) * 0.08 * s;
			b[3] += (r.nextDouble() - 0.5) * 1.6 * s;
			b[4] += (r.nextDouble() - 0.5) * 1.2 * s;
			p.camera.put(t, b, Ease.SMOOTH);
		}
	}
}
