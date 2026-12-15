package dev.glchd.fullchunkrender.test;

import com.mojang.blaze3d.platform.InputConstants;
import dev.glchd.fullchunkrender.FcrConfig;
import dev.glchd.fullchunkrender.FcrScreen;
import dev.glchd.fullchunkrender.FullChunkRender;
import dev.glchd.fullchunkrender.HubControl;
import dev.glchd.fullchunkrender.NearbySetting;
import dev.glchd.fullchunkrender.Preload;
import dev.glchd.fullchunkrender.Stats;
import dev.glchd.fullchunkrender.StatusHud;
import dev.glchd.fullchunkrender.ui.ThemedScreen;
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
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.PrioritizeChunkUpdates;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Drives Full Chunk Render through the real menu (real mouse clicks) in a real, normally generated singleplayer world. */
public class FcrGameTest implements FabricClientGameTest {
	private static final Logger LOG = LoggerFactory.getLogger("FullChunkRenderTest");
	private static final Path OUT = Path.of(System.getProperty("fcr.test.out", "/workspace/full-chunk-render-test"));
	private static final String TAG = System.getProperty("fcr.test.tag", "vanilla");
	private static final String VER = net.minecraft.SharedConstants.getCurrentVersion().name();
	private static final int SCALE = 2;
	private static final int RD = 6;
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
		Path p = ctx.takeScreenshot(TestScreenshotOptions.of("full-chunk-render-" + VER + "-" + TAG + "-" + name).disableCounterPrefix().withDestinationDir(OUT).withSize(1280, 720));
		results.add("  shot: " + p);
	}

	private boolean screenOpen(ClientGameTestContext ctx) {
		return ctx.computeOnClient(mc -> mc.gui.screen() instanceof FcrScreen);
	}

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

	private void openMenu(ClientGameTestContext ctx) {
		if (!screenOpen(ctx)) {
			ctx.getInput().pressKey(InputConstants.KEY_F13); // bound by the test the way a player would in Controls
			ctx.waitFor(mc -> mc.gui.screen() instanceof FcrScreen, 60);
		}
	}

	private void closeMenu(ClientGameTestContext ctx) {
		ctx.getInput().pressKey(InputConstants.KEY_ESCAPE);
		ctx.waitFor(mc -> mc.gui.screen() == null, 60);
		ctx.waitTicks(2);
	}

	private static ServerPlayer player(MinecraftServer s) {
		return s.getPlayerList().getPlayers().getFirst();
	}

	/** Waits (up to maxTicks) until every counted section, and every one below Y 0, has a mesh. */
	private boolean waitAllBuilt(ClientGameTestContext ctx, int maxTicks) {
		for (int t = 0; t < maxTicks; t += 20) {
			ctx.waitTicks(20);
			boolean done = ctx.computeOnClient(mc -> Stats.total > 0 && Stats.built == Stats.total && Stats.deepBuilt == Stats.deepTotal && Stats.edgeChunks + Stats.missingChunks == 0);
			if (done) {
				return true;
			}
		}
		return false;
	}

	private String counts(ClientGameTestContext ctx) {
		return ctx.computeOnClient(mc -> "built " + Stats.built + "/" + Stats.total + ", below Y0 " + Stats.deepBuilt + "/" + Stats.deepTotal + ", chunks " + Stats.chunks
			+ " (+" + Stats.edgeChunks + " edge, " + Stats.missingChunks + " missing), extra builds " + Stats.extraBuilds + ", repaired " + Stats.repaired + ", FPS " + mc.getFps());
	}

	@Override
	public void runTest(ClientGameTestContext ctx) {
		try {
			Files.createDirectories(OUT);
			ctx.getInput().resizeWindow(1280, 720);
			ctx.runOnClient(mc -> {
				mc.options.guiScale().set(SCALE);
				mc.resizeGui();
				mc.options.renderDistance().set(RD);
				mc.options.simulationDistance().set(5);
				mc.options.prioritizeChunkUpdates().set(PrioritizeChunkUpdates.NONE);
				FcrConfig c = FcrConfig.get();
				c.enabled = true;
				c.buildHidden = false;
				c.hiddenScope = 1;
				c.buildsPerFrame = 48;
				c.repairMissing = true;
				c.instantNearby = false;
				c.fullHeight = false;
				c.preload = false;
				c.fastSend = true;
				c.preloadMargin = 2;
				c.status = true;
				c.statusX = 4;
				c.statusY = 60;
				c.prevPrioritize = "";
				c.prevSodiumDefer = "";
				FcrConfig.save();
			});
			List<String> mods = new ArrayList<>();
			FabricLoader.getInstance().getAllMods().forEach(m -> mods.add(m.getMetadata().getId()));
			info("Minecraft " + VER + ", mods loaded: " + mods.size() + ", renderer: " + (FullChunkRender.sodiumLoaded() ? "Sodium" : "vanilla"));
			for (String id : new String[]{"sodium", "fps_boost", "mod_hub", "modmenu", "entityculling", "moreculling", "lithium", "distanthorizons", "iris", "voice_changer"}) {
				FabricLoader.getInstance().getModContainer(id).ifPresent(m -> info("present: " + id + " " + m.getMetadata().getVersion().getFriendlyString()));
			}
			try (TestSingleplayerContext sp = ctx.worldBuilder().setUseConsistentSettings(true).adjustSettings(s -> {
				s.setWorldType(new WorldCreationUiState.WorldTypeEntry(s.getSettings().worldgenLoadContext().lookupOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.NORMAL)));
				s.setSeed("2026");
			}).create()) {
				sp.getConnection().waitForChunksRender();
				ok(true, "normal (caves + deepslate) singleplayer world loaded");
				run(ctx, sp.getServer());
			}
		} catch (Throwable t) {
			LOG.error("[test] crashed", t);
			ok(false, "test crashed: " + t);
		}
		results.add(0, "Full Chunk Render game test (" + VER + ", " + TAG + "): " + pass + " passed, " + fail + " failed");
		try {
			Files.write(OUT.resolve("RESULTS-" + VER + "-" + TAG + ".txt"), results);
		} catch (Exception ignored) {
		}
		LOG.info("[test] DONE {} passed {} failed", pass, fail);
		if (fail > 0) {
			throw new AssertionError(fail + " checks failed, see " + OUT);
		}
	}

	private void run(ClientGameTestContext ctx, TestServerContext srv) throws Exception {
		boolean sodium = FullChunkRender.sodiumLoaded();
		int ground = srv.computeOnServer(s -> s.overworld().getHeight(Heightmap.Types.MOTION_BLOCKING, 8, 8));
		srv.runOnServer(s -> {
			ServerPlayer p = player(s);
			p.setGameMode(GameType.CREATIVE);
			p.getAbilities().flying = true;
			p.onUpdateAbilities();
			p.teleportTo(8.5, ground + 1, 8.5);
			s.getCommands().performPrefixedCommand(s.createCommandSourceStack(), "time set noon");
			s.getCommands().performPrefixedCommand(s.createCommandSourceStack(), "weather clear");
			s.getCommands().performPrefixedCommand(s.createCommandSourceStack(), "effect give @a minecraft:night_vision infinite 0 true");
		});
		info("surface at x8 z8: Y " + ground);

		// ---------------------------------------------------------------- keys + registration
		ctx.runOnClient(mc -> {
			Map<String, List<String>> byKey = new HashMap<>();
			for (KeyMapping k : mc.options.keyMappings) {
				if (!k.isUnbound()) {
					byKey.computeIfAbsent(k.saveString(), x -> new ArrayList<>()).add(k.getName());
				}
			}
			for (KeyMapping mine : new KeyMapping[]{FullChunkRender.MENU, FullChunkRender.STATUS}) {
				if (mine.getDefaultKey().equals(InputConstants.UNKNOWN)) {
					ok(mine.isUnbound(), mine.getName() + " is unbound by default (no free key)");
				} else {
					List<String> same = byKey.get(mine.saveString());
					ok(same != null && same.size() == 1, "default key " + mine.saveString() + " (" + mine.getName() + ") is used by nothing else: " + same);
				}
			}
			info("bound keys now: " + new java.util.TreeSet<>(byKey.keySet()));
			FullChunkRender.MENU.setKey(InputConstants.Type.KEYBOARD.getOrCreate(InputConstants.KEY_F13));
			KeyMapping.resetMapping();
		});
		ok(FabricLoader.getInstance().getModContainer("full_chunk_render").get().getMetadata().getCustomValue("mod_hub:control") != null, "Mod Hub control block is in fabric.mod.json");
		ok(FabricLoader.getInstance().getModContainer("full_chunk_render").get().getMetadata().getAuthors().stream().map(a -> a.getName()).toList().equals(List.of("GLCHD", "Grok")),
			"authors are GLCHD, Grok");
		if (FabricLoader.getInstance().isModLoaded("modmenu")) {
			boolean found = FabricLoader.getInstance().getEntrypointContainers("modmenu", Object.class).stream().anyMatch(e -> e.getProvider().getMetadata().getId().equals("full_chunk_render"));
			ok(found, "Mod Menu sees the Full Chunk Render config entrypoint");
		}

		// ---------------------------------------------------------------- baseline: the game's own lazy building
		ctx.getInput().lookAt(new BlockPos(8 + 200, ground + 5, 8));
		ctx.waitTicks(200);
		ctx.runOnClient(Stats::scan);
		info("baseline (option off), after 10 s: " + counts(ctx));
		int baseDeepMissing = ctx.computeOnClient(mc -> Stats.deepTotal - Stats.deepBuilt);
		int baseMissing = ctx.computeOnClient(mc -> Stats.total - Stats.built);
		info("baseline: " + baseMissing + " sections in render distance never built, " + baseDeepMissing + " of them below Y 0 (this is the pop-in)");

		// ---------------------------------------------------------------- turn it on through the menu
		openMenu(ctx);
		ok(screenOpen(ctx), "menu key (bound to F13 for the test) opens the Full Chunk Render menu");
		shot(ctx, "01-menu");
		ok(click(ctx, "toggle:Always build underground sections"), "clicked Always build underground sections");
		ok(ctx.computeOnClient(mc -> FcrConfig.get().buildHidden), "switch is on");
		closeMenu(ctx);
		boolean all = waitAllBuilt(ctx, 1800);
		String after = counts(ctx);
		info("after switching on: " + after);
		ok(all, "every section in render distance is built, including below Y 0: " + after);
		int deepTotal = ctx.computeOnClient(mc -> Stats.deepTotal);
		ok(deepTotal >= 200, "counted " + deepTotal + " non-empty sections below Y 0 across render distance " + RD);
		ok(ctx.computeOnClient(mc -> Stats.extraBuilds) > 0 || baseMissing == 0, "background builds were started (" + ctx.computeOnClient(mc -> Stats.extraBuilds) + ")");

		// hidden sections are built but not drawn (not x-ray)
		if (sodium) {
			int drawn = ctx.computeOnClient(mc -> net.caffeinemc.mods.sodium.client.render.SodiumWorldRenderer.instance().getVisibleChunkCount());
			int built = ctx.computeOnClient(mc -> Stats.built);
			info("Sodium draws " + drawn + " sections with geometry, " + built + " are built");
			ok(drawn < built, "hidden sections stay hidden: Sodium draws " + drawn + " of " + built + " built sections");
		} else {
			int[] v = ctx.computeOnClient(mc -> {
				int deepVisible = 0;
				for (var s : mc.levelRenderer.visibleSections()) {
					if (SectionPos.y(s.getSectionNode()) < 0) {
						deepVisible++;
					}
				}
				return new int[]{mc.levelRenderer.visibleSections().size(), deepVisible, Stats.deepBuilt};
			});
			info("vanilla visible list: " + v[0] + " sections, " + v[1] + " below Y 0; built below Y 0: " + v[2]);
			ok(v[1] < v[2], "hidden sections stay hidden: only " + v[1] + " of " + v[2] + " built deep sections are in the draw list");
		}

		// ---------------------------------------------------------------- go underground: no pop-in
		int bx = 40, by = -40, bz = 40;
		srv.runOnServer(s -> {
			var l = s.overworld();
			for (int x = -2; x <= 2; x++) {
				for (int y = 0; y <= 3; y++) {
					for (int z = -2; z <= 2; z++) {
						l.setBlockAndUpdate(new BlockPos(bx + x, by + y, bz + z), Blocks.AIR.defaultBlockState());
					}
				}
			}
			player(s).teleportTo(bx + 0.5, by + 0.1, bz + 0.5);
		});
		ctx.waitTicks(4);
		int[] near = ctx.computeOnClient(mc -> {
			var b = dev.glchd.fullchunkrender.Backends.get();
			SectionPos c = SectionPos.of(new BlockPos(bx, by, bz));
			int n = 0, ready = 0;
			for (int x = -2; x <= 2; x++) {
				for (int y = -2; y <= 2; y++) {
					for (int z = -2; z <= 2; z++) {
						int sy = c.y() + y;
						if (sy < mc.level.getMinSectionY() || sy > mc.level.getMaxSectionY()) {
							continue;
						}
						n++;
						if (b.state(SectionPos.asLong(c.x() + x, sy, c.z() + z)) == 1) {
							ready++;
						}
					}
				}
			}
			return new int[]{ready, n};
		});
		ok(near[0] == near[1], "4 ticks after teleporting to Y " + by + ", all " + near[1] + " sections around the player were already built (" + near[0] + ")");
		ctx.getInput().lookAt(new BlockPos(bx + 10, by - 3, bz + 4));
		ctx.waitTicks(20);
		shot(ctx, "02-underground-status");

		// ---------------------------------------------------------------- status overlay switch
		long r0 = StatusHud.rendered;
		ctx.waitTicks(10);
		ok(StatusHud.rendered > r0, "status overlay draws in the world");
		List<String> lines = ctx.computeOnClient(mc -> StatusHud.lines(mc).stream().map(l -> l.text()).toList());
		info("status overlay: " + lines);
		ok(lines.size() >= 4 && lines.get(2).startsWith("Below Y 0"), "status shows built vs pending and the below-Y-0 count");
		openMenu(ctx);
		ok(click(ctx, "toggle:Show status overlay"), "clicked Show status overlay");
		closeMenu(ctx);
		long r1 = StatusHud.rendered;
		ctx.waitTicks(10);
		ok(!ctx.computeOnClient(mc -> FcrConfig.get().status) && StatusHud.rendered == r1, "status overlay off");
		openMenu(ctx);
		click(ctx, "toggle:Show status overlay");
		ok(ctx.computeOnClient(mc -> FcrConfig.get().status), "status overlay back on");

		// ---------------------------------------------------------------- instant nearby rebuilds
		String before = ctx.computeOnClient(mc -> NearbySetting.describe());
		ok(click(ctx, "toggle:Build nearby sections instantly"), "clicked Build nearby sections instantly");
		ctx.waitTicks(3);
		String on = ctx.computeOnClient(mc -> NearbySetting.describe());
		if (sodium) {
			ok(on.endsWith("zero_frames"), "Sodium chunk build defer mode set to zero frames (" + before + " -> " + on + ")");
		} else {
			ok(ctx.computeOnClient(mc -> mc.options.prioritizeChunkUpdates().get()) == PrioritizeChunkUpdates.NEARBY, "vanilla Chunk Builder set to Fully Blocking (" + before + " -> " + on + ")");
		}
		click(ctx, "toggle:Build nearby sections instantly");
		ctx.waitTicks(3);
		String off = ctx.computeOnClient(mc -> NearbySetting.describe());
		ok(off.equals(before), "switching it off puts the old setting back (" + off + ")");
		click(ctx, "toggle:Build nearby sections instantly");
		ctx.waitTicks(3);

		// ---------------------------------------------------------------- full world height (Sodium vertical limit)
		ok(click(ctx, "toggle:Full world height"), "clicked Full world height");
		closeMenu(ctx);
		if (sodium) {
			int ov0 = Stats.fullHeightOverrides;
			srv.runOnServer(s -> player(s).teleportTo(8.5, 260, 8.5));
			ctx.getInput().lookAt(new BlockPos(8, 150, 60));
			ctx.waitTicks(60);
			ok(Stats.fullHeightOverrides > ov0, "Sodium's vertical cut-off is lifted (" + (Stats.fullHeightOverrides - ov0) + " culling checks below/above render distance passed on to normal visibility culling)");
			srv.runOnServer(s -> player(s).teleportTo(8.5, ground + 1, 8.5));
		} else {
			info("vanilla has no vertical limit, Full world height only matters with Sodium");
		}

		// ---------------------------------------------------------------- singleplayer pre-load
		srv.runOnServer(s -> player(s).teleportTo(8.5, ground + 1, 8.5));
		ctx.waitTicks(20);
		openMenu(ctx);
		ok(click(ctx, "toggle:Pre-load all chunks in render distance"), "clicked Pre-load all chunks in render distance");
		closeMenu(ctx);
		boolean preloaded = false;
		for (int t = 0; t < 1800 && !preloaded; t += 20) {
			ctx.waitTicks(20);
			preloaded = Preload.running && Preload.total > 0 && Preload.ready == Preload.total;
		}
		ok(preloaded, "integrated server loaded every chunk in render distance + 2: " + Preload.ready + "/" + Preload.total + " (radius " + Preload.radius + ")");
		ok(Preload.radius == RD + 2, "pre-load radius = render distance " + RD + " + ring 2");
		boolean edgeLoaded = srv.computeOnServer(s -> {
			var p = player(s).chunkPosition();
			return s.overworld().getChunkSource().getChunkNow(p.x() + RD + 2, p.z()) != null && s.overworld().getChunkSource().getChunkNow(p.x() - RD - 2, p.z() - RD - 2) != null;
		});
		ok(edgeLoaded, "chunks 2 past render distance are loaded on the server");
		ok(srv.computeOnServer(s -> Preload.fastSendFor(player(s))), "fast chunk sending applies to the world owner");
		ctx.runOnClient(mc -> Stats.scan(mc));

		// ---------------------------------------------------------------- Rebuild all, with FPS Boost culling on when installed
		if (FabricLoader.getInstance().isModLoaded("fps_boost")) {
			Class<?> fc = Class.forName("dev.glchd.fpsboost.FpsConfig");
			Object cfg = fc.getMethod("get").invoke(null);
			fc.getField("occlusion").setBoolean(cfg, true);
			fc.getField("cullEntities").setBoolean(cfg, true);
			fc.getField("cullBlockEntities").setBoolean(cfg, true);
			info("FPS Boost present: its occlusion + entity/block-entity culling switched on for the rebuild check");
		}
		openMenu(ctx);
		ok(click(ctx, "btn:Rebuild all chunks"), "clicked Rebuild all chunks");
		closeMenu(ctx);
		ctx.waitTicks(10);
		boolean rebuilt = waitAllBuilt(ctx, 1800);
		ok(rebuilt, "after Rebuild all, everything is built again" + (FabricLoader.getInstance().isModLoaded("fps_boost") ? " with FPS Boost culling on" : "") + ": " + counts(ctx));
		if (FabricLoader.getInstance().isModLoaded("fps_boost")) {
			Class<?> fc = Class.forName("dev.glchd.fpsboost.FpsConfig");
			Object cfg = fc.getMethod("get").invoke(null);
			fc.getField("occlusion").setBoolean(cfg, false);
			fc.getField("cullEntities").setBoolean(cfg, false);
			fc.getField("cullBlockEntities").setBoolean(cfg, false);
		}

		// ---------------------------------------------------------------- master switch (Mod Hub)
		ctx.runOnClient(mc -> HubControl.setEnabled(false));
		ctx.waitTicks(5);
		long h0 = StatusHud.rendered;
		ctx.waitTicks(10);
		ok(!FullChunkRender.buildHiddenActive() && !ctx.computeOnClient(mc -> Preload.active(mc)) && StatusHud.rendered == h0
			&& ctx.computeOnClient(mc -> NearbySetting.describe()).equals(before), "master switch off: no background builds, no pre-load, no overlay, old chunk builder setting back");
		ctx.runOnClient(mc -> HubControl.setEnabled(true));
		ctx.waitTicks(3);
		ok(HubControl.isEnabled(), "master switch back on");
		info("final: " + counts(ctx));
	}
}
