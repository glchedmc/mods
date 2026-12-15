package dev.glchd.refillrush;

import dev.glchd.refillrush.ui.HudPanel;
import java.util.List;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.util.Mth;

public final class RefillRushHud {
	private static final int SHOW_TICKS = 40;
	private static String lastName = "";
	private static long hideAtMs;

	private RefillRushHud() {
	}

	public static void show(String name) {
		lastName = name;
		hideAtMs = System.currentTimeMillis() + SHOW_TICKS * 50L;
	}

	public static void render(GuiGraphicsExtractor g) { net.minecraft.client.DeltaTracker delta = g.deltaTracker();
		RefillRushConfig cfg = RefillRushConfig.get();
		Minecraft mc = Minecraft.getInstance();
		if (!cfg.enabled || !cfg.showHud || mc.level == null || mc.player == null || mc.gui.screen() != null || mc.gui.hud.isHidden()) {
			return;
		}
		long now = System.currentTimeMillis();
		if (now >= hideAtMs || lastName.isEmpty()) {
			return;
		}
		float fade = Math.clamp((hideAtMs - now) / 400f, 0f, 1f);
		float size = cfg.hudSize;
		Font font = mc.font;
		List<HudPanel.Line> lines = List.of(
			HudPanel.Line.title("Hotbar Refill"),
			new HudPanel.Line(lastName, 0xFFFFFFFF, false)
		);
		int w = Math.round(HudPanel.width(font, lines) * size);
		int h = Math.round(HudPanel.height(font, lines) * size);
		int x = Math.clamp(cfg.hudX, 2, Math.max(2, g.guiWidth() - w - 2));
		int y = Math.clamp(cfg.hudY, 2, Math.max(2, g.guiHeight() - h - 2));
		float opacity = 0.35f + 0.65f * fade;
		g.pose().pushMatrix();
		g.pose().translate(x, y);
		g.pose().scale(size, size);
		HudPanel.draw(g, font, 0, 0, lines, 0xFF000000 | cfg.hudColor, opacity);
		g.pose().popMatrix();
	}
}
