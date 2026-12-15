package dev.glchd.chunkloader.test;

import com.mojang.blaze3d.platform.InputConstants;
import dev.glchd.chunkloader.ChunkLoaderMod;
import dev.glchd.chunkloader.ChunkStore;
import dev.glchd.chunkloader.client.ChunkLoaderClient;
import dev.glchd.chunkloader.client.ChunkLoaderScreen;
import dev.glchd.chunkloader.client.ClientCfg;
import dev.glchd.chunkloader.client.Link;
import dev.glchd.chunkloader.client.Outline;
import dev.glchd.chunkloader.client.ui.ThemedScreen;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.UUID;
import java.util.stream.Stream;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestDedicatedServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestDedicatedServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;
import net.fabricmc.fabric.api.client.gametest.v1.world.TestWorldSave;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.animal.cow.Cow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.entity.FurnaceBlockEntity;
import net.minecraft.world.level.gamerules.GameRules;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Drives Chunk Loader through the real input path: presses the menu key, clicks the buttons, then checks on the server
 * that the chunks are force-loaded and that a furnace, a growing crop and a baby cow keep ticking while the player is
 * far away or in another dimension. Also: survives a world restart, dedicated server over the network, and the
 * "not available here" screen sending nothing.
 */
public class ChunkLoaderGameTest implements FabricClientGameTest {
	private static final Logger LOG = LoggerFactory.getLogger("ChunkLoaderTest");
	private static final Path OUT = Path.of(System.getProperty("cl.test.out", "/workspace/chunk-loader-test"));
	private static final String TAG = System.getProperty("cl.test.tag", "26.3");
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
		Path p = ctx.takeScreenshot(TestScreenshotOptions.of("chunk-loader-" + TAG + "-" + name).disableCounterPrefix().withDestinationDir(OUT).withSize(1280, 720));
		results.add("  shot: " + p);
	}

	// ------------------------------------------------------------------ real input helpers
	private boolean menuOpen(ClientGameTestContext ctx) {
		return ctx.computeOnClient(mc -> mc.gui.screen() instanceof ChunkLoaderScreen);
	}

	private void pressMenuKey(ClientGameTestContext ctx) {
		ctx.getInput().pressKey(ChunkLoaderClient.MENU.getDefaultKey().getValue());
		ctx.waitTicks(4);
	}

	private int[] rect(ClientGameTestContext ctx, String id) {
		return ctx.computeOnClient(mc -> {
			int[] v = ThemedScreen.RECTS.get(id);
			return v == null ? null : v.clone();
		});
	}

	/** Scrolls with the real mouse wheel until the widget is on screen. */
	private int[] find(ClientGameTestContext ctx, String id) {
		for (int attempt = 0; attempt < 80; attempt++) {
			ctx.waitTicks(2);
			int[] r = rect(ctx, id);
			int guiH = ctx.computeOnClient(mc -> mc.getWindow().getGuiScaledHeight());
			if (r != null && r[1] > 30 && r[1] + r[3] < guiH - 24) {
				return r;
			}
			int guiW = ctx.computeOnClient(mc -> mc.getWindow().getGuiScaledWidth());
			ctx.getInput().setCursorPos(guiW / 2.0 * SCALE, guiH / 2.0 * SCALE);
			ctx.getInput().scroll(r != null && r[1] <= 30 ? 1 : -1);
		}
		return null;
	}

	private boolean click(ClientGameTestContext ctx, String id) {
		int[] r = find(ctx, id);
		if (r == null) {
			info("could not find button " + id);
			return false;
		}
		ctx.getInput().setCursorPos((r[0] + r[2] / 2.0) * SCALE, (r[1] + r[3] / 2.0) * SCALE);
		ctx.waitTicks(1);
		ctx.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
		ctx.waitTicks(5);
		return true;
	}

	private void scrollTop(ClientGameTestContext ctx) {
		int guiW = ctx.computeOnClient(mc -> mc.getWindow().getGuiScaledWidth());
		int guiH = ctx.computeOnClient(mc -> mc.getWindow().getGuiScaledHeight());
		ctx.getInput().setCursorPos(guiW / 2.0 * SCALE, guiH / 2.0 * SCALE);
		for (int i = 0; i < 60; i++) {
			ctx.getInput().scroll(1);
		}
		ctx.waitTicks(2);
	}

	private int listSize(ClientGameTestContext ctx) {
		return ctx.computeOnClient(mc -> Link.state == null ? -1 : Link.state.chunks().length);
	}

	// ------------------------------------------------------------------ server helpers
	private static ServerPlayer player(MinecraftServer s) {
		return s.getPlayerList().getPlayers().getFirst();
	}

	private static long key(int x, int z) {
		return ChunkPos.pack(x, z);
	}

	private void tp(TestServerContext server, ServerLevel unused, String dim, double x, double y, double z) {
		server.runCommand("execute in " + dim + " run tp @a " + x + " " + y + " " + z);
	}

	private record Machine(BlockPos furnace, BlockPos wheat, UUID cow, int age0, int ticks0, long stamp) {
	}

	/** Furnace (2 raw iron + coal), wheat on farmland and a baby cow in the chunk the player stands in. */
	private Machine buildMachine(TestServerContext server, int cx, int cz) {
		return server.computeOnServer(s -> {
			ServerLevel l = s.overworld();
			int bx = cx * 16 + 5, bz = cz * 16 + 5;
			int y = l.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, bx, bz);
			BlockPos f = new BlockPos(bx, y, bz);
			l.setBlockAndUpdate(f, Blocks.FURNACE.defaultBlockState());
			FurnaceBlockEntity fb = (FurnaceBlockEntity) l.getBlockEntity(f);
			fb.setItem(0, new ItemStack(Items.RAW_IRON, 2));
			fb.setItem(1, new ItemStack(Items.COAL, 4));
			fb.setChanged();
			BlockPos w = new BlockPos(bx + 3, y, bz);
			l.setBlockAndUpdate(w.below(), Blocks.FARMLAND.defaultBlockState());
			l.setBlockAndUpdate(w, Blocks.WHEAT.defaultBlockState());
			Cow cow = EntityTypes.COW.spawn(l, new BlockPos(bx, y, bz + 3), EntitySpawnReason.COMMAND);
			cow.setAge(-12000);
			cow.setPersistenceRequired();
			cow.setNoAi(true);
			return new Machine(f, w, cow.getUUID(), cow.getAge(), cow.tickCount, l.getGameTime());
		});
	}

	private record Progress(int smelted, int wheatAge, int cowAge, int cowTicks, boolean loaded) {
	}

	private Progress progress(TestServerContext server, Machine m, int cx, int cz) {
		return server.computeOnServer(s -> {
			ServerLevel l = s.overworld();
			if (l.getChunkSource().getChunkNow(cx, cz) == null) {
				return new Progress(-1, -1, 0, 0, false);
			}
			FurnaceBlockEntity fb = (FurnaceBlockEntity) l.getBlockEntity(m.furnace());
			int smelted = fb == null ? -1 : fb.getItem(2).getCount();
			var st = l.getBlockState(m.wheat());
			int wa = st.getBlock() instanceof CropBlock cb ? cb.getAge(st) : -1;
			var e = l.getEntity(m.cow());
			int age = e instanceof Cow c ? c.getAge() : Integer.MIN_VALUE;
			int tc = e == null ? -1 : e.tickCount;
			return new Progress(smelted, wa, age, tc, true);
		});
	}

	@Override
	public void runTest(ClientGameTestContext ctx) {
		try {
			Files.createDirectories(OUT);
			ctx.getInput().resizeWindow(1280, 720);
			ctx.runOnClient(mc -> {
				mc.options.guiScale().set(SCALE);
				mc.options.renderDistance().set(4);
				mc.resizeGui();
			});
			info("mods loaded: " + FabricLoader.getInstance().getAllMods().size());
			singleplayer(ctx);
			dedicated(ctx);
		} catch (Throwable t) {
			LOG.error("[test] crashed", t);
			ok(false, "test crashed: " + t);
		}
		results.add(0, "Chunk Loader game test (" + TAG + "): " + pass + " passed, " + fail + " failed");
		try {
			Files.write(OUT.resolve("RESULTS-" + TAG + ".txt"), results);
		} catch (Exception ignored) {
		}
		LOG.info("[test] DONE {} passed {} failed", pass, fail);
		if (fail > 0) {
			throw new AssertionError(fail + " checks failed, see " + OUT);
		}
	}

	// ====================================================================================== singleplayer
	private void singleplayer(ClientGameTestContext ctx) throws Exception {
		TestWorldSave save;
		Machine a, b;
		int AX = 40, AZ = 40, BX = -40, BZ = -40;
		try (TestSingleplayerContext sp = ctx.worldBuilder().setUseConsistentSettings(true).create()) {
			save = sp.getWorldSave();
			TestServerContext server = sp.getServer();
			sp.getConnection().waitForChunksRender();
			ok(true, "singleplayer world loaded with Chunk Loader");
			server.runCommand("gamerule random_tick_speed 3000");
			server.runCommand("time set noon");
			server.runCommand("gamemode creative @a");
			ok(ctx.computeOnClient(mc -> Link.mode()) == Link.Mode.LOCAL, "singleplayer is LOCAL mode (no packets)");
			ok(ChunkLoaderClient.MENU.getDefaultKey().getValue() == InputConstants.KEY_LEFT, "menu key defaults to Left arrow");
			ok(Class.forName("dev.glchd.chunkloader.client.HubControl").getMethod("isEnabled").invoke(null) instanceof Boolean, "Mod Hub control class answers isEnabled()");
			ok(FabricLoader.getInstance().getModContainer("chunk_loader").map(c -> c.getMetadata().getAuthors().stream().map(p -> p.getName()).toList().equals(List.of("GLCHD", "Grok"))).orElse(false), "fabric.mod.json authors are GLCHD and Grok");

			// ---- control chunk B (never added)
			tp(server, null, "minecraft:overworld", BX * 16 + 8, 80, BZ * 16 + 8);
			server.waitFor(s -> s.overworld().getChunkSource().getChunkNow(BX, BZ) != null, 600);
			sp.getConnection().waitForChunksRender();
			b = buildMachine(server, BX, BZ);
			ctx.waitTicks(5);

			// ---- chunk A: select it through the real menu
			tp(server, null, "minecraft:overworld", AX * 16 + 8, 80, AZ * 16 + 8);
			server.waitFor(s -> s.overworld().getChunkSource().getChunkNow(AX, AZ) != null, 600);
			sp.getConnection().waitForChunksRender();
			a = buildMachine(server, AX, AZ);
			ctx.waitTicks(5);
			ok(!server.computeOnServer(s -> s.overworld().getForceLoadedChunks().contains(key(AX, AZ))), "chunk A is not force-loaded before using the menu");
			pressMenuKey(ctx);
			ok(menuOpen(ctx), "pressing the menu key opened the Chunk Loader menu");
			ctx.waitFor(mc -> Link.state != null, 100);
			shot(ctx, "01-menu-empty");
			ok(click(ctx, "add_here"), "clicked \"Add chunk I'm standing in\"");
			ctx.waitFor(mc -> Link.state != null && Link.state.chunks().length == 1, 100);
			ok(listSize(ctx) == 1, "menu list shows 1 chunk");
			ok(server.computeOnServer(s -> s.overworld().getForceLoadedChunks().contains(key(AX, AZ))), "server: chunk (40, 40) is force-loaded (vanilla forced ticket)");
			ok(server.computeOnServer(s -> ChunkStore.get(s.overworld()).chunks().contains(key(AX, AZ))), "server: chunk is in Chunk Loader's saved list");
			ok(rect(ctx, "remove:40,40") != null || find(ctx, "remove:40,40") != null, "list row with a Remove button for 40, 40 is shown");
			shot(ctx, "02-menu-one-chunk");
			ctx.getInput().pressKey(InputConstants.KEY_ESCAPE);
			ctx.waitTicks(3);
			ok(!menuOpen(ctx), "Escape closed the menu");

			// ---- leave: far away in the same dimension
			tp(server, null, "minecraft:overworld", 3000, 80, 3000);
			int unloadB = server.waitFor(s -> s.overworld().getChunkSource().getChunkNow(BX, BZ) == null, 1200);
			info("control chunk B unloaded after " + unloadB + " ticks");
			ctx.waitTicks(230);
			Progress pa = progress(server, a, AX, AZ);
			ok(pa.loaded(), "far away (3000, 3000): chunk A is still loaded");
			ok(pa.smelted() == 1, "far away: furnace in A smelted an iron ingot (output " + pa.smelted() + ")");
			ok(pa.wheatAge() > 0, "far away: wheat in A grew by random ticks (age " + pa.wheatAge() + ")");
			ok(pa.cowAge() > a.age0() + 150 && pa.cowTicks() > a.ticks0() + 150, "far away: baby cow in A kept aging (age " + a.age0() + " -> " + pa.cowAge() + ", ticks " + a.ticks0() + " -> " + pa.cowTicks() + ")");
			Progress pb = progress(server, b, BX, BZ);
			ok(!pb.loaded(), "control: chunk B (not added) is unloaded while I am away");
			ok(server.computeOnServer(s -> s.overworld().isPositionEntityTicking(new BlockPos(AX * 16 + 5, 70, AZ * 16 + 5))), "server: chunk A is entity-ticking");

			// ---- leave: another dimension
			tp(server, null, "minecraft:the_nether", 8, 90, 8);
			ctx.waitFor(mc -> mc.level != null && mc.level.dimension().identifier().toString().contains("nether"), 900);
			ctx.waitTicks(230);
			Progress pn = progress(server, a, AX, AZ);
			ok(pn.loaded() && pn.smelted() == 2, "in the Nether: furnace in the Overworld chunk A smelted its second ingot (output " + pn.smelted() + ")");
			ok(pn.wheatAge() >= pa.wheatAge(), "in the Nether: wheat kept growing (age " + pn.wheatAge() + ")");
			ok(pn.cowTicks() > pa.cowTicks() + 150, "in the Nether: cow still ticking (ticks " + pa.cowTicks() + " -> " + pn.cowTicks() + ")");

			// ---- the Nether list is separate (empty)
			pressMenuKey(ctx);
			ctx.waitFor(mc -> Link.state != null && Link.state.dimension().contains("nether"), 100);
			ok(listSize(ctx) == 0, "list is per dimension: the Nether list is empty");
			ctx.getInput().pressKey(InputConstants.KEY_ESCAPE);
			ctx.waitTicks(3);

			// ---- back to B: it did not tick while away
			tp(server, null, "minecraft:overworld", BX * 16 + 8, 80, BZ * 16 + 8);
			server.waitFor(s -> s.overworld().getChunkSource().getChunkNow(BX, BZ) != null && s.overworld().getEntity(b.cow()) != null, 800);
			Progress pb2 = progress(server, b, BX, BZ);
			ok(pb2.smelted() == 0, "control: furnace in unforced chunk B did NOT smelt while I was away (output " + pb2.smelted() + ")");
			ok(pb2.cowAge() < b.age0() + 150, "control: cow in chunk B did not age while I was away (age " + b.age0() + " -> " + pb2.cowAge() + ")");
			tp(server, null, "minecraft:the_nether", 8, 90, 8);
			ctx.waitFor(mc -> mc.level != null && mc.level.dimension().identifier().toString().contains("nether"), 900);
			ctx.waitTicks(20);
		}

		// ---- restart the world (close, reopen the same save)
		info("world closed and reopened from " + save.getSaveDirectory());
		try (TestSingleplayerContext sp = save.open()) {
			TestServerContext server = sp.getServer();
			sp.getConnection().waitForChunksRender();
			boolean stored = server.computeOnServer(s -> ChunkStore.get(s.overworld()).chunks().contains(key(AX, AZ)));
			ok(stored, "after restart: chunk A is still in the saved list");
			ok(server.computeOnServer(s -> s.overworld().getForceLoadedChunks().contains(key(AX, AZ))), "after restart: chunk A is still force-loaded");
			ok(Files.exists(save.getSaveDirectory()) && listFiles(save.getSaveDirectory(), "chunks.dat").stream().anyMatch(p -> p.toString().contains("chunk_loader")), "list file exists in the world save: " + listFiles(save.getSaveDirectory(), "chunks.dat"));
			server.runCommand("gamerule random_tick_speed 3000");
			// player is in the Nether; chunk A (Overworld) must be loaded and ticking anyway
			int w = server.waitFor(s -> s.overworld().getChunkSource().getChunkNow(AX, AZ) != null, 600);
			ok(true, "after restart: chunk A loaded by the ticket alone, with me in the Nether (" + w + " ticks)");
			ctx.waitTicks(60);
			boolean ent = server.computeOnServer(s -> s.overworld().isPositionEntityTicking(new BlockPos(AX * 16 + 5, 70, AZ * 16 + 5)));
			ok(ent, "after restart: chunk A is entity-ticking with nobody near");
			Machine a2 = a;
			int t1 = server.computeOnServer(s -> s.overworld().getEntity(a2.cow()) == null ? -1 : s.overworld().getEntity(a2.cow()).tickCount);
			ctx.waitTicks(40);
			int t2 = server.computeOnServer(s -> s.overworld().getEntity(a2.cow()) == null ? -1 : s.overworld().getEntity(a2.cow()).tickCount);
			ok(t1 >= 0 && t2 >= t1 + 35, "after restart: the cow in A keeps ticking (" + t1 + " -> " + t2 + ")");

			// ---- add all chunks in render distance, with the confirmation
			tp(server, null, "minecraft:overworld", 8, 80, 8);
			server.waitFor(s -> s.overworld().getChunkSource().getChunkNow(0, 0) != null, 600);
			sp.getConnection().waitForChunksRender();
			ctx.waitTicks(10);
			pressMenuKey(ctx);
			ctx.waitFor(mc -> Link.state != null && Link.state.dimension().contains("overworld"), 100);
			ok(listSize(ctx) == 1, "overworld list shows the 1 saved chunk");
			ok(click(ctx, "add_area"), "clicked \"Add all chunks in my render distance\"");
			int[] cf = find(ctx, "confirm_add_area");
			ok(cf != null, "a confirmation with the count appeared");
			ok(listSize(ctx) == 1 && server.computeOnServer(s -> ChunkStore.get(s.overworld()).chunks().size()) == 1, "nothing was added before confirming");
			shot(ctx, "03-confirm-add-area");
			ok(click(ctx, "cancel"), "clicked Cancel");
			ok(listSize(ctx) == 1 && rect(ctx, "confirm_add_area") == null, "cancel added nothing and hid the confirmation");
			scrollTop(ctx);
			ok(click(ctx, "add_area"), "clicked add all again");
			ok(click(ctx, "confirm_add_area"), "clicked the confirm button");
			ctx.waitFor(mc -> Link.state != null && Link.state.chunks().length == 82, 200);
			ok(listSize(ctx) == 82, "list now has 82 chunks (1 + 9x9 render distance 4): " + listSize(ctx));
			ok(server.computeOnServer(s -> {
				for (int dx = -4; dx <= 4; dx++) {
					for (int dz = -4; dz <= 4; dz++) {
						if (!s.overworld().getForceLoadedChunks().contains(key(dx, dz))) {
							return false;
						}
					}
				}
				return true;
			}), "server: all 81 chunks around me are force-loaded");
			ctx.waitFor(mc -> Link.state != null && Link.state.ticking() >= 82, 400);
			ok(ctx.computeOnClient(mc -> Link.state.ticking()) >= 82, "all 82 chunks are entity-ticking: " + ctx.computeOnClient(mc -> Link.state.ticking()));
			scrollTop(ctx);
			shot(ctx, "04-menu-82-chunks");

			// ---- remove one
			ok(click(ctx, "remove:0,0"), "clicked Remove on chunk 0, 0");
			ctx.waitFor(mc -> Link.state != null && Link.state.chunks().length == 81, 100);
			ok(listSize(ctx) == 81 && !server.computeOnServer(s -> s.overworld().getForceLoadedChunks().contains(key(0, 0))), "chunk 0, 0 removed from the list and un-forced on the server");

			// ---- outline
			scrollTop(ctx);
			ok(click(ctx, "toggle:Show an outline of kept chunks"), "clicked the outline switch");
			ok(ClientCfg.get().outline, "outline is on");
			ctx.getInput().pressKey(InputConstants.KEY_ESCAPE);
			ctx.waitTicks(3);
			ctx.runOnClient(mc -> mc.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON));
			server.runCommand("tp @a 8 80 8");
			ctx.waitTicks(30);
			int lines = ctx.computeOnClient(mc -> Outline.lastLines);
			ok(lines > 0, "outline draws lines for kept chunks near me (" + lines + " lines)");
			shot(ctx, "05-outline");
			pressMenuKey(ctx);
			ok(click(ctx, "toggle:Show an outline of kept chunks"), "switched the outline off again");
			ok(!ClientCfg.get().outline, "outline is off");

			// ---- clear all (with confirmation)
			ok(click(ctx, "clear"), "clicked Clear all");
			ok(find(ctx, "confirm_clear") != null, "Clear all asks first");
			ok(click(ctx, "confirm_clear"), "confirmed Clear all");
			ctx.waitFor(mc -> Link.state != null && Link.state.chunks().length == 0, 100);
			ok(listSize(ctx) == 0, "list is empty");
			ok(server.computeOnServer(s -> s.overworld().getForceLoadedChunks().isEmpty() && ChunkStore.get(s.overworld()).chunks().isEmpty()), "server: nothing is force-loaded any more");
			shot(ctx, "06-menu-cleared");
			ctx.getInput().pressKey(InputConstants.KEY_ESCAPE);
			ctx.waitTicks(3);
		}
	}

	private static List<Path> listFiles(Path root, String name) {
		try (Stream<Path> s = Files.walk(root)) {
			return s.filter(p -> p.getFileName().toString().equals(name)).toList();
		} catch (Exception e) {
			return List.of();
		}
	}

	// ====================================================================================== dedicated server
	private void dedicated(ClientGameTestContext ctx) throws Exception {
		Properties props = new Properties();
		props.setProperty("view-distance", "6");
		try (TestDedicatedServerContext server = ctx.worldBuilder().createServer(props);
				TestDedicatedServerConnection conn = server.connect()) {
			conn.waitForChunksRender();
			ok(true, "dedicated server (with the mod) booted and the client joined");
			ok(ctx.computeOnClient(mc -> Link.mode()) == Link.Mode.REMOTE, "client sees the server has Chunk Loader: REMOTE mode");
			String name = server.computeOnServer(s -> player(s).getGameProfile().name());
			server.runCommand("op " + name);
			ctx.waitTicks(10);
			server.runCommand("tp @a 400 80 400");
			server.runCommand("gamemode creative @a");
			server.waitFor(s -> s.overworld().getChunkSource().getChunkNow(25, 25) != null, 600);
			conn.waitForChunksRender();
			int sent0 = Link.packetsSent;
			pressMenuKey(ctx);
			ok(menuOpen(ctx), "key opened the menu on the server");
			ctx.waitFor(mc -> Link.state != null, 100);
			ok(Link.state != null && Link.state.canEdit(), "server says I can edit (operator)");
			ok(click(ctx, "add_here"), "clicked Add chunk I'm standing in (over the network)");
			ctx.waitFor(mc -> Link.state != null && Link.state.chunks().length == 1, 100);
			ok(listSize(ctx) == 1, "server replied: 1 chunk in the list");
			ok(server.computeOnServer(s -> s.overworld().getForceLoadedChunks().contains(key(25, 25)) && ChunkStore.get(s.overworld()).chunks().contains(key(25, 25))), "server: chunk (25, 25) force-loaded and saved");
			ok(Link.packetsSent > sent0, "client sent packets only because the server has the mod (" + (Link.packetsSent - sent0) + ")");
			shot(ctx, "07-remote-menu");
			// walk away: far chunk keeps ticking on the dedicated server
			ctx.getInput().pressKey(InputConstants.KEY_ESCAPE);
			ctx.waitTicks(3);
			server.runCommand("tp @a 5000 80 5000");
			ctx.waitTicks(60);
			ok(server.computeOnServer(s -> s.overworld().isPositionEntityTicking(new BlockPos(25 * 16 + 5, 70, 25 * 16 + 5))), "dedicated: chunk is entity-ticking with me 4000 blocks away");
			// not an operator: the server refuses
			server.runCommand("deop " + name);
			ctx.waitTicks(5);
			server.runCommand("tp @a 400 80 400");
			ctx.waitTicks(40);
			ctx.runOnClient(mc -> Link.act(dev.glchd.chunkloader.Ops.ADD_AREA, 2, 0, 0));
			ctx.waitTicks(15);
			ok(server.computeOnServer(s -> ChunkStore.get(s.overworld()).chunks().size()) == 1, "not an operator: server refused to add chunks");
			ok(ctx.computeOnClient(mc -> Link.state != null && Link.state.note().contains("operator")), "client got the message: " + ctx.computeOnClient(mc -> Link.state == null ? "" : Link.state.note()));

			// ---- a server without the mod: the menu says so and sends nothing
			Link.testOverride = Link.Mode.NONE;
			int before = Link.packetsSent;
			pressMenuKey(ctx);
			ok(menuOpen(ctx), "menu still opens when the server has no Chunk Loader");
			ctx.waitTicks(40);
			ok(rect(ctx, "add_here") == null && rect(ctx, "add_area") == null && rect(ctx, "clear") == null, "no action buttons are shown");
			ok(Link.packetsSent == before, "nothing was sent while the menu was open");
			shot(ctx, "08-menu-no-server-support");
			ctx.getInput().pressKey(InputConstants.KEY_ESCAPE);
			ctx.waitTicks(3);
			Link.testOverride = null;
		}
	}
}
