package dev.glchd.seedmap.test;

import dev.glchd.seedmap.color.SurfacePredictor;
import dev.glchd.seedmap.SeedMapMod;
import dev.glchd.seedmap.config.SeedMapConfig;
import dev.glchd.seedmap.gui.ConfigScreen;
import dev.glchd.seedmap.gui.SeedScreen;
import dev.glchd.seedmap.gui.WaypointListScreen;
import dev.glchd.seedmap.gui.WorldMapScreen;
import dev.glchd.seedmap.map.MapWorld;
import dev.glchd.seedmap.seed.SeedDimension;
import dev.glchd.seedmap.seed.SeedManager;
import dev.glchd.seedmap.seed.SeedTile;
import dev.glchd.seedmap.seed.TileGenerator;
import dev.glchd.seedmap.waypoint.Waypoint;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.Random;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestDedicatedServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestDedicatedServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.Heightmap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * End-to-end test of the Seed Map mod on a real client:
 * <ol>
 *   <li>Dedicated server with a known seed; the client types that seed (the multiplayer path), explores some terrain,
 *       and screenshots the minimap HUD, the world map with explored + seed-rendered terrain and zoomed out thousands of blocks.</li>
 *   <li>Seed-predicted terrain is compared to what the real server generates at random spots up to 2.5 km away.</li>
 *   <li>Same accuracy check in singleplayer, where the generator comes from the integrated server.</li>
 * </ol>
 */
public class SeedMapClientGameTest implements FabricClientGameTest {
	private static final Logger LOG = LoggerFactory.getLogger("SeedMapTest");
	private static final String SEED = "12345";
	private static final long SEED_L = 12345L;
	private static final String DIM = "minecraft:overworld";
	private final List<String> report = new ArrayList<>();

	private static void check(boolean cond, String msg) {
		if (!cond) {
			throw new AssertionError(msg);
		}
		LOG.info("[test] PASS: {}", msg);
	}

	private void note(String s) {
		LOG.info("[result] {}", s);
		report.add(s);
	}

	private static MapWorld world() {
		return MapWorld.current();
	}

	@Override
	public void runTest(ClientGameTestContext ctx) {
		Properties props = new Properties();
		props.setProperty("level-seed", SEED);
		props.setProperty("view-distance", "8");
		String only = System.getenv("SEEDMAP_ONLY");
		if (only == null || only.equals("mp")) {
		try (TestDedicatedServerContext server = ctx.worldBuilder().setUseConsistentSettings(false).adjustSettings(st -> st.setSeed(SEED)).createServer(props); TestDedicatedServerConnection conn = server.connect()) {
			conn.waitForChunksRender();
			if ("struct".equals(System.getenv("SEEDMAP_MODE"))) {
				server.runOnServer(sv -> {
					ServerPlayer p = sv.getPlayerList().getPlayers().get(0);
					p.setGameMode(GameType.CREATIVE);
				});
				ctx.runOnClient(mc -> world().setSeed(SEED, "normal", false));
				ctx.waitFor(mc -> world().seed.structures(DIM) != null, 600);
				structureCheck(ctx, server, "multiplayer", 0, 0, 40);
			} else {
				multiplayerPhase(ctx, server);
			}
		}
		}
		if (only == null || only.equals("sp")) {
			singleplayerPhase(ctx);
		}
		try {
			Files.writeString(Path.of("seedmap-test-report.txt"), String.join("\n", report) + "\n");
		} catch (IOException ignored) {
		}
	}

	// ------------------------------------------------------------------------------------------------ multiplayer
	private void multiplayerPhase(ClientGameTestContext ctx, TestDedicatedServerContext server) {
		server.runOnServer(s -> {
			ServerPlayer p = s.getPlayerList().getPlayers().get(0);
			p.setGameMode(GameType.CREATIVE);
			p.getAbilities().flying = true;
			p.onUpdateAbilities();
		});
		ctx.waitTicks(10);
		check(world() != null && !world().singleplayer, "client has a multiplayer map session (" + world().id + ")");
		check(!world().seed.hasSeed(), "no seed is known on a server until the user types it");

		// the user types the seed
		ctx.runOnClient(mc -> world().setSeed(SEED, "normal", false));
		check(world().seed.hasSeed() && world().seed.seed() == SEED_L, "typed seed parsed: " + world().seed.seed());

		// explore a blob of terrain around spawn so real data exists
		int[][] tour = {{190, 40}, {300, 40}, {300, 150}, {190, 150}, {90, 90}, {190, 40}};
		for (int[] t : tour) {
			teleportToSurface(server, t[0], t[1]);
			ctx.waitTicks(130);
		}
		long[] counts = new long[1];
		ctx.runOnClient(mc -> counts[0] = mc.level.getChunkSource().getLoadedChunksCount());
		LOG.info("client chunks loaded: {}", counts[0]);

		visualTour(ctx, server);
		// a second dimension's seed layer: the Nether renders (sliced) too
		// accuracy against the dedicated server's real chunks
		accuracy(ctx, server, "multiplayer (typed seed, vanilla preset)", 48, 2500);
		structureCheck(ctx, server, "multiplayer", 0, 0, 40);
		// death waypoint
		int before = ctx.computeOnClient(mc -> (int) world().waypoints.list.stream().filter(w -> w.name.startsWith("Death")).count());
		server.runOnServer(s -> s.getPlayerList().getPlayers().get(0).kill(s.overworld()));
		ctx.waitFor(mc -> mc.player != null && mc.player.isDeadOrDying(), 200);
		ctx.waitTicks(5);
		int after = ctx.computeOnClient(mc -> (int) world().waypoints.list.stream().filter(w -> w.name.startsWith("Death")).count());
		check(after == before + 1, "a death waypoint was created when the player died");
		ctx.takeScreenshot("seedmap-12-death");
		ctx.clickScreenButton("deathScreen.respawn");
		ctx.waitFor(mc -> mc.player != null && !mc.player.isDeadOrDying(), 200);
		ctx.waitTicks(20);
		note("Death waypoint created on death: yes");
		ctx.runOnClient(mc -> world().saveAll(true));
		try (var st = Files.walk(world().dir)) {
			long files = st.filter(f -> f.toString().endsWith(".smr")).count();
			long bytes = 0;
			try (var st2 = Files.walk(world().dir)) {
				bytes = st2.filter(f -> f.toString().endsWith(".smr")).mapToLong(f -> f.toFile().length()).sum();
			}
			check(files > 0, "explored regions persisted to disk: " + files + " region files, " + bytes / 1024 + " KiB in " + world().dir.getFileName());
			note("Persistence: " + files + " region files, " + bytes / 1024 + " KiB");
		} catch (IOException e) {
			throw new AssertionError(e);
		}
	}


	// ------------------------------------------------------------------------------------------------ visual tour
	private void gui(ClientGameTestContext ctx, int w, int h, int scale) {
		ctx.getInput().resizeWindow(w, h);
		ctx.runOnClient(mc -> {
			mc.options.guiScale().set(scale);
			mc.resizeGui();
		});
		ctx.waitTicks(4);
		ctx.getInput().setCursorPos(6, h - 6);
	}

	private void settle(ClientGameTestContext ctx, WorldMapScreen map) {
		ctx.waitTicks(3);
		try {
			ctx.waitFor(mc -> !map.seedBusy(), 1500);
		} catch (RuntimeException | AssertionError e) {
			String why = ctx.computeOnClient(mc -> map.busyReason());
			LOG.warn("settle timed out: " + why);
		}
		ctx.waitTicks(8);
	}

	private void settleMini(ClientGameTestContext ctx) {
		try {
			ctx.waitFor(mc -> world().seed.busy() == 0 && !SeedMapMod.MINIMAP.busy() && world().seed.structures(DIM).pendingCells() == 0, 600);
		} catch (RuntimeException | AssertionError e) {
			LOG.warn("minimap settle timed out");
		}
		ctx.waitTicks(25);
	}

	private void spawnMobs(TestServerContext server) {
		server.runOnServer(s -> {
			ServerLevel lv = s.overworld();
			ServerPlayer p = s.getPlayerList().getPlayers().get(0);
			net.minecraft.world.entity.EntityType<?>[] types = {
				net.minecraft.world.entity.EntityTypes.COW, net.minecraft.world.entity.EntityTypes.PIG, net.minecraft.world.entity.EntityTypes.SHEEP,
				net.minecraft.world.entity.EntityTypes.ZOMBIE, net.minecraft.world.entity.EntityTypes.SKELETON, net.minecraft.world.entity.EntityTypes.CREEPER,
				net.minecraft.world.entity.EntityTypes.SPIDER, net.minecraft.world.entity.EntityTypes.ENDERMAN, net.minecraft.world.entity.EntityTypes.VILLAGER,
				net.minecraft.world.entity.EntityTypes.WOLF, net.minecraft.world.entity.EntityTypes.IRON_GOLEM, net.minecraft.world.entity.EntityTypes.CHICKEN,
				net.minecraft.world.entity.EntityTypes.HORSE, net.minecraft.world.entity.EntityTypes.WITCH, net.minecraft.world.entity.EntityTypes.SLIME,
				net.minecraft.world.entity.EntityTypes.COW, net.minecraft.world.entity.EntityTypes.ZOMBIE, net.minecraft.world.entity.EntityTypes.SHEEP};
			for (int i = 0; i < types.length; i++) {
				double ang = i * Math.PI * 2 / types.length + 0.3;
				double dist = 7 + (i % 3) * 7;
				double x = p.getX() + Math.cos(ang) * dist, z = p.getZ() + Math.sin(ang) * dist;
				double y = lv.getHeight(Heightmap.Types.MOTION_BLOCKING, (int) x, (int) z);
				net.minecraft.world.entity.Entity e = types[i].create(lv, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
				if (e == null) {
					continue;
				}
				if (i == 5) {
					y += 14; // well above the player
					e.setNoGravity(true);
				}
				if (i == 16) {
					y -= 12; // well below the player
					e.setNoGravity(true);
				}
				e.snapTo(x, y, z, (i * 47) % 360, 0);
				e.setPermanentlyInvulnerable(true);
				if (e instanceof net.minecraft.world.entity.Mob m) {
					m.setNoAi(true);
					m.setPersistenceRequired();
					m.setYHeadRot((i * 47) % 360);
				}
				lv.addFreshEntity(e);
			}
		});
	}

	private void visualTour(ClientGameTestContext ctx, TestDedicatedServerContext server) {
		// ---- pick a spot with a village in range of the seed's structure prediction
		var eng = world().seed.structures(DIM);
		check(eng != null, "structure engine is up");
		dev.glchd.seedmap.seed.StructureEngine.Mark target = null;
		for (int cz = -2; cz <= 1 && target == null; cz++) {
			for (int cx = -2; cx <= 1; cx++) {
				for (var m : eng.computeNow(cx, cz)) {
					if (m.kind() == dev.glchd.seedmap.seed.StructureKind.VILLAGE && Math.abs(m.x()) < 1800 && Math.abs(m.z()) < 1800
						&& (target == null || Math.hypot(m.x(), m.z()) < Math.hypot(target.x(), target.z()))) {
						target = m;
					}
				}
			}
		}
		final int tx = target != null ? target.x() : 0, tz = target != null ? target.z() : 0;
		note("Screenshot location: " + (target != null ? "predicted village at " + tx + ", " + tz : "spawn (no village within 2 km)"));
		// explore a blob of terrain around that spot so real data exists, then stand in the middle
		int[][] tour = {{-70, -50}, {70, -50}, {70, 60}, {-70, 60}, {0, 0}};
		for (int[] t : tour) {
			teleportToSurface(server, tx + t[0], tz + t[1]);
			ctx.waitTicks(110);
		}
		spawnMobs(server);
		ctx.waitTicks(30);
		long[] counts = new long[1];
		ctx.runOnClient(mc -> counts[0] = mc.level.getChunkSource().getLoadedChunksCount());
		LOG.info("client chunks loaded: {}", counts[0]);
		ctx.runOnClient(mc -> {
			mc.player.setYRot(-60f);
			SeedMapConfig c = SeedMapConfig.get();
			c.minimapSize = 160;
		});

		// ---- minimap, 1080p at GUI scale 2 and 4 zoom levels
		gui(ctx, 1280, 720, 2);
		for (float z : new float[]{0.5f, 1f, 2f, 4f}) {
			ctx.runOnClient(mc -> SeedMapConfig.get().minimapZoom = z);
			settleMini(ctx);
			ctx.takeScreenshot("minimap-zoom" + (z < 1 ? "0.5" : String.valueOf((int) z)) + "-seed-structures-mobs");
		}
		ctx.runOnClient(mc -> {
			SeedMapConfig.get().minimapShape = SeedMapConfig.Shape.CIRCLE;
			SeedMapConfig.get().minimapZoom = 3f;
		});
		settleMini(ctx);
		ctx.takeScreenshot("minimap-circle-rotating");
		ctx.runOnClient(mc -> mc.player.setYRot(120f));
		ctx.waitTicks(10);
		ctx.takeScreenshot("minimap-circle-rotated-120");
		ctx.runOnClient(mc -> {
			SeedMapConfig.get().minimapShape = SeedMapConfig.Shape.SQUARE;
			SeedMapConfig.get().minimapRotate = false;
			SeedMapConfig.get().minimapZoom = 2f;
		});
		settleMini(ctx);
		ctx.takeScreenshot("minimap-north-up-mobs");
		ctx.runOnClient(mc -> {
			SeedMapConfig.get().minimapRotate = true;
			SeedMapConfig.get().minimapZoom = 1f;
		});
		ctx.takeScreenshot("seedmap-waypoint-beacon-pre");

		// waypoints
		int px = (int) ctx.computeOnClient(mc -> mc.player.getX()).doubleValue();
		int pz = (int) ctx.computeOnClient(mc -> mc.player.getZ()).doubleValue();
		int py = ctx.computeOnClient(mc -> mc.player.getBlockY());
		ctx.runOnClient(mc -> {
			world().waypoints.add(new Waypoint("Base", px + 45, py, pz, Waypoint.PALETTE[0], DIM));
			world().waypoints.add(new Waypoint("Mine", px - 120, py - 20, pz + 90, Waypoint.PALETTE[4], DIM));
			world().waypoints.add(new Waypoint("Farm", px + 60, py, pz - 90, Waypoint.PALETTE[7], DIM));
		});
		ctx.waitTicks(10);
		ctx.takeScreenshot("waypoint-beacon");

		// ---- world map at 1080p, GUI scale 2
		ctx.setScreen(() -> new WorldMapScreen(null));
		ctx.waitForScreen(WorldMapScreen.class);
		WorldMapScreen map = ctx.computeOnClient(mc -> (WorldMapScreen) mc.gui.screen());
		ctx.runOnClient(mc -> {
			SeedMapConfig.get().worldMapLegend = true;
			map.setView(px, pz, 1f);
		});
		settle(ctx, map);
		LOG.info("world map @1 bpp: real pixels {} seed pixels {}", map.lastRealPixels, map.lastSeedPixels);
		check(map.lastRealPixels > 10000, "explored terrain is drawn from real data (" + map.lastRealPixels + " px)");
		check(map.lastSeedPixels > 10000, "unexplored terrain around it is drawn from the seed (" + map.lastSeedPixels + " px)");
		note("World map @1 block/px: " + map.lastRealPixels + " px real, " + map.lastSeedPixels + " px seed-predicted");
		ctx.takeScreenshot("worldmap-explored-seed-edges-legend");

		// close-up with mobs, hover tooltip on a structure
		ctx.runOnClient(mc -> map.setView(px, pz, 0.25f));
		settle(ctx, map);
		check(map.mobCount() >= 8, "mobs are shown on the world map (" + map.mobCount() + ")");
		note("World map mob icons drawn: " + map.mobCount());
		ctx.takeScreenshot("worldmap-mobs-closeup");

		ctx.runOnClient(mc -> map.setView(tx, tz, 0.5f));
		settle(ctx, map);
		ctx.takeScreenshot("worldmap-village-footprint");
		var cl = ctx.computeOnClient(mc -> map.clusters().stream().filter(c -> c.head.kind() == dev.glchd.seedmap.seed.StructureKind.VILLAGE).findFirst().orElse(null));
		if (cl != null) {
			final double gs = ctx.computeOnClient(mc -> map.guiScale());
			ctx.getInput().setCursorPos(cl.sx * gs, cl.sy * gs);
			ctx.waitTicks(4);
			ctx.takeScreenshot("worldmap-structure-tooltip");
			ctx.getInput().setCursorPos(10, 700);
		}
		// mid zoom: icons readable, declutter in effect
		ctx.runOnClient(mc -> map.setView(px, pz, 2.5f));
		settle(ctx, map);
		int iconsMid = ctx.computeOnClient(mc -> map.structureIconCount());
		ctx.takeScreenshot("worldmap-structures-midzoom");
		// far: clustering
		ctx.runOnClient(mc -> map.setView(px, pz, 8f));
		long t0 = System.currentTimeMillis();
		settle(ctx, map);
		long dt = System.currentTimeMillis() - t0;
		int iconsFar = ctx.computeOnClient(mc -> map.structureIconCount());
		note("World map @8 blocks/px: seed layer + structures settled in " + dt + " ms, tiles cached " + world().seed.cachedTiles(DIM)
			+ "; structure icons after decluttering: mid " + iconsMid + ", far " + iconsFar);
		ctx.takeScreenshot("worldmap-seed-far-clusters");
		ctx.runOnClient(mc -> map.setView(px, pz, 24f));
		settle(ctx, map);
		ctx.takeScreenshot("worldmap-seed-24bpp");
		// biome view
		ctx.runOnClient(mc -> {
			SeedMapConfig.get().worldMapView = SeedMapConfig.MapView.BIOMES;
			map.setView(px, pz, 6f);
		});
		settle(ctx, map);
		ctx.takeScreenshot("worldmap-biome-view");
		ctx.runOnClient(mc -> SeedMapConfig.get().worldMapView = SeedMapConfig.MapView.TERRAIN);
		// seed layer off: only explored data
		ctx.runOnClient(mc -> {
			SeedMapConfig.get().worldMapSeedLayer = false;
			map.setView(px, pz, 1.5f);
		});
		settle(ctx, map);
		ctx.takeScreenshot("worldmap-seed-off");
		ctx.runOnClient(mc -> SeedMapConfig.get().worldMapSeedLayer = true);

		// performance of the frame itself (software rendering, so absolute numbers are pessimistic)
		ctx.runOnClient(mc -> map.setView(px, pz, 2f));
		settle(ctx, map);
		long n0 = WorldMapScreen.renderNanos, f0 = WorldMapScreen.renderFrames;
		ctx.waitTicks(60);
		long frames = WorldMapScreen.renderFrames - f0;
		double ms = frames == 0 ? 0 : (WorldMapScreen.renderNanos - n0) / 1e6 / frames;
		note(String.format("World map frame build (1080p, GUI scale 2, idle): %.2f ms on the render thread over %d frames", ms, frames));

		// panning performance: drag the view continuously
		n0 = WorldMapScreen.renderNanos;
		f0 = WorldMapScreen.renderFrames;
		for (int i = 0; i < 40; i++) {
			final int ii = i;
			ctx.runOnClient(mc -> map.setView(px + ii * 40, pz + ii * 25, 2f));
			ctx.waitTick();
		}
		frames = WorldMapScreen.renderFrames - f0;
		ms = frames == 0 ? 0 : (WorldMapScreen.renderNanos - n0) / 1e6 / frames;
		note(String.format("World map frame build while panning fast over unexplored seed terrain: %.2f ms avg over %d frames", ms, frames));
		ctx.runOnClient(mc -> map.setView(px, pz, 2f));
		settle(ctx, map);

		// ---- crispness at other GUI scales (and the legend at each)
		for (int sc : new int[]{1, 3, 4}) {
			gui(ctx, sc == 4 ? 1920 : 1280, sc == 4 ? 1080 : 720, sc);
			ctx.runOnClient(mc -> map.setView(tx, tz, 1f / sc));
			settle(ctx, map);
			ctx.takeScreenshot("worldmap-gui-scale-" + sc);
		}
		// an 854x480 window (the vanilla default) so small windows are checked too
		gui(ctx, 854, 480, 2);
		ctx.runOnClient(mc -> map.setView(tx, tz, 1f));
		settle(ctx, map);
		ctx.takeScreenshot("worldmap-small-window");
		gui(ctx, 1280, 720, 2);

		// ---- other screens
		ctx.setScreen(() -> new WaypointListScreen(null));
		ctx.waitTicks(5);
		ctx.takeScreenshot("waypoints-screen");
		ctx.setScreen(() -> new SeedScreen(null));
		ctx.waitTicks(5);
		ctx.takeScreenshot("seed-screen");
		ctx.setScreen(() -> new ConfigScreen(null));
		ctx.waitTicks(5);
		ctx.takeScreenshot("config-screen");
		ctx.setScreen(() -> null);
		ctx.waitTicks(5);

		// minimap frame cost
		long m0 = dev.glchd.seedmap.render.MinimapRenderer.renderNanos, mf0 = dev.glchd.seedmap.render.MinimapRenderer.renderFrames;
		ctx.waitTicks(60);
		long mfr = dev.glchd.seedmap.render.MinimapRenderer.renderFrames - mf0;
		note(String.format("Minimap frame build (1080p, GUI scale 2, 160 px, bilinear rotate-sample + icons): %.2f ms avg over %d frames",
			mfr == 0 ? 0 : (dev.glchd.seedmap.render.MinimapRenderer.renderNanos - m0) / 1e6 / mfr, mfr));
		gui(ctx, 854, 480, 2);
	}

	private void teleportToSurface(TestServerContext server, int x, int z) {
		server.runOnServer(s -> {
			ServerLevel level = s.overworld();
			ChunkAccess c = level.getChunk(x >> 4, z >> 4, ChunkStatus.FULL, true);
			int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
			ServerPlayer p = s.getPlayerList().getPlayers().get(0);
			p.teleportTo(x + 0.5, y + 1, z + 0.5);
		});
	}

	// ------------------------------------------------------------------------------------------------ singleplayer
	private void singleplayerPhase(ClientGameTestContext ctx) {
		try (TestSingleplayerContext sp = ctx.worldBuilder().setUseConsistentSettings(false).adjustSettings(st -> st.setSeed(SEED)).create()) {
			sp.getConnection().waitForChunksRender();
			ctx.waitTicks(20);
			check(world() != null && world().singleplayer, "singleplayer map session (" + world().id + ")");
			Long eff = ctx.computeOnClient(mc -> world().effectiveSeed());
			check(eff != null && eff == SEED_L, "seed auto-filled from the integrated server: " + eff);
			ctx.waitFor(mc -> world().seed.hasSeed(), 200);
			check(world().seed.seed() == SEED_L && !world().seed.standalone(), "singleplayer uses the world's own generator");
			ctx.runOnClient(mc -> world().seed.prepare(DIM));
			ctx.waitFor(mc -> world().seed.dimensionIfReady(DIM) != null, 400);
			ctx.setScreen(() -> new WorldMapScreen(null));
			ctx.waitForScreen(WorldMapScreen.class);
			WorldMapScreen map = ctx.computeOnClient(mc -> (WorldMapScreen) mc.gui.screen());
			ctx.runOnClient(mc -> map.setView(mc.player.getX(), mc.player.getZ(), 6f));
			ctx.waitTicks(5);
			ctx.waitFor(mc -> !map.seedBusy(), 6000);
			ctx.waitTicks(15);
			ctx.takeScreenshot("seedmap-11-worldmap-singleplayer");
			ctx.setScreen(() -> null);
			accuracy(ctx, sp.getServer(), "singleplayer (integrated server's generator)", 24, 2500);
		}
	}


	// ------------------------------------------------------------------------------------------------ structures
	private void structureCheck(ClientGameTestContext ctx, TestServerContext server, String label, int centerChunkX, int centerChunkZ, int radiusChunks) {
		var eng = world().seed.structures(DIM);
		check(eng != null, label + ": structure engine ready");
		int cx0 = centerChunkX - radiusChunks, cz0 = centerChunkZ - radiusChunks, cx1 = centerChunkX + radiusChunks, cz1 = centerChunkZ + radiusChunks;
		// predicted: cells covering the area
		long t0 = System.currentTimeMillis();
		List<dev.glchd.seedmap.seed.StructureEngine.Mark> pred = new ArrayList<>();
		for (int cz = Math.floorDiv(cz0, 64); cz <= Math.floorDiv(cz1, 64); cz++) {
			for (int cx = Math.floorDiv(cx0, 64); cx <= Math.floorDiv(cx1, 64); cx++) {
				pred.addAll(eng.computeNow(cx, cz));
			}
		}
		long predMs = System.currentTimeMillis() - t0;
		pred.removeIf(m -> m.chunkX() < cx0 || m.chunkX() > cx1 || m.chunkZ() < cz0 || m.chunkZ() > cz1);
		// real: the server's structure starts for every chunk in the area
		t0 = System.currentTimeMillis();
		final int fx0 = cx0, fz0 = cz0, fx1 = cx1, fz1 = cz1;
		List<String> real = new ArrayList<>(); // "id@chunkX,chunkZ"
		for (int rz = fz0; rz <= fz1; rz += 8) {
			final int rzz = rz;
			List<String> part = server.computeOnServer(s -> {
				List<String> r = new ArrayList<>();
				ServerLevel level = s.overworld();
				var reg = s.registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.STRUCTURE);
				for (int z = rzz; z < Math.min(rzz + 8, fz1 + 1); z++) {
					for (int x = fx0; x <= fx1; x++) {
						ChunkAccess c = level.getChunk(x, z, ChunkStatus.STRUCTURE_STARTS, true);
						for (var e : c.getAllStarts().entrySet()) {
							if (e.getValue().isValid() && e.getValue().getChunkPos().x() == x && e.getValue().getChunkPos().z() == z) {
								r.add(reg.getKey(e.getKey()).getPath() + "@" + x + "," + z);
							}
						}
					}
				}
				return r;
			});
			real.addAll(part);
		}
		long realMs = System.currentTimeMillis() - t0;
		List<String> predKeys = new ArrayList<>();
		for (var m : pred) {
			predKeys.add(m.id() + "@" + m.chunkX() + "," + m.chunkZ());
		}
		int hit = 0;
		List<String> missed = new ArrayList<>(), extra = new ArrayList<>();
		for (String k : real) {
			if (predKeys.contains(k)) {
				hit++;
			} else {
				missed.add(k);
			}
		}
		for (String k : predKeys) {
			if (!real.contains(k)) {
				extra.add(k);
			}
		}
		for (String mk : missed) {
			String[] sp = mk.split("@")[1].split(",");
			LOG.info("[explain] {} -> {}", mk, eng.explain(Integer.parseInt(sp[0]), Integer.parseInt(sp[1])));
		}
		note(String.format("%s: structures in a %dx%d chunk area (%d blocks): real %d, predicted %d, exact id+chunk matches %d; missed %s; spurious %s (prediction %d ms, real scan %d ms, %d generate() calls)",
			label, radiusChunks * 2 + 1, radiusChunks * 2 + 1, (radiusChunks * 2 + 1) * 16, real.size(), pred.size(), hit, missed, extra, predMs, realMs, eng.generateCalls));
		check(real.size() > 0, label + ": the area contains structures");
		check(hit >= real.size() * 0.9 && extra.size() <= Math.max(1, pred.size() / 10), label + ": structure prediction matches the server (" + hit + "/" + real.size() + ", " + extra.size() + " spurious)");
	}

	// ------------------------------------------------------------------------------------------------ accuracy
	private record Real(int floor, String biome, String block, boolean water) {
	}

	private void accuracy(ClientGameTestContext ctx, TestServerContext server, String label, int n, int range) {
		Random rnd = new Random(97);
		int[][] pts = new int[n][2];
		for (int i = 0; i < n; i++) {
			// sample centres of lod-0 cells so tile samples and direct samples coincide
			pts[i][0] = (rnd.nextInt(range * 2) - range) / 4 * 4 + 2;
			pts[i][1] = (rnd.nextInt(range * 2) - range) / 4 * 4 + 2;
		}
		SeedManager mgr = world().seed;
		ctx.runOnClient(mc -> {
			for (int[] p : pts) {
				mgr.request(DIM, 0, Math.floorDiv(p[0], SeedTile.N * 4), Math.floorDiv(p[1], SeedTile.N * 4), 0);
			}
		});
		long t0 = System.currentTimeMillis();
		ctx.waitFor(mc -> {
			boolean all = true;
			for (int[] p : pts) {
				int tx = Math.floorDiv(p[0], SeedTile.N * 4);
				int tz = Math.floorDiv(p[1], SeedTile.N * 4);
				if (mgr.peek(DIM, 0, tx, tz) == null) {
					mgr.request(DIM, 0, tx, tz, 0); // keep the jobs wanted so they are not dropped as stale
					all = false;
				}
			}
			return all;
		}, 3000);
		long genMs = System.currentTimeMillis() - t0;
		SeedDimension dim = mgr.dimensionIfReady(DIM);
		check(dim != null, label + ": seed dimension ready");
		SeedDimension.Sampler sampler = dim.newSampler();
		SeedDimension.Column col = new SeedDimension.Column();

		int floorExact = 0, floorWithin2 = 0, biomeOk = 0, tileFloorExact = 0, tileBiomeOk = 0, blockOk = 0, mapColorOk = 0, waterOk = 0;
		long absErr = 0;
		int maxErr = 0;
		List<String> biomeMiss = new ArrayList<>();
		int dbg = 0;
		for (int[] p : pts) {
			Real real = server.computeOnServer(s -> {
				ServerLevel level = s.overworld();
				ChunkAccess c = level.getChunk(p[0] >> 4, p[1] >> 4, ChunkStatus.TERRAIN, true);
				int h = c.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, p[0] & 15, p[1] & 15);
				int ws = c.getHeight(Heightmap.Types.WORLD_SURFACE_WG, p[0] & 15, p[1] & 15);
				boolean water = ws > h;
				int by = water ? ws : h;
				String b = TileGenerator.biomeName(level.getBiome(new BlockPos(p[0], by, p[1])));
				BlockState st = c.getBlockState(new BlockPos(p[0], h, p[1]));
				return new Real(h, b, net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(st.getBlock()).getPath() + "|" + st.getMapColor(level, new BlockPos(p[0], h, p[1])).id, water);
			});
			sampler.sample(p[0], p[1], col);
			if (dbg++ < 14) {
				LOG.info("[dbg] x={} z={} predFloor={} realFloor={} predWater={} realWater={} predBiome={} realBiome={} realBlock={}", p[0], p[1], col.floorY, real.floor, col.waterY, real.water, TileGenerator.biomeName(col.biome), real.biome, real.block);
			}
			int err = Math.abs(col.floorY - real.floor);
			absErr += err;
			maxErr = Math.max(maxErr, err);
			if (err == 0) {
				floorExact++;
			}
			if (err <= 2) {
				floorWithin2++;
			}
			String pb = TileGenerator.biomeName(col.biome);
			if (pb.equals(real.biome)) {
				biomeOk++;
			} else {
				biomeMiss.add(pb + " vs " + real.biome + " @" + p[0] + "," + p[1]);
			}
			if ((col.waterY != SeedDimension.NO_WATER) == real.water) {
				waterOk++;
			}
			SurfacePredictor.Surface sf = SurfacePredictor.predict(pb, col.floorY, dim.seaLevel, col.waterY != SeedDimension.NO_WATER);
			String predBlock = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(sf.state().getBlock()).getPath();
			String[] rb = real.block.split("\\|");
			if (predBlock.equals(rb[0])) {
				blockOk++;
			}
			if (sf.state().getMapColor(net.minecraft.world.level.EmptyBlockGetter.INSTANCE, BlockPos.ZERO).id == Integer.parseInt(rb[1])) {
				mapColorOk++;
			}
			// the same location read back through the real tile pipeline
			SeedTile t = mgr.peek(DIM, 0, Math.floorDiv(p[0], SeedTile.N * 4), Math.floorDiv(p[1], SeedTile.N * 4));
			int i = (p[0] - t.minBlockX()) / 4;
			int j = (p[1] - t.minBlockZ()) / 4;
			int k = SeedTile.idx(i, j);
			if (t.floor[k] == real.floor) {
				tileFloorExact++;
			}
			if (t.palette[t.biome[k] & 255].equals(real.biome)) {
				tileBiomeOk++;
			}
		}
		String r = String.format("%s: %d spots within +-%d blocks: surface height exact %d/%d, within 2 blocks %d/%d (mean |err| %.2f, max %d); biome %d/%d; water-vs-land %d/%d; "
				+ "surface block %d/%d, same map colour %d/%d; through the tile pipeline: height %d/%d, biome %d/%d; %d tiles generated in %d ms",
			label, n, range, floorExact, n, floorWithin2, n, absErr / (double) n, maxErr, biomeOk, n, waterOk, n, blockOk, n, mapColorOk, n, tileFloorExact, n, tileBiomeOk, n, n, genMs);
		note(r);
		if (!biomeMiss.isEmpty()) {
			note("  biome mismatches: " + biomeMiss);
		}
		check(floorWithin2 >= n * 0.9, label + ": predicted heights match real chunks (" + floorWithin2 + "/" + n + " within 2 blocks)");
		check(biomeOk >= n * 0.9, label + ": predicted biomes match real chunks (" + biomeOk + "/" + n + ")");
	}
}
