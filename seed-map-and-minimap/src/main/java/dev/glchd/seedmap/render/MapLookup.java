package dev.glchd.seedmap.render;

import dev.glchd.seedmap.map.MapWorld;
import dev.glchd.seedmap.map.RegionData;
import dev.glchd.seedmap.map.RegionStore;
import dev.glchd.seedmap.seed.SeedManager;
import dev.glchd.seedmap.seed.SeedTile;

/**
 * Looks up the colour of any world column: explored data first, then the seed prediction. One instance per render
 * pass (it keeps small caches of the last region/tile touched).
 */
public final class MapLookup {
	public static final int MAX_LOD = 6;

	private final String dim;
	private final RegionStore store;
	private final SeedManager seed;
	public boolean biomeView;
	public boolean useSeed;
	public boolean useReal = true;
	public boolean heightShading = true;

	private int rxC = Integer.MIN_VALUE, rzC = Integer.MIN_VALUE;
	private RegionData regionC;
	private int[] overviewC;
	private final SeedTile[] tileC = new SeedTile[MAX_LOD + 1];
	private final long[] tileKeyC = new long[MAX_LOD + 1];

	public long realPixels;
	public long seedPixels;
	public long emptyPixels;

	public MapLookup(MapWorld world, String dim) {
		this.dim = dim;
		this.store = world.regions(dim);
		this.seed = world.seed;
		java.util.Arrays.fill(tileKeyC, Long.MIN_VALUE);
		this.useSeed = seed.hasSeed();
		this.smooth = dev.glchd.seedmap.config.SeedMapConfig.get().smoothSeed;
	}

	public static int lodFor(float bpp) {
		if (bpp <= 4.01f) {
			return 0;
		}
		int lod = (int) Math.floor(Math.log(bpp / 4.0) / Math.log(2) + 0.0001);
		return Math.max(0, Math.min(MAX_LOD, lod));
	}

	/** ARGB colour of the block column, 0 if nothing known. */
	public int colorAt(int wx, int wz, float bpp) {
		if (useReal) {
			int c = real(wx, wz, bpp);
			if (c != 0) {
				realPixels++;
				return c;
			}
		}
		if (useSeed) {
			int c = seedColor(wx, wz, bpp);
			if (c != 0) {
				seedPixels++;
				return c;
			}
		}
		emptyPixels++;
		return 0;
	}

	public boolean realKnown(int wx, int wz) {
		RegionData r = store.peek(wx >> 9, wz >> 9);
		return r != null && r.color[RegionData.idx(wx & 511, wz & 511)] != 0;
	}

	private int real(int wx, int wz, float bpp) {
		int rx = wx >> RegionData.SHIFT;
		int rz = wz >> RegionData.SHIFT;
		int lx = wx & (RegionData.SIZE - 1);
		int lz = wz & (RegionData.SIZE - 1);
		if (rx != rxC || rz != rzC) {
			rxC = rx;
			rzC = rz;
			regionC = null;
			overviewC = null;
			if (bpp < 8f) {
				regionC = store.peek(rx, rz);
			}
			if (regionC == null) {
				overviewC = store.overview(rx, rz, biomeView);
			}
		} else if (regionC == null && bpp < 8f) {
			regionC = store.peek(rx, rz);
			if (regionC != null) {
				overviewC = null;
			}
		}
		if (regionC != null) {
			return biomeView ? regionC.biomeColor(lx, lz) : regionC.shaded(lx, lz, heightShading);
		}
		if (overviewC != null) {
			return overviewC[(lz / RegionData.OV_STEP) * RegionData.OV + (lx / RegionData.OV_STEP)];
		}
		return 0;
	}

	private SeedTile tile(int lod, int tx, int tz) {
		long key = ((long) tx << 32) ^ (tz & 0xFFFFFFFFL);
		if (tileKeyC[lod] == key && tileC[lod] != null) {
			return tileC[lod];
		}
		SeedTile t = seed.peek(dim, lod, tx, tz);
		tileKeyC[lod] = key;
		tileC[lod] = t;
		return t;
	}

	public boolean smooth = true;

	private int texel(int lod, int gi, int gj, int[] fallbackOut) {
		int tx = Math.floorDiv(gi, SeedTile.N);
		int tz = Math.floorDiv(gj, SeedTile.N);
		SeedTile t = tile(lod, tx, tz);
		if (t == null) {
			return 0;
		}
		int[] arr = biomeView ? t.biomeArgb : t.terrainArgb;
		if (arr == null) {
			return 0;
		}
		return arr[(gj - tz * SeedTile.N) * SeedTile.N + (gi - tx * SeedTile.N)];
	}

	private int seedColor(int wx, int wz, float bpp) {
		int want = lodFor(bpp);
		for (int pass = 0; pass < 2; pass++) {
			int from = pass == 0 ? want : want - 1;
			int to = pass == 0 ? MAX_LOD : 0;
			int dir = pass == 0 ? 1 : -1;
			for (int lod = from; dir > 0 ? lod <= to : lod >= to; lod += dir) {
				int span = SeedTile.N << (lod + 2); // blocks per tile
				int tx = Math.floorDiv(wx, span);
				int tz = Math.floorDiv(wz, span);
				SeedTile t = tile(lod, tx, tz);
				if (t != null) {
					int[] arr = biomeView ? t.biomeArgb : t.terrainArgb;
					if (arr == null) {
						continue;
					}
					int step = 4 << lod;
					if (smooth && step > bpp * 1.25f) {
						// bilinear between the sample centres: smooth hills / coasts instead of 4x4 blocks
						float sx = (wx + 0.5f - step / 2f) / step;
						float sz = (wz + 0.5f - step / 2f) / step;
						int i0 = (int) Math.floor(sx), j0 = (int) Math.floor(sz);
						float fx = sx - i0, fz = sz - j0;
						int c00 = texel(lod, i0, j0, null), c10 = texel(lod, i0 + 1, j0, null);
						int c01 = texel(lod, i0, j0 + 1, null), c11 = texel(lod, i0 + 1, j0 + 1, null);
						if (c00 != 0 && c10 != 0 && c01 != 0 && c11 != 0) {
							return bilerp(c00, c10, c01, c11, fx, fz);
						}
					}
					int i = (wx - tx * span) / step;
					int j = (wz - tz * span) / step;
					return arr[j * SeedTile.N + i];
				}
			}
		}
		return 0;
	}

	private static int bilerp(int c00, int c10, int c01, int c11, float fx, float fz) {
		int out = 0xFF000000;
		for (int sh = 0; sh <= 16; sh += 8) {
			float a = (c00 >> sh & 255) * (1 - fx) + (c10 >> sh & 255) * fx;
			float b = (c01 >> sh & 255) * (1 - fx) + (c11 >> sh & 255) * fx;
			out |= ((int) (a * (1 - fz) + b * fz + 0.5f) & 255) << sh;
		}
		return out;
	}

	/** Queues generation of the seed tiles needed to draw the rectangle (client thread). */
	public void requestSeedTiles(double minX, double minZ, double maxX, double maxZ, float bpp, double cx, double cz) {
		if (!useSeed) {
			return;
		}
		int want = lodFor(bpp);
		int[] lods = want + 2 <= MAX_LOD ? new int[]{want, want + 2} : new int[]{want};
		for (int lod : lods) {
			int span = SeedTile.N << (lod + 2);
			int tx0 = Math.floorDiv((int) Math.floor(minX), span);
			int tx1 = Math.floorDiv((int) Math.floor(maxX), span);
			int tz0 = Math.floorDiv((int) Math.floor(minZ), span);
			int tz1 = Math.floorDiv((int) Math.floor(maxZ), span);
			if ((long) (tx1 - tx0 + 1) * (tz1 - tz0 + 1) > 1500) {
				continue;
			}
			for (int tz = tz0; tz <= tz1; tz++) {
				for (int tx = tx0; tx <= tx1; tx++) {
					if (seed.peek(dim, lod, tx, tz) != null) {
						continue;
					}
					double mx = (tx + 0.5) * span;
					double mz = (tz + 0.5) * span;
					double dist = Math.hypot(mx - cx, mz - cz);
					seed.request(dim, lod, tx, tz, dist - lod * 1_000_000.0);
				}
			}
		}
	}

	public record Info(String biome, int height, boolean explored, boolean seeded) {
	}

	/** Biome/height under a block column for the hover read-out (null if nothing known). */
	public Info info(int wx, int wz) {
		RegionData r = store.peek(wx >> 9, wz >> 9);
		if (r != null) {
			int i = RegionData.idx(wx & 511, wz & 511);
			if (r.color[i] != 0) {
				return new Info(dev.glchd.seedmap.map.BiomePalette.nameOf(r.biome[i] & 255), r.height[i], true, false);
			}
		}
		if (useSeed) {
			for (int lod = 0; lod <= MAX_LOD; lod++) {
				int span = SeedTile.N << (lod + 2);
				int tx = Math.floorDiv(wx, span);
				int tz = Math.floorDiv(wz, span);
				SeedTile t = seed.peek(dim, lod, tx, tz);
				if (t != null) {
					int step = 4 << lod;
					int i = (wx - tx * span) / step;
					int j = (wz - tz * span) / step;
					int k = SeedTile.idx(i, j);
					int h = t.floor[k];
					if ((t.flags[k] & SeedTile.FLAG_WATER) != 0) {
						h += t.depth[k];
					}
					return new Info(t.palette[t.biome[k] & 255], h, false, true);
				}
			}
		}
		return null;
	}
}
