package dev.glchd.structureprinter.client.ui;

import java.util.List;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** In-game HUD panel in the Entity ESP style: dark rounded card, thin border, accent bar on the left. */
public final class HudPanel {
	private HudPanel() {
	}

	/** One line of text; title lines are drawn white with a divider under them. */
	public record Line(String text, int color, boolean title) {
		public static Line title(String t) {
			return new Line(t, Ui.C_TEXT, true);
		}

		public static Line of(String t, int color) {
			return new Line(t, color, false);
		}
	}

	public static int width(Font font, List<Line> lines) {
		int w = 0;
		for (Line l : lines) {
			w = Math.max(w, font.width(l.text()));
		}
		return w + 15;
	}

	public static int height(Font font, List<Line> lines) {
		int h = 8;
		for (Line l : lines) {
			h += l.title() ? 13 : 10;
		}
		return h - 1;
	}

	/** Draws the panel with its top-left at x, y. opacity 0..1 scales the background. */
	public static void draw(GuiGraphicsExtractor g, Font font, int x, int y, List<Line> lines, int accent, float opacity) {
		int w = width(font, lines);
		int h = height(font, lines);
		int bg = Ui.alpha(Ui.C_PANEL, opacity);
		int border = Ui.alpha(Ui.C_PANEL_BORDER, opacity);
		Ui.rrb(g, x, y, w, h, 4, bg, border);
		Ui.rr(g, x + 3, y + 4, 2, h - 8, 1, accent);
		int ty = y + 4;
		for (Line l : lines) {
			g.text(font, l.text(), x + 9, ty, l.color(), false);
			if (l.title()) {
				g.fill(x + 9, ty + 10, x + w - 4, ty + 11, Ui.alpha(0xFF2E2E3E, opacity));
				ty += 13;
			} else {
				ty += 10;
			}
		}
	}
}
