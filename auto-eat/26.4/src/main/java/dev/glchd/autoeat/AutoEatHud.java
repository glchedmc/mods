package dev.glchd.autoeat;

import dev.glchd.autoeat.ui.HudPanel;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.util.Mth;

public final class AutoEatHud {
	private AutoEatHud() {
	}

	public static void render(GuiGraphicsExtractor g) { net.minecraft.client.DeltaTracker delta = g.deltaTracker();
		AutoEatConfig cfg = AutoEatConfig.get();
		Minecraft mc = Minecraft.getInstance();
		if (!cfg.enabled || cfg.hudMode == 0 || mc.level == null || mc.player == null || mc.gui.screen() != null || mc.gui.hud.isHidden()) {
			return;
		}
		long now = System.currentTimeMillis();
		boolean recent = now < AutoEatMod.hudUntilMs && !AutoEatMod.hudLine.isEmpty();
		String reason = AutoEatMod.idleReason;
		boolean attention = reason.startsWith("paused") || reason.equals("no food");
		if (cfg.hudMode == 1 && !recent && !attention) {
			return;
		}
		Font font = mc.font;
		List<HudPanel.Line> lines = new ArrayList<>();
		lines.add(HudPanel.Line.title("Auto Eat"));
		int food = mc.player.getFoodData().getFoodLevel();
		if (recent) {
			lines.add(new HudPanel.Line(AutoEatMod.hudLine, AutoEatMod.hudLineColor, false));
		} else if (attention) {
			lines.add(new HudPanel.Line(reason.equals("no food") ? "Hungry, but no food" : "Waiting (" + reason.substring(8) + ")", 0xFFFFB454, false));
		} else {
			lines.add(new HudPanel.Line("Ready, eats at " + cfg.hungerDrumsticks + "/10", 0xFFB0B0C4, false));
		}
		if (cfg.hudMode == 2) {
			lines.add(new HudPanel.Line("Hunger " + food / 2 + (food % 2 == 1 ? ".5" : "") + "/10", 0xFFB0B0C4, false));
		}
		float size = cfg.hudSize;
		int w = Math.round(HudPanel.width(font, lines) * size);
		int h = Math.round(HudPanel.height(font, lines) * size);
		int x = Math.clamp(cfg.hudX, 2, Math.max(2, g.guiWidth() - w - 2));
		int y = Math.clamp(cfg.hudY, 2, Math.max(2, g.guiHeight() - h - 2));
		g.pose().pushMatrix();
		g.pose().translate(x, y);
		g.pose().scale(size, size);
		HudPanel.draw(g, font, 0, 0, lines, 0xFF000000 | cfg.hudColor, 1.0f);
		g.pose().popMatrix();
	}
}
