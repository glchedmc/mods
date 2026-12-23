package dev.glchd.snowballstats.client;

import dev.glchd.snowballstats.client.ui.HudPanel;
import dev.glchd.snowballstats.client.ui.Ui;
import dev.glchd.snowballstats.core.SnowConfig;
import dev.glchd.snowballstats.core.SnowballStats;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** Compact dark-glass scoreboard in a chosen corner. */
public final class SnowHud {
	private SnowHud() {
	}

	public static void render(GuiGraphicsExtractor g) { net.minecraft.client.DeltaTracker delta = g.deltaTracker();
		try {
			draw(g);
		} catch (Exception e) {
			SnowballFightStatsClient.LOGGER.debug("HUD render failed: {}", e.toString());
		}
	}

	private static void draw(GuiGraphicsExtractor g) {
		SnowConfig c = SnowballFightStatsClient.config();
		Minecraft mc = Minecraft.getInstance();
		if (!c.enabled || !c.hudEnabled || mc.level == null || mc.player == null || mc.gui.hud.isHidden()) {
			return;
		}
		SnowballStats s = Tracker.STATS;
		if (c.hideWhenIdle && s.thrown == 0) {
			return;
		}
		int accent = 0xFF000000 | c.accentRgb();
		List<HudPanel.Line> lines = new ArrayList<>();
		lines.add(HudPanel.Line.title("Snowball Fight"));
		lines.add(HudPanel.Line.of("Thrown  " + s.thrown, Ui.C_TEXT));
		lines.add(HudPanel.Line.of("Hits  " + s.hits + "   Misses  " + s.misses, Ui.C_TEXT));
		lines.add(HudPanel.Line.of("Accuracy  " + s.accuracyText(), accent));
		lines.add(HudPanel.Line.of("Streak  " + s.streak + "   Best  " + s.bestStreak, s.streak >= 3 ? Ui.C_WARN : Ui.C_SUB));
		Font font = mc.font;
		int w = HudPanel.width(font, lines);
		int h = HudPanel.height(font, lines);
		boolean right = c.corner == 1 || c.corner == 3;
		boolean bottom = c.corner >= 2;
		int x = right ? g.guiWidth() - w - 4 : 4;
		int y = bottom ? g.guiHeight() - h - 4 : 4;
		HudPanel.draw(g, font, x, y, lines, accent, 0.92f);
	}
}
