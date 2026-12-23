package dev.glchd.weatherforecast.client;

import dev.glchd.weatherforecast.client.ui.Ui;
import dev.glchd.weatherforecast.core.Forecast.State;
import dev.glchd.weatherforecast.core.WfConfig;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** Compact dark weather card in a chosen corner. */
public final class WeatherHud {
	private WeatherHud() {
	}

	public static void render(GuiGraphicsExtractor g) { net.minecraft.client.DeltaTracker delta = g.deltaTracker();
		try {
			draw(g);
		} catch (Exception e) {
			WeatherForecastClient.LOGGER.debug("HUD render failed: {}", e.toString());
		}
	}

	private static void draw(GuiGraphicsExtractor g) {
		WfConfig c = WeatherConfig.get();
		Minecraft mc = Minecraft.getInstance();
		WeatherForecastClient.View v = WeatherForecastClient.VIEW;
		if (!c.enabled || !c.hudEnabled || !v.visible || mc.level == null || mc.gui.hud.isHidden()) {
			return;
		}
		if (v.otherDimension && !c.showInOtherDimensions) {
			return;
		}
		if (!v.otherDimension && !c.showWhenClear && v.state == State.CLEAR && !v.rising && WeatherForecastClient.highlightTicks == 0) {
			return;
		}
		Font font = mc.font;
		List<String> lines = new ArrayList<>();
		lines.add(v.headline);
		if (!c.compact) {
			if (c.showThunder && !v.thunderLine.isEmpty()) {
				lines.add(v.thunderLine);
			}
			if (!v.detail.isEmpty()) {
				lines.add(v.detail);
			}
		}
		int tw = 0;
		for (String s : lines) {
			tw = Math.max(tw, font.width(s));
		}
		int padX = 6, padY = 4;
		int w = tw + padX * 2 + 4;
		int h = lines.size() * 10 + padY * 2 - 1;
		float scale = (float) c.scale;
		int sw = (int) (g.guiWidth() / scale), sh = (int) (g.guiHeight() / scale);
		boolean right = c.corner == 1 || c.corner == 3;
		boolean bottom = c.corner >= 2;
		int x = right ? sw - w - c.offsetX : c.offsetX;
		int y = bottom ? sh - h - c.offsetY : c.offsetY;
		x = Math.max(0, Math.min(x, sw - w));
		y = Math.max(0, Math.min(y, sh - h));
		g.pose().pushMatrix();
		g.pose().scale(scale, scale);
		try {
			boolean hl = WeatherForecastClient.highlightTicks > 0 && c.alertHighlight;
			int border = hl ? 0xFF000000 | WeatherForecastClient.highlightColor : Ui.C_PANEL_BORDER;
			if (hl && (WeatherForecastClient.highlightTicks / 5) % 2 == 0) {
				border = Ui.mix(border, 0xFFFFFFFF, 0.5f);
			}
			Ui.rrb(g, x, y, w, h, 4, Ui.C_PANEL, border);
			g.fill(x + 2, y + 3, x + 4, y + h - 3, 0xFF000000 | v.accent);
			for (int i = 0; i < lines.size(); i++) {
				int col = i == 0 ? 0xFF000000 | v.accent : Ui.C_SUB;
				g.text(font, lines.get(i), x + padX + 4, y + padY + i * 10, col, true);
			}
		} finally {
			g.pose().popMatrix();
		}
	}
}
