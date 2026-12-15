package dev.glchd.autoominous;

import dev.glchd.autoominous.ui.HudPanel;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.util.Mth;

public final class AutoOminousHud {
	private AutoOminousHud() {
	}

	public static void render(GuiGraphicsExtractor g) { net.minecraft.client.DeltaTracker delta = g.deltaTracker();
		AutoOminousConfig cfg = AutoOminousConfig.get();
		Minecraft mc = Minecraft.getInstance();
		if (!cfg.enabled || cfg.hudMode == 0 || mc.level == null || mc.player == null || mc.gui.screen() != null || mc.gui.hud.isHidden()) {
			return;
		}
		Font font = mc.font;
		List<HudPanel.Line> lines = new ArrayList<>();
		lines.add(HudPanel.Line.title("Auto Ominous Bottle"));
		boolean bad = AutoOminousMod.outOfBottles || !AutoOminousMod.haltedReason.isEmpty();
		int color = bad ? 0xFFFF7070 : AutoOminousMod.pendingTicks >= 0 || AutoOminousMod.busy() ? 0xFFFFE08A : 0xFFB0B0C4;
		lines.add(HudPanel.Line.of(AutoOminousMod.status(), color));
		lines.add(HudPanel.Line.of("Raids " + AutoOminousMod.raidsFinished + "   Bottles " + AutoOminousMod.bottlesLeft, 0xFFB0B0C4));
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
