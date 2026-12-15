package dev.glchd.breedtimer.ui;

import net.minecraft.client.gui.GuiGraphicsExtractor;

/** Theme palette and tiny drawing helpers (copied from Entity ESP): rounded rectangles out of plain fills, colour maths. */
public final class Ui {
	// Entity ESP palette, shared by every themed screen and HUD panel
	public static final int C_DIM = 0x99000000;
	public static final int C_PANEL = 0xF2101016;
	public static final int C_PANEL_BORDER = 0xFF2E2E3E;
	public static final int C_CARD = 0xFF181821;
	public static final int C_CARD_BORDER = 0xFF262633;
	public static final int C_TRACK = 0xFF2C2C3B;
	public static final int C_OFF = 0xFF383849;
	public static final int C_ACCENT = 0xFF4F8CFF;
	public static final int C_TEXT = 0xFFE8E8F0;
	public static final int C_SUB = 0xFF8D8DA3;
	public static final int C_HOVER = 0x14FFFFFF;
	public static final int C_GOOD = 0xFF7DDC9A;
	public static final int C_BAD = 0xFFFF6B6B;
	public static final int C_WARN = 0xFFFFD24A;

	private Ui() {
	}

	/** Filled rectangle with rounded corners of radius r (1..4). */
	public static void rr(GuiGraphicsExtractor g, int x, int y, int w, int h, int r, int color) {
		if (w <= 0 || h <= 0) {
			return;
		}
		r = Math.max(0, Math.min(r, Math.min(w, h) / 2));
		if (r == 0) {
			g.fill(x, y, x + w, y + h, color);
			return;
		}
		g.fill(x, y + r, x + w, y + h - r, color);
		for (int i = 0; i < r; i++) {
			double dy = r - i - 0.5;
			int inset = r - (int) Math.floor(Math.sqrt(Math.max(0, (double) r * r - dy * dy)) + 0.15);
			g.fill(x + inset, y + i, x + w - inset, y + i + 1, color);
			g.fill(x + inset, y + h - 1 - i, x + w - inset, y + h - i, color);
		}
	}

	/** Rounded rectangle with a 1px border. */
	public static void rrb(GuiGraphicsExtractor g, int x, int y, int w, int h, int r, int fill, int border) {
		rr(g, x, y, w, h, r, border);
		rr(g, x + 1, y + 1, w - 2, h - 2, Math.max(0, r - 1), fill);
	}

	/** 1px rounded outline with no fill, so it does not punch a hole in the HUD. */
	public static void outline(GuiGraphicsExtractor g, int x, int y, int w, int h, int r, int border) {
		if (w <= 0 || h <= 0) {
			return;
		}
		r = Math.max(0, Math.min(r, Math.min(w, h) / 2));
		for (int i = 0; i < h; i++) {
			int inset;
			if (r > 0 && i < r) {
				double dy = r - i - 0.5;
				inset = r - (int) Math.floor(Math.sqrt(Math.max(0, (double) r * r - dy * dy)) + 0.15);
			} else if (r > 0 && i >= h - r) {
				double dy = r - (h - 1 - i) - 0.5;
				inset = r - (int) Math.floor(Math.sqrt(Math.max(0, (double) r * r - dy * dy)) + 0.15);
			} else {
				inset = 0;
			}
			g.fill(x + inset, y + i, x + inset + 1, y + i + 1, border);
			g.fill(x + w - inset - 1, y + i, x + w - inset, y + i + 1, border);
			if (i == 0 || i == h - 1) {
				if (w - 2 * inset > 2) {
					g.fill(x + inset + 1, y + i, x + w - inset - 1, y + i + 1, border);
				}
			}
		}
	}

	public static int alpha(int argb, float a) {
		int na = Math.max(0, Math.min(255, (int) ((argb >>> 24) * a)));
		return (na << 24) | (argb & 0xFFFFFF);
	}

	public static int withAlpha(int rgb, int a) {
		return (a << 24) | (rgb & 0xFFFFFF);
	}

	public static int mix(int a, int b, float t) {
		int ar = a >> 16 & 255, ag = a >> 8 & 255, ab = a & 255, aa = a >>> 24;
		int br = b >> 16 & 255, bg = b >> 8 & 255, bb = b & 255, ba = b >>> 24;
		int r = (int) (ar + (br - ar) * t), gg = (int) (ag + (bg - ag) * t), bl = (int) (ab + (bb - ab) * t), al = (int) (aa + (ba - aa) * t);
		return (al << 24) | (r << 16) | (gg << 8) | bl;
	}

	public static int hsv(float h, float s, float v) {
		float r, g, b;
		float hh = (h - (float) Math.floor(h)) * 6f;
		int i = (int) hh;
		float f = hh - i;
		float p = v * (1 - s), q = v * (1 - s * f), t = v * (1 - s * (1 - f));
		switch (i) {
			case 0 -> { r = v; g = t; b = p; }
			case 1 -> { r = q; g = v; b = p; }
			case 2 -> { r = p; g = v; b = t; }
			case 3 -> { r = p; g = q; b = v; }
			case 4 -> { r = t; g = p; b = v; }
			default -> { r = v; g = p; b = q; }
		}
		return ((int) (r * 255) << 16) | ((int) (g * 255) << 8) | (int) (b * 255);
	}
}
