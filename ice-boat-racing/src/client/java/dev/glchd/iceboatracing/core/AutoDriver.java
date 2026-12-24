package dev.glchd.iceboatracing.core;

/** Simple centre-line following driver used by the self-test (and handy for demos): looks ahead, steers, brakes for corners. */
public final class AutoDriver {
	private AutoDriver() {
	}

	public static BoatPhysics.Input drive(BoatPhysics b) {
		Track t = b.track;
		Track.Hit h = t.nearest(b.x, b.y);
		double speed = b.speed();
		double look = 8 + speed * 0.9;
		double[] target;
		if (h.shortcut) {
			target = new double[]{h.qx + h.tx * look, h.qy + h.ty * look};
		} else {
			target = t.pointAt(h.s + look);
		}
		double want = Math.atan2(target[1] - b.y, target[0] - b.x);
		double err = want - b.heading;
		while (err > Math.PI) err -= 2 * Math.PI;
		while (err < -Math.PI) err += 2 * Math.PI;
		double steer = Math.max(-1, Math.min(1, err * 2.5));
		// curvature ahead
		double[] t1 = t.tangentAt(h.s + look);
		double[] t2 = t.tangentAt(h.s + look + 14);
		double curve = Math.abs(Math.atan2(t1[0] * t2[1] - t1[1] * t2[0], t1[0] * t2[0] + t1[1] * t2[1]));
		double throttle = 1;
		if (curve > 0.55 && speed > 11) throttle = -0.6;
		else if (curve > 0.35 && speed > 14) throttle = 0.2;
		boolean hb = curve > 0.8 && speed > 12;
		return new BoatPhysics.Input(throttle, steer, hb);
	}
}
