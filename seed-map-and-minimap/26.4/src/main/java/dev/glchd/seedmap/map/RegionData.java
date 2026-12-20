package dev.glchd.seedmap.map;

import dev.glchd.seedmap.color.ColorMapper;

/** Explored map data for one 512x512 block region of a dimension (1 pixel = 1 block). */
public final class RegionData {
	public static final int SHIFT = 9;
	public static final int SIZE = 1 << SHIFT;
	public static final int OV = 64; // overview resolution (8 blocks per pixel)
	public static final int OV_STEP = SIZE / OV;

	public final int rx;
	public final int rz;
	/** Unshaded ARGB base colour (water already blended), 0 = unexplored. */
	public final int[] color = new int[SIZE * SIZE];
	/** Height of the topmost surface (water surface for water). */
	public final short[] height = new short[SIZE * SIZE];
	/** Water depth + 1 (0 = dry); lava is stored as 255. */
	public final byte[] water = new byte[SIZE * SIZE];
	/** Index into {@link BiomePalette}. */
	public final byte[] biome = new byte[SIZE * SIZE];
	public volatile boolean dirty;
	public volatile long lastAccess;
	/** Shaded overview, OV x OV. null until computed. */
	public volatile int[] overview;
	public volatile int[] biomeOverview;
	public volatile long overviewVersion = -1;
	public volatile long version;

	public RegionData(int rx, int rz) {
		this.rx = rx;
		this.rz = rz;
	}

	public static long key(int rx, int rz) {
		return ((long) rx << 32) ^ (rz & 0xFFFFFFFFL);
	}

	public static int idx(int lx, int lz) {
		return (lz << SHIFT) | lx;
	}

	public void set(int lx, int lz, int argb, int h, int waterDepth, int biomeId) {
		int i = idx(lx, lz);
		if (color[i] != argb || height[i] != (short) h || water[i] != (byte) waterDepth || biome[i] != (byte) biomeId) {
			color[i] = argb;
			height[i] = (short) h;
			water[i] = (byte) waterDepth;
			biome[i] = (byte) biomeId;
			dirty = true;
			version++;
		}
	}

	/** Shaded colour of a pixel (light from the north-west). 0 if unexplored. */
	public int shaded(int lx, int lz, boolean heightShading) {
		int i = idx(lx, lz);
		int c = color[i];
		if (c == 0) {
			return 0;
		}
		if (!heightShading || (water[i] & 255) != 0) {
			return c;
		}
		int h = height[i];
		int hw = hAt(lx - 1, lz, h);
		int he = hAt(lx + 1, lz, h);
		int hn = hAt(lx, lz - 1, h);
		int hs = hAt(lx, lz + 1, h);
		float f = ColorMapper.hillshade((he - hw) * 0.5f, (hs - hn) * 0.5f);
		return ColorMapper.argb(ColorMapper.scale(c & 0xFFFFFF, f));
	}

	private int hAt(int lx, int lz, int fallback) {
		if (lx < 0 || lz < 0 || lx >= SIZE || lz >= SIZE) {
			return fallback;
		}
		int j = idx(lx, lz);
		return color[j] == 0 || (water[j] & 255) != 0 ? fallback : height[j];
	}

	public int biomeColor(int lx, int lz) {
		int i = idx(lx, lz);
		if (color[i] == 0) {
			return 0;
		}
		return ColorMapper.argb(ColorMapper.scale(BiomePalette.colorOf(biome[i] & 255), 1.0f));
	}

	/** Recomputes the 64x64 overview from the full data. */
	public void computeOverview(boolean heightShading) {
		int[] ov = new int[OV * OV];
		int[] bov = new int[OV * OV];
		for (int oz = 0; oz < OV; oz++) {
			for (int ox = 0; ox < OV; ox++) {
				long r = 0, g = 0, b = 0, n = 0;
				long br = 0, bg = 0, bb = 0;
				for (int dz = 0; dz < OV_STEP; dz += 2) {
					for (int dx = 0; dx < OV_STEP; dx += 2) {
						int lx = ox * OV_STEP + dx;
						int lz = oz * OV_STEP + dz;
						int c = shaded(lx, lz, heightShading);
						if (c != 0) {
							r += (c >> 16) & 255;
							g += (c >> 8) & 255;
							b += c & 255;
							int bc = biomeColor(lx, lz);
							br += (bc >> 16) & 255;
							bg += (bc >> 8) & 255;
							bb += bc & 255;
							n++;
						}
					}
				}
				if (n > 0) {
					ov[oz * OV + ox] = 0xFF000000 | ((int) (r / n) << 16) | ((int) (g / n) << 8) | (int) (b / n);
					bov[oz * OV + ox] = 0xFF000000 | ((int) (br / n) << 16) | ((int) (bg / n) << 8) | (int) (bb / n);
				}
			}
		}
		overview = ov;
		biomeOverview = bov;
		overviewVersion = version;
	}
}
