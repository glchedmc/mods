package dev.glchd.holiday.client;

import dev.glchd.holiday.client.ui.Ui;
import dev.glchd.holiday.core.Countdown;
import dev.glchd.holiday.core.HolidayConfig;
import java.time.LocalDateTime;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** Dark-glass festive countdown card in a chosen corner. */
public final class HolidayHud {
	private HolidayHud() {
	}

	public static void render(GuiGraphicsExtractor g) { net.minecraft.client.DeltaTracker delta = g.deltaTracker();
		try {
			draw(g);
		} catch (Exception e) {
			HolidayClient.LOGGER.debug("HUD render failed: {}", e.toString());
		}
	}

	static String text() {
		return Countdown.of(LocalDateTime.now()).text();
	}

	private static void draw(GuiGraphicsExtractor g) {
		HolidayConfig c = HolidayConfigStore.get();
		Minecraft mc = Minecraft.getInstance();
		if (!c.enabled || !c.hud || mc.level == null || mc.gui.hud.isHidden()) {
			return;
		}
		Font font = mc.font;
		String title = "Holidays";
		String line = text();
		int tw = Math.max(font.width(line), font.width(title));
		int padX = 7, padY = 4;
		int w = tw + padX * 2 + 4;
		int h = 24 + padY * 2 - 2;
		float scale = (float) c.hudScale;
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
			int accent = 0xFF000000 | c.hudAccent;
			Ui.rrb(g, x, y, w, h, 4, Ui.C_PANEL, Ui.mix(Ui.C_PANEL_BORDER, accent, 0.45f));
			g.fill(x + 2, y + 3, x + 4, y + h - 3, accent);
			int[] dots = {0xFFFF3B3B, 0xFF2FBF5A, 0xFFFFD24A, 0xFF7FD4FF};
			double t = System.nanoTime() / 1.0e9;
			for (int i = 0, dx = x + 8; dx < x + w - 5; i++, dx += 7) {
				float twk = 0.55f + 0.45f * (float) Math.sin(t * 3 + i * 1.3);
				g.fill(dx, y + 1, dx + 2, y + 3, Ui.alpha(dots[i % dots.length], twk));
			}
			g.text(font, title, x + padX + 4, y + padY + 2, Ui.C_SUB, true);
			g.text(font, line, x + padX + 4, y + padY + 13, 0xFFFFFFFF, true);
		} finally {
			g.pose().popMatrix();
		}
	}
}
