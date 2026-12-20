package dev.glchd.seedmap.render;

import dev.glchd.seedmap.color.ColorMapper;
import dev.glchd.seedmap.config.SeedMapConfig;
import dev.glchd.seedmap.map.ChunkScanner;
import dev.glchd.seedmap.map.MapWorld;
import dev.glchd.seedmap.seed.StructureEngine;
import dev.glchd.seedmap.waypoint.Waypoint;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.IntStream;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * The corner minimap. The terrain (explored chunks over seed-predicted terrain, shaded and biome tinted) is rasterised north-up
 * at the real framebuffer resolution by the same {@link TerrainBuilder} the world map uses, on a worker thread. Every frame it is
 * re-sampled (bilinear) into the square / round window, rotated to the player's heading and positioned at sub-pixel accuracy, so
 * movement and rotation are perfectly smooth. Structures, mobs, waypoints and the player arrow are crisp icons drawn on top.
 */
public final class MinimapRenderer {
	private static final ExecutorService RASTER = Executors.newSingleThreadExecutor(r -> {
		Thread t = new Thread(r, "SeedMap-minimap");
		t.setDaemon(true);
		t.setPriority(Thread.NORM_PRIORITY - 1);
		return t;
	});

	private MapTexture tex;
	private int[] pixels = new int[0];
	private int res;
	private byte[] maskA = new byte[0], maskRing = new byte[0];
	private int maskRes = -1;
	private boolean maskCircle;
	private boolean maskFrame;

	private TerrainBuilder.Buffer src;
	private volatile TerrainBuilder.Buffer ready;
	private int[] spare;
	private final AtomicBoolean building = new AtomicBoolean();
	private TerrainBuilder.Options srcOptions;
	private long lastBuildMs;
	private long srcSeedStamp = -1;
	private float srcBpp;

	// cave mode (live chunk sampling)
	private int[] caveTerrain = new int[0];
	private int[] caveHeights = new int[0];
	private double lastPx = Double.NaN, lastPz;
	private float lastYaw;
	private boolean lastCave;
	private boolean lastRotate;
	private float lastBpp;
	private long lastCaveMs;

	public boolean caveActive;
	/** Last frame's layout, for tests/screenshots. */
	public int lastX, lastY, lastSize;
	public int lastStructureIcons, lastMobIcons;
	public long lastRealPixels, lastSeedPixels;

	public void close() {
		if (tex != null) {
			tex.close();
			tex = null;
		}
		src = null;
		ready = null;
	}

	/** True while the source raster for the current view is still being computed (tests wait on this). */
	public boolean busy() {
		return building.get() || src == null;
	}

	private boolean computeCave(Minecraft mc, ClientLevel level, Player p) {
		SeedMapConfig cfg = SeedMapConfig.get();
		if (cfg.caveMode == SeedMapConfig.CaveMode.OFF) {
			return false;
		}
		if (level.dimensionType().hasCeiling()) {
			return true;
		}
		if (cfg.caveMode == SeedMapConfig.CaveMode.ON) {
			return true;
		}
		BlockPos bp = p.blockPosition();
		if (level.canSeeSky(bp)) {
			return false;
		}
		int surface = level.getHeight(Heightmap.Types.MOTION_BLOCKING, bp.getX(), bp.getZ());
		return bp.getY() < surface - 3;
	}

	public void render(GuiGraphicsExtractor g) { net.minecraft.client.DeltaTracker delta = g.deltaTracker();
		Minecraft mc = Minecraft.getInstance();
		SeedMapConfig cfg = SeedMapConfig.get();
		if (!cfg.minimapEnabled || mc.player == null || mc.level == null) {
			return;
		}
		MapWorld world = MapWorld.current();
		if (world == null) {
			return;
		}
		draw(g, mc, world, delta.getGameTimeDeltaPartialTick(false), false);
	}

	private void ensureMask(int r, boolean circle, boolean frame, int scale) {
		if (r == maskRes && circle == maskCircle && frame == maskFrame) {
			return;
		}
		maskRes = r;
		maskCircle = circle;
		maskFrame = frame;
		maskA = new byte[r * r];
		maskRing = new byte[r * r];
		double R = r / 2.0;
		double ringW = Math.max(1.5, 1.5 * scale);
		for (int j = 0; j < r; j++) {
			for (int i = 0; i < r; i++) {
				double sx = i + 0.5 - R, sy = j + 0.5 - R;
				double d = Math.sqrt(sx * sx + sy * sy);
				int k = j * r + i;
				if (!circle) {
					maskA[k] = (byte) 255;
					continue;
				}
				double a = Math.max(0, Math.min(1, R - d + 0.5));
				maskA[k] = (byte) Math.round(a * 255);
				if (frame) {
					double ring = Math.max(0, Math.min(1, d - (R - ringW) + 0.5));
					maskRing[k] = (byte) Math.round(ring * 255);
				}
			}
		}
	}

	public static volatile long renderNanos, renderFrames;

	/** Draws the minimap. {@code force} builds the terrain raster synchronously (used by tests). */
	public void draw(GuiGraphicsExtractor g, Minecraft mc, MapWorld world, float pt, boolean force) {
		long t0 = System.nanoTime();
		drawInner(g, mc, world, pt, force);
		renderNanos += System.nanoTime() - t0;
		renderFrames++;
	}

	private void drawInner(GuiGraphicsExtractor g, Minecraft mc, MapWorld world, float pt, boolean force) {
		SeedMapConfig cfg = SeedMapConfig.get();
		Player p = mc.player;
		ClientLevel level = mc.level;
		String dim = level.dimension().identifier().toString();
		int size = Math.max(64, cfg.minimapSize);
		int scale = Math.max(1, (int) Math.round(mc.getWindow().getGuiScale()));
		boolean cave = computeCave(mc, level, p);
		caveActive = cave;
		boolean circle = cfg.minimapShape == SeedMapConfig.Shape.CIRCLE;
		boolean rotate = cfg.minimapRotate;
		long now = System.currentTimeMillis();
		int texRes = cave ? size : size * scale;
		if (tex == null) {
			tex = new MapTexture("minimap", texRes, texRes);
		}
		if (texRes != res || cave != lastCave) {
			res = texRes;
			tex.resize(res, res);
			pixels = new int[res * res];
			if (cave) {
				caveTerrain = new int[res * res];
				caveHeights = new int[res * res];
			}
			lastPx = Double.NaN;
			maskRes = -1;
		}
		double px = p.getX(pt);
		double pz = p.getZ(pt);
		float yaw = p.getViewYRot(pt);
		float zoom = Math.max(0.25f, cfg.minimapZoom); // blocks per GUI pixel
		double angle = rotate ? yaw : 0;
		double rad = Math.toRadians(angle);
		double fx = rotate ? -Math.sin(rad) : 0, fz = rotate ? Math.cos(rad) : -1;
		double rxv = -fz, rzv = fx;

		if (cave) {
			float bpp = zoom;
			boolean moved = Double.isNaN(lastPx) || Math.abs(px - lastPx) / zoom > 0.34 || Math.abs(pz - lastPz) / zoom > 0.34;
			boolean turned = rotate && Math.abs(net.minecraft.util.Mth.wrapDegrees(yaw - lastYaw)) > 3f;
			if (force || moved || turned || now - lastCaveMs > 400 || !lastCave || rotate != lastRotate || bpp != lastBpp) {
				buildCave(level, px, pz, angle, bpp, circle, Math.floor(p.getY()) + 1);
				lastPx = px;
				lastPz = pz;
				lastYaw = yaw;
				lastBpp = bpp;
				lastRotate = rotate;
				lastCaveMs = now;
			}
			System.arraycopy(caveTerrain, 0, pixels, 0, pixels.length);
		} else {
			updateSource(world, dim, px, pz, size * scale, zoom / scale, now, force);
			sample(px, pz, fx, fz, zoom / scale, circle, scale, cfg);
		}
		lastCave = cave;
		tex.upload(pixels);

		// ---- layout in GUI pixels
		int gw = g.guiWidth();
		int gh = g.guiHeight();
		int x = switch (cfg.minimapCorner) {
			case TOP_LEFT, BOTTOM_LEFT -> cfg.minimapOffsetX;
			default -> gw - size - cfg.minimapOffsetX;
		};
		boolean bottom = cfg.minimapCorner == SeedMapConfig.Corner.BOTTOM_LEFT || cfg.minimapCorner == SeedMapConfig.Corner.BOTTOM_RIGHT;
		Font font = mc.font;
		int lines = (cfg.showCoords ? 1 : 0) + (cfg.showBiome ? 1 : 0);
		int textH = lines * 10 + (lines > 0 ? 2 : 0);
		int y = bottom ? gh - size - cfg.minimapOffsetY - textH : cfg.minimapOffsetY;
		if (bottom) {
			y = Math.max(0, y);
		}
		lastX = x;
		lastY = y;
		lastSize = size;
		float alpha = Math.max(0.1f, Math.min(1f, cfg.minimapOpacity));
		int tint = ((int) (alpha * 255) << 24) | 0xFFFFFF;
		if (cfg.showMinimapFrame && !circle) {
			g.fill(x - 2, y - 2, x + size + 2, y + size + 2, 0xFF1A1A1A);
			g.fill(x - 1, y - 1, x + size + 1, y + size + 1, 0xFF6B6B6B);
		}
		g.fill(x, y, x + size, y + size, circle ? 0x00000000 : 0xFF0C0C0C);
		g.blit(GuiPipeline.TEXTURED, tex.id, x, y, 0, 0, size, size, res, res, res, res, tint);

		double cx = x + size / 2.0;
		double cy = y + size / 2.0;
		double R = size / 2.0;
		double lim = R - 3;

		// ---- structures (seed-predicted)
		lastStructureIcons = 0;
		if (cfg.minimapShowStructures && cfg.showStructures && world.seed.hasSeed() && !cave) {
			double reach = R * zoom * 1.5;
			List<StructureEngine.Mark> marks = new ArrayList<>();
			world.seed.structuresIn(dim, px - reach, pz - reach, px + reach, pz + reach, marks, 100);
			marks.removeIf(m -> !StructureMarkers.shownAt(m.kind(), zoom * 0.75));
			float isz = cfg.minimapStructureIconSize;
			double minDist = Icons.snappedSize("village", isz) * 0.95;
			final double ffx = fx, ffz = fz, frx = rxv, frz = rzv;
			final double fpx = px, fpz = pz;
			List<StructureMarkers.Cluster> cl = StructureMarkers.cluster(marks, (m, out) -> {
				double ox = m.x() + 0.5 - fpx, oz = m.z() + 0.5 - fpz;
				out[0] = (ox * frx + oz * frz) / zoom;
				out[1] = -(ox * ffx + oz * ffz) / zoom;
			}, minDist, -lim, -lim, lim, lim);
			for (StructureMarkers.Cluster c : cl) {
				if (circle ? c.sx * c.sx + c.sy * c.sy > lim * lim : Math.abs(c.sx) > lim || Math.abs(c.sy) > lim) {
					continue;
				}
				StructureMarkers.draw(g, font, c, cx + c.sx, cy + c.sy, isz);
				lastStructureIcons++;
			}
		}
		// ---- mobs
		lastMobIcons = 0;
		if (cfg.showEntities) {
			for (MobMarkers.Mob m : MobMarkers.collect(mc, level, pt, R * zoom * 1.5)) {
				double ox = m.x() - px, oz = m.z() - pz;
				double sx = (ox * rxv + oz * rzv) / zoom;
				double sy = -(ox * fx + oz * fz) / zoom;
				if (circle ? sx * sx + sy * sy > lim * lim : Math.abs(sx) > lim || Math.abs(sy) > lim) {
					continue;
				}
				double ym = Math.toRadians(m.yaw());
				double dx = -Math.sin(ym), dz = Math.cos(ym);
				MobMarkers.draw(g, m, cx + sx, cy + sy, cfg.mobIconSize, dx * rxv + dz * rzv, -(dx * fx + dz * fz));
				lastMobIcons++;
			}
		}
		// ---- waypoints
		if (cfg.minimapShowWaypoints) {
			for (Waypoint w : world.waypoints.inDimension(dim)) {
				if (!w.visible) {
					continue;
				}
				double ox = (w.x + 0.5) - px;
				double oz = (w.z + 0.5) - pz;
				double sx = (ox * rxv + oz * rzv) / zoom;
				double sy = -(ox * fx + oz * fz) / zoom;
				drawWaypointMarker(g, font, w, cx, cy, R, sx, sy, circle);
			}
		}
		// ---- player arrow (always crisp, drawn last under the compass)
		double arrowAngle = rotate ? 0 : Math.PI + Math.toRadians(yaw);
		Icons.drawRotated(g, "mob:arrow", cx, cy, 11, arrowAngle, 0xFFFFFFFF);

		// ---- compass letters
		if (cfg.showDirections) {
			String[] letters = {"N", "E", "S", "W"};
			int[][] dirs = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};
			for (int i = 0; i < 4; i++) {
				double dx = dirs[i][0];
				double dz = dirs[i][1];
				double sx = dx * rxv + dz * rzv;
				double sy = -(dx * fx + dz * fz);
				double len = Math.hypot(sx, sy);
				sx /= len;
				sy /= len;
				double rr = circle ? R - 5 : (R - 5) / Math.max(Math.abs(sx), Math.abs(sy));
				int lx = (int) Math.round(cx + sx * rr) - 3;
				int ly = (int) Math.round(cy + sy * rr) - 4;
				g.text(font, letters[i], lx, ly, i == 0 ? 0xFFFF5555 : 0xFFEEEEEE, true);
			}
		}
		// ---- text
		if (lines > 0) {
			int ty = y + size + 3;
			if (cfg.showCoords) {
				BlockPos bp = p.blockPosition();
				String s = bp.getX() + ", " + bp.getY() + ", " + bp.getZ();
				g.centeredText(font, s, x + size / 2, ty, 0xFFFFFFFF);
				ty += 10;
			}
			if (cfg.showBiome) {
				g.centeredText(font, biomeName(level, p.blockPosition()), x + size / 2, ty, 0xFFB8E0B8);
			}
		}
	}

	public static Component biomeName(ClientLevel level, BlockPos pos) {
		var h = level.getBiome(pos);
		return h.unwrapKey().map(k -> (Component) Component.translatable("biome." + k.identifier().getNamespace() + "." + k.identifier().getPath()))
			.orElse(Component.literal("?"));
	}

	private void drawWaypointMarker(GuiGraphicsExtractor g, Font font, Waypoint w, double cx, double cy, double R, double sx, double sy, boolean circle) {
		double len = Math.hypot(sx, sy);
		double lim = R - 6;
		boolean clamped = false;
		if (circle) {
			if (len > lim) {
				sx = sx / len * lim;
				sy = sy / len * lim;
				clamped = true;
			}
		} else {
			double m = Math.max(Math.abs(sx), Math.abs(sy));
			if (m > lim) {
				sx = sx / m * lim;
				sy = sy / m * lim;
				clamped = true;
			}
		}
		int ix = (int) Math.round(cx + sx);
		int iy = (int) Math.round(cy + sy);
		int half = clamped ? 3 : 4;
		int col = 0xFF000000 | w.color;
		g.fill(ix - half - 1, iy - half - 1, ix + half + 2, iy + half + 2, 0xFF000000);
		g.fill(ix - half, iy - half, ix + half + 1, iy + half + 1, col);
		if (!clamped) {
			int lum = ((w.color >> 16 & 255) * 3 + (w.color >> 8 & 255) * 6 + (w.color & 255)) / 10;
			g.text(font, w.initial(), ix - font.width(w.initial()) / 2 + 0, iy - 4, lum > 140 ? 0xFF000000 : 0xFFFFFFFF, false);
		}
	}

	// ------------------------------------------------------------------ async source raster

	private void updateSource(MapWorld world, String dim, double px, double pz, int sidePx, float bpp, long now, boolean force) {
		SeedMapConfig cfg = SeedMapConfig.get();
		TerrainBuilder.Buffer r = ready;
		if (r != null) {
			ready = null;
			if (src != null) {
				spare = src.px;
			}
			src = r;
			srcSeedStamp = r.seedStamp;
			lastRealPixels = r.real;
			lastSeedPixels = r.seed;
		}
		TerrainBuilder.Options o = new TerrainBuilder.Options(false, cfg.minimapUseSeedLayer && world.seed.hasSeed(), cfg.heightShading, cfg.blendEdges, false);
		long stamp = world.seed.generated.get() + world.seed.loadedFromDisk.get();
		boolean need = src == null || !o.equals(srcOptions) || Math.abs(srcBpp - bpp) > 1e-6f;
		if (!need) {
			double margin = (src.w - sidePx * 1.42) / 2.0 * src.bpp * 0.55;
			need = Math.abs(px - src.cx) > margin || Math.abs(pz - src.cz) > margin
				|| (now - lastBuildMs > 350 && (now - lastBuildMs > 900 || stamp != srcSeedStamp || true));
		}
		if (!need) {
			return;
		}
		int pad = 48;
		int w = (int) Math.ceil(sidePx * 1.42) + 2 * pad;
		if (force) {
			// synchronous build for tests
			while (!building.compareAndSet(false, true)) {
				Thread.onSpinWait();
			}
			request(world, dim, o, w, px, pz, bpp, stamp);
			TerrainBuilder.Buffer b = TerrainBuilder.build(world, dim, o, w, w, px, pz, bpp, null);
			b.seedStamp = stamp;
			building.set(false);
			src = b;
			srcSeedStamp = stamp;
			lastBuildMs = now;
			srcOptions = o;
			srcBpp = bpp;
			return;
		}
		if (!building.compareAndSet(false, true)) {
			return;
		}
		lastBuildMs = now;
		srcOptions = o;
		srcBpp = bpp;
		request(world, dim, o, w, px, pz, bpp, stamp);
		final int[] reuse = spare != null && spare.length >= w * w ? spare : null;
		spare = null;
		RASTER.execute(() -> {
			try {
				TerrainBuilder.Buffer b = TerrainBuilder.build(world, dim, o, w, w, px, pz, bpp, reuse);
				b.seedStamp = stamp;
				ready = b;
			} catch (Throwable t) {
				t.printStackTrace();
			} finally {
				building.set(false);
			}
		});
	}

	private static void request(MapWorld world, String dim, TerrainBuilder.Options o, int w, double px, double pz, float bpp, long stamp) {
		if (o.useSeed()) {
			MapLookup lk = new MapLookup(world, dim);
			double half = w * bpp / 2.0;
			lk.requestSeedTiles(px - half, pz - half, px + half, pz + half, bpp, px, pz);
		}
	}

	/** Re-samples the north-up source raster into the (rotated) window at the player's exact position. */
	private void sample(double px, double pz, double fx, double fz, float bpp, boolean circle, int scale, SeedMapConfig cfg) {
		TerrainBuilder.Buffer b = src;
		final int r = res;
		ensureMask(r, circle, cfg.showMinimapFrame, scale);
		if (b == null) {
			java.util.Arrays.fill(pixels, 0xFF0F1115);
			return;
		}
		final double rx = -fz, rz = fx;
		final double half = r / 2.0;
		final double ratio = bpp / b.bpp;
		final double left = b.left(), top = b.top();
		final int[] spx = b.px;
		final int sw = b.w, sh = b.h;
		final byte[] mA = maskA, mR = maskRing;
		final boolean fr = cfg.showMinimapFrame && circle;
		// source-pixel step along destination i and j
		final double dux = rx * ratio, dvx = rz * ratio;
		final double duy = fx * ratio, dvy = fz * ratio; // moving down by 1 dest px = -(-fx) ...
		IntStream rows = IntStream.range(0, r);
		if ((long) r * r > 90_000) {
			rows = rows.parallel();
		}
		rows.forEach(j -> {
			double sy = j + 0.5 - half;
			double sx0 = 0.5 - half;
			double ox = (sx0 * rx + (-sy) * fx) * bpp;
			double oz = (sx0 * rz + (-sy) * fz) * bpp;
			double u = (px + ox - left) / b.bpp - 0.5;
			double v = (pz + oz - top) / b.bpp - 0.5;
			int row = j * r;
			for (int i = 0; i < r; i++, u += dux, v += dvx) {
				int k = row + i;
				int a = mA[k] & 255;
				if (a == 0) {
					pixels[k] = 0;
					continue;
				}
				int iu = (int) Math.floor(u), iv = (int) Math.floor(v);
				float fu = (float) (u - iu), fv = (float) (v - iv);
				int c;
				if (iu < 0 || iv < 0 || iu >= sw - 1 || iv >= sh - 1) {
					int cu = Math.max(0, Math.min(sw - 1, iu)), cv = Math.max(0, Math.min(sh - 1, iv));
					c = spx[cv * sw + cu];
				} else {
					int o0 = iv * sw + iu;
					c = bilerp(spx[o0], spx[o0 + 1], spx[o0 + sw], spx[o0 + sw + 1], fu, fv);
				}
				if (fr) {
					int ring = mR[k] & 255;
					if (ring > 0) {
						c = TerrainBuilder.mix(c, 0xFF2B2B2B, ring / 255f);
					}
				}
				pixels[k] = a == 255 ? (c | 0xFF000000) : ((a << 24) | (c & 0xFFFFFF));
			}
		});
	}

	private static int bilerp(int c00, int c10, int c01, int c11, float fu, float fv) {
		if (c00 == c10 && c00 == c01 && c00 == c11) {
			return c00;
		}
		int w00 = (int) ((1 - fu) * (1 - fv) * 256), w10 = (int) (fu * (1 - fv) * 256), w01 = (int) ((1 - fu) * fv * 256);
		int w11 = 256 - w00 - w10 - w01;
		int r = ((c00 >> 16 & 255) * w00 + (c10 >> 16 & 255) * w10 + (c01 >> 16 & 255) * w01 + (c11 >> 16 & 255) * w11) >> 8;
		int g = ((c00 >> 8 & 255) * w00 + (c10 >> 8 & 255) * w10 + (c01 >> 8 & 255) * w01 + (c11 >> 8 & 255) * w11) >> 8;
		int bl = ((c00 & 255) * w00 + (c10 & 255) * w10 + (c01 & 255) * w01 + (c11 & 255) * w11) >> 8;
		return 0xFF000000 | r << 16 | g << 8 | bl;
	}

	// ------------------------------------------------------------------ cave mode (live chunk sampling)

	private void buildCave(ClientLevel level, double px, double pz, double angleDeg, float bpp, boolean circle, double caveY) {
		SeedMapConfig cfg = SeedMapConfig.get();
		double rad = Math.toRadians(angleDeg);
		double fx = -Math.sin(rad), fz = Math.cos(rad);
		if (!cfg.minimapRotate) {
			fx = 0;
			fz = -1;
		}
		double rx = -fz, rz = fx;
		double half = res / 2.0;
		LevelChunk lastChunk = null;
		int lastCx = Integer.MIN_VALUE, lastCz = Integer.MIN_VALUE;
		BlockPos.MutableBlockPos mp = new BlockPos.MutableBlockPos();
		ChunkScanner.Column col = new ChunkScanner.Column();
		double r2 = half * half;
		int[] terrain = caveTerrain;
		for (int j = 0; j < res; j++) {
			double sy = j + 0.5 - half;
			for (int i = 0; i < res; i++) {
				double sx = i + 0.5 - half;
				int k = j * res + i;
				if (circle) {
					double d2 = sx * sx + sy * sy;
					if (d2 > r2) {
						terrain[k] = 0;
						continue;
					}
					if (cfg.showMinimapFrame && d2 > (half - 1.5) * (half - 1.5)) {
						terrain[k] = 0xFF303030;
						continue;
					}
				}
				double ox = (sx * rx + (-sy) * fx) * bpp;
				double oz = (sx * rz + (-sy) * fz) * bpp;
				int wx = (int) Math.floor(px + ox);
				int wz = (int) Math.floor(pz + oz);
				int cx = wx >> 4, cz = wz >> 4;
				if (cx != lastCx || cz != lastCz) {
					lastChunk = level.getChunkSource().getChunk(cx, cz, ChunkStatus.FULL, false);
					lastCx = cx;
					lastCz = cz;
				}
				if (lastChunk == null) {
					terrain[k] = 0xFF101010;
					caveHeights[k] = Integer.MIN_VALUE;
					continue;
				}
				ChunkScanner.sampleColumn(level, lastChunk, wx, wz, (int) caveY, mp, col);
				if (!col.valid) {
					terrain[k] = 0xFF101010;
					caveHeights[k] = Integer.MIN_VALUE;
					continue;
				}
				int rgb = col.rgb;
				int h = col.height;
				caveHeights[k] = h;
				float f = 1.0f;
				if (cfg.heightShading) {
					int hn = (i > 0 && j > 0 && caveHeights[k - res - 1] != Integer.MIN_VALUE) ? caveHeights[k - res - 1] : h;
					f = ColorMapper.shadeFactor((h - hn) * 0.8f);
					f *= 0.75f + 0.25f * Math.max(0f, Math.min(1f, (float) (h - (caveY - 12)) / 12f));
				}
				terrain[k] = ColorMapper.argb(ColorMapper.scale(rgb, f));
			}
		}
	}
}
