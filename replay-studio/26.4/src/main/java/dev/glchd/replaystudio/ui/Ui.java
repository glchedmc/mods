package dev.glchd.replaystudio.ui;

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

	/** Filled rectangle with rounded corners of radius r, with softly anti-aliased corner edges (pure fills, no shaders). */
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
			// sample the corner circle at the vertical centre of this row
			double dy = r - i - 0.5;
			double dx = Math.sqrt(Math.max(0, (double) r * r - dy * dy));
			double edge = r - dx; // distance from the rect's left edge to where the arc starts
			int solid = (int) Math.ceil(edge - 1e-6);
			double cov = solid - edge; // how much of the pixel just left of the solid part is covered
			if (x + solid < x + w - solid) {
				g.fill(x + solid, y + i, x + w - solid, y + i + 1, color);
				g.fill(x + solid, y + h - 1 - i, x + w - solid, y + h - i, color);
			}
			if (solid > 0 && cov > 0.04) {
				int c = cov > 0.96 ? color : alpha(color, (float) cov);
				int p = solid - 1;
				g.fill(x + p, y + i, x + p + 1, y + i + 1, c);
				g.fill(x + w - 1 - p, y + i, x + w - p, y + i + 1, c);
				g.fill(x + p, y + h - 1 - i, x + p + 1, y + h - i, c);
				g.fill(x + w - 1 - p, y + h - 1 - i, x + w - p, y + h - i, c);
			}
		}
	}

	/**
	 * Rounded rectangle with a soft 1px hairline border, plus a gentle top highlight on larger surfaces (glass look).
	 * Large surfaces also get a faint drop shadow so cards feel slightly elevated.
	 */
	public static void rrb(GuiGraphicsExtractor g, int x, int y, int w, int h, int r, int fill, int border) {
		if (w <= 0 || h <= 0) {
			return;
		}
		boolean big = w >= 48 && h >= 22;
		if (big) {
			rr(g, x - 1, y + 1, w + 2, h + 2, r + 1, 0x30000000);
			rr(g, x - 2, y + 3, w + 4, h + 2, r + 2, 0x18000000);
		}
		// soften plain grey borders into low-contrast hairlines; keep coloured (accent / status) borders readable
		int b = border;
		if ((border >>> 24) == 0xFF && isGrey(border)) {
			b = withAlpha(mix(border, fill | 0xFF000000, 0.25f), 0xD0);
		}
		rr(g, x, y, w, h, r, b);
		rr(g, x + 1, y + 1, w - 2, h - 2, Math.max(0, r - 1), fill);
		if (big && (fill >>> 24) >= 0xE0) {
			int rr2 = Math.max(1, r - 1);
			g.fill(x + rr2 + 1, y + 1, x + w - rr2 - 1, y + 2, 0x14FFFFFF);
		}
	}

	private static boolean isGrey(int c) {
		int r = c >> 16 & 255, gg = c >> 8 & 255, b = c & 255;
		return Math.max(r, Math.max(gg, b)) - Math.min(r, Math.min(gg, b)) < 24;
	}

	/** Pill-shaped badge / chip background (fully rounded ends) with an optional hairline in the tint colour. */
	public static void pill(GuiGraphicsExtractor g, int x, int y, int w, int h, int fill, int border) {
		int r = Math.min(w, h) / 2;
		if (border == 0) {
			rr(g, x, y, w, h, r, fill);
		} else {
			rr(g, x, y, w, h, r, border);
			rr(g, x + 1, y + 1, w - 2, h - 2, Math.max(0, r - 1), fill);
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
