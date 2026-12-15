package dev.glchd.steedscope;

import dev.glchd.steedscope.ui.Ui;
import java.util.Locale;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.equine.AbstractHorse;

/** Small speed/jump tags above nearby mounts, drawn on the HUD layer. Off by default. */
public final class SteedLabels {
	private SteedLabels() {
	}

	public static void render(GuiGraphicsExtractor g) { net.minecraft.client.DeltaTracker delta = g.deltaTracker();
		SteedScopeConfig cfg = SteedScopeConfig.get();
		Minecraft mc = Minecraft.getInstance();
		LocalPlayer self = mc.player;
		ClientLevel level = mc.level;
		if (!cfg.enabled || !cfg.floatingLabels || self == null || level == null || mc.gui.screen() != null || mc.gui.hud.isHidden()) {
			return;
		}
		if (!SteedView.begin(mc)) {
			return;
		}

		int gw = g.guiWidth();
		int gh = g.guiHeight();
		double toGuiX = gw / SteedView.width;
		double toGuiY = gh / SteedView.height;
		double r2 = cfg.labelRange * cfg.labelRange;
		Font font = mc.font;
		Entity cameraEntity = mc.getCameraEntity();

		for (Entity e : level.entitiesForRendering()) {
			if (!(e instanceof AbstractHorse horse) || !horse.isAlive() || e == cameraEntity) {
				continue;
			}
			if (self.distanceToSqr(e) > r2) {
				continue;
			}
			float pt = SteedView.partialTick(mc, delta, e);
			double x = Mth.lerp(pt, e.xOld, e.getX());
			double y = Mth.lerp(pt, e.yOld, e.getY());
			double z = Mth.lerp(pt, e.zOld, e.getZ());
			if (!SteedView.project(x, y + e.getBbHeight() + 0.35, z)) {
				continue;
			}
			double px = SteedView.sx * toGuiX;
			double py = SteedView.sy * toGuiY;
			if (px < -80 || px > gw + 80 || py < -40 || py > gh + 40) {
				continue;
			}

			String text = labelText(horse, cfg);
			int color = labelColor(horse);
			int tw = font.width(text);
			int w = tw + 8;
			int h = 12;
			float scale = (float) Math.clamp(cfg.scale * (1.0 - (Math.sqrt(self.distanceToSqr(e)) - 6.0) / 90.0), 0.6, 1.15);
			int left = (int) Math.round(px - (w * scale) / 2.0);
			int top = (int) Math.round(py - h * scale - 2);

			g.pose().pushMatrix();
			g.pose().translate((float) left, (float) top);
			g.pose().scale(scale, scale);
			Ui.rrb(g, 0, 0, w, h, 3, Ui.alpha(Ui.C_PANEL, 0.88f), Ui.alpha(Ui.C_PANEL_BORDER, 0.88f));
			g.fill(1, 1, w - 1, 2, 0xFF000000 | cfg.accentColor);
			g.text(font, text, 4, 3, color, false);
			g.pose().popMatrix();
		}
	}

	private static String labelText(AbstractHorse horse, SteedScopeConfig cfg) {
		String speed;
		String jump;
		if (SteedStats.hasSpeed(horse)) {
			double s = SteedStats.movementSpeed(horse);
			speed = cfg.unitsBlocksPerSec ? String.format(Locale.ROOT, "%.1f b/s", SteedStats.blocksPerSec(s)) : String.format(Locale.ROOT, "spd %.3f", s);
		} else {
			speed = "spd ?";
		}
		if (SteedStats.hasJump(horse)) {
			jump = String.format(Locale.ROOT, "%.1f jmp", SteedStats.jumpHeight(horse));
		} else {
			jump = "jmp ?";
		}
		return speed + "  ·  " + jump;
	}

	private static int labelColor(AbstractHorse horse) {
		double overall = SteedStats.overallQuality(horse);
		if (Double.isNaN(overall)) {
			return Ui.C_TEXT;
		}
		return SteedStats.qualityColor(overall);
	}
}
