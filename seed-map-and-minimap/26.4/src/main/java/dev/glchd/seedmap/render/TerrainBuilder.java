package dev.glchd.seedmap.render;

import dev.glchd.seedmap.map.MapWorld;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.IntStream;

/**
 * Rasterises a north-up view of the world (explored data over seed prediction) into an ARGB buffer at an arbitrary
 * resolution. Runs on worker threads (rows in parallel); the explored/seed boundary is feathered so a freshly scanned
 * chunk melts into the predicted terrain instead of leaving a hard seam.
 */
public final class TerrainBuilder {
	private TerrainBuilder() {
	}

	public record Options(boolean biomeView, boolean useSeed, boolean heightShading, boolean blend, boolean checker) {
	}

	public static final class Buffer {
		public final int w, h;
		public final double cx, cz;
		public final float bpp;
		public final int[] px;
		public long real, seed;
		public long seedStamp;

		Buffer(int w, int h, double cx, double cz, float bpp, int[] px) {
			this.w = w;
			this.h = h;
			this.cx = cx;
			this.cz = cz;
			this.bpp = bpp;
			this.px = px;
		}

		public double left() {
			return cx - w * bpp / 2.0;
		}

		public double top() {
			return cz - h * bpp / 2.0;
		}
	}

	public static final int EMPTY_A = 0xFF14161B, EMPTY_B = 0xFF181B21;

	public static int emptyColor(int x, int y, boolean checker) {
		return checker ? ((((x >> 3) + (y >> 3)) & 1) == 0 ? EMPTY_A : EMPTY_B) : 0xFF0F1115;
	}

	public static Buffer build(MapWorld world, String dim, Options o, int w, int h, double cx, double cz, float bpp, int[] reuse) {
		int[] px = reuse != null && reuse.length >= w * h ? reuse : new int[w * h];
		Buffer buf = new Buffer(w, h, cx, cz, bpp, px);
		final double left = buf.left(), top = buf.top();
		final int BAND = 24;
		int bands = (h + BAND - 1) / BAND;
		AtomicLong realCount = new AtomicLong(), seedCount = new AtomicLong();
		boolean seedOn = o.useSeed;
		// pass 1: explored data
		IntStream.range(0, bands).parallel().forEach(b -> {
			MapLookup lk = new MapLookup(world, dim);
			lk.useSeed = false;
			lk.biomeView = o.biomeView;
			lk.heightShading = o.heightShading;
			long real = 0;
			for (int j = b * BAND; j < Math.min(h, (b + 1) * BAND); j++) {
				int wz = (int) Math.floor(top + (j + 0.5) * bpp);
				for (int i = 0; i < w; i++) {
					int wx = (int) Math.floor(left + (i + 0.5) * bpp);
					int c = lk.colorAt(wx, wz, bpp);
					px[j * w + i] = c;
					if (c != 0) {
						real++;
					}
				}
			}
			realCount.addAndGet(real);
		});
		buf.real = realCount.get();
		if (seedOn) {
			byte[] cov = null;
			int R = bpp >= 4 ? 3 : bpp >= 1.5 ? 5 : 8;
			if (o.blend && buf.real > 0 && buf.real < (long) w * h) {
				cov = coverage(px, w, h, R);
			}
			final byte[] covF = cov;
			IntStream.range(0, bands).parallel().forEach(b -> {
				MapLookup lk = new MapLookup(world, dim);
				lk.useReal = false;
				lk.useSeed = true;
				lk.biomeView = o.biomeView;
				lk.heightShading = o.heightShading;
				long seed = 0;
				for (int j = b * BAND; j < Math.min(h, (b + 1) * BAND); j++) {
					int wz = (int) Math.floor(top + (j + 0.5) * bpp);
					for (int i = 0; i < w; i++) {
						int k = j * w + i;
						int wx = (int) Math.floor(left + (i + 0.5) * bpp);
						int c = px[k];
						if (c == 0) {
							int s = lk.colorAt(wx, wz, bpp);
							if (s != 0) {
								px[k] = s;
								seed++;
							}
						} else if (covF != null && (covF[k] & 255) < 250) {
							int s = lk.colorAt(wx, wz, bpp);
							if (s != 0) {
								float t = ((covF[k] & 255) / 255f - 0.25f) / 0.4f;
								t = t <= 0 ? 0 : t >= 1 ? 1 : t * t * (3 - 2 * t);
								px[k] = mix(s, c, t);
							}
						}
					}
				}
				seedCount.addAndGet(seed);
			});
		}
		buf.seed = seedCount.get();
		// unknown areas
		IntStream.range(0, bands).parallel().forEach(b -> {
			for (int j = b * BAND; j < Math.min(h, (b + 1) * BAND); j++) {
				for (int i = 0; i < w; i++) {
					if (px[j * w + i] == 0) {
						px[j * w + i] = emptyColor(i, j, o.checker);
					}
				}
			}
		});
		return buf;
	}

	/** Box-blurred "explored" mask (0..255) with radius r. */
	private static byte[] coverage(int[] px, int w, int h, int r) {
		byte[] out = new byte[w * h];
		short[] tmp = new short[w * h];
		int win = 2 * r + 1;
		for (int j = 0; j < h; j++) {
			int sum = 0;
			int row = j * w;
			for (int i = -r; i <= r; i++) {
				if (i >= 0 && i < w && px[row + i] != 0) {
					sum++;
				}
			}
			for (int i = 0; i < w; i++) {
				tmp[row + i] = (short) sum;
				int add = i + r + 1, rem = i - r;
				if (add < w && px[row + add] != 0) {
					sum++;
				}
				if (rem >= 0 && px[row + rem] != 0) {
					sum--;
				}
			}
		}
		for (int i = 0; i < w; i++) {
			int sum = 0;
			for (int j = -r; j <= r; j++) {
				if (j >= 0 && j < h) {
					sum += tmp[j * w + i];
				}
			}
			for (int j = 0; j < h; j++) {
				out[j * w + i] = (byte) Math.min(255, sum * 255 / (win * win));
				int add = j + r + 1, rem = j - r;
				if (add < h) {
					sum += tmp[add * w + i];
				}
				if (rem >= 0) {
					sum -= tmp[rem * w + i];
				}
			}
		}
		return out;
	}

	static int mix(int a, int b, float t) {
		int r = (int) ((a >> 16 & 255) * (1 - t) + (b >> 16 & 255) * t + 0.5f);
		int g = (int) ((a >> 8 & 255) * (1 - t) + (b >> 8 & 255) * t + 0.5f);
		int bl = (int) ((a & 255) * (1 - t) + (b & 255) * t + 0.5f);
		return 0xFF000000 | r << 16 | g << 8 | bl;
	}
}
