package dev.glchd.replaystudio.core;

import java.util.ArrayList;
import java.util.List;

/** Pure-Java 3D spline & keyframe node geometry builder for the in-world Camera Path preview. */
public final class PathPreview {
	public record Point(double x, double y, double z) {
	}

	public record Node(double t, double x, double y, double z, double yaw, double pitch, double fov, double lookX, double lookY, double lookZ) {
	}

	public record Geometry(List<Point> curve, List<Node> nodes) {
		public boolean isEmpty() {
			return nodes.isEmpty();
		}
	}

	private PathPreview() {
	}

	/** Computes a unit look vector in Minecraft coordinates from yaw & pitch in degrees. */
	public static double[] lookVector(double yawDeg, double pitchDeg) {
		double yr = Math.toRadians(yawDeg);
		double pr = Math.toRadians(pitchDeg);
		double cp = Math.cos(pr);
		return new double[] {-Math.sin(yr) * cp, -Math.sin(pr), Math.cos(yr) * cp};
	}

	/** Samples the camera channel into a smooth polyline and keyframe nodes. */
	public static Geometry build(Channel camera, int samplesPerSegment) {
		List<Point> curve = new ArrayList<>();
		List<Node> nodes = new ArrayList<>();
		if (camera == null || camera.isEmpty()) {
			return new Geometry(curve, nodes);
		}
		int steps = Math.max(2, Math.min(64, samplesPerSegment));
		for (Channel.Key k : camera.keys) {
			if (k == null || k.v == null || k.v.length < 6) continue;
			double[] lv = lookVector(k.v[3], k.v[4]);
			nodes.add(new Node(k.t, k.v[0], k.v[1], k.v[2], k.v[3], k.v[4], k.v[5], lv[0], lv[1], lv[2]));
		}
		if (camera.keys.size() == 1) {
			Channel.Key k = camera.keys.get(0);
			curve.add(new Point(k.v[0], k.v[1], k.v[2]));
			return new Geometry(curve, nodes);
		}
		for (int i = 0; i < camera.keys.size() - 1; i++) {
			double t0 = camera.keys.get(i).t;
			double t1 = camera.keys.get(i + 1).t;
			int count = (i == camera.keys.size() - 2) ? steps : steps - 1;
			for (int s = 0; s <= count; s++) {
				double u = (double) s / steps;
				double t = t0 + (t1 - t0) * u;
				double[] p = camera.sample(t);
				curve.add(new Point(p[0], p[1], p[2]));
			}
		}
		return new Geometry(curve, nodes);
	}
}
