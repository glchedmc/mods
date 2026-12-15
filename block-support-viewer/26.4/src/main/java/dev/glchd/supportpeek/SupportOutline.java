package dev.glchd.supportpeek;

import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3fc;

/**
 * Box outlines for the support block (green), the hazard / gap (red) and the column (faint yellow). Drawn on the HUD
 * layer from projected world positions, so they show through walls (same approach as Entity ESP).
 */
public final class SupportOutline {
	private static final double NEAR = 0.05;
	private static final int[][] EDGES = {
		{0, 1}, {1, 3}, {3, 2}, {2, 0}, {4, 5}, {5, 7}, {7, 6}, {6, 4}, {0, 4}, {1, 5}, {2, 6}, {3, 7}
	};

	private SupportOutline() {
	}

	public static void render(GuiGraphicsExtractor g) { net.minecraft.client.DeltaTracker delta = g.deltaTracker();
		SupportConfig cfg = SupportConfig.get();
		SupportProbe.Reading r = SupportPeekMod.reading;
		Minecraft mc = Minecraft.getInstance();
		if (!cfg.hudEnabled || !cfg.outlines || r == null || mc.level == null || mc.player == null) {
			return;
		}
		if (r.supportPos() == null && r.hazardPos() == null) {
			return;
		}
		Camera cam = mc.gameRenderer.mainCamera();
		double s = mc.getWindow().getGuiScale();
		double w = g.guiWidth() * s;
		double h = g.guiHeight() * s;
		double tanY = Math.tan(Math.toRadians(cam.getFov()) / 2.0);
		double tanX = tanY * w / h;
		double unit = s / 2.0;
		double width = cfg.outlineWidth * unit;
		g.pose().pushMatrix();
		g.pose().scale((float) (1.0 / s), (float) (1.0 / s));
		try {
			int green = 0xF0000000 | (cfg.supportColor & 0xFFFFFF);
			int red = 0xF0000000 | (cfg.hazardColor & 0xFFFFFF);
			int column = 0x70000000 | (cfg.columnColor & 0xFFFFFF);
			if (cfg.columnOutlines && r.column().size() > 1) {
				for (BlockPos p : r.column()) {
					if (!p.equals(r.pos())) {
						box(g, cam, p, 0.06, column, Math.max(1, width * 0.6), tanX, tanY, w, h);
					}
				}
			}
			if (r.supportPos() != null) {
				box(g, cam, r.supportPos(), -0.01, green, width, tanX, tanY, w, h);
			}
			if (r.hazardPos() != null) {
				box(g, cam, r.hazardPos(), 0.02, red, width, tanX, tanY, w, h);
			}
		} finally {
			g.pose().popMatrix();
		}
	}

	private static double[] toCam(Camera cam, double x, double y, double z) {
		Vec3 cp = cam.position();
		double vx = x - cp.x, vy = y - cp.y, vz = z - cp.z;
		Vector3fc f = cam.forwardVector();
		Vector3fc u = cam.upVector();
		Vector3fc l = cam.leftVector();
		return new double[]{vx * l.x() + vy * l.y() + vz * l.z(), vx * u.x() + vy * u.y() + vz * u.z(), vx * f.x() + vy * f.y() + vz * f.z()};
	}

	private static double[] toScreen(double[] c, double tanX, double tanY, double w, double h) {
		double nx = -c[0] / c[2] / tanX;
		double ny = c[1] / c[2] / tanY;
		return new double[]{(nx * 0.5 + 0.5) * w, (0.5 - ny * 0.5) * h};
	}

	private static double[] clip(double[] behind, double[] front) {
		double t = (NEAR - behind[2]) / (front[2] - behind[2]);
		return new double[]{behind[0] + (front[0] - behind[0]) * t, behind[1] + (front[1] - behind[1]) * t, NEAR};
	}

	private static void box(GuiGraphicsExtractor g, Camera cam, BlockPos pos, double inset, int color, double width,
							double tanX, double tanY, double w, double h) {
		double x0 = pos.getX() + inset, y0 = pos.getY() + inset, z0 = pos.getZ() + inset;
		double x1 = pos.getX() + 1 - inset, y1 = pos.getY() + 1 - inset, z1 = pos.getZ() + 1 - inset;
		double[][] c = new double[8][];
		for (int i = 0; i < 8; i++) {
			c[i] = toCam(cam, (i & 1) == 0 ? x0 : x1, (i & 2) == 0 ? y0 : y1, (i & 4) == 0 ? z0 : z1);
		}
		for (int[] e : EDGES) {
			double[] a = c[e[0]];
			double[] d = c[e[1]];
			if (a[2] < NEAR && d[2] < NEAR) {
				continue;
			}
			if (a[2] < NEAR) {
				a = clip(a, d);
			} else if (d[2] < NEAR) {
				d = clip(d, a);
			}
			double[] p = toScreen(a, tanX, tanY, w, h);
			double[] q = toScreen(d, tanX, tanY, w, h);
			if (Math.abs(p[0]) > 20000 || Math.abs(p[1]) > 20000 || Math.abs(q[0]) > 20000 || Math.abs(q[1]) > 20000) {
				continue;
			}
			line(g, p[0], p[1], q[0], q[1], width, color);
		}
	}

	private static void line(GuiGraphicsExtractor g, double x0, double y0, double x1, double y1, double width, int c) {
		double dx = x1 - x0;
		double dy = y1 - y0;
		double len = Math.hypot(dx, dy);
		if (len < 0.5 || Double.isNaN(len)) {
			return;
		}
		int core = Math.max(1, (int) Math.round(width));
		int left = -(core / 2);
		int right = left + core;
		int soft = (((c >>> 24) / 3) << 24) | (c & 0xFFFFFF);
		int ilen = (int) Math.ceil(len);
		g.pose().pushMatrix();
		g.pose().translate((float) x0, (float) y0);
		g.pose().rotate((float) Math.atan2(-dx, dy));
		g.fill(left - 1, 0, left, ilen, soft);
		g.fill(right, 0, right + 1, ilen, soft);
		g.fill(left, 0, right, ilen, c);
		g.pose().popMatrix();
	}
}
