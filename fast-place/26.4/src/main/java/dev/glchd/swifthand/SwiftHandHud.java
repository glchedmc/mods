package dev.glchd.swifthand;

import dev.glchd.swifthand.ui.HudPanel;
import java.util.List;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.util.Mth;

public final class SwiftHandHud {
	private SwiftHandHud() {
	}

	public static void render(GuiGraphicsExtractor g) { net.minecraft.client.DeltaTracker delta = g.deltaTracker();
		SwiftHandConfig cfg = SwiftHandConfig.get();
		Minecraft mc = Minecraft.getInstance();
		if (!cfg.enabled || !cfg.showHud || mc.level == null || mc.player == null || mc.gui.screen() != null || mc.gui.hud.isHidden()) {
			return;
		}
		Font font = mc.font;
		List<HudPanel.Line> lines = List.of(HudPanel.Line.title("Fast Place"));
		int w = HudPanel.width(font, lines);
		int h = HudPanel.height(font, lines);
		int x = Math.clamp(cfg.hudX, 2, Math.max(2, g.guiWidth() - w - 2));
		int y = Math.clamp(cfg.hudY, 2, Math.max(2, g.guiHeight() - h - 2));
		HudPanel.draw(g, font, x, y, lines, 0xFF000000 | cfg.hudColor, cfg.hudOpacity);
	}
}
