package dev.glchd.replaystudio.core;

/** Pixel conversions for GPU readbacks (RGBA, bottom row first) into top-down RGB/BGR at a target size. */
public final class Pixels {
	private Pixels() {
	}

	/** Size that fits maxH lines (keeping aspect, even numbers). maxH <= 0 keeps the source size. */
	public static int[] fit(int w, int h, int maxH) {
		if (maxH <= 0 || h <= maxH) {
			return new int[] {w & ~1, h & ~1};
		}
		int th = maxH & ~1;
		int tw = (int) Math.round((double) w * th / h) & ~1;
		return new int[] {Math.max(2, tw), Math.max(2, th)};
	}

	/** Centred 9:16 crop rectangle {x, y, w, h} inside a w x h frame (even sizes). */
	public static int[] vertical(int w, int h) {
		int cw = (int) Math.round(h * 9.0 / 16.0) & ~1;
		if (cw <= w) {
			return new int[] {((w - cw) / 2), 0, cw, h & ~1};
		}
		int ch = (int) Math.round(w * 16.0 / 9.0) & ~1;
		return new int[] {0, (h - ch) / 2, w & ~1, ch};
	}

	/**
	 * Crops (cx,cy,cw,ch in top-down source coordinates) and scales an RGBA bottom-up buffer into a tw x th top-down
	 * 3-byte buffer; bgr selects the byte order (BGR for Java images, RGB for ffmpeg rawvideo). 2x2 sampling when shrinking.
	 */
	public static void convert(byte[] src, int sw, int sh, int cx, int cy, int cw, int ch, byte[] dst, int tw, int th, boolean bgr) {
		boolean shrink = cw >= tw * 2 && ch >= th * 2;
		for (int y = 0; y < th; y++) {
			double fy = cy + (y + 0.5) * ch / th;
			int sy0 = Math.min(sh - 1, (int) fy);
			int sy1 = shrink ? Math.min(sh - 1, sy0 + 1) : sy0;
			int r0 = (sh - 1 - sy0) * sw * 4, r1 = (sh - 1 - sy1) * sw * 4;
			int o = y * tw * 3;
			for (int x = 0; x < tw; x++) {
				double fx = cx + (x + 0.5) * cw / tw;
				int sx0 = Math.min(sw - 1, (int) fx);
				int sx1 = shrink ? Math.min(sw - 1, sx0 + 1) : sx0;
				int a = r0 + sx0 * 4, b = r0 + sx1 * 4, c = r1 + sx0 * 4, d = r1 + sx1 * 4;
				int r = ((src[a] & 255) + (src[b] & 255) + (src[c] & 255) + (src[d] & 255)) >> 2;
				int g = ((src[a + 1] & 255) + (src[b + 1] & 255) + (src[c + 1] & 255) + (src[d + 1] & 255)) >> 2;
				int bl = ((src[a + 2] & 255) + (src[b + 2] & 255) + (src[c + 2] & 255) + (src[d + 2] & 255)) >> 2;
				if (bgr) {
					dst[o++] = (byte) bl;
					dst[o++] = (byte) g;
					dst[o++] = (byte) r;
				} else {
					dst[o++] = (byte) r;
					dst[o++] = (byte) g;
					dst[o++] = (byte) bl;
				}
			}
		}
	}
}
