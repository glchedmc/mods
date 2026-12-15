package dev.glchd.portallinker;

import dev.glchd.portallinker.ui.HudPanel;
import dev.glchd.portallinker.ui.Ui;
import java.util.ArrayList;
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

public final class PortalHud {
	private static final double NEAR = 0.05;

	private PortalHud() {
	}

	public static void render(GuiGraphicsExtractor g) { net.minecraft.client.DeltaTracker delta = g.deltaTracker();
		PortalConfig cfg = PortalConfig.get();
		Minecraft mc = Minecraft.getInstance();
		if (!cfg.enabled || mc.level == null || mc.player == null || mc.gui.hud.isHidden()) {
			return;
		}
		if (mc.gui.screen() != null) {
			return;
		}
		BlockPos here = mc.player.blockPosition();
		// Prefer a portal we are looking at / standing in; otherwise use the player's feet.
		BlockPos source = PortalMod.findPortal(mc.level, here, 8);
		if (source == null) {
			source = here;
		}
		PortalMod.Linked link = PortalMod.linkFor(mc.level, source);
		if (link == null) {
			return;
		}
		PortalConfig.SeenPortal remembered = cfg.findNear(link.dimension(), link.x(), link.z(), cfg.recallRadius);
		int tx = remembered != null ? remembered.x : link.x();
		int ty = remembered != null ? remembered.y : link.y();
		int tz = remembered != null ? remembered.z : link.z();
		// The waypoint is in the *other* dimension. We can only draw it when we are already there,
		// or we project the *current* dimension equivalent of the remembered portal.
		// When we are still on this side, aim at the portal we would walk into (source) if we have one,
		// and show the far-side coordinates in the HUD.
		boolean thisSide = mc.level.dimension().identifier().toString().equals(link.dimension());
		if (cfg.hudEnabled) {
			drawPanel(g, mc, cfg, source, link, remembered);
		}
		if (cfg.waypointEnabled) {
			Vec3 target;
			if (thisSide) {
				target = new Vec3(tx + 0.5, ty + 1.0, tz + 0.5);
			} else if (source != here) {
				target = new Vec3(source.getX() + 0.5, source.getY() + 1.0, source.getZ() + 0.5);
			} else {
				// No nearby portal: still point toward the XZ we'd need to travel on this side to match the link.
				// (The actual portal is in the other dimension.)
				target = null;
			}
			if (target != null) {
				drawWaypoint(g, mc, delta, cfg, target);
			}
		}
	}

	private static void drawPanel(GuiGraphicsExtractor g, Minecraft mc, PortalConfig cfg, BlockPos source, PortalMod.Linked link, PortalConfig.SeenPortal remembered) {
		Font font = mc.font;
		List<HudPanel.Line> lines = new ArrayList<>();
		lines.add(HudPanel.Line.title("Portal Coordinates"));
		lines.add(HudPanel.Line.of("Here  " + source.getX() + "  " + source.getY() + "  " + source.getZ(), Ui.C_TEXT));
		String dest = String.format(Locale.ROOT, "%s  %d  %d  %d", link.dimensionLabel(), link.x(), link.y(), link.z());
		lines.add(HudPanel.Line.of(dest, 0xFF000000 | cfg.accentColor));
		if (remembered != null) {
			int dx = remembered.x - link.x();
			int dz = remembered.z - link.z();
			int dist = (int) Math.round(Math.hypot(dx, dz));
			lines.add(HudPanel.Line.of("Seen portal  " + remembered.x + "  " + remembered.y + "  " + remembered.z + (dist > 0 ? "  (" + dist + " m off)" : ""), Ui.C_GOOD));
		} else {
			lines.add(HudPanel.Line.of("No remembered portal on that side yet", Ui.C_SUB));
		}
		HudPanel.draw(g, font, cfg.hudX, cfg.hudY, lines, 0xFF000000 | cfg.accentColor, cfg.hudOpacity);
	}

	private static void drawWaypoint(GuiGraphicsExtractor g, Minecraft mc, DeltaTracker delta, PortalConfig cfg, Vec3 target) {
		Camera cam = mc.gameRenderer.mainCamera();
		double s = mc.getWindow().getGuiScale();
		double w = g.guiWidth() * s;
		double h = g.guiHeight() * s;
		double tanY = Math.tan(Math.toRadians(cam.getFov()) / 2.0);
		double tanX = tanY * w / h;
		double unit = s / 2.0;
		double[] c = toCam(cam, target);
		double sx = w / 2.0;
		double sy = h / 2.0;
		double ex;
		double ey;
		if (c[2] >= NEAR) {
			double[] p = toScreen(c, tanX, tanY, w, h);
			ex = p[0];
			ey = p[1];
		} else {
			double dx = -c[0];
			double dy = -c[1];
			double n = Math.hypot(dx, dy);
			if (n < 1e-6) {
				dx = 0;
				dy = 1;
				n = 1;
			}
			ex = sx + dx / n * (w + h);
			ey = sy + dy / n * (w + h);
		}
		double len = Math.hypot(ex - sx, ey - sy);
		if (len < 1) {
			return;
		}
		double gap = Math.min(len * 0.5, 8 * unit);
		sx += (ex - sx) / len * gap;
		sy += (ey - sy) / len * gap;
		int color = 0xFF000000 | cfg.waypointColor;
		int fade = (0x66 << 24) | (cfg.waypointColor & 0xFFFFFF);
		g.pose().pushMatrix();
		g.pose().scale((float) (1.0 / s), (float) (1.0 / s));
		line(g, sx, sy, ex, ey, 2 * unit, fade, color);
		// Arrow head
		double ang = Math.atan2(ey - sy, ex - sx);
		double ah = 8 * unit;
		double a1 = ang + Math.PI * 0.8;
		double a2 = ang - Math.PI * 0.8;
		line(g, ex, ey, ex + Math.cos(a1) * ah, ey + Math.sin(a1) * ah, 2 * unit, color, color);
		line(g, ex, ey, ex + Math.cos(a2) * ah, ey + Math.sin(a2) * ah, 2 * unit, color, color);
		g.pose().popMatrix();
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

	private static void line(GuiGraphicsExtractor g, double x0, double y0, double x1, double y1, double width, int ca, int cb) {
		double dx = x1 - x0;
		double dy = y1 - y0;
		double len = Math.hypot(dx, dy);
		if (len < 0.5 || Double.isNaN(len)) {
			return;
		}
		int core = Math.max(1, (int) Math.round(width));
		int left = -(core / 2);
		int right = left + core;
		int ilen = (int) Math.ceil(len);
		g.pose().pushMatrix();
		g.pose().translate((float) x0, (float) y0);
		g.pose().rotate((float) Math.atan2(-dx, dy));
		g.fillGradient(left, 0, right, ilen, ca, cb);
		g.pose().popMatrix();
	}
}
