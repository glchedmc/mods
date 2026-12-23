package dev.glchd.holidaymusic.client;

import dev.glchd.holidaymusic.client.ui.Ui;
import dev.glchd.holidaymusic.core.MusicConfig;
import dev.glchd.holidaymusic.core.MusicSequencer;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** Compact dark-glass "Now Playing" badge in a chosen corner. */
public final class HolidayMusicHud {
	private HolidayMusicHud() {
	}

	public static void render(GuiGraphicsExtractor g) { net.minecraft.client.DeltaTracker delta = g.deltaTracker();
		try {
			draw(g);
		} catch (Exception e) {
			HolidayMusicClient.LOGGER.debug("HUD render failed: {}", e.toString());
		}
	}

	private static void draw(GuiGraphicsExtractor g) {
		MusicConfig c = MusicConfigStore.get();
		Minecraft mc = Minecraft.getInstance();
		if (!c.enabled || !c.hud || mc.level == null || mc.gui.hud.isHidden()) {
			return;
		}
		MusicSequencer s = MusicPlayer.seq();
		if (s.state() == MusicSequencer.State.STOPPED) {
			return;
		}
		boolean playing = s.isPlaying();
		Font font = mc.font;
		String title = (playing ? "\u266B " : "II ") + (s.track() + 1) + ". " + s.song().title();
		String sub = (playing ? "Now Playing" : "Paused") + "  " + s.mode().label;
		int bars = 5, barW = 3, gap = 2;
		int barsW = bars * barW + (bars - 1) * gap;
		int tw = Math.max(font.width(title), font.width(sub) + barsW + 6);
		int padX = 7, padY = 4;
		int w = tw + padX * 2 + 4;
		int h = 22 + padY * 2;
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
			g.text(font, title, x + padX + 4, y + padY, 0xFFFFFFFF, true);
			int sy = y + padY + 12;
			g.text(font, sub, x + padX + 4, sy, Ui.C_SUB, true);
			// mini animated note bars
			double t = System.nanoTime() / 1.0e9;
			int bx = x + w - padX - barsW;
			int base = sy + 8;
			for (int i = 0; i < bars; i++) {
				double a = playing ? 0.5 + 0.5 * Math.sin(t * (5 + i * 1.7) + i * 1.1) : 0.15;
				int bh = 2 + (int) Math.round(a * 6);
				g.fill(bx + i * (barW + gap), base - bh, bx + i * (barW + gap) + barW, base, playing ? accent : Ui.C_OFF);
			}
			// progress line along the bottom
			int pw = (int) Math.round((w - 6) * s.progress());
			g.fill(x + 3, y + h - 3, x + 3 + pw, y + h - 2, accent);
		} finally {
			g.pose().popMatrix();
		}
	}
}
