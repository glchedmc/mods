package dev.glchd.xppulse;

import dev.glchd.xppulse.ui.HudPanel;
import dev.glchd.xppulse.ui.Ui;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;

public final class XpPulseHud {
	private XpPulseHud() {
	}

	public static void render(GuiGraphicsExtractor g) { net.minecraft.client.DeltaTracker delta = g.deltaTracker();
		XpPulseConfig cfg = XpPulseConfig.get();
		Minecraft mc = Minecraft.getInstance();
		if (!cfg.enabled || mc.level == null || mc.player == null || mc.gui.screen() != null || mc.gui.hud.isHidden()) {
			return;
		}
		if (cfg.showOnlyWhileGaining && !XpPulseTracker.isGaining(cfg.hideAfterSeconds)) {
			return;
		}
		if (mc.gameMode != null && !mc.gameMode.hasExperience()) {
			return;
		}
		LocalPlayer player = mc.player;
		Font font = mc.font;
		List<HudPanel.Line> lines = new ArrayList<>();
		lines.add(HudPanel.Line.title("XP Rate Tracker"));

		double perMin = XpPulseTracker.xpPerMinute();
		double perHour = XpPulseTracker.xpPerHour();
		boolean gaining = XpPulseTracker.isGaining(cfg.hideAfterSeconds);
		int rateColor = gaining && perMin > 0 ? (0xFF000000 | cfg.goodColor) : Ui.C_SUB;

		if (cfg.showRate) {
			lines.add(HudPanel.Line.of(
				"Rate  " + XpPulseTracker.formatXp(perMin) + " /min   " + XpPulseTracker.formatXp(perHour) + " /hr",
				rateColor
			));
		}
		if (cfg.showSession) {
			lines.add(HudPanel.Line.of("Session  " + XpPulseTracker.formatXp(XpPulseTracker.sessionTotal()) + " XP", Ui.C_TEXT));
		}
		if (cfg.showProgress) {
			int needed = Math.max(1, player.getXpNeededForNextLevel());
			int into = Math.round(Math.max(0f, Math.min(1f, player.experienceProgress)) * needed);
			int pct = Math.round(Math.max(0f, Math.min(1f, player.experienceProgress)) * 100);
			lines.add(HudPanel.Line.of(
				String.format(Locale.ROOT, "Level  %d  %d/%d  (%d%%)", player.experienceLevel, into, needed, pct),
				Ui.C_TEXT
			));
		}
		if (cfg.showEta) {
			int nextLeft = XpPulseTracker.remainingToNextLevel(player);
			String next = XpPulseTracker.formatEta(nextLeft, perMin);
			lines.add(HudPanel.Line.of("Next level  " + next, etaColor(next, cfg)));
			int target = cfg.targetLevel;
			if (target > player.experienceLevel) {
				int targetLeft = XpPulseTracker.remainingToTarget(player, target);
				String t = XpPulseTracker.formatEta(targetLeft, perMin);
				lines.add(HudPanel.Line.of("To level " + target + "  " + t, etaColor(t, cfg)));
			} else {
				lines.add(HudPanel.Line.of("To level " + target + "  done", 0xFF000000 | cfg.goodColor));
			}
		}

		int w = HudPanel.width(font, lines);
		int h = HudPanel.height(font, lines);
		int x = Math.clamp(cfg.hudX, 2, Math.max(2, g.guiWidth() - w - 2));
		int y = Math.clamp(cfg.hudY, 2, Math.max(2, g.guiHeight() - h - 2));
		HudPanel.draw(g, font, x, y, lines, 0xFF000000 | cfg.accentColor, cfg.hudOpacity);
	}

	private static int etaColor(String eta, XpPulseConfig cfg) {
		if ("done".equals(eta)) {
			return 0xFF000000 | cfg.goodColor;
		}
		if ("—".equals(eta)) {
			return Ui.C_SUB;
		}
		return Ui.C_TEXT;
	}
}
