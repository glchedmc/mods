package dev.glchd.falldamage;

import dev.glchd.falldamage.ui.HudPanel;
import dev.glchd.falldamage.ui.Ui;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;

/** Crosshair / HUD panel showing predicted fall damage. */
public final class FallDamageHud {
	private FallDamageHud() {
	}

	public static void render(GuiGraphicsExtractor g) { net.minecraft.client.DeltaTracker delta = g.deltaTracker();
		FallDamageConfig cfg = FallDamageConfig.get();
		Minecraft mc = Minecraft.getInstance();
		if (!cfg.enabled || !cfg.hudEnabled || mc.level == null || mc.player == null || mc.gui.screen() != null) {
			return;
		}
		if (mc.gui.hud.isHidden()) {
			return;
		}
		LocalPlayer player = mc.player;
		Level level = mc.level;
		FallCalculator.Prediction ground = FallCalculator.toGround(player, level);
		FallCalculator.Prediction look = cfg.showLookTarget ? FallCalculator.toLook(player, level, mc.hitResult) : null;
		if (ground == null && look == null) {
			return;
		}
		if (!cfg.showSafe && isSafe(ground) && isSafe(look)) {
			return;
		}
		Font font = mc.font;
		List<HudPanel.Line> lines = new ArrayList<>();
		lines.add(HudPanel.Line.title("Fall damage"));
		if (ground != null) {
			lines.add(HudPanel.Line.of(format("Ground", ground), color(cfg, ground, player)));
		} else {
			lines.add(HudPanel.Line.of("Ground  no floor in range", Ui.C_SUB));
		}
		if (look != null) {
			lines.add(HudPanel.Line.of(format("Look", look), color(cfg, look, player)));
		}
		int sw = g.guiWidth();
		int sh = g.guiHeight();
		int w = HudPanel.width(font, lines);
		int h = HudPanel.height(font, lines);
		int x, y;
		if (cfg.crosshairEnabled) {
			x = sw / 2 + cfg.panelOffsetX;
			y = sh / 2 + cfg.panelOffsetY;
		} else {
			x = 8 + cfg.panelOffsetX;
			y = 8 + cfg.panelOffsetY;
		}
		x = Math.clamp(x, 2, Math.max(2, sw - w - 2));
		y = Math.clamp(y, 2, Math.max(2, sh - h - 2));
		HudPanel.draw(g, font, x, y, lines, 0xFF000000 | cfg.accentColor, cfg.panelOpacity);
	}

	private static boolean isSafe(FallCalculator.Prediction p) {
		return p == null || p.hearts() <= 0;
	}

	private static String format(String label, FallCalculator.Prediction p) {
		if (p.immune() && p.hearts() <= 0) {
			return label + "  0  (" + p.landing() + ")";
		}
		String hearts = p.hearts() <= 0 ? "0" : formatHearts(p.hearts());
		String text = label + "  " + hearts + "  (" + p.landing() + ", " + formatBlocks(p.fallBlocks()) + ")";
		if (p.lethal()) {
			text += "  LETHAL";
		}
		return text;
	}

	private static String formatHearts(float hearts) {
		if (hearts >= 10) {
			return String.format("%.0f hearts", hearts);
		}
		if (Math.abs(hearts - Math.round(hearts)) < 0.05f) {
			int n = Math.round(hearts);
			return n == 1 ? "1 heart" : n + " hearts";
		}
		return String.format("%.1f hearts", hearts);
	}

	private static String formatBlocks(double blocks) {
		if (blocks < 10) {
			return String.format("%.1f m", blocks);
		}
		return String.format("%.0f m", blocks);
	}

	private static int color(FallDamageConfig cfg, FallCalculator.Prediction p, LocalPlayer player) {
		if (p.lethal()) {
			return 0xFF000000 | cfg.lethalColor;
		}
		if (p.hearts() <= 0) {
			return 0xFF000000 | cfg.safeColor;
		}
		float max = Math.max(1.0F, (player.getHealth() + player.getAbsorptionAmount()) / 2.0F);
		float t = Math.clamp(p.hearts() / max, 0.0F, 1.0F);
		int a = cfg.safeColor;
		int b = t < 0.5F ? cfg.warnColor : cfg.lethalColor;
		float u = t < 0.5F ? t * 2.0F : (t - 0.5F) * 2.0F;
		if (t >= 0.5F) {
			a = cfg.warnColor;
		}
		return 0xFF000000 | lerp(a, b, u);
	}

	private static int lerp(int a, int b, float t) {
		int ar = (a >> 16) & 0xFF, ag = (a >> 8) & 0xFF, ab = a & 0xFF;
		int br = (b >> 16) & 0xFF, bg = (b >> 8) & 0xFF, bb = b & 0xFF;
		int r = (int) (ar + (br - ar) * t);
		int g = (int) (ag + (bg - ag) * t);
		int bl = (int) (ab + (bb - ab) * t);
		return (r << 16) | (g << 8) | bl;
	}
}
