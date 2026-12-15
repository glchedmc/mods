package dev.glchd.spawntimer;

import dev.glchd.spawntimer.ui.Ui;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3fc;

public final class SpawnTimerHud {
	private static final double NEAR = 0.05;
	private static final int CIRCLE_SEGS = 48;

	private SpawnTimerHud() {
	}

	public static void render(GuiGraphicsExtractor g) { net.minecraft.client.DeltaTracker delta = g.deltaTracker();
		SpawnTimerConfig cfg = SpawnTimerConfig.get();
		Minecraft mc = Minecraft.getInstance();
		if (!cfg.enabled || mc.level == null || mc.player == null || mc.gui.screen() != null || mc.gui.hud.isHidden()) {
			return;
		}
		List<SpawnTracker.Reading> readings = SpawnTracker.current();
		if (readings.isEmpty()) {
			return;
		}
		Camera cam = mc.gameRenderer.mainCamera();
		double s = mc.getWindow().getGuiScale();
		double w = g.guiWidth() * s;
		double h = g.guiHeight() * s;
		double tanY = Math.tan(Math.toRadians(cam.getFov()) / 2.0);
		double tanX = tanY * w / h;
		double unit = s / 2.0;
		Font font = mc.font;
		g.pose().pushMatrix();
		g.pose().scale((float) (1.0 / s), (float) (1.0 / s));
		try {
			for (SpawnTracker.Reading r : readings) {
				if (cfg.showSphere) {
					drawSphere(g, cam, r.pos(), r.range(), 0xFF000000 | cfg.sphereColor, unit, tanX, tanY, w, h);
				}
				if (cfg.showLabels) {
					drawLabel(g, font, cam, r, cfg, tanX, tanY, w, h);
				}
			}
		} finally {
			g.pose().popMatrix();
		}
	}

	private static void drawLabel(GuiGraphicsExtractor g, Font font, Camera cam, SpawnTracker.Reading r, SpawnTimerConfig cfg, double tanX, double tanY, double w, double h) {
		Vec3 at = new Vec3(r.pos().getX() + 0.5, r.pos().getY() + 1.3, r.pos().getZ() + 0.5);
		double[] c = toCam(cam, at);
		if (c[2] < NEAR) {
			return;
		}
		double[] scr = toScreen(c, tanX, tanY, w, h);
		if (scr[0] < -200 || scr[0] > w + 200 || scr[1] < -80 || scr[1] > h + 80) {
			return;
		}
		String time = format(r.delayTicks());
		String line1 = r.mobName();
		String line2 = time + (r.estimated() ? "  est." : "") + (r.inRange() ? "" : "  out of range");
		int color = r.inRange() ? (r.delayTicks() <= 40 ? (0xFF000000 | cfg.warnColor) : (0xFF000000 | cfg.okColor)) : Ui.C_SUB;
		int tw = Math.max(font.width(line1), font.width(line2));
		int tx = (int) Math.round(scr[0] - tw / 2.0);
		int ty = (int) Math.round(scr[1] - 16);
		int pad = 3;
		int bg = Ui.alpha(Ui.C_PANEL, cfg.panelOpacity);
		int border = Ui.alpha(Ui.C_PANEL_BORDER, cfg.panelOpacity);
		Ui.rrb(g, tx - pad, ty - 2, tw + pad * 2, 22, 3, bg, border);
		g.text(font, line1, tx, ty, 0xFF000000 | cfg.accentColor, false);
		g.text(font, line2, tx, ty + 10, color, false);
	}

	private static void drawSphere(GuiGraphicsExtractor g, Camera cam, BlockPos pos, int range, int color, double unit, double tanX, double tanY, double w, double h) {
		double cx = pos.getX() + 0.5;
		double cy = pos.getY() + 0.5;
		double cz = pos.getZ() + 0.5;
		int faded = (0x88 << 24) | (color & 0xFFFFFF);
		// Horizontal ring at the spawner, plus two vertical meridians.
		ring(g, cam, cx, cy, cz, range, 0, faded, unit, tanX, tanY, w, h);
		ring(g, cam, cx, cy, cz, range, 1, faded, unit, tanX, tanY, w, h);
		ring(g, cam, cx, cy, cz, range, 2, faded, unit, tanX, tanY, w, h);
	}

	/** axis 0 = Y-up circle (horizontal), 1 = around X, 2 = around Z. */
	private static void ring(GuiGraphicsExtractor g, Camera cam, double cx, double cy, double cz, double r, int axis, int color, double unit, double tanX, double tanY, double w, double h) {
		double prevX = 0, prevY = 0, prevZ = 0;
		for (int i = 0; i <= CIRCLE_SEGS; i++) {
			double a = i * (Math.PI * 2 / CIRCLE_SEGS);
			double x, y, z;
			if (axis == 0) {
				x = cx + Math.cos(a) * r;
				y = cy;
				z = cz + Math.sin(a) * r;
			} else if (axis == 1) {
				x = cx;
				y = cy + Math.cos(a) * r;
				z = cz + Math.sin(a) * r;
			} else {
				x = cx + Math.cos(a) * r;
				y = cy + Math.sin(a) * r;
				z = cz;
			}
			if (i > 0) {
				segment(g, cam, new Vec3(prevX, prevY, prevZ), new Vec3(x, y, z), color, unit, tanX, tanY, w, h);
			}
			prevX = x;
			prevY = y;
			prevZ = z;
		}
	}

	private static void segment(GuiGraphicsExtractor g, Camera cam, Vec3 a, Vec3 b, int color, double unit, double tanX, double tanY, double w, double h) {
		double[] ca = toCam(cam, a);
		double[] cb = toCam(cam, b);
		if (ca[2] < NEAR && cb[2] < NEAR) {
			return;
		}
		if (ca[2] < NEAR) {
			ca = clip(ca, cb);
		} else if (cb[2] < NEAR) {
			cb = clip(cb, ca);
		}
		double[] pa = toScreen(ca, tanX, tanY, w, h);
		double[] pb = toScreen(cb, tanX, tanY, w, h);
		if (Math.abs(pa[0]) > 30000 || Math.abs(pb[0]) > 30000) {
			return;
		}
		double dx = pb[0] - pa[0];
		double dy = pb[1] - pa[1];
		double len = Math.hypot(dx, dy);
		if (len < 0.5) {
			return;
		}
		int core = Math.max(1, (int) Math.round(1.4 * unit));
		int left = -(core / 2);
		g.pose().pushMatrix();
		g.pose().translate((float) pa[0], (float) pa[1]);
		g.pose().rotate((float) Math.atan2(-dx, dy));
		g.fill(left, 0, left + core, (int) Math.ceil(len), color);
		g.pose().popMatrix();
	}

	private static double[] clip(double[] behind, double[] front) {
		double t = (NEAR - behind[2]) / (front[2] - behind[2]);
		return new double[] {behind[0] + (front[0] - behind[0]) * t, behind[1] + (front[1] - behind[1]) * t, NEAR};
	}

	private static String format(int ticks) {
		int sec = Math.max(0, ticks) / 20;
		int m = sec / 60;
		int s = sec % 60;
		if (m > 0) {
			return String.format(Locale.ROOT, "%d:%02d", m, s);
		}
		return s + "s";
	}

	private static double[] toCam(Camera cam, Vec3 p) {
		Vec3 cp = cam.position();
		double vx = p.x - cp.x, vy = p.y - cp.y, vz = p.z - cp.z;
		Vector3fc f = cam.forwardVector();
		Vector3fc u = cam.upVector();
		Vector3fc l = cam.leftVector();
		return new double[] {vx * l.x() + vy * l.y() + vz * l.z(), vx * u.x() + vy * u.y() + vz * u.z(), vx * f.x() + vy * f.y() + vz * f.z()};
	}

	private static double[] toScreen(double[] c, double tanX, double tanY, double w, double h) {
		double nx = -c[0] / c[2] / tanX;
		double ny = c[1] / c[2] / tanY;
		return new double[] {(nx * 0.5 + 0.5) * w, (0.5 - ny * 0.5) * h};
	}
}
