package dev.glchd.structureprinter.test;

import com.mojang.blaze3d.platform.InputConstants;
import dev.glchd.structureprinter.ModRegistry;
import dev.glchd.structureprinter.Plan;
import dev.glchd.structureprinter.PrintRules;
import dev.glchd.structureprinter.PrinterConfig;
import dev.glchd.structureprinter.PrinterFrame;
import dev.glchd.structureprinter.SchematicStore;
import dev.glchd.structureprinter.block.Actions;
import dev.glchd.structureprinter.block.PrinterBlock;
import dev.glchd.structureprinter.block.PrinterBlockEntity;
import dev.glchd.structureprinter.client.GantryRenderer;
import dev.glchd.structureprinter.client.PrinterClient;
import dev.glchd.structureprinter.client.PrinterScreen;
import dev.glchd.structureprinter.client.ui.ThemedScreen;
import dev.glchd.structureprinter.schem.Schematic;
import dev.glchd.structureprinter.schem.SchematicIO;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestDedicatedServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestDedicatedServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.block.ChestBlock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Real path on a real (in-process) dedicated server with a real client connected over the network:
 * right-click the printer, pick a file in the menu, press Start, let it pull blocks from a chest, run out (pause),
 * refill (resume), finish, and compare every placed block. Then Castelo in free mode with a mid-print screenshot.
 */
public class PrinterGameTest implements FabricClientGameTest {
	private static final Logger LOG = LoggerFactory.getLogger("PrinterTest");
	private static final Path OUT = Path.of(System.getProperty("sp.test.out", "/workspace/port-26.4/test-out/structure-printer-test"));
	private static final Path CASTELO = Path.of("/workspace/castle-schematics/castelo/Castelo-Schematic-1.21.x.litematic");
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
		ctx.runOnClient(mc -> {
			mc.gui.toastManager().clear();
			mc.options.chatVisibility().set(net.minecraft.world.entity.player.ChatVisiblity.HIDDEN);
		});
		ctx.waitTicks(2);
		Path p = ctx.takeScreenshot(TestScreenshotOptions.of(name).disableCounterPrefix().withDestinationDir(OUT).withSize(1280, 720));
		results.add("  shot: " + p);
	}

	private boolean click(ClientGameTestContext ctx, String id) {
		ctx.waitTicks(2);
		int[] r = ctx.computeOnClient(mc -> ThemedScreen.RECTS.get(id));
		if (r == null) {
			info("no rect for " + id);
			return false;
		}
		ctx.getInput().setCursorPos((r[0] + r[2] / 2.0) * SCALE, (r[1] + r[3] / 2.0) * SCALE);
		ctx.waitTicks(1);
		ctx.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
		ctx.waitTicks(4);
		return true;
	}

	private static ServerPlayer player(MinecraftServer s) {
		return s.getPlayerList().getPlayers().getFirst();
	}

	private static PrinterBlockEntity be(MinecraftServer s, BlockPos p) {
		return (PrinterBlockEntity) s.overworld().getBlockEntity(p);
	}

	private static void cmd(MinecraftServer s, String c) {
		s.getCommands().performPrefixedCommand(s.createCommandSourceStack(), c);
	}

	/** 5×3×5 test house: stone brick floor, stair ring facing out, a door, slab roof corners, a lantern. */
	private static BlockState[] testBlocks() {
		int sx = 5, sy = 3, sz = 5;
		BlockState[] b = new BlockState[sx * sy * sz];
		for (int x = 0; x < sx; x++) {
			for (int z = 0; z < sz; z++) {
				b[(0 * sz + z) * sx + x] = Blocks.STONE_BRICKS.defaultBlockState();
				boolean edge = x == 0 || z == 0 || x == sx - 1 || z == sz - 1;
				if (edge) {
					Direction f = z == 0 ? Direction.NORTH : z == sz - 1 ? Direction.SOUTH : x == 0 ? Direction.WEST : Direction.EAST;
					b[(1 * sz + z) * sx + x] = Blocks.OAK_STAIRS.defaultBlockState().setValue(StairBlock.FACING, f);
					b[(2 * sz + z) * sx + x] = Blocks.OAK_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, (x + z) % 2 == 0 ? SlabType.TOP : SlabType.BOTTOM);
				}
			}
		}
		// door in the middle of the south side (lower at y1, upper at y2)
		b[(1 * sz + 4) * sx + 2] = Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.SOUTH).setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER);
		b[(2 * sz + 4) * sx + 2] = Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.SOUTH).setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER);
		b[(1 * sz + 2) * sx + 2] = Blocks.LANTERN.defaultBlockState();
		return b;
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
			info("mods loaded: " + FabricLoader.getInstance().getAllMods().size());
			try (TestDedicatedServerContext server = ctx.worldBuilder().createServer(new java.util.Properties());
					TestDedicatedServerConnection conn = server.connect()) {
				conn.waitForChunksRender();
				ok(true, "dedicated server booted with the mod and the client joined");
				ok(ctx.computeOnClient(mc -> PrinterClient.serverHasMod()), "client sees the server has the mod");
				run(ctx, server, conn);
			}
		} catch (Throwable t) {
			LOG.error("[test] crashed", t);
			ok(false, "test crashed: " + t);
		}
		results.add(0, "Structure 3D Printer game test: " + pass + " passed, " + fail + " failed");
		try {
			Files.write(OUT.resolve(System.getProperty("sp.test.results", "RESULTS.txt")), results);
		} catch (Exception ignored) {
		}
		LOG.info("[test] DONE {} passed {} failed", pass, fail);
		if (fail > 0) {
			throw new AssertionError(fail + " checks failed, see " + OUT);
		}
	}

	private void run(ClientGameTestContext ctx, TestDedicatedServerContext server, TestDedicatedServerConnection conn) throws Exception {
		// files into <server>/schematics
		Path dir = server.computeOnServer(SchematicStore::schematicsDir);
		Files.createDirectories(dir);
		SchematicIO.writeLitematic(dir.resolve("test_house.litematic"), "Test House", "GLCHD", 5, 3, 5, testBlocks());
		Files.copy(CASTELO, dir.resolve("Castelo.litematic"), StandardCopyOption.REPLACE_EXISTING);
		info("schematics folder: " + dir);

		server.runOnServer(s -> {
			cmd(s, "time set noon");
			cmd(s, "weather clear");
		});
		BlockPos base = server.computeOnServer(s -> player(s).blockPosition());
		BlockPos printer = base.offset(0, 0, -3);
		BlockPos chest = printer.east();
		server.runOnServer(s -> {
			ServerLevel l = s.overworld();
			l.setBlockAndUpdate(printer, ModRegistry.PRINTER.defaultBlockState().setValue(PrinterBlock.FACING, Direction.SOUTH));
			l.setBlockAndUpdate(chest, Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, Direction.SOUTH));
			Container c = (Container) l.getBlockEntity(chest);
			c.setItem(0, new ItemStack(Items.STONE_BRICKS, 20)); // 25 needed -> runs out
			c.setItem(1, new ItemStack(Items.OAK_STAIRS, 32));   // 16 needed
			c.setItem(2, new ItemStack(Items.OAK_SLAB, 20));     // 16 needed
			c.setItem(3, new ItemStack(Items.OAK_DOOR, 1));
			c.setItem(4, new ItemStack(Items.LANTERN, 2));
			c.setItem(5, new ItemStack(Items.DIRT, 10));          // not needed, must stay
			c.setChanged();
		});
		ctx.waitTicks(10);

		// open the menu with a real right-click
		ctx.getInput().lookAt(printer);
		ctx.waitTicks(3);
		ctx.getInput().pressMouse(InputConstants.MOUSE_BUTTON_RIGHT);
		int opened = ctx.waitFor(mc -> mc.gui.screen() instanceof PrinterScreen, 100);
		ok(true, "right-click opened the printer menu (" + opened + " ticks)");
		ctx.waitFor(mc -> PrinterClient.view != null && !PrinterClient.view.files().isEmpty(), 100);
		List<String> names = ctx.computeOnClient(mc -> PrinterClient.view.files().stream().map(f -> f.name()).toList());
		ok(names.contains("test_house.litematic") && names.contains("Castelo.litematic"), "menu lists the server's schematics folder: " + names);
		shot(ctx, "printer-01-menu-files");

		ok(click(ctx, "file:test_house.litematic"), "clicked test_house in the file list");
		server.waitFor(s -> be(s, printer).status() == PrinterBlockEntity.Status.READY, 200);
		ok(true, "schematic loaded, status READY");
		ctx.waitTicks(15);
		click(ctx, "tab_materials");
		ctx.waitTicks(15);
		List<String> rows = ctx.computeOnClient(mc -> new ArrayList<>(PrinterScreen.visibleRows));
		info("materials rows: " + rows);
		ok(rows.stream().anyMatch(r -> r.startsWith("Stone Bricks|25|25|20|5")), "materials list shows Stone Bricks need 25 / have 20 / missing 5");
		shot(ctx, "printer-02-materials");

		// speed: set via action (slider drag is UI only), then Start with the real button
		server.runOnServer(s -> be(s, printer).action(player(s), Actions.SET_SPEED, 20, ""));
		ok(click(ctx, "start"), "pressed Start");
		int waited = server.waitFor(s -> be(s, printer).status() == PrinterBlockEntity.Status.WAITING, 20 * 30);
		String msg = server.computeOnServer(s -> be(s, printer).message());
		ok(msg.contains("Stone Bricks"), "paused when stone bricks ran out after " + waited + " ticks: \"" + msg + "\"");
		int placedAtPause = server.computeOnServer(s -> be(s, printer).placed());
		int bricksLeft = server.computeOnServer(s -> countIn(s, chest, Items.STONE_BRICKS));
		ok(placedAtPause == 20 && bricksLeft == 0, "used exactly the 20 stone bricks it had (placed " + placedAtPause + ", left " + bricksLeft + ")");
		ctx.waitTicks(15);
		shot(ctx, "printer-03-paused-out-of-material");
		ctx.waitTicks(40);
		ok(server.computeOnServer(s -> be(s, printer).placed()) == placedAtPause, "stays paused while still missing (no printing without items)");

		// refill -> resumes on its own
		server.runOnServer(s -> {
			Container c = (Container) s.overworld().getBlockEntity(chest);
			c.setItem(10, new ItemStack(Items.STONE_BRICKS, 5));
			c.setChanged();
		});
		int done = server.waitFor(s -> be(s, printer).status() == PrinterBlockEntity.Status.DONE, 20 * 60);
		ok(true, "resumed after refilling and finished (" + done + " ticks)");
		ctx.waitTicks(10);
		shot(ctx, "printer-04-done");

		// compare blocks and consumption
		Map<String, Integer> diff = server.computeOnServer(s -> compare(s, be(s, printer)));
		ok(diff.get("mismatch") == 0, "every block matches the schematic, states included (" + diff + ")");
		Map<Item, Integer> left = server.computeOnServer(s -> {
			Map<Item, Integer> m = new HashMap<>();
			for (Item it : new Item[]{Items.STONE_BRICKS, Items.OAK_STAIRS, Items.OAK_SLAB, Items.OAK_DOOR, Items.LANTERN, Items.DIRT}) {
				m.put(it, countIn(s, chest, it));
			}
			return m;
		});
		ok(left.get(Items.STONE_BRICKS) == 0 && left.get(Items.OAK_STAIRS) == 17 && left.get(Items.OAK_SLAB) == 5 && left.get(Items.OAK_DOOR) == 0
				&& left.get(Items.LANTERN) == 1 && left.get(Items.DIRT) == 10, "consumed exactly what was printed, door paid once for 2 blocks: " + left);
		BlockState lower = server.computeOnServer(s -> s.overworld().getBlockState(be(s, printer).origin().offset(2, 1, 4)));
		BlockState upper = server.computeOnServer(s -> s.overworld().getBlockState(be(s, printer).origin().offset(2, 2, 4)));
		ok(lower.is(Blocks.OAK_DOOR) && upper.is(Blocks.OAK_DOOR), "both door halves placed: " + lower + " / " + upper);

		// SD card: insert blank card, write, eject, check component
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(ModRegistry.CARD));
			be(s, printer).insertCard(p, net.minecraft.world.InteractionHand.MAIN_HAND);
			be(s, printer).action(p, Actions.WRITE_CARD, 0, "");
		});
		ctx.waitTicks(25);
		click(ctx, "eject_card");
		ctx.waitTicks(10);
		String cardName = server.computeOnServer(s -> {
			for (ItemStack st : player(s).getInventory()) {
				if (st.is(ModRegistry.CARD) && st.get(ModRegistry.CARD_DATA) != null) {
					return st.get(ModRegistry.CARD_DATA).name();
				}
			}
			return "";
		});
		ok(cardName.equals("Test House"), "SD card written and ejected into the inventory: " + cardName);

		// ---- world view of the finished house with the parked gantry
		ctx.setScreen(() -> null);
		ctx.waitTicks(5);
		ctx.getInput().lookAt(server.computeOnServer(s -> be(s, printer).origin().offset(2, 1, 2)));
		ctx.waitTicks(20);
		info("house view: printers drawn " + ctx.computeOnClient(mc -> dev.glchd.structureprinter.client.GantryBlockEntityRenderer.lastBoxes));
		shot(ctx, "printer-04b-house-world");
		// ---- resizing: the machine grows and shrinks with the loaded schematic (second printer, 70 blocks east)
		final BlockPos p2 = printer.offset(70, 0, 0);
		PrinterBlockEntity.Status READY = PrinterBlockEntity.Status.READY;
		int[] smallFrame = server.computeOnServer(s -> new int[]{be(s, printer).frameW(), be(s, printer).frameH(), be(s, printer).frameD()});
		ok(smallFrame[0] == PrinterFrame.frameW(5, 5) && smallFrame[1] == PrinterFrame.frameH(5, 3, 5) && smallFrame[2] == PrinterFrame.frameD(5, 5),
				"small house printer is small: frame " + smallFrame[0] + "x" + smallFrame[1] + "x" + smallFrame[2] + " (area 5x3x5)");
		server.runOnServer(s -> {
			ServerLevel l = s.overworld();
			l.setBlockAndUpdate(p2, ModRegistry.PRINTER.defaultBlockState().setValue(PrinterBlock.FACING, Direction.SOUTH));
			s.getPlayerList().op(player(s).nameAndId());
		});
		ctx.waitTicks(5);
		// 1) a schematic bigger than the server limit is refused with a clear message and nothing changes
		server.runOnServer(s -> {
			PrinterConfig.get().maxSizeXZ = 64;
			be(s, p2).action(player(s), Actions.LOAD_FILE, 0, "Castelo.litematic");
		});
		server.waitFor(s -> be(s, p2).message().contains("biggest printer"), 20 * 60);
		ok(server.computeOnServer(s -> be(s, p2).message().contains("95 × 84 × 51") && !be(s, p2).hasSchematic() && be(s, p2).status() == PrinterBlockEntity.Status.EMPTY),
				"too-big schematic refused: " + server.computeOnServer(s -> be(s, p2).message()));
		server.runOnServer(s -> PrinterConfig.get().maxSizeXZ = 256);
		// 2) small schematic -> small machine
		server.runOnServer(s -> be(s, p2).action(player(s), Actions.LOAD_FILE, 0, "test_house.litematic"));
		server.waitFor(s -> be(s, p2).status() == READY, 20 * 30);
		int[] f2 = server.computeOnServer(s -> new int[]{be(s, p2).frameW(), be(s, p2).frameH(), be(s, p2).frameD()});
		ok(f2[0] == smallFrame[0] && f2[1] == smallFrame[1] && server.computeOnServer(s -> be(s, p2).spaceClear()), "second printer with the house is the same small size: " + java.util.Arrays.toString(f2));
		// 3) blocked space: a stone block inside the future castle area. Loading is allowed, resizing is not confirmed, Start refuses, nothing is removed
		final BlockPos blocker = p2.offset(10, 5, -20);
		server.runOnServer(s -> s.overworld().setBlockAndUpdate(blocker, Blocks.STONE.defaultBlockState()));
		server.runOnServer(s -> be(s, p2).action(player(s), Actions.LOAD_FILE, 0, "Castelo.litematic"));
		server.waitFor(s -> be(s, p2).status() == READY && be(s, p2).sizeX() == 95, 20 * 60);
		String blockedMsg = server.computeOnServer(s -> be(s, p2).message());
		ok(server.computeOnServer(s -> !be(s, p2).spaceClear()) && blockedMsg.contains("Stone") && blockedMsg.contains("in the way") && blockedMsg.contains(blocker.toShortString()),
				"blocked space is reported with the block and place: \"" + blockedMsg + "\"");
		server.runOnServer(s -> be(s, p2).action(player(s), Actions.START, 0, ""));
		ok(server.computeOnServer(s -> be(s, p2).status() == READY && s.overworld().getBlockState(blocker).is(Blocks.STONE)),
				"Start refused while blocked, and the player's stone block was not touched");
		ctx.waitTicks(12);
		int blockedUiClear = ctx.computeOnClient(mc -> mc.level.getBlockEntity(p2) instanceof PrinterBlockEntity b && !b.spaceClear() ? 1 : 0);
		ok(blockedUiClear == 1, "client also knows the space is blocked (draws the footprint in red)");
		server.runOnServer(s -> s.overworld().setBlockAndUpdate(blocker, Blocks.AIR.defaultBlockState()));
		server.waitFor(s -> be(s, p2).spaceClear(), 100);
		ok(server.computeOnServer(s -> be(s, p2).spaceClear() && be(s, p2).message().contains("clear")), "clears by itself once the block is removed: " + server.computeOnServer(s -> be(s, p2).message()));
		// 4) big schematic -> big machine, and it differs from the small one
		int[] big = server.computeOnServer(s -> new int[]{be(s, p2).frameW(), be(s, p2).frameH(), be(s, p2).frameD(), be(s, p2).sizeX(), be(s, p2).sizeY(), be(s, p2).sizeZ()});
		ok(big[0] == PrinterFrame.frameW(95, 51) && big[1] == PrinterFrame.frameH(95, 84, 51) && big[2] == PrinterFrame.frameD(95, 51) && big[0] > 10 * smallFrame[0] / 2,
				"Castelo printer is huge: frame " + big[0] + "x" + big[1] + "x" + big[2] + " around 95x84x51 (small one is " + smallFrame[0] + "x" + smallFrame[1] + "x" + smallFrame[2] + ")");
		ctx.waitTicks(12);
		int clientW = ctx.computeOnClient(mc -> mc.level.getBlockEntity(p2) instanceof PrinterBlockEntity b ? b.frameW() : -1);
		ok(clientW == big[0], "the client sees the same size, so the drawn machine matches (" + clientW + ")");
		// 5) rotation swaps width and depth and the machine follows
		server.runOnServer(s -> be(s, p2).action(player(s), Actions.ROTATE, 1, ""));
		int[] rot = server.computeOnServer(s -> new int[]{be(s, p2).sizeX(), be(s, p2).sizeZ(), be(s, p2).frameW(), be(s, p2).frameD(), be(s, p2).spaceClear() ? 1 : 0});
		ok(rot[0] == 51 && rot[1] == 95 && rot[2] == PrinterFrame.frameW(51, 95) && rot[3] == PrinterFrame.frameD(51, 95) && rot[4] == 1,
				"rotating 90 degrees swaps the machine's width and depth: " + java.util.Arrays.toString(rot));
		server.runOnServer(s -> be(s, p2).action(player(s), Actions.ROTATE, -1, ""));
		// 6) swap back to the small schematic, then Castelo again
		server.runOnServer(s -> be(s, p2).action(player(s), Actions.LOAD_FILE, 0, "test_house.litematic"));
		server.waitFor(s -> be(s, p2).sizeX() == 5 && be(s, p2).status() == READY, 20 * 30);
		ok(server.computeOnServer(s -> be(s, p2).frameW()) == smallFrame[0], "swapping back to the house shrinks the printer again");
		server.runOnServer(s -> be(s, p2).action(player(s), Actions.LOAD_FILE, 0, "Castelo.litematic"));
		server.waitFor(s -> be(s, p2).sizeX() == 95 && be(s, p2).status() == READY, 20 * 60);
		ok(server.computeOnServer(s -> be(s, p2).frameW() == big[0] && be(s, p2).spaceClear()), "and growing again for Castelo works");
		// small and large side by side
		BlockPos o = server.computeOnServer(s -> be(s, p2).origin());
		int[] size = server.computeOnServer(s -> new int[]{be(s, p2).sizeX(), be(s, p2).sizeY(), be(s, p2).sizeZ()});
		info("Castelo area corner " + o.toShortString() + " size " + size[0] + "x" + size[1] + "x" + size[2]);
		ok(size[0] * size[1] * size[2] == 95 * 84 * 51, "Castelo loaded at 95×84×51");
		server.runOnServer(s -> cmd(s, "gamemode spectator @a"));
		double midX = (printer.getX() - 5 + p2.getX() + 51) / 2.0;
		double sideX = midX, sideY = printer.getY() + 30, sideZ = printer.getZ() + 75;
		server.runOnServer(s -> cmd(s, String.format(java.util.Locale.ROOT, "tp @a %.1f %.1f %.1f facing %.1f %.1f %.1f", sideX, sideY, sideZ, midX, printer.getY() + 22.0, printer.getZ() - 30.0)));
		ctx.runOnClient(mc -> mc.options.renderDistance().set(12));
		ctx.waitTicks(120);
		info("side view camera: " + ctx.computeOnClient(mc -> mc.player.position() + " yaw " + mc.player.getYRot() + " pitch " + mc.player.getXRot() + " boxes " + dev.glchd.structureprinter.client.GantryBlockEntityRenderer.lastBoxes));
		shot(ctx, "printer-08-small-and-large");
		// ---- Castelo, free mode (op), mid-print screenshot (the large printer)
		server.runOnServer(s -> {
			PrinterBlockEntity b = be(s, p2);
			b.action(player(s), Actions.SET_FREE, 1, "");
			b.action(player(s), Actions.SET_SPEED, 600, "");
			b.action(player(s), Actions.START, 0, "");
		});
		ok(server.computeOnServer(s -> be(s, p2).status() == PrinterBlockEntity.Status.PRINTING), "Castelo printing in free mode");
		// camera: high up, south-east of the build, looking at it
		double cx = o.getX() + size[0] / 2.0, cz = o.getZ() + size[2] / 2.0;
		double camX = cx + 50, camY = o.getY() + 55, camZ = o.getZ() + size[2] + 40;
		server.runOnServer(s -> {
			cmd(s, "gamemode spectator @a");
			cmd(s, String.format(java.util.Locale.ROOT, "tp @a %.1f %.1f %.1f facing %.1f %.1f %.1f", camX, camY, camZ, cx, o.getY() + size[1] * 0.3, cz));
		});
		ctx.runOnClient(mc -> mc.options.renderDistance().set(12));
		ctx.waitTicks(100);
		info("Castelo status before shot: " + server.computeOnServer(s -> be(s, p2).status() + " " + be(s, p2).cursor() + "/" + be(s, p2).orderLength() + " " + be(s, p2).message()));
		server.waitFor(s -> be(s, p2).cursor() > be(s, p2).orderLength() * 0.35, 20 * 120);
		ctx.waitTicks(10);
		int drawn = ctx.computeOnClient(mc -> dev.glchd.structureprinter.client.GantryBlockEntityRenderer.lastBoxes);
		ok(drawn >= 1, "client draws the gantry (boxes: " + drawn + ")");
		shot(ctx, "printer-05-castelo-mid-print");
		server.runOnServer(s -> be(s, p2).action(player(s), Actions.PAUSE, 0, ""));
		ctx.waitTicks(10);
		shot(ctx, "printer-06-castelo-paused");
		server.runOnServer(s -> be(s, p2).action(player(s), Actions.RESUME, 0, ""));
		int cdone = server.waitFor(s -> be(s, p2).status() == PrinterBlockEntity.Status.DONE, 20 * 300);
		info("Castelo finished " + cdone + " ticks after the screenshot; " + server.computeOnServer(s -> be(s, p2).message()));
		Map<String, Integer> cd = server.computeOnServer(s -> compare(s, be(s, p2)));
		int total = cd.get("checked");
		ok(cd.get("mismatch") <= total / 200, "Castelo blocks match the schematic: " + cd);
		ctx.waitTicks(20);
		shot(ctx, "printer-07-castelo-done");
	}

	private static int countIn(MinecraftServer s, BlockPos chest, Item item) {
		Container c = (Container) s.overworld().getBlockEntity(chest);
		int n = 0;
		for (int i = 0; i < c.getContainerSize(); i++) {
			if (c.getItem(i).is(item)) {
				n += c.getItem(i).getCount();
			}
		}
		return n;
	}

	private static Map<String, Integer> compare(MinecraftServer s, PrinterBlockEntity b) {
		Schematic sch = SchematicStore.poll(s, b.schematicId());
		Plan plan = new Plan(sch, b.origin(), b.rotationEnum());
		int checked = 0, mismatch = 0, sameBlockOtherState = 0;
		List<String> examples = new ArrayList<>();
		for (int idx : sch.solid) {
			BlockState want = plan.expected(idx);
			BlockState got = s.overworld().getBlockState(plan.worldPos(idx));
			checked++;
			if (got != want) {
				mismatch++;
				if (got.getBlock() == want.getBlock()) {
					sameBlockOtherState++;
				}
				if (examples.size() < 5) {
					examples.add(want + "->" + got);
				}
			}
		}
		if (!examples.isEmpty()) {
			LOG.info("[test] mismatch examples: {}", examples);
		}
		Map<String, Integer> m = new java.util.LinkedHashMap<>();
		m.put("checked", checked);
		m.put("mismatch", mismatch);
		m.put("same_block_other_state", sameBlockOtherState);
		return m;
	}

	@SuppressWarnings("unused")
	private static int unused() {
		return PrintRules.countFor(Blocks.STONE.defaultBlockState());
	}
}
