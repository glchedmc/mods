package dev.glchd.redstonesignal;

import dev.glchd.redstonesignal.ui.HudPanel;
import dev.glchd.redstonesignal.ui.Ui;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3fc;

public final class SignalHud {
	private static final double NEAR = 0.05;

	private SignalHud() {
	}

	public static void render(GuiGraphicsExtractor g) { net.minecraft.client.DeltaTracker delta = g.deltaTracker();
		SignalConfig cfg = SignalConfig.get();
		Minecraft mc = Minecraft.getInstance();
		if (!cfg.enabled || mc.level == null || mc.player == null || mc.gui.screen() != null || mc.gui.hud.isHidden()) {
			return;
		}
		BlockPos looked = lookedAt(mc);
		if (cfg.showNearbyDust) {
			drawNearbyDust(g, mc, cfg, looked);
		}
		if (cfg.hudEnabled && looked != null) {
			drawCard(g, mc, cfg, looked);
		}
	}

	private static BlockPos lookedAt(Minecraft mc) {
		HitResult hit = mc.hitResult;
		if (hit instanceof BlockHitResult block && hit.getType() != HitResult.Type.MISS) {
			return block.getBlockPos();
		}
		return null;
	}

	private static void drawCard(GuiGraphicsExtractor g, Minecraft mc, SignalConfig cfg, BlockPos pos) {
		SignalInspect.Info info = SignalInspect.inspect(mc.level, pos, cfg);
		if (info == null) {
			return;
		}
		Font font = mc.font;
		List<HudPanel.Line> lines = new ArrayList<>();
		lines.add(HudPanel.Line.title(info.title()));
		for (SignalInspect.Line line : info.lines()) {
			int color = line.powerForColor() >= 0 ? (0xFF000000 | cfg.colorForPower(line.powerForColor())) : Ui.C_TEXT;
			lines.add(HudPanel.Line.of(line.text(), color));
		}
		int sw = g.guiWidth();
		int sh = g.guiHeight();
		int w = HudPanel.width(font, lines);
		int h = HudPanel.height(font, lines);
		int x = Math.clamp(sw / 2 + cfg.panelOffsetX, 2, Math.max(2, sw - w - 2));
		int y = Math.clamp(sh / 2 + cfg.panelOffsetY, 2, Math.max(2, sh - h - 2));
		HudPanel.draw(g, font, x, y, lines, 0xFF000000 | cfg.accentColor, cfg.panelOpacity);
	}

	private static void drawNearbyDust(GuiGraphicsExtractor g, Minecraft mc, SignalConfig cfg, BlockPos looked) {
		Level level = mc.level;
		Camera cam = mc.gameRenderer.mainCamera();
		double s = mc.getWindow().getGuiScale();
		double w = g.guiWidth() * s;
		double h = g.guiHeight() * s;
		double tanY = Math.tan(Math.toRadians(cam.getFov()) / 2.0);
		double tanX = tanY * w / h;
		Font font = mc.font;
		int range = cfg.radius;
		BlockPos origin = BlockPos.containing(cam.position());
		g.pose().pushMatrix();
		g.pose().scale((float) (1.0 / s), (float) (1.0 / s));
		try {
			BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
			for (int dx = -range; dx <= range; dx++) {
				for (int dy = -range; dy <= range; dy++) {
					for (int dz = -range; dz <= range; dz++) {
						cursor.set(origin.getX() + dx, origin.getY() + dy, origin.getZ() + dz);
						if (!level.isLoaded(cursor)) {
							continue;
						}
						BlockState state = level.getBlockState(cursor);
						if (!SignalInspect.isDust(state)) {
							continue;
						}
						int power = SignalInspect.dustPower(state);
						if (power == 0 && !cfg.showZeroDust) {
							continue;
						}
						double px = cursor.getX() + 0.5;
						double py = cursor.getY() + 0.15;
						double pz = cursor.getZ() + 0.5;
						if (cam.position().distanceToSqr(px, py, pz) > (double) range * range) {
							continue;
						}
						double[] camP = toCam(cam, new Vec3(px, py, pz));
						if (camP[2] < NEAR) {
							continue;
						}
						double[] scr = toScreen(camP, tanX, tanY, w, h);
						if (scr[0] < -40 || scr[0] > w + 40 || scr[1] < -40 || scr[1] > h + 40) {
							continue;
						}
						String label = Integer.toString(power);
						int tw = font.width(label);
						int tx = (int) Math.round(scr[0] - tw / 2.0);
						int ty = (int) Math.round(scr[1] - 5);
						boolean focus = looked != null && looked.equals(cursor);
						int pad = focus ? 4 : 3;
						int bg = Ui.alpha(Ui.C_PANEL, cfg.labelOpacity);
						int border = Ui.alpha(focus ? (0xFF000000 | cfg.accentColor) : Ui.C_PANEL_BORDER, cfg.labelOpacity);
						int color = 0xFF000000 | cfg.colorForPower(power);
						Ui.rrb(g, tx - pad, ty - 2, tw + pad * 2, focus ? 13 : 12, 3, bg, border);
						g.text(font, label, tx, ty, color, false);
					}
				}
			}
		} finally {
			g.pose().popMatrix();
		}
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
