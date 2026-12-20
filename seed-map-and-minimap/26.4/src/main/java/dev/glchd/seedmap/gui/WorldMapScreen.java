package dev.glchd.seedmap.gui;

import com.mojang.blaze3d.platform.InputConstants;
import dev.glchd.seedmap.SeedMapMod;
import dev.glchd.seedmap.config.SeedMapConfig;
import dev.glchd.seedmap.map.MapWorld;
import dev.glchd.seedmap.render.Icons;
import dev.glchd.seedmap.render.MapLookup;
import dev.glchd.seedmap.render.MapTexture;
import dev.glchd.seedmap.render.MobMarkers;
import dev.glchd.seedmap.render.StructureMarkers;
import dev.glchd.seedmap.render.TerrainBuilder;
import dev.glchd.seedmap.seed.StructureEngine;
import dev.glchd.seedmap.seed.StructureKind;
import dev.glchd.seedmap.waypoint.Waypoint;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.network.chat.Component;
import net.minecraft.server.permissions.Permissions;
import org.jspecify.annotations.Nullable;

/**
 * Full-screen world map. The terrain is rasterised at the real framebuffer resolution on a worker thread (so it is crisp at
 * any GUI scale and panning/zooming never stalls a frame); the previous raster is re-projected every frame until the new one
 * arrives, which also gives smooth zooming. Structures, mobs and waypoints are drawn on top as crisp pixel icons.
 */
public class WorldMapScreen extends Screen {
	private static double lastCx, lastCz;
	private static float lastBpp = 1f;
	private static String lastDim = "";
	private static boolean hasLast;
	private static final ExecutorService RASTER = Executors.newSingleThreadExecutor(r -> {
		Thread t = new Thread(r, "SeedMap-raster");
		t.setDaemon(true);
		t.setPriority(Thread.NORM_PRIORITY - 1);
		return t;
	});

	private final @Nullable Screen parent;
	private MapTexture tex;
	private TerrainBuilder.Buffer current;
	private volatile TerrainBuilder.Buffer ready;
	private int[] spare;
	private final AtomicBoolean building = new AtomicBoolean();
	private TerrainBuilder.Options currentOptions;
	private long lastBuildStart;
	private long builtSeedStamp = -1;
	private int fbW, fbH;
	private double sc = 1;

	/** View: centre in world blocks, blocks per framebuffer pixel. */
	private double cx, cz;
	private float bpp = 1f;
	private float targetBpp = 1f;
	private double anchorWx, anchorWz, anchorGx, anchorGy;
	private boolean anchored;
	private long lastFrameNs;
	private boolean dirty = true;

	private MapWorld world;
	private String dim = "";
	private int hoverX, hoverZ;
	private boolean hoverValid;
	private MapLookup.Info hoverInfo;
	private MapLookup hoverLookup;

	// overlays
	private List<StructureEngine.Mark> marks = new ArrayList<>();
	private List<StructureMarkers.Cluster> clusters = new ArrayList<>();
	private List<MobMarkers.Mob> mobs = new ArrayList<>();
	private int missingStructureCells;
	private StructureMarkers.Cluster hoverCluster;
	private MobMarkers.Mob hoverMob;
	private Waypoint hoverWaypoint;
	private final Map<StructureKind, Integer> kindCounts = new EnumMap<>(StructureKind.class);
	private final Map<MobMarkers.Category, Integer> catCounts = new EnumMap<>(MobMarkers.Category.class);
	private final List<Row> rows = new ArrayList<>();
	private record Row(int x, int y, int w, int h, Runnable action) {
	}
	private boolean sectionStructures = true, sectionMobs = true;

	// context menu
	private boolean menuOpen;
	private int menuX, menuY, menuWx, menuWz;
	private StructureEngine.Mark menuMark;
	private final List<String> menuItems = new ArrayList<>();

	private Button viewButton, seedButton, legendButton;
	public long lastRealPixels, lastSeedPixels;

	public WorldMapScreen(@Nullable Screen parent) {
		super(Component.translatable("seed_map.screen.world_map"));
		this.parent = parent;
	}

	// ------------------------------------------------------------------ test / API hooks
	public double centerX() {
		return cx;
	}

	public double centerZ() {
		return cz;
	}

	/** Blocks per framebuffer pixel. */
	public float blocksPerPixel() {
		return bpp;
	}

	public void setView(double cx, double cz, float bpp) {
		this.cx = cx;
		this.cz = cz;
		this.bpp = Math.max(0.125f, Math.min(2048f, bpp));
		this.targetBpp = this.bpp;
		this.anchored = false;
		this.dirty = true;
	}

	public void forceRebuild() {
		this.dirty = true;
	}

	/** True while anything the view depends on is still being computed. */
	public boolean seedBusy() {
		return world != null && (world.seed.busy() > 0 || building.get() || dirty || missingStructureCells > 0
			|| (world.seed.structures(dim) != null && world.seed.structures(dim).pendingCells() > 0)
			|| builtSeedStamp != seedStamp());
	}

	public String busyReason() {
		StructureEngine se = world.seed.structures(dim);
		return "seedBusy=" + world.seed.busy() + " building=" + building.get() + " dirty=" + dirty + " missingCells=" + missingStructureCells
			+ " pending=" + (se == null ? -1 : se.pendingCells()) + " stamp " + builtSeedStamp + " vs " + seedStamp();
	}

	public boolean hasStructures() {
		return !marks.isEmpty();
	}

	public int structureIconCount() {
		return clusters.size();
	}

	public void setLegend(boolean open) {
		SeedMapConfig.get().worldMapLegend = open;
		if (legendButton != null) {
			legendButton.setMessage(legendLabel());
		}
	}

	private long seedStamp() {
		return world.seed.generated.get() + world.seed.loadedFromDisk.get();
	}

	// ------------------------------------------------------------------ setup
	@Override
	protected void init() {
		Minecraft mc = Minecraft.getInstance();
		world = MapWorld.current();
		dim = mc.level.dimension().identifier().toString();
		if (tex == null) {
			if (hasLast && dim.equals(lastDim)) {
				cx = lastCx;
				cz = lastCz;
				bpp = lastBpp;
			} else {
				cx = mc.player.getX();
				cz = mc.player.getZ();
				bpp = 1f;
			}
			targetBpp = bpp;
		}
		dirty = true;
		SeedMapConfig cfg = SeedMapConfig.get();
		int n = 7;
		int bw = Math.max(36, Math.min(80, (width - 8) / n - 2));
		int x = 4;
		viewButton = addRenderableWidget(Button.builder(viewLabel(), b -> {
			cfg.worldMapView = cfg.worldMapView == SeedMapConfig.MapView.TERRAIN ? SeedMapConfig.MapView.BIOMES : SeedMapConfig.MapView.TERRAIN;
			SeedMapConfig.save();
			b.setMessage(viewLabel());
			dirty = true;
		}).bounds(x, 4, bw, 20).tooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal("Switch between terrain colours and a flat biome map"))).build());
		x += bw + 2;
		seedButton = addRenderableWidget(Button.builder(seedLabel(), b -> {
			cfg.worldMapSeedLayer = !cfg.worldMapSeedLayer;
			SeedMapConfig.save();
			b.setMessage(seedLabel());
			dirty = true;
		}).bounds(x, 4, bw, 20).tooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal("Render unexplored terrain from the world seed (N)"))).build());
		x += bw + 2;
		addRenderableWidget(Button.builder(Component.literal("Seed..."), b -> mc.gui.setScreen(new SeedScreen(this))).bounds(x, 4, bw, 20)
			.tooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal("Enter the world seed"))).build());
		x += bw + 2;
		addRenderableWidget(Button.builder(Component.literal("Waypoints"), b -> mc.gui.setScreen(new WaypointListScreen(this))).bounds(x, 4, bw, 20).build());
		x += bw + 2;
		addRenderableWidget(Button.builder(Component.literal("Center"), b -> {
			cx = mc.player.getX();
			cz = mc.player.getZ();
			anchored = false;
			dirty = true;
		}).bounds(x, 4, bw, 20).tooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal("Centre on you (C)"))).build());
		x += bw + 2;
		legendButton = addRenderableWidget(Button.builder(legendLabel(), b -> {
			cfg.worldMapLegend = !cfg.worldMapLegend;
			SeedMapConfig.save();
			b.setMessage(legendLabel());
		}).bounds(x, 4, bw, 20).tooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal("Show / hide the legend and layer filters (L)"))).build());
		x += bw + 2;
		addRenderableWidget(Button.builder(Component.literal("Settings"), b -> mc.gui.setScreen(new ConfigScreen(this))).bounds(x, 4, bw, 20).build());
	}

	private Component viewLabel() {
		return Component.literal(SeedMapConfig.get().worldMapView == SeedMapConfig.MapView.TERRAIN ? "Terrain" : "Biomes");
	}

	private Component seedLabel() {
		return Component.literal("Seed: " + (SeedMapConfig.get().worldMapSeedLayer ? "On" : "Off"));
	}

	private Component legendLabel() {
		return Component.literal(SeedMapConfig.get().worldMapLegend ? "Legend: On" : "Legend: Off");
	}

	@Override
	public void removed() {
		hasLast = true;
		lastCx = cx;
		lastCz = cz;
		lastBpp = bpp;
		lastDim = dim;
		if (tex != null) {
			tex.close();
			tex = null;
		}
		current = null;
		ready = null;
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor graphics) { int mouseX = graphics.mouseX(); int mouseY = graphics.mouseY(); float a = graphics.partialTicks();
		// the map covers the whole screen
	}

	// ------------------------------------------------------------------ coordinates
	private double worldX(double gx) {
		return cx + (gx * sc - fbW / 2.0) * bpp;
	}

	private double worldZ(double gy) {
		return cz + (gy * sc - fbH / 2.0) * bpp;
	}

	private double screenX(double wx) {
		return ((wx - cx) / bpp + fbW / 2.0) / sc;
	}

	private double screenY(double wz) {
		return ((wz - cz) / bpp + fbH / 2.0) / sc;
	}

	// ------------------------------------------------------------------ raster scheduling
	private TerrainBuilder.Options options() {
		SeedMapConfig cfg = SeedMapConfig.get();
		return new TerrainBuilder.Options(cfg.worldMapView == SeedMapConfig.MapView.BIOMES, cfg.worldMapSeedLayer && world.seed.hasSeed(), cfg.heightShading,
			cfg.blendEdges, true);
	}

	private boolean bufferStale(TerrainBuilder.Buffer b, TerrainBuilder.Options o, long now) {
		if (b == null || dirty || !o.equals(currentOptions)) {
			return true;
		}
		double ratio = b.bpp / bpp;
		if (ratio < 0.82 || ratio > 1.22) {
			return true;
		}
		double vl = worldX(0), vr = worldX(width), vt = worldZ(0), vb = worldZ(height);
		double pad = 0.02 * (vr - vl);
		if (vl - pad < b.left() || vr + pad > b.left() + b.w * b.bpp || vt - pad < b.top() || vb + pad > b.top() + b.h * b.bpp) {
			return true;
		}
		return o.useSeed() && builtSeedStamp != seedStamp() && now - lastBuildStart > 300;
	}

	private void scheduleBuild(TerrainBuilder.Options o, long now) {
		if (!building.compareAndSet(false, true)) {
			return;
		}
		dirty = false;
		lastBuildStart = now;
		final int w = Math.min(8192, (int) (fbW * 1.2)), h = Math.min(8192, (int) (fbH * 1.2));
		final double bcx = cx, bcz = cz;
		final float bb = bpp;
		final MapWorld wd = world;
		final String dm = dim;
		final long stamp = seedStamp();
		final int[] reuse = spare;
		spare = null;
		// make sure the seed tiles under the new raster are requested (client thread)
		if (o.useSeed()) {
			MapLookup lk = new MapLookup(world, dim);
			lk.requestSeedTiles(bcx - w * bb / 2, bcz - h * bb / 2, bcx + w * bb / 2, bcz + h * bb / 2, bb, bcx, bcz);
		}
		currentOptions = o;
		RASTER.execute(() -> {
			try {
				TerrainBuilder.Buffer buf = TerrainBuilder.build(wd, dm, o, w, h, bcx, bcz, bb, reuse);
				buf.seedStamp = stamp;
				ready = buf;
			} catch (Throwable t) {
				t.printStackTrace();
			} finally {
				building.set(false);
			}
		});
	}

	private void adoptReady() {
		TerrainBuilder.Buffer r = ready;
		if (r == null) {
			return;
		}
		ready = null;
		if (tex == null) {
			tex = new MapTexture("worldmap", r.w, r.h);
		} else {
			tex.resize(r.w, r.h);
		}
		tex.upload(r.px);
		if (current != null) {
			spare = current.px;
		}
		current = r;
		builtSeedStamp = r.seedStamp;
		lastRealPixels = r.real;
		lastSeedPixels = r.seed;
	}

	// ------------------------------------------------------------------ frame
	/** Frame-time statistics (nanoseconds spent building the frame on the render thread). */
	public static volatile long renderNanos, renderFrames;

	@Override
	public void extractRenderState(GuiGraphicsExtractor g) { int mouseX = g.mouseX(); int mouseY = g.mouseY(); float a = g.partialTicks();
		long t0 = System.nanoTime();
		extractInner(g, mouseX, mouseY, a);
		renderNanos += System.nanoTime() - t0;
		renderFrames++;
	}

	/** Cluster list of the last frame (test hook). */
	public List<StructureMarkers.Cluster> clusters() {
		return clusters;
	}

	public int mobCount() {
		return mobs.size();
	}

	public int guiWidthPx() {
		return width;
	}

	public double guiScale() {
		return sc;
	}

	public double guiXOf(double wx) {
		return screenX(wx);
	}

	public double guiYOf(double wz) {
		return screenY(wz);
	}

	private void extractInner(GuiGraphicsExtractor g, int mouseX, int mouseY, float a) {
		if (world == null) {
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		SeedMapConfig cfg = SeedMapConfig.get();
		fbW = mc.getWindow().getWidth();
		fbH = mc.getWindow().getHeight();
		sc = fbW / (double) width;
		long now = System.currentTimeMillis();
		long ns = System.nanoTime();
		float dt = lastFrameNs == 0 ? 0.016f : Math.min(0.1f, (ns - lastFrameNs) / 1e9f);
		lastFrameNs = ns;
		animateZoom(dt);
		adoptReady();
		TerrainBuilder.Options o = options();
		if (bufferStale(current, o, now)) {
			scheduleBuild(o, now);
		}

		// ---- terrain
		g.fill(0, 0, width, height, 0xFF0F1115);
		if (current != null && tex != null) {
			double s = current.bpp / bpp;
			// the raster's top-left in framebuffer pixels relative to the screen's top-left
			double vleft = cx - fbW / 2.0 * bpp, vtop = cz - fbH / 2.0 * bpp;
			int dx = (int) Math.round((current.left() - vleft) / bpp);
			int dy = (int) Math.round((current.top() - vtop) / bpp);
			int dw = (int) Math.round(current.w * s), dh = (int) Math.round(current.h * s);
			g.pose().pushMatrix();
			g.pose().scale((float) (1.0 / sc), (float) (1.0 / sc));
			g.blit(GuiPipeline.TEXTURED, tex.id, dx, dy, 0, 0, dw, dh, current.w, current.h, current.w, current.h);
			g.pose().popMatrix();
		}
		if (cfg.worldMapGrid) {
			drawGrid(g);
		}

		// ---- gather markers
		gatherMarkers(mc, cfg, a);
		hoverWaypoint = null;
		hoverMob = null;
		hoverCluster = null;
		rows.clear();
		boolean overPanel = cfg.worldMapLegend && mouseX >= panelX() && mouseY >= 28;

		// mobs + other players
		if (cfg.worldMapShowMobs) {
			double bestD = 1e9;
			for (MobMarkers.Mob m : mobs) {
				double sx = screenX(m.x()), sy = screenY(m.z());
				if (sx < -12 || sy < -12 || sx > width + 12 || sy > height + 12) {
					continue;
				}
				double yaw = Math.toRadians(m.yaw());
				MobMarkers.draw(g, m, sx, sy, cfg.mobIconSize, -Math.sin(yaw), Math.cos(yaw));
				double d = Math.hypot(mouseX - sx, mouseY - sy);
				if (d < 7 && d < bestD && !overPanel) {
					bestD = d;
					hoverMob = m;
				}
				if (m.cat() == MobMarkers.Category.PLAYER) {
					String n = m.name().getString();
					g.text(font, n, (int) Math.round(sx) - font.width(n) / 2, (int) Math.round(sy) - 15, 0xFFFFFFFF, true);
				}
			}
		}
		// footprints + structure icons
		float sIcon = cfg.structureIconSize;
		if (cfg.showStructures) {
			for (StructureMarkers.Cluster c : clusters) {
				if (c.members.size() == 1) {
					StructureEngine.Mark m = c.head;
					double w = m.sizeX() / bpp / sc, h = m.sizeZ() / bpp / sc;
					if (w >= 26 && h >= 26) {
						int x0 = (int) Math.round(c.sx - w / 2), y0 = (int) Math.round(c.sy - h / 2);
						g.outline(x0, y0, (int) w, (int) h, 0xB0000000 | m.kind().color);
					}
				}
			}
			float hit = Icons.snappedSize("village", sIcon) / 2f + 1;
			for (StructureMarkers.Cluster c : clusters) {
				StructureMarkers.draw(g, font, c, c.sx, c.sy, sIcon);
				if (!overPanel && Math.abs(mouseX - c.sx) <= hit && Math.abs(mouseY - c.sy) <= hit && hoverCluster == null) {
					hoverCluster = c;
				}
			}
		}
		// waypoints
		if (cfg.worldMapShowWaypoints) {
			for (Waypoint w : world.waypoints.inDimension(dim)) {
				if (!w.visible) {
					continue;
				}
				int sx = (int) Math.round(screenX(w.x + 0.5));
				int sy = (int) Math.round(screenY(w.z + 0.5));
				if (sx < -20 || sy < -20 || sx > width + 20 || sy > height + 20) {
					continue;
				}
				int col = 0xFF000000 | w.color;
				g.fill(sx - 5, sy - 5, sx + 6, sy + 6, 0xFF000000);
				g.fill(sx - 4, sy - 4, sx + 5, sy + 5, col);
				int lum = ((w.color >> 16 & 255) * 3 + (w.color >> 8 & 255) * 6 + (w.color & 255)) / 10;
				g.text(font, w.initial(), sx - font.width(w.initial()) / 2, sy - 4, lum > 140 ? 0xFF000000 : 0xFFFFFFFF, false);
				boolean over = Math.abs(mouseX - sx) <= 6 && Math.abs(mouseY - sy) <= 6;
				if (over && !overPanel) {
					hoverWaypoint = w;
				}
				if (bpp * sc <= 16 || over) {
					int lw = font.width(w.name);
					g.fill(sx - lw / 2 - 2, sy + 7, sx + lw / 2 + 2, sy + 18, 0xA0000000);
					g.text(font, w.name, sx - lw / 2, sy + 9, 0xFFFFFFFF, false);
				}
			}
		}
		// you
		if (cfg.worldMapShowPlayers) {
			double sx = screenX(mc.player.getX(a)), sy = screenY(mc.player.getZ(a));
			if (sx > -12 && sy > -12 && sx < width + 12 && sy < height + 12) {
				double yaw = Math.toRadians(mc.player.getViewYRot(a));
				// forward on a north-up map = (-sin yaw, cos yaw) in (x, z); arrow sprite points up (= -z) at yaw 180
				Icons.drawRotated(g, "mob:arrow", sx, sy, 11, Math.PI + yaw, 0xFFFFFFFF);
			}
		}

		// ---- hover read-out
		hoverValid = mouseY > 26 && !menuOpen && !overPanel;
		if (mouseY > 26) {
			hoverX = (int) Math.floor(worldX(mouseX));
			hoverZ = (int) Math.floor(worldZ(mouseY));
			if (hoverLookup == null) {
				hoverLookup = new MapLookup(world, dim);
			}
			hoverLookup.useSeed = cfg.worldMapSeedLayer && world.seed.hasSeed();
			hoverInfo = hoverLookup.info(hoverX, hoverZ);
		}
		drawStatusBar(g, mc);
		if (cfg.worldMapLegend) {
			drawLegend(g, mouseX, mouseY);
		}
		super.extractRenderState(g);
		if (menuOpen) {
			drawMenu(g, mouseX, mouseY);
		} else {
			drawTooltips(g, mc, mouseX, mouseY);
		}
	}

	private void animateZoom(float dt) {
		if (Math.abs(Math.log(targetBpp / bpp)) > 0.001) {
			double k = 1 - Math.exp(-dt * 14.0);
			bpp = (float) (bpp * Math.pow(targetBpp / bpp, k));
			if (anchored) {
				cx = anchorWx - (anchorGx * sc - fbW / 2.0) * bpp;
				cz = anchorWz - (anchorGy * sc - fbH / 2.0) * bpp;
			}
		} else if (bpp != targetBpp) {
			bpp = targetBpp;
			if (anchored) {
				cx = anchorWx - (anchorGx * sc - fbW / 2.0) * bpp;
				cz = anchorWz - (anchorGy * sc - fbH / 2.0) * bpp;
			}
		}
	}

	private void gatherMarkers(Minecraft mc, SeedMapConfig cfg, float a) {
		marks = new ArrayList<>();
		missingStructureCells = 0;
		kindCounts.clear();
		catCounts.clear();
		if (cfg.showStructures && world.seed.hasSeed()) {
			double l = worldX(0), r = worldX(width), t = worldZ(0), b = worldZ(height);
			missingStructureCells = world.seed.structuresIn(dim, l - 64, t - 64, r + 64, b + 64, marks, 100);
			double gpp = bpp * sc;
			for (StructureEngine.Mark m : marks) {
				kindCounts.merge(m.kind(), 1, Integer::sum);
			}
			marks.removeIf(m -> !StructureMarkers.shownAt(m.kind(), gpp));
			double minDist = Icons.snappedSize("village", cfg.structureIconSize) * (gpp >= 3.5 ? 1.5 : 0.95);
			clusters = StructureMarkers.cluster(marks, new double[]{worldX(0), worldZ(0), gpp}, minDist, width, height);
		} else {
			clusters = new ArrayList<>();
		}
		if (cfg.worldMapShowMobs) {
			List<MobMarkers.Mob> all = MobMarkers.collect(mc, mc.level, a, 0);
			mobs = all;
			for (MobMarkers.Mob m : all) {
				catCounts.merge(m.cat(), 1, Integer::sum);
			}
		} else {
			mobs = new ArrayList<>();
		}
	}

	private void drawGrid(GuiGraphicsExtractor g) {
		double span = bpp * sc * 64; // aim for ~64 GUI px between lines
		double step = 16;
		while (step < span) {
			step *= 2;
		}
		double x = Math.floor(worldX(0) / step) * step;
		for (; x < worldX(width); x += step) {
			int sx = (int) Math.round(screenX(x));
			g.verticalLine(sx, 0, height, 0x40FFFFFF);
		}
		double z = Math.floor(worldZ(0) / step) * step;
		for (; z < worldZ(height); z += step) {
			int sy = (int) Math.round(screenY(z));
			g.horizontalLine(0, width, sy, 0x40FFFFFF);
		}
	}

	private void drawStatusBar(GuiGraphicsExtractor g, Minecraft mc) {
		int h = 22;
		g.fill(0, height - h, width, height, 0xB0000000);
		String left = "";
		if (hoverValid) {
			String biome = "";
			String hh = "";
			String src = "";
			if (hoverInfo != null) {
				String id = hoverInfo.biome();
				String key = id.contains(":") ? "biome." + id.replace(':', '.') : "biome.minecraft." + id;
				biome = "  " + Component.translatable(key).getString();
				hh = "  Y " + hoverInfo.height();
				src = hoverInfo.explored() ? "  [explored]" : "  [seed]";
			}
			left = "X " + hoverX + "  Z " + hoverZ + hh + biome + src;
		}
		g.text(font, left, 4, height - 20, 0xFFFFFFFF, false);
		String right;
		if (!world.seed.hasSeed()) {
			right = "No seed set - press Seed... to render unexplored areas";
		} else {
			String note = world.seed.dimensionNote(dim);
			boolean busy = seedBusy();
			right = "Seed " + world.seed.seed() + (world.seed.standalone() || !world.singleplayer ? " (vanilla " + world.seed.preset() + ")" : " (server)")
				+ "  tiles " + world.seed.cachedTiles(dim) + (busy ? "  working..." : "  idle")
				+ (note.isEmpty() ? "" : "  - " + note);
		}
		float gp = (float) (bpp * sc);
		right += "   " + (gp >= 1 ? String.format("%.0f", gp) + " blocks/px" : String.format("%.2f", gp) + " b/px");
		g.text(font, right, 4, height - 10, 0xFFDDDDDD, false);
	}

	// ------------------------------------------------------------------ legend / filters
	private int panelW() {
		return 138;
	}

	private int panelX() {
		return width - panelW() - 4;
	}

	private void drawLegend(GuiGraphicsExtractor g, int mx, int my) {
		SeedMapConfig cfg = SeedMapConfig.get();
		int x = panelX(), w = panelW();
		int y = 28;
		List<Object[]> lines = new ArrayList<>(); // {type, label, iconId/color, count, active, action}
		// header rows are drawn the same way, sections can collapse
		lines.add(new Object[]{"H", "Structures", cfg.showStructures, sectionStructures, (Runnable) () -> {
			if (kindCounts.isEmpty() && !cfg.showStructures) {
				cfg.showStructures = true;
			} else {
				sectionStructures = !sectionStructures;
			}
		}, (Runnable) () -> {
			cfg.showStructures = !cfg.showStructures;
			SeedMapConfig.save();
		}});
		if (sectionStructures) {
			List<Map.Entry<StructureKind, Integer>> es = new ArrayList<>(kindCounts.entrySet());
			es.sort((a, b) -> b.getValue() - a.getValue());
			int shown = 0;
			for (Map.Entry<StructureKind, Integer> e : es) {
				if (shown++ >= 11) {
					break;
				}
				StructureKind k = e.getKey();
				lines.add(new Object[]{"S", k.label, Icons.structureId(k), e.getValue(), StructureMarkers.visible(k), (Runnable) () -> StructureMarkers.toggle(k)});
			}
			if (es.isEmpty()) {
				lines.add(new Object[]{"T", !world.seed.hasSeed() ? "needs a seed" : missingStructureCells > 0 ? "searching..." : "none in view"});
			}
		}
		lines.add(new Object[]{"H", "Mobs", cfg.worldMapShowMobs, sectionMobs, (Runnable) () -> sectionMobs = !sectionMobs, (Runnable) () -> {
			cfg.worldMapShowMobs = !cfg.worldMapShowMobs;
			SeedMapConfig.save();
		}});
		if (sectionMobs) {
			for (MobMarkers.Category c : MobMarkers.Category.values()) {
				lines.add(new Object[]{"M", c.label, c.iconId(), catCounts.getOrDefault(c, 0), MobMarkers.enabled(c), (Runnable) () -> MobMarkers.toggle(c)});
			}
		}
		lines.add(new Object[]{"L", "Waypoints", cfg.worldMapShowWaypoints, (Runnable) () -> {
			cfg.worldMapShowWaypoints = !cfg.worldMapShowWaypoints;
			SeedMapConfig.save();
		}});
		lines.add(new Object[]{"L", "Grid", cfg.worldMapGrid, (Runnable) () -> {
			cfg.worldMapGrid = !cfg.worldMapGrid;
			SeedMapConfig.save();
		}});
		int rowH = 11;
		int h = lines.size() * rowH + 6;
		g.fill(x - 1, y - 1, x + w + 1, y + h + 1, 0xFF000000);
		g.fill(x, y, x + w, y + h, 0xD8181A20);
		int ry = y + 3;
		for (Object[] l : lines) {
			String type = (String) l[0];
			boolean hover = mx >= x && mx < x + w && my >= ry && my < ry + rowH;
			switch (type) {
				case "H" -> {
					boolean on = (Boolean) l[2];
					boolean open = (Boolean) l[3];
					if (hover) {
						g.fill(x + 1, ry, x + w - 1, ry + rowH, 0x403A5FA0);
					}
					g.text(font, (open ? "v " : "> ") + l[1], x + 4, ry + 2, on ? 0xFFFFFFFF : 0xFF888888, false);
					String cb = on ? "[x]" : "[ ]";
					g.text(font, cb, x + w - font.width(cb) - 4, ry + 2, on ? 0xFF9BE59B : 0xFF888888, false);
					rows.add(new Row(x, ry, w - 30, rowH, (Runnable) l[4]));
					rows.add(new Row(x + w - 30, ry, 30, rowH, (Runnable) l[5]));
				}
				case "S", "M" -> {
					boolean active = (Boolean) l[4];
					if (hover) {
						g.fill(x + 1, ry, x + w - 1, ry + rowH, 0x403A5FA0);
					}
					Icons.draw(g, (String) l[2], x + 10, ry + rowH / 2.0, 9, active ? 0xFFFFFFFF : 0x60FFFFFF);
					String cnt = String.valueOf(l[3]);
					String lab = font.plainSubstrByWidth((String) l[1], w - 28 - font.width(cnt) - 4);
					g.text(font, lab, x + 20, ry + 2, active ? 0xFFE8E8E8 : 0xFF707070, false);
					g.text(font, cnt, x + w - font.width(cnt) - 4, ry + 2, active ? 0xFFB0B0B0 : 0xFF606060, false);
					rows.add(new Row(x, ry, w, rowH, (Runnable) l[5]));
				}
				case "L" -> {
					boolean on = (Boolean) l[2];
					if (hover) {
						g.fill(x + 1, ry, x + w - 1, ry + rowH, 0x403A5FA0);
					}
					g.text(font, "  " + l[1], x + 4, ry + 2, on ? 0xFFE8E8E8 : 0xFF707070, false);
					String cb = on ? "[x]" : "[ ]";
					g.text(font, cb, x + w - font.width(cb) - 4, ry + 2, on ? 0xFF9BE59B : 0xFF888888, false);
					rows.add(new Row(x, ry, w, rowH, (Runnable) l[3]));
				}
				default -> g.text(font, "  " + l[1], x + 4, ry + 2, 0xFF909090, false);
			}
			ry += rowH;
		}
	}

	// ------------------------------------------------------------------ tooltips and menu
	private void drawTooltips(GuiGraphicsExtractor g, Minecraft mc, int mx, int my) {
		List<String> lines = new ArrayList<>();
		if (hoverWaypoint != null) {
			lines.add("\u00a7f" + hoverWaypoint.name);
			lines.add("\u00a77" + hoverWaypoint.x + ", " + hoverWaypoint.y + ", " + hoverWaypoint.z);
			lines.add("\u00a78Click to edit");
		} else if (hoverCluster != null) {
			StructureMarkers.Cluster c = hoverCluster;
			if (c.members.size() == 1) {
				StructureEngine.Mark m = c.head;
				lines.add("\u00a7f" + m.kind().label);
				String variant = StructureMarkers.prettyName(m.id());
				if (variant.toLowerCase().startsWith(m.kind().label.toLowerCase())) {
					variant = variant.substring(m.kind().label.length()).trim();
				}
				if (!variant.isEmpty() && !variant.equalsIgnoreCase(m.kind().label)) {
					lines.add("\u00a77" + variant);
				}
				lines.add("\u00a77X " + m.x() + "  Z " + m.z() + "  (" + (int) Math.hypot(m.x() - mc.player.getX(), m.z() - mc.player.getZ()) + " blocks)");
				lines.add("\u00a78Predicted from the seed - click to add a waypoint");
			} else {
				lines.add("\u00a7f" + c.members.size() + " structures here (zoom in)");
				Map<String, Integer> byKind = new java.util.LinkedHashMap<>();
				for (StructureEngine.Mark m : c.members) {
					byKind.merge(m.kind().label, 1, Integer::sum);
				}
				for (Map.Entry<String, Integer> e : byKind.entrySet()) {
					lines.add("\u00a77" + e.getValue() + " x " + e.getKey());
				}
			}
		} else if (hoverMob != null) {
			MobMarkers.Mob m = hoverMob;
			lines.add("\u00a7f" + m.name().getString());
			lines.add("\u00a77" + m.cat().label + "  " + (int) Math.hypot(m.x() - mc.player.getX(), m.z() - mc.player.getZ()) + " blocks"
				+ (Math.abs(m.dy()) > 4.5 ? (m.dy() > 0 ? "  \u2191 " : "  \u2193 ") + (int) Math.abs(m.dy()) : ""));
		}
		if (lines.isEmpty()) {
			return;
		}
		int w = 0;
		for (String s : lines) {
			w = Math.max(w, font.width(s));
		}
		int h = lines.size() * 10 + 6;
		int x = Math.min(mx + 10, width - w - 8);
		int y = Math.min(my + 10, height - h - 24);
		g.fill(x - 1, y - 1, x + w + 7, y + h + 1, 0xF0100010);
		g.fill(x, y, x + w + 6, y + h, 0xF0201830);
		g.outline(x, y, w + 6, h, 0xFF5028A0);
		int ty = y + 3;
		for (String s : lines) {
			g.text(font, s, x + 3, ty, 0xFFFFFFFF, false);
			ty += 10;
		}
	}

	private void drawMenu(GuiGraphicsExtractor g, int mx, int my) {
		int w = 0;
		for (String s : menuItems) {
			w = Math.max(w, font.width(s));
		}
		w += 10;
		int h = menuItems.size() * 12 + 4;
		int x = Math.min(menuX, width - w - 2);
		int y = Math.min(menuY, height - h - 24);
		menuDrawX = x;
		menuDrawY = y;
		menuDrawW = w;
		g.fill(x - 1, y - 1, x + w + 1, y + h + 1, 0xFF000000);
		g.fill(x, y, x + w, y + h, 0xF0202020);
		for (int i = 0; i < menuItems.size(); i++) {
			int iy = y + 2 + i * 12;
			boolean hov = mx >= x && mx < x + w && my >= iy && my < iy + 12;
			if (hov) {
				g.fill(x + 1, iy, x + w - 1, iy + 12, 0xFF3A5FA0);
			}
			g.text(font, menuItems.get(i), x + 5, iy + 2, 0xFFFFFFFF, false);
		}
		g.text(font, "X " + menuWx + "  Z " + menuWz, x + 1, y - 11, 0xFFFFFFFF, true);
	}

	private int menuDrawX, menuDrawY, menuDrawW;

	// ------------------------------------------------------------------ input
	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		double mx = event.x();
		double my = event.y();
		if (menuOpen) {
			int idx = (int) ((my - menuDrawY - 2) / 12);
			if (mx >= menuDrawX && mx < menuDrawX + menuDrawW && idx >= 0 && idx < menuItems.size() && event.button() == 0) {
				runMenu(menuItems.get(idx));
			}
			menuOpen = false;
			return true;
		}
		if (super.mouseClicked(event, doubleClick)) {
			return true;
		}
		if (my <= 26) {
			return false;
		}
		Minecraft mc = Minecraft.getInstance();
		if (event.button() == 0) {
			for (Row r : rows) {
				if (mx >= r.x && mx < r.x + r.w && my >= r.y && my < r.y + r.h) {
					r.action.run();
					return true;
				}
			}
			if (hoverWaypoint != null) {
				Waypoint w = hoverWaypoint;
				mc.gui.setScreen(new WaypointEditScreen(this, w, w.x, w.y, w.z));
				return true;
			}
			if (hoverCluster != null) {
				StructureEngine.Mark m = hoverCluster.head;
				if (hoverCluster.members.size() == 1) {
					mc.gui.setScreen(new WaypointEditScreen(this, null, m.x(), Math.max(m.y(), 64), m.z(), m.kind().label));
				} else {
					targetBpp = Math.max(0.25f, targetBpp / 2.5f);
					anchored = true;
					anchorGx = mx;
					anchorGy = my;
					anchorWx = worldX(mx);
					anchorWz = worldZ(my);
				}
				return true;
			}
			return true;
		}
		if (event.button() == 1) {
			menuOpen = true;
			menuX = (int) mx;
			menuY = (int) my;
			menuWx = (int) Math.floor(worldX(mx));
			menuWz = (int) Math.floor(worldZ(my));
			menuMark = hoverCluster != null && hoverCluster.members.size() == 1 ? hoverCluster.head : null;
			menuItems.clear();
			if (menuMark != null) {
				menuWx = menuMark.x();
				menuWz = menuMark.z();
				menuItems.add("Waypoint: " + menuMark.kind().label);
			}
			menuItems.add("Create waypoint here");
			if (mc.player.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER)) {
				menuItems.add("Teleport here");
			}
			menuItems.add("Center map here");
			menuItems.add("Copy coordinates");
			return true;
		}
		return false;
	}

	private int heightForMenu() {
		if (menuMark != null) {
			return Math.max(menuMark.y(), 64);
		}
		MapLookup.Info info = new MapLookup(world, dim).info(menuWx, menuWz);
		return info != null ? info.height() + 1 : Minecraft.getInstance().player.getBlockY();
	}

	private void runMenu(String item) {
		Minecraft mc = Minecraft.getInstance();
		if (item.startsWith("Waypoint: ")) {
			mc.gui.setScreen(new WaypointEditScreen(this, null, menuWx, heightForMenu(), menuWz, menuMark.kind().label));
			return;
		}
		switch (item) {
			case "Create waypoint here" -> mc.gui.setScreen(new WaypointEditScreen(this, null, menuWx, heightForMenu(), menuWz));
			case "Teleport here" -> {
				mc.player.connection.sendCommand("tp @s " + menuWx + " " + heightForMenu() + " " + menuWz);
				onClose();
			}
			case "Center map here" -> {
				cx = menuWx;
				cz = menuWz;
				anchored = false;
				dirty = true;
			}
			case "Copy coordinates" -> mc.keyboardHandler.setClipboard(menuWx + " " + heightForMenu() + " " + menuWz);
			default -> {
			}
		}
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
		if (super.mouseDragged(event, dx, dy)) {
			return true;
		}
		if (event.button() == 0 || event.button() == 2) {
			cx -= dx * sc * bpp;
			cz -= dy * sc * bpp;
			anchored = false;
			return true;
		}
		return false;
	}

	@Override
	public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
		if (menuOpen) {
			return true;
		}
		zoomAt(x, y, scrollY > 0 ? 1 / 1.4f : 1.4f);
		return true;
	}

	private void zoomAt(double gx, double gy, float factor) {
		targetBpp = Math.max(0.125f, Math.min(2048f, targetBpp * factor));
		anchored = true;
		anchorGx = gx;
		anchorGy = gy;
		anchorWx = worldX(gx);
		anchorWz = worldZ(gy);
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (SeedMapMod.OPEN_MAP.matches(event)) {
			onClose();
			return true;
		}
		if (SeedMapMod.TOGGLE_SEED_LAYER.matches(event)) {
			SeedMapConfig cfg = SeedMapConfig.get();
			cfg.worldMapSeedLayer = !cfg.worldMapSeedLayer;
			SeedMapConfig.save();
			seedButton.setMessage(seedLabel());
			dirty = true;
			return true;
		}
		if (SeedMapMod.NEW_WAYPOINT.matches(event) && hoverValid) {
			Minecraft mc = Minecraft.getInstance();
			menuWx = hoverX;
			menuWz = hoverZ;
			menuMark = null;
			mc.gui.setScreen(new WaypointEditScreen(this, null, hoverX, heightForMenu(), hoverZ));
			return true;
		}
		int key = event.key();
		if (key == InputConstants.KEY_C || key == InputConstants.KEY_SPACE) {
			Minecraft mc = Minecraft.getInstance();
			cx = mc.player.getX();
			cz = mc.player.getZ();
			anchored = false;
			dirty = true;
			return true;
		}
		if (key == InputConstants.KEY_L) {
			setLegend(!SeedMapConfig.get().worldMapLegend);
			SeedMapConfig.save();
			return true;
		}
		if (key == InputConstants.KEY_EQUALS) {
			zoomAt(width / 2.0, height / 2.0, 1 / 1.4f);
			return true;
		}
		if (key == InputConstants.KEY_MINUS) {
			zoomAt(width / 2.0, height / 2.0, 1.4f);
			return true;
		}
		if (key == InputConstants.KEY_G) {
			SeedMapConfig.get().worldMapGrid = !SeedMapConfig.get().worldMapGrid;
			return true;
		}
		return super.keyPressed(event);
	}

	@Override
	public void onClose() {
		SeedMapConfig.save();
		Minecraft.getInstance().gui.setScreen(parent);
	}
}
