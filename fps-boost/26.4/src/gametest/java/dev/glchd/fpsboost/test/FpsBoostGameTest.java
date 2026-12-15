package dev.glchd.fpsboost.test;

import com.mojang.blaze3d.platform.InputConstants;
import dev.glchd.fpsboost.DhBridge;
import dev.glchd.fpsboost.FpsBoost;
import dev.glchd.fpsboost.FpsBoostScreen;
import dev.glchd.fpsboost.FpsConfig;
import dev.glchd.fpsboost.FpsOverlay;
import dev.glchd.fpsboost.HubControl;
import dev.glchd.fpsboost.MaxPower;
import dev.glchd.fpsboost.ui.ThemedScreen;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Drives FPS Boost through real key presses and mouse clicks on the real menu, in a real singleplayer world. */
public class FpsBoostGameTest implements FabricClientGameTest {
	private static final Logger LOG = LoggerFactory.getLogger("FpsBoostTest");
	private static final Path OUT = Path.of(System.getProperty("fb.test.out", "/workspace/fps-boost-264-test"));
	private static final String TAG = System.getProperty("fb.test.tag", "single");
	private static final int SCALE = 2;
	private final List<String> results = new ArrayList<>();
	private int pass, fail;

	private void ok(boolean c, String what) {
		if (c) pass++; else fail++;
		results.add((c ? "PASS  " : "FAIL  ") + what);
		LOG.info("[test] {} {}", c ? "PASS" : "FAIL", what);
	}

	private void info(String s) {
		results.add("INFO  " + s);
		LOG.info("[test] INFO {}", s);
	}

	private void shot(ClientGameTestContext ctx, String name) {
		ctx.runOnClient(mc -> mc.gui.toastManager().clear());
		ctx.waitTicks(3);
		Path p = ctx.takeScreenshot(TestScreenshotOptions.of("fps-boost-26.4-" + TAG + "-" + name).disableCounterPrefix().withDestinationDir(OUT).withSize(1280, 720));
		results.add("  shot: " + p);
	}

	private boolean screenOpen(ClientGameTestContext ctx) {
		return ctx.computeOnClient(mc -> mc.gui.screen() instanceof FpsBoostScreen);
	}

	/** Clicks a widget by its id, scrolling the menu with the real mouse wheel until it is on screen. */
	private boolean click(ClientGameTestContext ctx, String id) {
		for (int attempt = 0; attempt < 60; attempt++) {
			ctx.waitTicks(2);
			int[] r = ctx.computeOnClient(mc -> {
				int[] v = ThemedScreen.RECTS.get(id);
				return v == null ? null : v.clone();
			});
			int guiH = ctx.computeOnClient(mc -> mc.getWindow().getGuiScaledHeight());
			if (r != null && r[1] > 30 && r[1] + r[3] < guiH - 24) {
				ctx.getInput().setCursorPos((r[0] + r[2] / 2.0) * SCALE, (r[1] + r[3] / 2.0) * SCALE);
				ctx.waitTicks(1);
				ctx.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
				ctx.waitTicks(3);
				return true;
			}
			int guiW = ctx.computeOnClient(mc -> mc.getWindow().getGuiScaledWidth());
			ctx.getInput().setCursorPos(guiW / 2.0 * SCALE, guiH / 2.0 * SCALE);
			boolean up = r != null && r[1] <= 30;
			ctx.getInput().scroll(up ? 1 : -1);
		}
		info("could not find " + id);
		return false;
	}

	private void scrollTop(ClientGameTestContext ctx) {
		int guiW = ctx.computeOnClient(mc -> mc.getWindow().getGuiScaledWidth());
		int guiH = ctx.computeOnClient(mc -> mc.getWindow().getGuiScaledHeight());
		ctx.getInput().setCursorPos(guiW / 2.0 * SCALE, guiH / 2.0 * SCALE);
		for (int i = 0; i < 40; i++) {
			ctx.getInput().scroll(1);
		}
		ctx.waitTicks(2);
	}

	private void openMenu(ClientGameTestContext ctx) {
		if (!screenOpen(ctx)) {
			ctx.getInput().pressKey(InputConstants.KEY_F13); // F13, bound by the test the way a player would in Controls
			ctx.waitFor(mc -> mc.gui.screen() instanceof FpsBoostScreen, 60);
		}
	}

	private void closeMenu(ClientGameTestContext ctx) {
		ctx.getInput().pressKey(InputConstants.KEY_ESCAPE);
		ctx.waitFor(mc -> mc.gui.screen() == null, 60);
		ctx.waitTicks(2);
	}

	private static <T> T opt(ClientGameTestContext ctx, java.util.function.Function<Options, T> f) {
		return ctx.computeOnClient(mc -> f.apply(mc.options));
	}

	private static ServerPlayer player(MinecraftServer s) {
		return s.getPlayerList().getPlayers().getFirst();
	}

	@Override
	public void runTest(ClientGameTestContext ctx) {
		try {
			Files.createDirectories(OUT);
			ctx.getInput().resizeWindow(1280, 720);
			ctx.runOnClient(mc -> {
				mc.options.guiScale().set(SCALE);
				mc.resizeGui();
			});
			List<String> mods = new ArrayList<>();
			FabricLoader.getInstance().getAllMods().forEach(m -> mods.add(m.getMetadata().getId() + " " + m.getMetadata().getVersion().getFriendlyString()));
			info("mods loaded: " + mods.size());
			for (String id : new String[]{"sodium", "lithium", "ferritecore", "immediatelyfast", "entityculling", "moreculling", "dynamic_fps", "badoptimizations",
					"distanthorizons", "sodium-extra", "reeses-sodium-options", "krypton", "debugify", "fastipping", "iris", "scalablelux", "modmenu", "mod_hub", "cloth-config"}) {
				FabricLoader.getInstance().getModContainer(id).ifPresent(m -> info("present: " + id + " " + m.getMetadata().getVersion().getFriendlyString()));
			}
			try (TestSingleplayerContext sp = ctx.worldBuilder().setUseConsistentSettings(true).create()) {
				sp.getConnection().waitForChunksRender();
				ok(true, "singleplayer world loaded with FPS Boost" + (mods.size() > 120 ? " and every other mod" : ""));
				run(ctx, sp.getServer());
			}
		} catch (Throwable t) {
			LOG.error("[test] crashed", t);
			ok(false, "test crashed: " + t);
		}
		results.add(0, "FPS Boost game test (" + TAG + "): " + pass + " passed, " + fail + " failed");
		try {
			Files.write(OUT.resolve("RESULTS-" + TAG + ".txt"), results);
		} catch (Exception ignored) {
		}
		LOG.info("[test] DONE {} passed {} failed", pass, fail);
		if (fail > 0) {
			throw new AssertionError(fail + " checks failed, see " + OUT);
		}
	}

	private void run(ClientGameTestContext ctx, TestServerContext srv) throws Exception {
		int ground = srv.computeOnServer(s -> s.overworld().getHeight(Heightmap.Types.MOTION_BLOCKING, 0, 0));
		srv.runOnServer(s -> {
			ServerPlayer p = player(s);
			p.setGameMode(GameType.CREATIVE);
			p.teleportTo(0.5, ground, 0.5);
			s.getCommands().performPrefixedCommand(s.createCommandSourceStack(), "time set noon");
			s.getCommands().performPrefixedCommand(s.createCommandSourceStack(), "weather clear");
		});
		ctx.runOnClient(mc -> {
			FpsConfig c = FpsConfig.get();
			c.enabled = true;
			c.overlay = true;
			c.overlayDistance = true;
			c.cullParticles = c.cullEntities = c.cullBlockEntities = c.hideWeather = false;
			c.autoDistance = false;
			c.maxPower = false;
			c.undo.clear();
			FpsConfig.save();
			mc.options.renderDistance().set(10);
			mc.options.simulationDistance().set(10);
			mc.options.framerateLimit().set(60);
			mc.options.cloudStatus().set(CloudStatus.FANCY);
		});
		ctx.waitTicks(20);

		// ---------------------------------------------------------------- keys
		ctx.runOnClient(mc -> {
			Map<String, List<String>> byKey = new HashMap<>();
			for (KeyMapping k : mc.options.keyMappings) {
				if (!k.isUnbound()) {
					byKey.computeIfAbsent(k.saveString(), x -> new ArrayList<>()).add(k.getName());
				}
			}
			ok(FpsBoost.MENU.getDefaultKey().equals(InputConstants.UNKNOWN), "menu key is unbound by default (every free key is taken by another mod; open it from Mod Hub F8 / Mod Menu)");
			FpsBoost.MENU.setKey(InputConstants.Type.KEYBOARD.getOrCreate(InputConstants.KEY_F13));
			KeyMapping.resetMapping();
			for (KeyMapping mine : new KeyMapping[]{FpsBoost.OVERLAY}) {
				List<String> same = byKey.get(mine.saveString());
				ok(same != null && same.size() == 1, "default key " + mine.saveString() + " (" + mine.getName() + ") is used by nothing else: " + same);
			}
			info("key mappings loaded: " + mc.options.keyMappings.length + ", bound keys: " + new java.util.TreeSet<>(byKey.keySet()));
		});
		ok(FabricLoader.getInstance().getModContainer("fps_boost").get().getMetadata().getCustomValue("mod_hub:control") != null, "Mod Hub control block is in fabric.mod.json");
		if (FabricLoader.getInstance().isModLoaded("modmenu")) {
			boolean found = FabricLoader.getInstance().getEntrypointContainers("modmenu", Object.class).stream().anyMatch(e -> e.getProvider().getMetadata().getId().equals("fps_boost"));
			ok(found, "Mod Menu sees the FPS Boost config entrypoint");
		}

		// ---------------------------------------------------------------- open with the real [ key
		openMenu(ctx);
		ok(screenOpen(ctx), "pressing the menu key (bound to F13 for the test) opens the FPS Boost menu");
		shot(ctx, "01-menu");

		ok(click(ctx, "btn:Max FPS"), "clicked Max FPS");
		ok(opt(ctx, o -> o.renderDistance().get()) == 8 && opt(ctx, o -> o.simulationDistance().get()) == 5
			&& opt(ctx, o -> o.framerateLimit().get()) == Options.UNLIMITED_FRAMERATE_CUTOFF && !opt(ctx, o -> o.enableVsync().get())
			&& opt(ctx, o -> o.cloudStatus().get()) == CloudStatus.OFF, "Max FPS: render 8, sim 5, unlimited FPS, VSync off, clouds off");
		ok(ctx.computeOnClient(mc -> FpsConfig.get().cullEntities && FpsConfig.get().hideWeather), "Max FPS turns on culling and hides weather");
		ok(click(ctx, "btn:Balanced"), "clicked Balanced");
		ok(opt(ctx, o -> o.renderDistance().get()) == 12 && opt(ctx, o -> o.simulationDistance().get()) == 8 && opt(ctx, o -> o.framerateLimit().get()) == 120,
			"Balanced: render 12, sim 8, 120 FPS cap");
		ok(click(ctx, "btn:Max Distance"), "clicked Max Distance");
		boolean dh = DhBridge.loaded();
		int rdMax = opt(ctx, o -> o.renderDistance().get());
		ok(rdMax == (dh ? 12 : 16), "Max Distance: render distance " + rdMax);
		if (dh) {
			int lod = ctx.computeOnClient(mc -> DhBridge.lodRadius());
			info("Distant Horizons LOD radius after Max Distance: " + lod);
			ok(lod == 256 || lod == -1, "Distant Horizons LOD radius set to 256 (or DH API not ready: " + lod + ")");
		}
		ok(click(ctx, "btn:Undo preset"), "clicked Undo preset");
		ok(opt(ctx, o -> o.renderDistance().get()) == 10 && opt(ctx, o -> o.simulationDistance().get()) == 10 && opt(ctx, o -> o.framerateLimit().get()) == 60
			&& opt(ctx, o -> o.cloudStatus().get()) == CloudStatus.FANCY && !ctx.computeOnClient(mc -> FpsConfig.get().cullEntities),
			"Undo puts back render 10, sim 10, 60 FPS, fancy clouds, culling off");

		// overlay toggle in the menu
		ok(click(ctx, "toggle:Show overlay"), "clicked Show overlay");
		ok(!ctx.computeOnClient(mc -> FpsConfig.get().overlay), "menu switch turns the overlay off");
		click(ctx, "toggle:Show overlay");
		ok(ctx.computeOnClient(mc -> FpsConfig.get().overlay), "and back on");
		closeMenu(ctx);
		long r0 = FpsOverlay.rendered;
		ctx.waitTicks(20);
		ok(FpsOverlay.rendered > r0, "overlay draws in the world (" + (FpsOverlay.rendered - r0) + " frames)");
		List<String> lines = ctx.computeOnClient(mc -> FpsOverlay.lines(mc));
		info("overlay: " + lines);
		ok(lines.get(0).endsWith("FPS") && lines.size() >= 3, "overlay shows FPS, frame time and 1% low");
		ctx.runOnClient(mc -> {
			FpsConfig.get().overlayScale = 150;
			FpsConfig.get().overlayX = 6;
			FpsConfig.get().overlayY = 6;
		});
		shot(ctx, "02-overlay-in-world");
		ctx.getInput().pressKey(InputConstants.KEY_0);
		ctx.waitTicks(3);
		ok(!ctx.computeOnClient(mc -> FpsConfig.get().overlay), "pressing 0 hides the overlay");
		ctx.getInput().pressKey(InputConstants.KEY_0);
		ctx.waitTicks(3);
		ok(ctx.computeOnClient(mc -> FpsConfig.get().overlay), "pressing 0 again shows it");

		// ---------------------------------------------------------------- culling switches via real clicks
		openMenu(ctx);
		for (String t : new String[]{"Cull far particles", "Cull far entities", "Cull far block entities", "Hide rain and snow"}) {
			ok(click(ctx, "toggle:" + t), "clicked " + t);
		}
		ok(ctx.computeOnClient(mc -> {
			FpsConfig c = FpsConfig.get();
			return c.cullParticles && c.cullEntities && c.cullBlockEntities && c.hideWeather;
		}), "all four culling switches are on");
		closeMenu(ctx);
		ctx.runOnClient(mc -> {
			FpsConfig c = FpsConfig.get();
			c.particleDistance = 16;
			c.entityDistance = 24;
			c.blockEntityDistance = 16;
		});

		// particles: server sends them with /particle ... force (the normal network path)
		BlockPos far = new BlockPos(0, ground + 1, 40);
		long p0 = FpsBoost.culledParticles;
		srv.runCommand("particle minecraft:flame 0.5 " + (ground + 1) + " 3.5 0 0 0 0 20 force");
		ctx.waitTicks(10);
		long nearCulled = FpsBoost.culledParticles - p0;
		srv.runCommand("particle minecraft:flame 0.5 " + (ground + 1) + " 40.5 0 0 0 0 20 force");
		ctx.waitTicks(10);
		long farCulled = FpsBoost.culledParticles - p0 - nearCulled;
		ok(nearCulled == 0 && farCulled >= 15, "particles: near ones kept (" + nearCulled + " culled), far ones culled (" + farCulled + ")");

		// block entity (sign) 40 blocks away, in view
		srv.runOnServer(s -> {
			s.overworld().setBlockAndUpdate(far, Blocks.OAK_SIGN.defaultBlockState());
			s.overworld().setBlockAndUpdate(far.above(), Blocks.CHEST.defaultBlockState());
		});
		ctx.getInput().lookAt(far);
		ctx.waitTicks(30);
		long be0 = FpsBoost.culledBlockEntities;
		ctx.waitTicks(20);
		ok(FpsBoost.culledBlockEntities > be0, "far sign and chest are skipped (" + (FpsBoost.culledBlockEntities - be0) + " skips in 20 ticks)");
		ctx.runOnClient(mc -> FpsConfig.get().blockEntityDistance = 128);
		ctx.waitTicks(5);
		long be1 = FpsBoost.culledBlockEntities;
		ctx.waitTicks(20);
		ok(FpsBoost.culledBlockEntities == be1, "with the slider at 128 nothing is skipped");

		// entities: glowing one stays, normal one is culled
		srv.runCommand("summon minecraft:armor_stand 0.5 " + (ground + 1) + " 38.5 {NoGravity:1b,Glowing:1b}");
		ctx.waitTicks(30);
		long e0 = FpsBoost.culledEntities;
		ctx.waitTicks(20);
		ok(FpsBoost.culledEntities == e0, "a glowing (ESP-highlighted) entity is never culled");
		srv.runCommand("summon minecraft:armor_stand 2.5 " + (ground + 1) + " 38.5 {NoGravity:1b}");
		ctx.waitTicks(30);
		long e1 = FpsBoost.culledEntities;
		ctx.waitTicks(20);
		ok(FpsBoost.culledEntities > e1, "a normal armor stand 38 blocks away is culled (" + (FpsBoost.culledEntities - e1) + ")");
		boolean playerKept = ctx.computeOnClient(mc -> mc.getEntityRenderDispatcher() != null);
		ok(playerKept, "entity dispatcher alive");

		// weather
		srv.runCommand("weather rain");
		ctx.waitTicks(80);
		long w0 = FpsBoost.hiddenWeatherFrames;
		ctx.waitTicks(20);
		if (FabricLoader.getInstance().isModLoaded("clear-skies")) {
			info("No Weather (clear-skies) is installed and already removes rain on the client, so there is no rain for FPS Boost to hide (" + (FpsBoost.hiddenWeatherFrames - w0) + ")");
			ok(ctx.computeOnClient(mc -> mc.level.getRainLevel(1f)) == 0f, "with No Weather + FPS Boost there is no rain drawn");
		} else {
			ok(FpsBoost.hiddenWeatherFrames > w0, "rain is not drawn while Hide rain and snow is on");
		}
		srv.runCommand("weather clear");

		// ---------------------------------------------------------------- occlusion: hide what is behind solid walls
		ctx.runOnClient(mc -> {
			FpsConfig c = FpsConfig.get();
			c.cullEntities = false;
			c.cullBlockEntities = false;
		});
		srv.runCommand("kill @e[type=minecraft:armor_stand]");
		srv.runOnServer(s2 -> {
			var l = s2.overworld();
			for (int x = -4; x <= 4; x++) {
				for (int y = 0; y <= 5; y++) {
					l.setBlockAndUpdate(new BlockPos(x, ground + y, 6), Blocks.STONE.defaultBlockState());
				}
			}
			l.setBlockAndUpdate(new BlockPos(1, ground, 10), Blocks.CHEST.defaultBlockState());
		});
		srv.runCommand("summon minecraft:armor_stand 0.5 " + ground + " 10.5 {NoGravity:1b}");
		ctx.getInput().lookAt(new BlockPos(0, ground + 1, 10));
		openMenu(ctx);
		ok(click(ctx, "toggle:Only render what you can see"), "clicked Only render what you can see");
		closeMenu(ctx);
		ok(ctx.computeOnClient(mc -> FpsConfig.get().occlusion), "occlusion switch is on");
		ctx.waitTicks(30);
		if (dev.glchd.fpsboost.Occlusion.entityCullingModLoaded()) {
			ok(!dev.glchd.fpsboost.Occlusion.active(), "Entity Culling mod is installed, so FPS Boost's own occlusion stays out of its way");
		} else {
			long oe = FpsBoost.occludedEntities, ob = FpsBoost.occludedBlockEntities;
			ctx.waitTicks(20);
			ok(FpsBoost.occludedEntities > oe, "armor stand behind a stone wall is not drawn (" + (FpsBoost.occludedEntities - oe) + ")");
			ok(FpsBoost.occludedBlockEntities > ob, "chest behind the wall is not drawn (" + (FpsBoost.occludedBlockEntities - ob) + ")");
			shot(ctx, "04-occlusion-wall");
			srv.runOnServer(s2 -> {
				for (int x = -4; x <= 4; x++) {
					for (int y = 0; y <= 5; y++) {
						s2.overworld().setBlockAndUpdate(new BlockPos(x, ground + y, 6), Blocks.AIR.defaultBlockState());
					}
				}
			});
			ctx.waitTicks(20);
			long oe2 = FpsBoost.occludedEntities, ob2 = FpsBoost.occludedBlockEntities;
			ctx.waitTicks(20);
			ok(FpsBoost.occludedEntities == oe2 && FpsBoost.occludedBlockEntities == ob2, "wall removed: armor stand and chest are drawn again");
		}
		ctx.runOnClient(mc -> FpsConfig.get().occlusion = false);

		// ---------------------------------------------------------------- unfocused FPS cap
		boolean dyn = FpsBoost.dynamicFpsLoaded();
		int lim = ctx.computeOnClient(mc -> {
			mc.options.framerateLimit().set(120);
			FpsBoost.testForceUnfocused = true;
			int v = mc.getFramerateLimitTracker().getFramerateLimit();
			FpsBoost.testForceUnfocused = false;
			return v;
		});
		int limFocused = ctx.computeOnClient(mc -> mc.getFramerateLimitTracker().getFramerateLimit());
		if (dyn) {
			ok(lim == limFocused, "Dynamic FPS is installed, so FPS Boost leaves the unfocused limit alone (" + lim + ")");
		} else {
			ok(lim == 15 && limFocused == 120, "unfocused window is capped at 15 FPS, focused stays 120 (" + lim + "/" + limFocused + ")");
		}

		// ---------------------------------------------------------------- auto render distance
		ctx.runOnClient(mc -> {
			mc.options.renderDistance().set(10);
			mc.options.framerateLimit().set(60);
		});
		openMenu(ctx);
		ok(click(ctx, "toggle:Auto render distance"), "clicked Auto render distance");
		ctx.runOnClient(mc -> {
			FpsConfig.get().autoTarget = 1000; // impossible here, so it must step down
			FpsConfig.get().autoMin = 4;
		});
		closeMenu(ctx);
		ctx.waitTicks(20 * 9);
		int rdAuto = opt(ctx, o -> o.renderDistance().get());
		info("FPS during auto test: " + ctx.computeOnClient(mc -> mc.getFps()));
		ok(rdAuto < 10, "auto distance lowered render distance 10 -> " + rdAuto + " while FPS was under target");
		openMenu(ctx);
		click(ctx, "toggle:Auto render distance");
		ok(!ctx.computeOnClient(mc -> FpsConfig.get().autoDistance) && opt(ctx, o -> o.renderDistance().get()) == 10, "switching auto off puts render distance back to 10");

		// ---------------------------------------------------------------- Max Power
		int renderPrio = ctx.computeOnClient(mc -> Thread.currentThread().getPriority());
		Thread worker = Thread.getAllStackTraces().keySet().stream().filter(t -> t.getName().startsWith("Worker-Main")).findFirst().orElse(null);
		int workerPrio = worker == null ? -1 : worker.getPriority();
		info("worker thread " + (worker == null ? "none" : worker.getName() + " priority " + workerPrio));
		int sodBefore = MaxPower.sodiumChunkThreads();
		ok(click(ctx, "toggle:Max Power"), "clicked Max Power");
		ctx.waitTicks(5);
		ok(ctx.computeOnClient(mc -> Thread.currentThread().getPriority()) == Thread.MAX_PRIORITY && MaxPower.boostedThreads() > 0,
			"Max Power raises the render thread to max priority (" + MaxPower.boostedThreads() + " threads)");
		if (FpsBoost.sodiumLoaded()) {
			ok(MaxPower.sodiumChunkThreads() == MaxPower.wantedChunkThreads(), "Sodium chunk builder threads " + sodBefore + " -> " + MaxPower.sodiumChunkThreads() + " (" + MaxPower.cores() + " cores here)");
		}
		if (worker != null) {
			ok(worker.getPriority() == Thread.MAX_PRIORITY, "worker thread " + worker.getName() + " raised " + workerPrio + " -> " + worker.getPriority());
		}
		ok(!MaxPower.caffeinateRunning(), "caffeinate is not started on a non-Mac (" + System.getProperty("os.name") + ")");
		ctx.getInput().setCursorPos(400 * SCALE, 200 * SCALE);
		for (int i = 0; i < 6; i++) {
			ctx.getInput().scroll(-1);
		}
		ctx.waitTicks(3);
		shot(ctx, "03-menu-max-power");
		click(ctx, "toggle:Max Power");
		ctx.waitTicks(5);
		ok(ctx.computeOnClient(mc -> Thread.currentThread().getPriority()) == renderPrio && MaxPower.boostedThreads() == 0, "switching Max Power off restores thread priority " + renderPrio);
		if (worker != null) {
			ok(worker.getPriority() == workerPrio, "worker thread priority restored to " + workerPrio);
		}
		if (FpsBoost.sodiumLoaded()) {
			ok(MaxPower.sodiumChunkThreads() == sodBefore, "and Sodium threads back to " + sodBefore);
		}
		closeMenu(ctx);

		// ---------------------------------------------------------------- master switch (Mod Hub)
		ctx.runOnClient(mc -> HubControl.setEnabled(false));
		ctx.waitTicks(3);
		long r1 = FpsOverlay.rendered, e2 = FpsBoost.culledEntities, b2 = FpsBoost.culledBlockEntities;
		ctx.runOnClient(mc -> FpsConfig.get().blockEntityDistance = 16);
		ctx.waitTicks(20);
		ok(FpsOverlay.rendered == r1 && FpsBoost.culledEntities == e2 && FpsBoost.culledBlockEntities == b2, "master switch off: no overlay, no culling");
		ctx.runOnClient(mc -> HubControl.setEnabled(true));
		ok(HubControl.isEnabled(), "master switch back on");

		// tidy
		ctx.runOnClient(mc -> {
			FpsConfig c = FpsConfig.get();
			c.cullParticles = c.cullEntities = c.cullBlockEntities = c.hideWeather = false;
			FpsConfig.save();
		});
	}
}
