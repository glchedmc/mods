package dev.glchd.replaystudio.replay;

import dev.glchd.replaystudio.core.Channel;
import dev.glchd.replaystudio.core.PathPreview;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Renders the 3D camera spline path and keyframe nodes in-world during LevelExtractionEvents.END_EXTRACTION. */
public final class PathRenderer {
	private PathRenderer() {
	}

	public static void render() {
		Playback.Session s = Playback.session();
		if (s == null || RenderJob.active() || !s.proj.showPath3d || s.viewerMode) {
			return;
		}
		Channel cam = s.proj.camera;
		if (cam == null || cam.isEmpty()) {
			return;
		}
		PathPreview.Geometry geo = PathPreview.build(cam, 14);
		if (geo.isEmpty()) {
			return;
		}
		// Draw smooth cyan spline curve
		var pts = geo.curve();
		for (int i = 0; i < pts.size() - 1; i++) {
			PathPreview.Point a = pts.get(i);
			PathPreview.Point b = pts.get(i + 1);
			Vec3 va = new Vec3(a.x(), a.y(), a.z());
			Vec3 vb = new Vec3(b.x(), b.y(), b.z());
			Gizmos.line(va, vb, 0xFF5CE1E6, 2.5f);
		}
		// Draw keyframe nodes + look-direction rays
		for (PathPreview.Node n : geo.nodes()) {
			boolean atPlayhead = Math.abs(n.t() - s.t) < 0.75;
			int col = atPlayhead ? 0xFFFFD166 : 0xFF5CE1E6;
			double r = atPlayhead ? 0.24 : 0.16;
			AABB box = new AABB(n.x() - r, n.y() - r, n.z() - r, n.x() + r, n.y() + r, n.z() + r);
			Gizmos.cuboid(box, GizmoStyle.fill(col));
			Vec3 origin = new Vec3(n.x(), n.y(), n.z());
			Vec3 tip = origin.add(n.lookX() * 1.15, n.lookY() * 1.15, n.lookZ() * 1.15);
			Gizmos.line(origin, tip, atPlayhead ? 0xFFFFF3B0 : 0xAAFFFFFF, 2.0f);
		}
		// Draw playhead marker along the path if in Free/Follow mode
		if (s.mode != Playback.Cam.PATH && cam.keys.size() >= 2) {
			double[] p = cam.sample(s.t);
			double r = 0.14;
			AABB cur = new AABB(p[0] - r, p[1] - r, p[2] - r, p[0] + r, p[1] + r, p[2] + r);
			Gizmos.cuboid(cur, GizmoStyle.fill(0xFF6BFF7B));
		}
	}
}
