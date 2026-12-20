package dev.glchd.seedmap.render;

import dev.glchd.seedmap.config.SeedMapConfig;
import dev.glchd.seedmap.map.MapWorld;
import dev.glchd.seedmap.waypoint.Waypoint;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3fc;

/**
 * Waypoint beacons in the 3D world: projects each waypoint through the camera and draws a beam, a diamond marker, the
 * name and the distance on the HUD layer.
 */
public final class BeaconRenderer {
	public int lastDrawn;

	public void render(GuiGraphicsExtractor g) { net.minecraft.client.DeltaTracker delta = g.deltaTracker();
		Minecraft mc = Minecraft.getInstance();
		SeedMapConfig cfg = SeedMapConfig.get();
		if (!cfg.waypointBeacons || mc.player == null || mc.level == null) {
			return;
		}
		MapWorld world = MapWorld.current();
		if (world == null) {
			return;
		}
		draw(g, mc, world);
	}

	/** Projects a world position to GUI coordinates; null when behind the camera. */
	public static double[] project(Camera cam, Vec3 target, int gw, int gh) {
		Vec3 cp = cam.position();
		double vx = target.x - cp.x, vy = target.y - cp.y, vz = target.z - cp.z;
		Vector3fc f = cam.forwardVector();
		Vector3fc u = cam.upVector();
		Vector3fc l = cam.leftVector();
		double depth = vx * f.x() + vy * f.y() + vz * f.z();
		if (depth < 0.05) {
			return null;
		}
		double left = vx * l.x() + vy * l.y() + vz * l.z();
		double up = vx * u.x() + vy * u.y() + vz * u.z();
		double tanY = Math.tan(Math.toRadians(cam.getFov()) / 2.0);
		double tanX = tanY * gw / (double) gh;
		double nx = -left / depth / tanX;
		double ny = up / depth / tanY;
		return new double[]{(nx * 0.5 + 0.5) * gw, (0.5 - ny * 0.5) * gh, depth};
	}

	public void draw(GuiGraphicsExtractor g, Minecraft mc, MapWorld world) {
		SeedMapConfig cfg = SeedMapConfig.get();
		String dim = mc.level.dimension().identifier().toString();
		Camera cam = mc.gameRenderer.mainCamera();
		int gw = g.guiWidth();
		int gh = g.guiHeight();
		Font font = mc.font;
		Vec3 pp = mc.player.position();
		lastDrawn = 0;
		for (Waypoint w : world.waypoints.inDimension(dim)) {
			if (!w.visible) {
				continue;
			}
			double dist = Math.sqrt((w.x + 0.5 - pp.x) * (w.x + 0.5 - pp.x) + (w.y - pp.y) * (w.y - pp.y) + (w.z + 0.5 - pp.z) * (w.z + 0.5 - pp.z));
			if (cfg.waypointMaxDistance > 0 && dist > cfg.waypointMaxDistance) {
				continue;
			}
			double[] base = project(cam, new Vec3(w.x + 0.5, w.y, w.z + 0.5), gw, gh);
			double[] top = project(cam, new Vec3(w.x + 0.5, w.y + 320, w.z + 0.5), gw, gh);
			double[] mid = project(cam, new Vec3(w.x + 0.5, w.y + 1.5, w.z + 0.5), gw, gh);
			if (mid == null) {
				continue;
			}
			int col = 0xFF000000 | w.color;
			int x = (int) Math.round(mid[0]);
			// beam
			if (base != null && top != null) {
				int by = (int) Math.round(base[1]);
				int ty = (int) Math.round(top[1]);
				int bx = (int) Math.round(base[0]);
				if (bx >= -4 && bx < gw + 4) {
					int beam = 0x70000000 | w.color;
					g.verticalLine(bx, Math.max(0, Math.min(ty, by)), Math.min(gh, Math.max(ty, by)), beam);
					g.verticalLine(bx + 1, Math.max(0, Math.min(ty, by)), Math.min(gh, Math.max(ty, by)), beam);
				}
			} else if (base == null && top != null) {
				continue;
			}
			int y = (int) Math.round(mid[1]);
			if (x < -50 || x > gw + 50 || y < -50 || y > gh + 50) {
				continue;
			}
			// distance-based scale: bigger when close, but clamped
			int r = dist < 30 ? 6 : (dist < 150 ? 5 : 4);
			for (int i = -r; i <= r; i++) {
				int span = r - Math.abs(i);
				g.fill(x + i, y - span, x + i + 1, y + span + 1, col);
			}
			g.fill(x - 1, y - 1, x + 2, y + 2, 0xFFFFFFFF);
			if (cfg.waypointLabels) {
				String label = w.name + "  " + (dist >= 1000 ? String.format("%.1fkm", dist / 1000.0) : (int) dist + "m");
				int tw = font.width(label);
				g.fill(x - tw / 2 - 2, y - r - 13, x + tw / 2 + 2, y - r - 2, 0x90000000);
				g.text(font, label, x - tw / 2, y - r - 11, 0xFFFFFFFF, false);
			}
			lastDrawn++;
		}
	}
}
