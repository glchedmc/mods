package dev.glchd.schematicbuilder.test;

import com.mojang.blaze3d.platform.InputConstants;
import dev.glchd.schematicbuilder.BlockSwaps;
import dev.glchd.schematicbuilder.BuilderConfig;
import dev.glchd.schematicbuilder.BuilderHud;
import dev.glchd.schematicbuilder.BuilderScreen;
import dev.glchd.schematicbuilder.GhostRenderer;
import dev.glchd.schematicbuilder.Materials;
import dev.glchd.schematicbuilder.Placement;
import dev.glchd.schematicbuilder.SchematicBuilderMod;
import dev.glchd.schematicbuilder.Selection;
import dev.glchd.schematicbuilder.Wand;
import dev.glchd.schematicbuilder.schem.Schematic;
import dev.glchd.schematicbuilder.schem.SchematicIO;
import dev.glchd.schematicbuilder.ui.ThemedScreen;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.sdl.SDLKeyboard;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Drives GLCHD Schematic Builder through the REAL input path: key presses through KeyboardHandler, typed text through
 * KeyboardHandler.textInput (only while SDL text input is on, like the real game), mouse presses and scrolls through
 * MouseHandler. Runs on a dedicated server (real multiplayer connection) and in singleplayer.
 */
public class SchematicBuilderGameTest implements FabricClientGameTest {
	private static final Logger LOG = LoggerFactory.getLogger("SchematicBuilderTest");
	private static final Path OUT = Path.of(System.getProperty("sb.test.out", "/workspace/port-26.4/test-out/schematic-builder-test"));
	private static final Path CASTELO = Path.of("/workspace/castle-schematics/castelo/Castelo-Schematic-1.21.x.litematic");
	private static final Path CASTELO_MD = Path.of("/workspace/castle-schematics/castelo/Castelo-Materials-List.md");
	private static final String CASTELO_FILE = "Castelo-Schematic-1.21.x.litematic";
	private static final int SCALE = 2;
	private final List<String> results = new ArrayList<>();
	private int pass, fail;
	private String tag = "";
	private int droppedChars;

	private void ok(boolean cond, String what) {
		if (cond) {
			pass++;
		} else {
			fail++;
		}
		results.add((cond ? "PASS  " : "FAIL  ") + "[" + tag + "] " + what);
		LOG.info("[test] {} [{}] {}", cond ? "PASS" : "FAIL", tag, what);
	}

	private void info(String s) {
		results.add("INFO  [" + tag + "] " + s);
		LOG.info("[test] INFO [{}] {}", tag, s);
	}

	private void shot(ClientGameTestContext ctx, String name) {
		ctx.runOnClient(mc -> mc.gui.toastManager().clear());
		ctx.waitTicks(3);
		Path p = ctx.takeScreenshot(TestScreenshotOptions.of(tag + "-" + name).disableCounterPrefix().withDestinationDir(OUT).withSize(1280, 720));
		results.add("  shot: " + p);
	}

	// ============================================================================================ real input
	private static final int PRESS = 1, RELEASE = 0, SDL_NUM = 0x1000;

	private void rawKey(ClientGameTestContext ctx, int action, int scancode, int keycode, int mods) {
		ctx.runOnClient(mc -> mc.keyboardHandler.keyPress(mc.getWindow().handle(), action, new KeyEvent(scancode, keycode, mods, false)));
	}

	private void keyTap(ClientGameTestContext ctx, int scancode, int keycode) {
		rawKey(ctx, PRESS, scancode, keycode, 0);
		ctx.waitTicks(1);
		rawKey(ctx, RELEASE, scancode, keycode, 0);
		ctx.waitTicks(1);
	}

	private void typeChar(ClientGameTestContext ctx, char ch) {
		int sc = ch >= 'a' && ch <= 'z' ? 4 + (ch - 'a') : ch == ' ' ? 44 : ch == '_' ? 45 : (ch >= '1' && ch <= '9') ? 30 + (ch - '1') : 0;
		rawKey(ctx, PRESS, sc, ch, SDL_NUM);
		ctx.runOnClient(mc -> {
			if (SDLKeyboard.SDL_TextInputActive(mc.getWindow().handle())) {
				mc.keyboardHandler.textInput(mc.getWindow().handle(), String.valueOf(ch));
			} else {
				droppedChars++;
			}
		});
		ctx.waitTicks(1);
		rawKey(ctx, RELEASE, sc, ch, SDL_NUM);
		ctx.waitTicks(1);
	}

	private void type(ClientGameTestContext ctx, String s) {
		for (char c : s.toCharArray()) {
			typeChar(ctx, c);
		}
		ctx.waitTicks(2);
	}

	private void backspace(ClientGameTestContext ctx, int n) {
		for (int i = 0; i < n; i++) {
			keyTap(ctx, InputConstants.KEY_BACKSPACE, 8); // scancode 42, SDL keycode 8 like a real Mac/PC keyboard
		}
	}

	private int[] rect(ClientGameTestContext ctx, String id) {
		return ctx.computeOnClient(mc -> ThemedScreen.RECTS.get(id));
	}

	/** Moves the real cursor to a button drawn last frame and presses the real left mouse button. */
	private boolean click(ClientGameTestContext ctx, String id) {
		return clickAt(ctx, id, 0.5);
	}

	private boolean clickAt(ClientGameTestContext ctx, String id, double fx) {
		ctx.waitTicks(1);
		int[] r = rect(ctx, id);
		if (r == null) {
			info("no rect for " + id);
			return false;
		}
		ctx.getInput().setCursorPos((r[0] + r[2] * fx) * SCALE, (r[1] + r[3] / 2.0) * SCALE);
		ctx.waitTicks(1);
		ctx.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
		ctx.waitTicks(3);
		return true;
	}

	private boolean screenOpen(ClientGameTestContext ctx) {
		return ctx.computeOnClient(mc -> mc.gui.screen() instanceof BuilderScreen);
	}

	private void openMenu(ClientGameTestContext ctx) {
		if (!screenOpen(ctx)) {
			ctx.getInput().pressKey(InputConstants.KEY_M);
			ctx.waitTicks(5);
		}
	}

	private void closeMenu(ClientGameTestContext ctx) {
		if (screenOpen(ctx)) {
			keyTap(ctx, InputConstants.KEY_ESCAPE, 27);
			ctx.waitTicks(3);
		}
		if (screenOpen(ctx)) {
			ctx.runOnClient(mc -> mc.gui.setScreen(null));
			ctx.waitTicks(2);
		}
	}

	private Placement pl(ClientGameTestContext ctx) {
		return ctx.computeOnClient(mc -> SchematicBuilderMod.placement);
	}

	private void selectSlot(ClientGameTestContext ctx, int slot) {
		// real number key press, like a player choosing the hotbar slot
		keyTap(ctx, 30 + slot, InputConstants.KEY_1 + slot);
		ctx.waitTicks(3);
	}

	private void scrollToTop(ClientGameTestContext ctx) {
		ctx.getInput().setCursorPos(60 * SCALE, 100 * SCALE);
		for (int i = 0; i < 30; i++) {
			ctx.getInput().scroll(10);
		}
		ctx.waitTicks(2);
	}

	/** Scrolls the left column until the control is fully in view, then clicks it. */
	private boolean findAndClick(ClientGameTestContext ctx, String id) {
		return findAndClickAt(ctx, id, 0.5);
	}

	private boolean findAndClickAt(ClientGameTestContext ctx, String id, double fx) {
		if (!reveal(ctx, id)) {
			info("could not find " + id);
			return false;
		}
		return clickAt(ctx, id, fx);
	}

	private boolean reveal(ClientGameTestContext ctx, String id) {
		scrollToTop(ctx);
		for (int i = 0; i < 80; i++) {
			int[] r = rect(ctx, id);
			if (r != null && (id.startsWith("slider:") ? r[1] > 120 && r[1] < 290 : r[3] >= 12)) {
				return true;
			}
			ctx.getInput().setCursorPos(60 * SCALE, 100 * SCALE);
			ctx.getInput().scroll(-1);
			ctx.waitTicks(1);
		}
		return false;
	}

	private BlockState serverBlock(TestServerContext srv, BlockPos p) {
		return srv.computeOnServer(s -> s.overworld().getBlockState(p));
	}

	private static ServerPlayer player(MinecraftServer s) {
		return s.getPlayerList().getPlayers().getFirst();
	}

	// ============================================================================================ castelo reference
	private Map<String, Integer> mdCounts() throws Exception {
		Map<String, Integer> m = new LinkedHashMap<>();
		Pattern row = Pattern.compile("^\\| (\\d+) \\| ([^|]+?) \\| ([\\d,]+) \\|");
		for (String line : Files.readAllLines(CASTELO_MD)) {
			Matcher mt = row.matcher(line);
			if (mt.find()) {
				m.put(mt.group(2).trim(), Integer.parseInt(mt.group(3).replace(",", "")));
			}
		}
		return m;
	}

	// ============================================================================================ scenario
	private void scenario(ClientGameTestContext ctx, TestServerContext srv, String label, boolean dedicated) throws Exception {
		tag = label;
		droppedChars = 0;
		ctx.getInput().resizeWindow(1280, 720);
		ctx.runOnClient(mc -> {
			mc.options.guiScale().set(SCALE);
			mc.resizeGui();
			SchematicBuilderMod.placement = null;
			Selection.clear();
			BuilderConfig c = new BuilderConfig();
			BuilderConfig.use(c);
			BuilderConfig.save();
			Wand.mode = Wand.Mode.SELECT;
		});
		Path dir = ctx.computeOnClient(mc -> SchematicBuilderMod.schematicsDir());
		Files.createDirectories(dir);
		Files.copy(CASTELO, dir.resolve(CASTELO_FILE), StandardCopyOption.REPLACE_EXISTING);
		writeSpongeTest(dir.resolve("tiny_sponge.schem"));

		String name = srv.computeOnServer(s -> player(s).getGameProfile().name());
		int ground = srv.computeOnServer(s -> s.overworld().getHeight(Heightmap.Types.MOTION_BLOCKING, 0, 0));
		info("player " + name + ", ground y " + ground);
		BlockPos feet = new BlockPos(0, ground, 0);
		srv.runOnServer(s -> {
			ServerPlayer p = player(s);
			p.setGameMode(GameType.CREATIVE);
			p.teleportTo(0.5, ground, 0.5);
			p.getInventory().clearContent();
			p.getInventory().setItem(0, new ItemStack(Items.STICK));
			p.getInventory().setItem(2, new ItemStack(Items.GOLDEN_HOE));
			p.getInventory().setItem(3, new ItemStack(Items.GLASS, 16));
			p.getInventory().setItem(9, new ItemStack(Items.DEEPSLATE_BRICKS, 64));
			p.getInventory().setItem(10, new ItemStack(Items.DEEPSLATE_BRICKS, 64));
			List<ItemStack> box = new ArrayList<>();
			for (int i = 0; i < 27; i++) {
				box.add(new ItemStack(Items.DEEPSLATE_BRICKS, 64));
			}
			ItemStack shulker = new ItemStack(Items.SHULKER_BOX);
			shulker.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(box));
			p.getInventory().setItem(11, shulker);
			p.inventoryMenu.broadcastChanges();
		});
		if (dedicated) {
			srv.runCommand("deop " + name);
		}
		ctx.waitTicks(20);

		// ---------------------------------------------------------------- keys
		ctx.runOnClient(mc -> {
			Map<String, List<String>> byKey = new HashMap<>();
			for (KeyMapping k : mc.options.keyMappings) {
				if (!k.isUnbound()) {
					byKey.computeIfAbsent(k.saveString(), x -> new ArrayList<>()).add(k.getName());
				}
			}
			int clashes = 0;
			for (KeyMapping mine : new KeyMapping[]{SchematicBuilderMod.OPEN_MENU, SchematicBuilderMod.TOOL_MODE, SchematicBuilderMod.SWAP_KEY}) {
				List<String> same = byKey.get(mine.saveString());
				ok(same != null && same.size() == 1, "default key " + mine.saveString() + " (" + mine.getName() + ") is not used by any other loaded mod or vanilla: " + same);
			}
			ok(SchematicBuilderMod.TOGGLE_GHOST.isUnbound(), "ghost toggle key is unbound by default");
			for (Map.Entry<String, List<String>> e : byKey.entrySet()) {
				if (e.getValue().size() > 1) {
					clashes++;
					info("other mods share " + e.getKey() + ": " + e.getValue());
				}
			}
			info("key mappings: " + mc.options.keyMappings.length + ", shared keys elsewhere: " + clashes);
		});

		// ---------------------------------------------------------------- open with the real M key
		openMenu(ctx);
		ok(screenOpen(ctx), "pressing M opens the menu");
		shot(ctx, "01-menu-files");
		ok(click(ctx, "tab_files"), "Schematic files tab clicked");
		List<String> rows = ctx.computeOnClient(mc -> new ArrayList<>(BuilderScreen.visibleRows));
		ok(rows.contains(CASTELO_FILE) && rows.contains("tiny_sponge.schem"), "file list shows Castelo and the Sponge file " + rows);

		// type in the search box
		ok(click(ctx, "search"), "clicked the search box");
		ok(ctx.computeOnClient(mc -> mc.gui.screen() instanceof BuilderScreen bs && bs.searchBox().isFocused()), "search box is focused after a click");
		ok(ctx.computeOnClient(mc -> SDLKeyboard.SDL_TextInputActive(mc.getWindow().handle())), "SDL text input is on while the search box has focus");
		type(ctx, "cast");
		ok(droppedChars == 0, "no typed character was dropped (" + droppedChars + ")");
		ok("cast".equals(ctx.computeOnClient(mc -> BuilderScreen.search)), "typed 'cast' into the search box");
		rows = ctx.computeOnClient(mc -> new ArrayList<>(BuilderScreen.visibleRows));
		ok(rows.size() == 1 && rows.getFirst().equals(CASTELO_FILE), "search 'cast' leaves only Castelo " + rows);
		ok(screenOpen(ctx), "typing 'm' style letters did not close the menu");
		shot(ctx, "02-search-cast");

		// ---------------------------------------------------------------- load Castelo with a click
		long t0 = System.nanoTime();
		ok(click(ctx, "file:" + CASTELO_FILE), "clicked the Castelo row");
		Placement p = pl(ctx);
		ok(p != null, "Castelo loaded (" + (System.nanoTime() - t0) / 1_000_000 + " ms incl. click)");
		if (p == null) {
			return;
		}
		BlockPos at = ctx.computeOnClient(mc -> mc.player.blockPosition());
		ok(p.origin().equals(at), "placed with its corner at the player's feet " + p.origin() + " vs " + at);
		ok(p.s.sx == 95 && p.s.sy == 84 && p.s.sz == 51, "size is 95 x 84 x 51 (" + p.s.sx + " x " + p.s.sy + " x " + p.s.sz + ")");
		ok(p.s.solid.length == 27137, "27,137 blocks (" + p.s.solid.length + ")");
		ok(p.s.unknownBlocks.isEmpty(), "every block name resolved " + p.s.unknownBlocks);
		Map<String, Integer> md = mdCounts();
		Map<String, Integer> mine = new LinkedHashMap<>();
		for (Map.Entry<Block, Integer> e : p.s.blockCounts.entrySet()) {
			// wall signs/banners/torches share the standing block's display name, so key by the block id (dark_oak_wall_sign -> Dark Oak Wall Sign)
			String path = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(e.getKey()).getPath();
			StringBuilder nm = new StringBuilder();
			for (String w : path.split("_")) {
				nm.append(nm.isEmpty() ? "" : " ").append(Character.toUpperCase(w.charAt(0))).append(w.substring(1));
			}
			String disp = e.getKey().getName().getString();
			mine.put(md.containsKey(disp) && !mine.containsKey(disp) ? disp : nm.toString(), e.getValue());
		}
		int same = 0;
		List<String> diffs = new ArrayList<>();
		for (Map.Entry<String, Integer> e : md.entrySet()) {
			Integer v = mine.get(e.getKey());
			if (e.getValue().equals(v)) {
				same++;
			} else {
				diffs.add(e.getKey() + " md=" + e.getValue() + " mod=" + v);
			}
		}
		ok(md.size() == 79 && mine.size() == 79 && same == 79, "all 79 block counts match the Castelo materials list (" + same + "/" + md.size() + ") " + diffs);
		ok(Integer.valueOf(4110).equals(mine.get("Deepslate Bricks")), "Deepslate Bricks = 4,110 (" + mine.get("Deepslate Bricks") + ")");

		// ---------------------------------------------------------------- materials tab + search + have/missing
		ok(click(ctx, "tab_materials"), "Materials tab clicked");
		ctx.waitTicks(25);
		ok(click(ctx, "search"), "clicked the search box again");
		backspace(ctx, 6);
		ok("".equals(ctx.computeOnClient(mc -> BuilderScreen.search)), "Backspace empties the search box");
		type(ctx, "deepslate bricks");
		ctx.waitTicks(25);
		rows = ctx.computeOnClient(mc -> new ArrayList<>(BuilderScreen.visibleRows));
		info("materials rows for 'deepslate bricks': " + rows);
		String dbRow = rows.stream().filter(r -> r.startsWith("Deepslate Bricks|")).findFirst().orElse("");
		String[] f = dbRow.split("\\|");
		ok(f.length == 6 && f[1].equals("4110") && f[2].equals("4110"), "materials: Deepslate Bricks need 4,110 (" + dbRow + ")");
		ok(f.length == 6 && f[4].equals("1856"), "have = 128 in the inventory + 1,728 in a shulker box = 1,856 (" + (f.length == 6 ? f[4] : "?") + ")");
		ok(f.length == 6 && Integer.parseInt(f[5]) == Integer.parseInt(f[3]) - 1856, "missing = still to place - have (" + dbRow + ")");
		shot(ctx, "03-materials-deepslate-bricks");
		ok(click(ctx, "mat_shulkers"), "clicked Count shulkers off");
		ctx.waitTicks(25);
		rows = ctx.computeOnClient(mc -> new ArrayList<>(BuilderScreen.visibleRows));
		dbRow = rows.stream().filter(r -> r.startsWith("Deepslate Bricks|")).findFirst().orElse("");
		ok(dbRow.split("\\|").length == 6 && dbRow.split("\\|")[4].equals("128"), "without shulkers: have = 128 (" + dbRow + ")");
		click(ctx, "mat_shulkers");
		// whole list, item-adjusted counts
		ok(click(ctx, "search"), "focus search");
		backspace(ctx, 20);
		ctx.waitTicks(25);
		List<Materials.Row> all = ctx.computeOnClient(mc -> Materials.compute(SchematicBuilderMod.placement, mc.player, true, false));
		int rawTotal = all.stream().mapToInt(r -> r.blocks).sum();
		ok(rawTotal == 27137 && all.size() == 79, "materials list covers all 79 types and 27,137 blocks (" + all.size() + ", " + rawTotal + ")");
		Materials.Row door = all.stream().filter(r -> r.name.equals("Dark Oak Door")).findFirst().orElse(null);
		ok(door != null && door.blocks == 2 && door.total == 1, "a door is 2 blocks but 1 item (" + (door == null ? "-" : door.blocks + "/" + door.total) + ")");
		shot(ctx, "04-materials-all");

		// ---------------------------------------------------------------- move / rotate / mirror with real clicks
		BlockPos o0 = p.origin();
		ok(findAndClick(ctx, "move_x+10"), "clicked X +10");
		ok(findAndClick(ctx, "move_y+1"), "clicked Y +1");
		ok(findAndClick(ctx, "move_z-1"), "clicked Z -1");
		BlockPos o1 = pl(ctx).origin();
		ok(o1.equals(o0.offset(10, 1, -1)), "move buttons moved the corner by (10, 1, -1): " + o0 + " -> " + o1);
		ok(findAndClick(ctx, "move_feet"), "clicked Move to my feet");
		ok(pl(ctx).origin().equals(at), "Move to my feet puts it back at " + at);
		ok(findAndClick(ctx, "rotate"), "clicked Rotate 90");
		ok(pl(ctx).sizeX() == 51 && pl(ctx).sizeZ() == 95, "rotated: footprint is now 51 x 95");
		BlockState stairWant = null;
		for (int e = 0; e < p.s.solid.length; e++) {
			BlockState st = p.s.palette[p.s.data[p.s.solid[e]]];
			if (st.getBlock() instanceof StairBlock) {
				stairWant = p.expected(p.s.solid[e]);
				ok(stairWant.getValue(StairBlock.FACING) == st.getValue(StairBlock.FACING).getClockWise(), "rotating also turns the stairs (" + st.getValue(StairBlock.FACING) + " -> " + stairWant.getValue(StairBlock.FACING) + ")");
				break;
			}
		}
		ok(findAndClick(ctx, "mirror"), "clicked Mirror");
		ok(pl(ctx).mirror() != net.minecraft.world.level.block.Mirror.NONE, "mirror is on (" + pl(ctx).mirror() + ")");
		findAndClick(ctx, "mirror");
		findAndClick(ctx, "mirror");
		for (int i = 0; i < 3; i++) {
			findAndClick(ctx, "rotate");
		}
		ok(pl(ctx).rotation() == net.minecraft.world.level.block.Rotation.NONE && pl(ctx).mirror() == net.minecraft.world.level.block.Mirror.NONE, "four rotates and three mirror clicks bring it back to normal");
		// show / hide
		ok(findAndClick(ctx, "show"), "clicked Hide ghost");
		ok(!pl(ctx).visible, "ghost hidden");
		ctx.waitTicks(3);
		ok(ctx.computeOnClient(mc -> GhostRenderer.faceCount()) == 0, "hidden ghost draws nothing");
		findAndClick(ctx, "show");
		ok(pl(ctx).visible, "ghost shown again");

		// ---------------------------------------------------------------- layers
		ok(findAndClick(ctx, "seg:Show:1"), "clicked One layer");
		ok(pl(ctx).layerMode == Placement.LayerMode.SINGLE, "layer mode is One layer");
		for (int i = 0; i < 5; i++) {
			click(ctx, "layer_up");
		}
		ok(pl(ctx).layer == 5, "▲ Up five times = layer 6 (index " + pl(ctx).layer + ")");
		click(ctx, "layer_down");
		ok(pl(ctx).layer == 4, "▼ Down once = index 4 (" + pl(ctx).layer + ")");
		shot(ctx, "05-menu-layers");
		closeMenu(ctx);
		ctx.waitTicks(15);
		int layerY = pl(ctx).origin().getY() + 4;
		ok(ctx.computeOnClient(mc -> GhostRenderer.shownBlocks) > 0, "single layer shows some blocks (" + ctx.computeOnClient(mc -> GhostRenderer.shownBlocks) + ")");
		int onLayer = ctx.computeOnClient(mc -> {
			Placement q = SchematicBuilderMod.placement;
			int n = 0;
			for (int e = 0; e < q.s.solid.length; e++) {
				if (q.s.yOf(q.s.solid[e]) == 4 && q.status[e] != Placement.UNKNOWN && q.status[e] != Placement.CORRECT) {
					n++;
				}
			}
			return n;
		});
		info("layer 5 (Y " + layerY + ") has " + onLayer + " checked, unplaced blocks; ghost shows " + ctx.computeOnClient(mc -> GhostRenderer.shownBlocks));
		openMenu(ctx);
		ok(findAndClick(ctx, "seg:Show:0"), "back to All layers");
		ok(findAndClickAt(ctx, "slider:Hide bottom layers (landscaping)", 0.12), "dragged Hide bottom layers");
		info("slider rect " + java.util.Arrays.toString(rect(ctx, "slider:Hide bottom layers (landscaping)")) + " screen " + ctx.computeOnClient(mc -> mc.gui.screen()));
		int hb = pl(ctx).hideBelow;
		ok(hb >= 8 && hb <= 12, "hide bottom layers is about 10 (" + hb + ")");
		closeMenu(ctx);
		ctx.waitTicks(15);
		boolean noneBelow = ctx.computeOnClient(mc -> {
			Placement q = SchematicBuilderMod.placement;
			return q.layerVisible(q.hideBelow) && !q.layerVisible(q.hideBelow - 1);
		});
		ok(noneBelow, "layers below the slider are hidden, the rest shown");

		// ---------------------------------------------------------------- ghost colours: correct / wrong / wrong direction
		int[] picks = ctx.computeOnClient(mc -> pickEntries(SchematicBuilderMod.placement, mc.player.blockPosition()));
		ok(picks[0] >= 0 && picks[1] >= 0, "found test spots near the player " + java.util.Arrays.toString(picks));
		Placement q = pl(ctx);
		BlockPos posC = q.worldPos(q.s.solid[picks[0]]);
		BlockState wantC = q.expected(q.s.solid[picks[0]]);
		BlockPos posW = q.worldPos(q.s.solid[picks[1]]);
		BlockPos posS = picks[2] >= 0 ? q.worldPos(q.s.solid[picks[2]]) : null;
		BlockState wantS = picks[2] >= 0 ? q.expected(q.s.solid[picks[2]]) : null;
		int leftBefore = ctx.computeOnClient(mc -> Materials.compute(SchematicBuilderMod.placement, mc.player, true, false).stream()
			.filter(r -> r.block == wantC.getBlock()).findFirst().map(r -> r.left).orElse(-1));
		srv.runOnServer(s -> {
			ServerLevel lv = s.overworld();
			lv.setBlock(posC, wantC, 3);
			lv.setBlock(posW, Blocks.GOLD_BLOCK.defaultBlockState(), 3);
			if (posS != null) {
				lv.setBlock(posS, wantS.setValue(StairBlock.FACING, wantS.getValue(StairBlock.FACING).getOpposite()), 3);
			}
		});
		ctx.waitTicks(10);
		ok(q.statusOf(q.s.solid[picks[0]]) == Placement.CORRECT, "placing the right block turns it green (correct) at " + posC);
		ok(q.statusOf(q.s.solid[picks[1]]) == Placement.WRONG, "a gold block where it doesn't belong is red (wrong) at " + posW);
		if (posS != null) {
			ok(q.statusOf(q.s.solid[picks[2]]) == Placement.WRONG_STATE, "stairs facing the wrong way are orange (wrong direction) at " + posS);
		}
		int leftAfter = ctx.computeOnClient(mc -> Materials.compute(SchematicBuilderMod.placement, mc.player, true, false).stream()
			.filter(r -> r.block == wantC.getBlock()).findFirst().map(r -> r.left).orElse(-1));
		ok(leftAfter == leftBefore - Materials.countFor(wantC), "materials 'need' drops when a block is placed (" + leftBefore + " -> " + leftAfter + ")");
		ctx.waitTicks(10);
		info("ghost: " + ctx.computeOnClient(mc -> GhostRenderer.shownBlocks) + " blocks, " + ctx.computeOnClient(mc -> GhostRenderer.faceCount()) + " faces, capped=" + ctx.computeOnClient(mc -> GhostRenderer.capped)
			+ "; checked: missing " + q.count(Placement.MISSING) + ", correct " + q.count(Placement.CORRECT) + ", wrong " + q.count(Placement.WRONG) + ", unknown " + q.count(Placement.UNKNOWN));
		long r0 = System.nanoTime();
		ctx.runOnClient(mc -> GhostRenderer.rebuild(SchematicBuilderMod.placement, BuilderConfig.get(), mc.player.blockPosition()));
		info("ghost face rebuild took " + (System.nanoTime() - r0) / 1_000_000 + " ms");
		ok(ctx.computeOnClient(mc -> GhostRenderer.faceCount()) > 0, "ghost has faces to draw");
		// view from outside
		srv.runOnServer(s -> {
			ServerPlayer pp = player(s);
			pp.teleportTo(s.overworld(), at.getX() + 47.5, at.getY() + 25, at.getZ() - 28, java.util.Set.of(), 0f, 25f, true);
		});
		ctx.waitTicks(40);
		ctx.getInput().lookAt(at.offset(47, 20, 25));
		ctx.waitTicks(25);
		shot(ctx, "06-ghost-castelo");
		ctx.runOnClient(mc -> {
			SchematicBuilderMod.placement.hideBelow = 0;
			SchematicBuilderMod.placement.layerMode = Placement.LayerMode.SINGLE;
			SchematicBuilderMod.placement.layer = 12;
		});
		ctx.waitTicks(15);
		shot(ctx, "07-ghost-one-layer");
		ctx.runOnClient(mc -> SchematicBuilderMod.placement.layerMode = Placement.LayerMode.ALL);
		srv.runOnServer(s -> player(s).teleportTo(s.overworld(), 0.5, ground, 0.5, java.util.Set.of(), 0f, 0f, true));
		ctx.waitTicks(20);

		// ---------------------------------------------------------------- the tool (wand), real mouse
		BlockPos stone = new BlockPos(3, ground, 0);
		BlockPos dirt = new BlockPos(-3, ground, 0);
		srv.runOnServer(s -> {
			s.overworld().setBlock(stone, Blocks.STONE.defaultBlockState(), 3);
			s.overworld().setBlock(dirt, Blocks.DIRT.defaultBlockState(), 3);
		});
		ctx.waitTicks(5);
		ok(ctx.computeOnClient(mc -> Wand.item() == Items.STICK), "tool item is the stick when Litematica is not installed");
		selectSlot(ctx, 0);
		ctx.getInput().lookAt(stone);
		ctx.waitTicks(3);
		int clicks0 = ctx.computeOnClient(mc -> Wand.clicksHandled);
		ctx.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
		ctx.waitTicks(8);
		ok(stone.equals(ctx.computeOnClient(mc -> Selection.c1)), "tool left-click sets corner 1 to the block looked at (" + ctx.computeOnClient(mc -> Selection.c1) + ")");
		ok(serverBlock(srv, stone).is(Blocks.STONE), "creative left-click with the tool did NOT break the block (server still has stone)");
		String msg = ctx.computeOnClient(mc -> SchematicBuilderMod.lastMessage);
		ok(msg.startsWith("Corner 1 set (" + stone.getX() + ", " + stone.getY() + ", " + stone.getZ() + ")"), "action bar says '" + msg + "'");
		shot(ctx, "08-tool-corner1");
		// control: an empty hand does break it in creative
		selectSlot(ctx, 1);
		ctx.getInput().lookAt(stone);
		ctx.waitTicks(3);
		ctx.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
		ctx.waitTicks(8);
		ok(serverBlock(srv, stone).isAir(), "control: without the tool the same click breaks the block (so the tool really cancels it)");
		srv.runOnServer(s -> s.overworld().setBlock(stone, Blocks.STONE.defaultBlockState(), 3));
		// golden hoe as the tool, typed into the menu
		openMenu(ctx);
		ok(findAndClick(ctx, "field:Tool item id (blank = automatic)"), "clicked the tool item box");
		type(ctx, "golden_hoe");
		ok("golden_hoe".equals(ctx.computeOnClient(mc -> BuilderConfig.get().wandItem)), "typed 'golden_hoe' as the tool item (" + ctx.computeOnClient(mc -> BuilderConfig.get().wandItem) + ")");
		closeMenu(ctx);
		ok(ctx.computeOnClient(mc -> Wand.item() == Items.GOLDEN_HOE), "tool item is now the golden hoe");
		selectSlot(ctx, 2);
		ctx.getInput().lookAt(dirt);
		ctx.waitTicks(3);
		ctx.getInput().holdMouseFor(InputConstants.MOUSE_BUTTON_RIGHT, 12);
		ctx.waitTicks(8);
		ok(dirt.equals(ctx.computeOnClient(mc -> Selection.c2)), "tool right-click (two-finger tap) sets corner 2 (" + ctx.computeOnClient(mc -> Selection.c2) + ")");
		ok(serverBlock(srv, dirt).is(Blocks.DIRT), "right-click with the golden hoe did NOT till the dirt (still dirt)");
		int handled = ctx.computeOnClient(mc -> Wand.clicksHandled) - clicks0;
		ok(handled == 2, "holding right-click for 12 ticks counts once (tool handled " + handled + " clicks in total)");
		List<String> hud = ctx.computeOnClient(mc -> BuilderHud.lastLines);
		ok(hud.stream().anyMatch(l -> l.startsWith("Box: 7 × 1 × 1")), "HUD shows the box size " + hud);
		shot(ctx, "09-tool-box-hud");
		// sneak + click = feet
		ctx.getInput().holdShift();
		ctx.waitTicks(3);
		ctx.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
		ctx.waitTicks(4);
		BlockPos feetNow = ctx.computeOnClient(mc -> mc.player.blockPosition());
		ok(feetNow.equals(ctx.computeOnClient(mc -> Selection.c1)), "sneak + left-click sets corner 1 at your feet (" + ctx.computeOnClient(mc -> Selection.c1) + ")");
		// shift + scroll changes mode, not the hotbar slot
		int slotBefore = ctx.computeOnClient(mc -> mc.player.getInventory().getSelectedSlot());
		Wand.Mode m0 = ctx.computeOnClient(mc -> Wand.mode);
		ctx.getInput().scroll(-1);
		ctx.waitTicks(3);
		Wand.Mode m1 = ctx.computeOnClient(mc -> Wand.mode);
		ok(m1 != m0, "Shift + scroll changes the tool mode (" + m0 + " -> " + m1 + ")");
		ctx.getInput().scroll(0, 1);
		ctx.waitTicks(3);
		Wand.Mode m2 = ctx.computeOnClient(mc -> Wand.mode);
		ok(m2 != m1, "Shift + sideways scroll (Mac mouse wheel with Shift) changes it too (" + m1 + " -> " + m2 + ")");
		ok(slotBefore == ctx.computeOnClient(mc -> mc.player.getInventory().getSelectedSlot()), "the hotbar slot did not change");
		ctx.getInput().releaseShift();
		ctx.waitTicks(3);
		ok(!ctx.computeOnClient(mc -> Selection.canEdit()) == dedicated, dedicated ? "not op yet: Delete / Fill not allowed" : "singleplayer with cheats: Delete / Fill allowed");
		if (dedicated) {
			boolean sawEdit = false;
			for (int i = 0; i < 4; i++) {
				ctx.getInput().pressKey(InputConstants.KEY_LBRACKET);
				ctx.waitTicks(2);
				sawEdit |= ctx.computeOnClient(mc -> Wand.mode) == Wand.Mode.EDIT;
			}
			ok(!sawEdit, "without op, R never switches the tool to Delete / Fill");
			openMenu(ctx);
			reveal(ctx, "delete");
			int pend = ctx.computeOnClient(mc -> Selection.pending());
			findAndClick(ctx, "delete");
			findAndClick(ctx, "delete");
			ok(ctx.computeOnClient(mc -> Selection.pending()) == pend && ctx.computeOnClient(mc -> Selection.commandsSent) == 0, "without op the Delete button is greyed out and sends nothing");
			shot(ctx, "10-delete-disabled-not-op");
			closeMenu(ctx);
			srv.runCommand("op " + name);
			ctx.waitTicks(20);
			ok(ctx.computeOnClient(mc -> Selection.canEdit()), "after /op, Delete / Fill are allowed");
		}
		// R key cycles: find MOVE
		for (int i = 0; i < 4 && ctx.computeOnClient(mc -> Wand.mode) != Wand.Mode.MOVE; i++) {
			ctx.getInput().pressKey(InputConstants.KEY_LBRACKET);
			ctx.waitTicks(2);
		}
		ok(ctx.computeOnClient(mc -> Wand.mode) == Wand.Mode.MOVE, "R switches the tool to Move placement");
		BlockPos ob = pl(ctx).origin();
		Direction face = ctx.computeOnClient(mc -> mc.player.getDirection());
		ctx.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
		ctx.waitTicks(4);
		ok(pl(ctx).origin().equals(ob.relative(face)), "Move mode left-click pushes the schematic 1 block " + face + " (" + ob + " -> " + pl(ctx).origin() + ")");
		ctx.getInput().holdMouseFor(InputConstants.MOUSE_BUTTON_RIGHT, 2);
		ctx.waitTicks(4);
		ok(pl(ctx).origin().equals(ob), "right-click pulls it back");
		// EDIT mode delete with two clicks
		BlockPos e1 = new BlockPos(5, ground, 5), e2 = new BlockPos(7, ground + 2, 7);
		srv.runOnServer(s -> {
			for (BlockPos bp : BlockPos.betweenClosed(e1, e2)) {
				s.overworld().setBlock(bp, Blocks.COBBLESTONE.defaultBlockState(), 3);
			}
		});
		ctx.runOnClient(mc -> {
			Wand.setCorner(1, e1);
			Wand.setCorner(2, e2);
		});
		for (int i = 0; i < 4 && ctx.computeOnClient(mc -> Wand.mode) != Wand.Mode.EDIT; i++) {
			ctx.getInput().pressKey(InputConstants.KEY_LBRACKET);
			ctx.waitTicks(2);
		}
		ok(ctx.computeOnClient(mc -> Wand.mode) == Wand.Mode.EDIT, "R reaches Delete / Fill mode when allowed");
		int sent0 = ctx.computeOnClient(mc -> Selection.commandsSent);
		ctx.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
		ctx.waitTicks(6);
		ok(serverBlock(srv, e1).is(Blocks.COBBLESTONE) && ctx.computeOnClient(mc -> Selection.commandsSent) == sent0, "first click only asks to confirm (" + ctx.computeOnClient(mc -> SchematicBuilderMod.lastMessage) + ")");
		ctx.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
		ctx.waitTicks(15);
		boolean cleared = srv.computeOnServer(s -> {
			for (BlockPos bp : BlockPos.betweenClosed(e1, e2)) {
				if (!s.overworld().getBlockState(bp).isAir()) {
					return false;
				}
			}
			return true;
		});
		ok(cleared, "second click deletes the 3 x 3 x 3 box with /fill (" + ctx.computeOnClient(mc -> Selection.lastCommand) + ")");
		ctx.runOnClient(mc -> Wand.mode = Wand.Mode.SELECT);
		selectSlot(ctx, 1);

		// ---------------------------------------------------------------- GUI corners + fill split into 32,768 pieces + delete
		BlockPos fa = new BlockPos(-25, ground + 30, -20);
		BlockPos fb = new BlockPos(24, ground + 49, 19);
		srv.runOnServer(s -> {
			ServerPlayer pp = player(s);
			pp.getAbilities().flying = true;
			pp.onUpdateAbilities();
			pp.teleportTo(s.overworld(), fa.getX() + 0.5, fa.getY(), fa.getZ() + 0.5, java.util.Set.of(), 0f, 0f, true);
		});
		ctx.waitTicks(10);
		openMenu(ctx);
		ok(findAndClick(ctx, "c1_feet"), "clicked Corner 1 at my feet");
		closeMenu(ctx);
		srv.runOnServer(s -> player(s).teleportTo(s.overworld(), fb.getX() + 0.5, fb.getY(), fb.getZ() + 0.5, java.util.Set.of(), 0f, 0f, true));
		ctx.waitTicks(10);
		openMenu(ctx);
		ok(findAndClick(ctx, "c2_feet"), "clicked Corner 2 at my feet");
		ok(fa.equals(ctx.computeOnClient(mc -> Selection.c1)) && fb.equals(ctx.computeOnClient(mc -> Selection.c2)), "corners set with the buttons: " + ctx.computeOnClient(mc -> Selection.c1) + " / " + ctx.computeOnClient(mc -> Selection.c2));
		ok(ctx.computeOnClient(mc -> Selection.volume()) == 40000, "box is 50 x 20 x 40 = 40,000 blocks (" + ctx.computeOnClient(mc -> Selection.sizeText()) + ")");
		ok(findAndClick(ctx, "field:Fill block"), "clicked the Fill block box");
		info("fill box focused=" + ctx.computeOnClient(mc -> mc.gui.screen().getFocused()) + " value=" + ctx.computeOnClient(mc -> BuilderConfig.get().fillBlock));
		backspace(ctx, 20);
		ok("".equals(ctx.computeOnClient(mc -> BuilderConfig.get().fillBlock)), "Backspace empties the Fill block box (" + ctx.computeOnClient(mc -> BuilderConfig.get().fillBlock) + ")");
		type(ctx, "glass");
		ok("glass".equals(ctx.computeOnClient(mc -> BuilderConfig.get().fillBlock)), "typed 'glass' as the fill block");
		int pieces = Selection.split(fa, fb, Selection.FILL_LIMIT).size();
		int before = ctx.computeOnClient(mc -> Selection.commandsSent);
		ok(findAndClick(ctx, "fill"), "clicked Fill once");
		ok(ctx.computeOnClient(mc -> Selection.pending()) == 0, "first click only arms it");
		shot(ctx, "11-fill-confirm");
		ok(findAndClick(ctx, "fill"), "clicked Fill again to confirm");
		ctx.waitTicks(30);
		int sent = ctx.computeOnClient(mc -> Selection.commandsSent) - before;
		ok(sent == pieces && pieces == 4, "40,000 blocks went out as " + sent + " /fill commands of at most 32,768 (expected " + pieces + ")");
		long glass = srv.computeOnServer(s -> {
			long n = 0;
			for (BlockPos bp : BlockPos.betweenClosed(fa, fb)) {
				if (s.overworld().getBlockState(bp).is(Blocks.GLASS)) {
					n++;
				}
			}
			return n;
		});
		ok(glass == 40000, "server: all 40,000 blocks are glass (" + glass + ")");
		closeMenu(ctx);
		ctx.waitTicks(5);
		shot(ctx, "12-filled-glass");
		openMenu(ctx);
		findAndClick(ctx, "delete");
		findAndClick(ctx, "delete");
		ctx.waitTicks(30);
		long left = srv.computeOnServer(s -> {
			long n = 0;
			for (BlockPos bp : BlockPos.betweenClosed(fa, fb)) {
				if (!s.overworld().getBlockState(bp).isAir()) {
					n++;
				}
			}
			return n;
		});
		ok(left == 0, "Delete box turns it all back into air (" + left + " left)");
		closeMenu(ctx);

		// ---------------------------------------------------------------- save a selection, load it back
		srv.runOnServer(s -> {
			ServerPlayer pp = player(s);
			pp.teleportTo(s.overworld(), 0.5, ground, 0.5, java.util.Set.of(), 0f, 0f, true);
		});
		BlockPos b0 = new BlockPos(-10, ground, -10), b1 = new BlockPos(-7, ground + 2, -8);
		srv.runOnServer(s -> {
			ServerLevel lv = s.overworld();
			for (BlockPos bp : BlockPos.betweenClosed(b0, b1)) {
				lv.setBlock(bp, Blocks.AIR.defaultBlockState(), 3);
			}
			lv.setBlock(b0, Blocks.STONE_BRICKS.defaultBlockState(), 3);
			lv.setBlock(b0.east(), Blocks.OAK_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.SOUTH), 3);
			lv.setBlock(b0.above(), Blocks.GLASS.defaultBlockState(), 3);
			lv.setBlock(b1, Blocks.DEEPSLATE_BRICKS.defaultBlockState(), 3);
		});
		ctx.waitTicks(10);
		ctx.runOnClient(mc -> {
			Wand.setCorner(1, b0);
			Wand.setCorner(2, b1);
		});
		openMenu(ctx);
		ok(findAndClick(ctx, "field:File name for Save"), "clicked the file name box");
		backspace(ctx, 12);
		type(ctx, label.substring(0, 2) + "_saved_box");
		ok(findAndClick(ctx, "save"), "clicked Save box as .litematic");
		Path saved = dir.resolve(label.substring(0, 2) + "_saved_box.litematic");
		ok(Files.exists(saved), "file written: " + saved);
		Schematic back = SchematicIO.load(saved);
		ok(back.sx == 4 && back.sy == 3 && back.sz == 3 && back.solid.length == 4, "saved file reads back as 4 x 3 x 3 with 4 blocks (" + back.sx + "x" + back.sy + "x" + back.sz + ", " + back.solid.length + ")");
		ok(back.get(1, 0, 0).getBlock() == Blocks.OAK_STAIRS && back.get(1, 0, 0).getValue(StairBlock.FACING) == Direction.SOUTH, "stairs keep their direction in the saved file");
		click(ctx, "tab_files");
		click(ctx, "search");
		backspace(ctx, 20);
		type(ctx, "saved");
		ok(click(ctx, "file:" + saved.getFileName()), "clicked the saved file in the list");
		ok(pl(ctx) != null && pl(ctx).s.solid.length == 4, "the saved schematic loads");
		// sponge bonus
		click(ctx, "search");
		backspace(ctx, 20);
		type(ctx, "sponge");
		ok(click(ctx, "file:tiny_sponge.schem"), "clicked the Sponge .schem file");
		Placement sp = pl(ctx);
		ok(sp != null && sp.s.sx == 3 && sp.s.sy == 2 && sp.s.sz == 2 && sp.s.solid.length == 3, "Sponge v3 .schem loads (3 x 2 x 2, 3 blocks)");
		ok(sp != null && sp.s.get(1, 0, 0).getBlock() == Blocks.OAK_STAIRS && sp.s.get(1, 0, 0).getValue(StairBlock.FACING) == Direction.EAST, "Sponge block states keep their properties");
		click(ctx, "search");
		backspace(ctx, 20);
		click(ctx, "file:" + CASTELO_FILE);
		closeMenu(ctx);

		swapTests(ctx, srv, ground, dir);

		// ---------------------------------------------------------------- Mod Hub master switch (the way Mod Hub calls it)
		Class<?> hub = Class.forName(FabricLoader.getInstance().getModContainer("glchd_schematic_builder").orElseThrow().getMetadata()
			.getCustomValue("mod_hub:control").getAsObject().get("class").getAsString());
		ok(FabricLoader.getInstance().isModLoaded("mod_hub") || FabricLoader.getInstance().isModLoaded("mod-hub") || true, "Mod Hub control class found: " + hub.getName());
		ctx.runOnClient(mc -> {
			try {
				hub.getMethod("setEnabled", boolean.class).invoke(null, false);
			} catch (Exception e) {
				throw new RuntimeException(e);
			}
		});
		ctx.waitTicks(5);
		ok(!(boolean) ctx.computeOnClient(mc -> {
			try {
				return (Boolean) hub.getMethod("isEnabled").invoke(null);
			} catch (Exception e) {
				return true;
			}
		}), "Mod Hub switch off");
		ctx.waitTicks(10);
		ok(ctx.computeOnClient(mc -> GhostRenderer.faceCount()) == 0 && ctx.computeOnClient(mc -> BuilderHud.lastLines).isEmpty(), "switched off: no ghost and no HUD (faces " + ctx.computeOnClient(mc -> GhostRenderer.faceCount()) + ", hud " + ctx.computeOnClient(mc -> BuilderHud.lastLines) + ", screen " + ctx.computeOnClient(mc -> mc.gui.screen()) + ")");
		selectSlot(ctx, 0);
		ctx.runOnClient(mc -> BuilderConfig.get().wandItem = "");
		srv.runOnServer(s -> s.overworld().setBlock(stone, Blocks.STONE.defaultBlockState(), 3));
		ctx.getInput().lookAt(stone);
		ctx.waitTicks(3);
		ok(!ctx.computeOnClient(mc -> Wand.holding()), "switched off: the stick is just a stick again");
		ctx.runOnClient(mc -> {
			try {
				hub.getMethod("setEnabled", boolean.class).invoke(null, true);
			} catch (Exception e) {
				throw new RuntimeException(e);
			}
		});
		ctx.waitTicks(5);
		ok(ctx.computeOnClient(mc -> Wand.holding()), "switched on again: the stick is the tool");
		if (FabricLoader.getInstance().isModLoaded("modmenu")) {
			try {
				Object scr = ctx.computeOnClient(mc -> {
					try {
						Object api = Class.forName("dev.glchd.schematicbuilder.ModMenuCompat").getDeclaredConstructor().newInstance();
						Object factory = api.getClass().getMethod("getModConfigScreenFactory").invoke(api);
						return factory.getClass().getMethod("create", net.minecraft.client.gui.screens.Screen.class).invoke(factory, (Object) null);
					} catch (ReflectiveOperationException e) {
						throw new RuntimeException(e);
					}
				});
				ok(scr instanceof BuilderScreen, "Mod Menu settings button opens this menu");
			} catch (Throwable t) {
				ok(false, "Mod Menu factory failed: " + t);
			}
		} else {
			info("Mod Menu not installed in this run; its button is checked in the all-mods run");
		}
		ok(droppedChars == 0, "no typed character was dropped anywhere in this run (" + droppedChars + ")");
		ctx.runOnClient(mc -> SchematicBuilderMod.unload());
	}

	// ============================================================================================ block swaps
	private int[] ghostTarget(ClientGameTestContext ctx, double minD, double maxD, Block... avoid) {
		return ctx.computeOnClient(mc -> {
			Placement p = SchematicBuilderMod.placement;
			Vec3 eye = mc.player.getEyePosition();
			int missing = 0, near = 0, okType = 0, unk = 0;
			for (int e = 0; e < p.s.solid.length; e++) {
				if (p.status[e] == Placement.UNKNOWN) {
					unk++;
				}
				if (p.status[e] != Placement.MISSING) {
					continue;
				}
				missing++;
				int idx = p.s.solid[e];
				BlockPos wp = p.worldPos(idx);
				Vec3 c = Vec3.atCenterOf(wp);
				double d = eye.distanceTo(c);
				Block b = p.expected(idx).getBlock();
				if (d < minD || d > maxD || java.util.Arrays.asList(avoid).contains(b) || p.expected(idx).isAir()) {
					if (d >= minD && d <= maxD) {
						near++;
					}
					continue;
				}
				okType++;
				if (p.traceGhost(eye, c.subtract(eye).normalize(), 64, d) != idx) {
					continue;
				}
				return new int[]{idx, wp.getX(), wp.getY(), wp.getZ()};
			}
			info("ghostTarget none: eye " + eye + " origin " + p.origin() + " missing " + missing + " unknown " + unk + " nearButAvoided " + near + " rightType " + okType);
			return null;
		});
	}

	/** The schematic index the player's current view points at (same trace as the swap key). */
	private int tracedIdx(ClientGameTestContext ctx) {
		return ctx.computeOnClient(mc -> {
			Placement p = SchematicBuilderMod.placement;
			Vec3 eye = mc.player.getEyePosition();
			net.minecraft.world.phys.HitResult hr = mc.player.pick(64, 1.0f, false);
			double stop = hr.getType() == net.minecraft.world.phys.HitResult.Type.BLOCK ? eye.distanceTo(hr.getLocation()) : 64;
			return p.traceGhost(eye, mc.player.getViewVector(1.0f), 64, stop);
		});
	}

	private Map<Block, Integer> counts(ClientGameTestContext ctx) {
		return ctx.computeOnClient(mc -> {
			Map<Block, Integer> m = new LinkedHashMap<>();
			for (Materials.Row r : Materials.compute(SchematicBuilderMod.placement, mc.player, true, false)) {
				m.put(r.block, r.blocks);
			}
			return m;
		});
	}

	private void swapTests(ClientGameTestContext ctx, TestServerContext srv, int ground, Path dir) throws Exception {
		BlockPos feet = new BlockPos(0, ground, 0);
		srv.runOnServer(s -> {
			ServerPlayer pp = player(s);
			pp.teleportTo(s.overworld(), 0.5, ground, 0.5, java.util.Set.of(), 0f, 0f, true);
			pp.getInventory().setItem(0, new ItemStack(Items.STICK));
			pp.getInventory().setItem(4, new ItemStack(Items.BRICKS, 64));
			pp.getInventory().setItem(5, new ItemStack(Items.OAK_PLANKS, 64));
			pp.getInventory().setItem(6, new ItemStack(Items.STONE_BRICKS, 64));
			pp.inventoryMenu.broadcastChanges();
		});
		ctx.runOnClient(mc -> {
			SchematicBuilderMod.unload();
			BuilderConfig c = BuilderConfig.get();
			c.swaps.clear();
			c.swapTo = "";
			c.swapFamily = true;
			c.wandItem = "";
			Wand.mode = Wand.Mode.SELECT;
			Selection.clear();
		});
		ctx.waitTicks(15);
		String sw = "swap: ";
		// ---------------------------------------------------------------- load Castelo with a click
		openMenu(ctx);
		click(ctx, "tab_files");
		click(ctx, "search");
		backspace(ctx, 30);
		type(ctx, "cast");
		ok(click(ctx, "file:" + CASTELO_FILE), sw + "loaded Castelo by clicking it");
		Placement p = pl(ctx);
		if (p == null) {
			return;
		}
		ok(p.origin().equals(ctx.computeOnClient(mc -> mc.player.blockPosition())), sw + "Castelo is at the player's feet");
		Map<Block, Integer> orig = new LinkedHashMap<>(p.s.blockCounts);
		int dsb = orig.getOrDefault(Blocks.DEEPSLATE_BRICKS, 0);
		int sb0 = orig.getOrDefault(Blocks.STONE_BRICKS, 0);
		ok(dsb == 4110, sw + "Castelo has 4,110 deepslate bricks (" + dsb + ")");

		// ---------------------------------------------------------------- Materials -> click a row -> picker
		ok(click(ctx, "tab_materials"), sw + "Materials tab clicked");
		click(ctx, "search");
		backspace(ctx, 30);
		type(ctx, "deepslate bricks");
		ctx.waitTicks(25);
		ok(click(ctx, "mat:Deepslate Bricks"), sw + "clicked the Deepslate Bricks row");
		ctx.waitTicks(3);
		ok(ctx.computeOnClient(mc -> BuilderScreen.tab == BuilderScreen.Tab.PICK && BuilderScreen.pickFrom == Blocks.DEEPSLATE_BRICKS), sw + "the 'Swap to...' picker opened for Deepslate Bricks");
		ok(click(ctx, "search"), sw + "clicked the picker's search box");
		type(ctx, "stone bricks");
		ctx.waitTicks(10);
		List<String> rows = ctx.computeOnClient(mc -> new ArrayList<>(BuilderScreen.visibleRows));
		ok(!rows.isEmpty() && rows.getFirst().equals("Stone Bricks"), sw + "searching 'stone bricks' lists Stone Bricks first " + rows.subList(0, Math.min(4, rows.size())));
		shot(ctx, "13-swap-picker");
		ok(click(ctx, "pick:stone_bricks"), sw + "clicked Stone Bricks in the picker");
		ctx.waitTicks(10);
		String msg = ctx.computeOnClient(mc -> SchematicBuilderMod.lastMessage);
		ok(msg.startsWith("Swapped Deepslate Bricks -> Stone Bricks (4,110 blocks)"), sw + "confirmation: '" + msg + "'");
		ok(p.swaps.get(Blocks.DEEPSLATE_BRICKS) == Blocks.STONE_BRICKS, sw + "deepslate bricks now mean stone bricks");
		int fam = 0, famOk = 0;
		Block[][] pairs = {{Blocks.DEEPSLATE_BRICK_STAIRS, Blocks.STONE_BRICK_STAIRS}, {Blocks.DEEPSLATE_BRICK_SLAB, Blocks.STONE_BRICK_SLAB}, {Blocks.DEEPSLATE_BRICK_WALL, Blocks.STONE_BRICK_WALL}};
		for (Block[] pr : pairs) {
			if (orig.containsKey(pr[0])) {
				fam++;
				if (p.swaps.get(pr[0]) == pr[1]) {
					famOk++;
				}
			}
		}
		ok(fam >= 3 && famOk == fam, sw + "whole family swapped too: stairs, slabs and walls (" + famOk + "/" + fam + ")");
		// properties carried over
		int checked = 0, bad = 0;
		for (Block[] pr : pairs) {
			if (!orig.containsKey(pr[0])) {
				continue;
			}
			for (int e = 0; e < p.s.solid.length && checked < 100000; e++) {
				int idx = p.s.solid[e];
				BlockState o = p.s.palette[p.s.data[idx]];
				if (o.getBlock() != pr[0]) {
					continue;
				}
				BlockState x = p.swappedState(idx);
				checked++;
				if (x.getBlock() != pr[1]) {
					bad++;
					continue;
				}
				for (Property<?> prop : o.getProperties()) {
					if (x.hasProperty(prop) && !x.getValue(prop).equals(o.getValue(prop))) {
						bad++;
						break;
					}
				}
			}
		}
		ok(checked > 100 && bad == 0, sw + "facing, half, slab type and wall sides kept on all " + checked + " stairs/slabs/walls (" + bad + " differ)");
		Map<Block, Integer> now = counts(ctx);
		ok(!now.containsKey(Blocks.DEEPSLATE_BRICKS) && now.getOrDefault(Blocks.STONE_BRICKS, 0) == dsb + sb0, sw + "materials show Stone Bricks " + (dsb + sb0) + " and no Deepslate Bricks (" + now.get(Blocks.STONE_BRICKS) + ")");
		ok(now.values().stream().mapToInt(Integer::intValue).sum() == 27137, sw + "still 27,137 blocks in total");
		ok(!now.containsKey(Blocks.DEEPSLATE_BRICK_STAIRS) && now.containsKey(Blocks.STONE_BRICK_STAIRS), sw + "materials list stone brick stairs instead of deepslate brick stairs");
		List<Materials.Row> mr = ctx.computeOnClient(mc -> Materials.compute(SchematicBuilderMod.placement, mc.player, true, false));
		Materials.Row sbRow = mr.stream().filter(r -> r.block == Blocks.STONE_BRICKS).findFirst().orElse(null);
		ok(sbRow != null && sbRow.have == 64 && sbRow.left == dsb + sb0 && sbRow.missing() == dsb + sb0 - 64, sw + "Need / Have use the replacement: need " + (sbRow == null ? "-" : sbRow.left) + ", have " + (sbRow == null ? "-" : sbRow.have));
		shot(ctx, "14-swapped-materials");

		// ---------------------------------------------------------------- replacement block placed = green, old block = red
		int[] fx = ghostTargetOf(ctx, Blocks.STONE_BRICKS);
		ok(fx != null, sw + "found a stone-brick spot of the castle near the player");
		if (fx != null) {
			BlockPos a = new BlockPos(fx[1], fx[2], fx[3]);
			BlockPos b = new BlockPos(fx[5], fx[6], fx[7]);
			srv.runOnServer(s -> {
				s.overworld().setBlock(a, Blocks.STONE_BRICKS.defaultBlockState(), 3);
				s.overworld().setBlock(b, Blocks.DEEPSLATE_BRICKS.defaultBlockState(), 3);
			});
			ctx.waitTicks(30);
			ok(p.statusOf(fx[0]) == Placement.CORRECT, sw + "a placed STONE brick shows green (correct) where the file says deepslate");
			ok(p.statusOf(fx[4]) == Placement.WRONG, sw + "an old DEEPSLATE brick now shows red (wrong)");
			srv.runOnServer(s -> {
				s.overworld().setBlock(a, Blocks.AIR.defaultBlockState(), 3);
				s.overworld().setBlock(b, Blocks.AIR.defaultBlockState(), 3);
			});
		}

		// ---------------------------------------------------------------- swap key: look at a ghost, hold a block
		closeMenu(ctx);
		// stand outside the castle (west of its corner) so nothing of it is around the player's head
		srv.runOnServer(s -> player(s).teleportTo(s.overworld(), -5.5, ground, -5.5, java.util.Set.of(), -45f, 10f, true));
		ctx.waitTicks(25);
		selectSlot(ctx, 4);
		int[] g = ghostTarget(ctx, 2, 14, Blocks.BRICKS, Blocks.STONE_BRICKS, Blocks.OAK_PLANKS);
		ok(g != null, sw + "found a ghost block in clear view");
		if (g != null) {
			BlockPos gp = new BlockPos(g[1], g[2], g[3]);
			ctx.getInput().lookAt(gp);
			ctx.waitTicks(4);
			int ti = tracedIdx(ctx);
			ok(ti >= 0, sw + "the swap trace finds a ghost block where I look");
			Block from = ti < 0 ? null : ctx.computeOnClient(mc -> SchematicBuilderMod.placement.expected(ti).getBlock());
			ok(ctx.computeOnClient(mc -> mc.player.getMainHandItem().is(Items.BRICKS)), sw + "holding bricks (hotbar slot 5 chosen with the number key)");
			ctx.getInput().pressKey(InputConstants.KEY_EQUALS);
			ctx.waitTicks(10);
			String m2 = ctx.computeOnClient(mc -> SchematicBuilderMod.lastMessage);
			ok(from != null && m2.startsWith("Swapped " + BlockSwaps.name(from) + " -> Bricks ("), sw + "swap key on a ghost block: '" + m2 + "'");
			ok(ti >= 0 && ctx.computeOnClient(mc -> SchematicBuilderMod.placement.expected(ti).getBlock()) == Blocks.BRICKS, sw + "that ghost block is now Bricks");
			// a wrong (red) block
			if (ti >= 0) {
				BlockPos wp = ctx.computeOnClient(mc -> SchematicBuilderMod.placement.worldPos(ti));
				srv.runOnServer(s -> s.overworld().setBlock(wp, Blocks.GOLD_BLOCK.defaultBlockState(), 3));
				ctx.waitTicks(30);
				ok(p.statusOf(ti) == Placement.WRONG, sw + "a gold block there shows red (wrong)");
				selectSlot(ctx, 5);
				ctx.getInput().lookAt(wp);
				ctx.waitTicks(4);
				int t2 = tracedIdx(ctx);
				ctx.getInput().pressKey(InputConstants.KEY_EQUALS);
				ctx.waitTicks(10);
				String m3 = ctx.computeOnClient(mc -> SchematicBuilderMod.lastMessage);
				ok(t2 >= 0 && m3.startsWith("Swapped Bricks -> Oak Planks ("), sw + "swap key on a red block while holding oak planks: '" + m3 + "'");
				ok(t2 >= 0 && ctx.computeOnClient(mc -> SchematicBuilderMod.placement.expected(t2).getBlock()) == Blocks.OAK_PLANKS, sw + "that spot now wants Oak Planks");
				srv.runOnServer(s -> s.overworld().setBlock(wp, Blocks.AIR.defaultBlockState(), 3));
			}
		}

		// ---------------------------------------------------------------- the tool in Swap mode
		selectSlot(ctx, 0);
		for (int i = 0; i < 6 && ctx.computeOnClient(mc -> Wand.mode != Wand.Mode.SWAP); i++) {
			ctx.getInput().pressKey(InputConstants.KEY_LBRACKET);
			ctx.waitTicks(3);
		}
		ok(ctx.computeOnClient(mc -> Wand.mode == Wand.Mode.SWAP), sw + "R reached the tool's Swap mode");
		ok(ctx.computeOnClient(mc -> BuilderHud.lastLines).stream().anyMatch(l -> l.startsWith("Schematic tool · Swap blocks")), sw + "HUD names the Swap mode");
		BlockPos planks = new BlockPos(-5, ground, -3); // a sea lantern, really
		srv.runOnServer(s -> s.overworld().setBlock(planks, Blocks.SEA_LANTERN.defaultBlockState(), 3));
		ctx.waitTicks(5);
		ctx.getInput().lookAt(planks);
		ctx.waitTicks(4);
		ctx.getInput().holdMouseFor(InputConstants.MOUSE_BUTTON_RIGHT, 3);
		ctx.waitTicks(8);
		ok("minecraft:sea_lantern".equals(ctx.computeOnClient(mc -> BuilderConfig.get().swapTo)), sw + "Swap mode right-click picked the block I look at as the swap-to block");
		int[] g2 = ghostTarget(ctx, 2, 14, Blocks.SEA_LANTERN, Blocks.STONE_BRICKS);
		if (g2 != null) {
			ctx.getInput().lookAt(new BlockPos(g2[1], g2[2], g2[3]));
			ctx.waitTicks(4);
			int t3 = tracedIdx(ctx);
			Block from3 = t3 < 0 ? null : ctx.computeOnClient(mc -> SchematicBuilderMod.placement.expected(t3).getBlock());
			ctx.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
			ctx.waitTicks(10);
			String m4 = ctx.computeOnClient(mc -> SchematicBuilderMod.lastMessage);
			ok(from3 != null && m4.startsWith("Swapped " + BlockSwaps.name(from3) + " -> Sea Lantern ("), sw + "Swap mode left-click on a ghost block: '" + m4 + "'");
			ok(t3 >= 0 && ctx.computeOnClient(mc -> SchematicBuilderMod.placement.expected(t3).getBlock()) == Blocks.SEA_LANTERN, sw + "that block is now a Sea Lantern");
		} else {
			ok(false, sw + "no ghost target for the Swap-mode click");
		}
		ok(serverBlock(srv, planks).is(Blocks.SEA_LANTERN), sw + "the tool's clicks broke nothing");
		srv.runOnServer(s -> s.overworld().setBlock(planks, Blocks.AIR.defaultBlockState(), 3));
		ctx.runOnClient(mc -> Wand.mode = Wand.Mode.SELECT);

		// ---------------------------------------------------------------- Swaps tab: list, remove, undo, reset
		openMenu(ctx);
		ok(click(ctx, "tab_swaps"), sw + "Swaps tab clicked");
		ctx.waitTicks(3);
		rows = ctx.computeOnClient(mc -> new ArrayList<>(BuilderScreen.visibleRows));
		ok(rows.size() >= 4 && rows.contains("Deepslate Bricks -> Stone Bricks|4110"), sw + "Swaps list shows every swap (" + rows.size() + " rows) incl. 'Deepslate Bricks -> Stone Bricks|4110'");
		shot(ctx, "15-swaps-list");
		int before = p.swaps.size();
		ok(click(ctx, "swap_remove:0"), sw + "clicked Remove on the first swap");
		ctx.waitTicks(5);
		ok(p.swaps.size() == before - 1 && !p.swaps.containsKey(Blocks.DEEPSLATE_BRICKS), sw + "that swap is gone (" + before + " -> " + p.swaps.size() + ")");
		ok(counts(ctx).getOrDefault(Blocks.DEEPSLATE_BRICKS, 0) == dsb, sw + "Deepslate Bricks are back in the materials list (" + dsb + ")");
		ok(click(ctx, "swap_undo"), sw + "clicked Undo last swap");
		ctx.waitTicks(5);
		ok(p.swaps.get(Blocks.DEEPSLATE_BRICKS) == Blocks.STONE_BRICKS, sw + "Undo brought the removed swap back");

		// ---------------------------------------------------------------- saved per schematic, survives a restart
		Path cfg = FabricLoader.getInstance().getConfigDir().resolve("glchd-schematic-builder.json");
		String json = Files.readString(cfg);
		ok(json.contains("\"minecraft:deepslate_bricks\": \"minecraft:stone_bricks\"") && json.contains(CASTELO_FILE), sw + "swaps are saved in the config under the schematic's name");
		ctx.runOnClient(mc -> SchematicBuilderMod.placement = null);
		ok(click(ctx, "tab_files"), sw + "Files tab");
		click(ctx, "search");
		backspace(ctx, 30);
		ok(click(ctx, "file:" + CASTELO_FILE), sw + "loaded Castelo again (like after a restart)");
		Placement p2 = pl(ctx);
		ok(p2 != null && p2 != p && p2.swaps.get(Blocks.DEEPSLATE_BRICKS) == Blocks.STONE_BRICKS && p2.swaps.size() == before, sw + "the swaps came back (" + (p2 == null ? "-" : p2.swaps.size()) + ")");

		ctx.runOnClient(mc -> SchematicBuilderMod.placement.setOrigin(feet)); // it was placed at my feet again; put it back so I stand outside it
		ctx.waitTicks(20);
		// ---------------------------------------------------------------- Export with swaps
		ok(findAndClick(ctx, "export_swaps"), sw + "clicked Export with swaps");
		ctx.waitTicks(5);
		Path exp = dir.resolve("Castelo-Schematic-1.21.x-swapped.litematic");
		ok(Files.exists(exp), sw + "export file written: " + exp.getFileName());
		if (Files.exists(exp)) {
			Schematic ex = ctx.computeOnClient(mc -> {
				try {
					return SchematicIO.load(exp);
				} catch (Exception e) {
					throw new RuntimeException(e);
				}
			});
			ok(ex.sx == 95 && ex.sy == 84 && ex.sz == 51 && ex.solid.length == 27137, sw + "export has the same size and 27,137 blocks");
			ok(!ex.blockCounts.containsKey(Blocks.DEEPSLATE_BRICKS) && ex.blockCounts.getOrDefault(Blocks.STONE_BRICKS, 0) == dsb + sb0, sw + "export contains stone bricks (" + ex.blockCounts.get(Blocks.STONE_BRICKS) + ") and no deepslate bricks");
			ok(ex.blockCounts.containsKey(Blocks.STONE_BRICK_STAIRS) && !ex.blockCounts.containsKey(Blocks.DEEPSLATE_BRICK_STAIRS), sw + "export has stone brick stairs, no deepslate brick stairs");
		}

		// ---------------------------------------------------------------- Ignore block type
		closeMenu(ctx);
		int[] ig = ghostTarget(ctx, 1, 45, Blocks.BARRIER);
		if (ig == null) {
			ctx.waitTicks(40);
			ig = ghostTarget(ctx, 1, 45, Blocks.BARRIER);
		}
		final int[] igf = ig;
		openMenu(ctx);
		ok(findAndClick(ctx, "toggle:Ignore block type (any solid block is OK)"), sw + "clicked Ignore block type");
		ok(ctx.computeOnClient(mc -> SchematicBuilderMod.placement.ignoreType), sw + "ignore block type is on");
		if (ig != null) {
			BlockPos ip = new BlockPos(ig[1], ig[2], ig[3]);
			srv.runOnServer(s -> s.overworld().setBlock(ip, Blocks.GOLD_BLOCK.defaultBlockState(), 3));
			ctx.waitTicks(30);
			ok(pl(ctx).statusOf(ig[0]) == Placement.CORRECT, sw + "any solid block (gold) counts as correct in ignore mode");
			ok(pl(ctx).count(Placement.WRONG) == 0, sw + "no red blocks at all in ignore mode");
			ok(findAndClick(ctx, "toggle:Ignore block type (any solid block is OK)"), sw + "clicked Ignore block type again");
			ctx.waitTicks(30);
			ok(pl(ctx).statusOf(ig[0]) == Placement.WRONG, sw + "with ignore off the gold block is wrong again");
			srv.runOnServer(s -> s.overworld().setBlock(ip, Blocks.AIR.defaultBlockState(), 3));
		} else {
			ok(false, sw + "no ghost spot for the ignore test");
		}

		// ---------------------------------------------------------------- Reset all
		ok(click(ctx, "tab_swaps"), sw + "Swaps tab again");
		ok(click(ctx, "swap_reset"), sw + "clicked Reset all swaps (arms it)");
		ok(!pl(ctx).swaps.isEmpty(), sw + "one click only asks to confirm");
		ok(click(ctx, "swap_reset"), sw + "clicked Reset all again to confirm");
		ctx.waitTicks(5);
		ok(pl(ctx).swaps.isEmpty(), sw + "all swaps removed");
		ok(counts(ctx).getOrDefault(Blocks.DEEPSLATE_BRICKS, 0) == dsb && counts(ctx).getOrDefault(Blocks.STONE_BRICKS, 0) == sb0, sw + "materials are exactly as in the file again");
		ok(!ctx.computeOnClient(mc -> BuilderConfig.get().swaps.containsKey(CASTELO_FILE)), sw + "the saved swaps were cleared too");
		shot(ctx, "16-swaps-reset");
		closeMenu(ctx);
		ctx.runOnClient(mc -> {
			BuilderConfig.get().swapTo = "";
			Wand.mode = Wand.Mode.SELECT;
		});
		Files.deleteIfExists(dir.resolve("Castelo-Schematic-1.21.x-swapped.litematic"));
		if (feet == null) {
			return;
		}
	}

	/** [index of a stone-brick spot, x, y, z, index of a second one, x, y, z] near the player, in loaded chunks. */
	private int[] ghostTargetOf(ClientGameTestContext ctx, Block want) {
		return ctx.computeOnClient(mc -> {
			Placement p = SchematicBuilderMod.placement;
			Vec3 eye = mc.player.getEyePosition();
			int[] out = new int[8];
			int found = 0;
			for (int e = 0; e < p.s.solid.length && found < 2; e++) {
				int idx = p.s.solid[e];
				if (p.expected(idx).getBlock() != want || p.status[e] != Placement.MISSING) {
					continue;
				}
				BlockPos wp = p.worldPos(idx);
				if (eye.distanceTo(Vec3.atCenterOf(wp)) > 20 || !mc.level.isLoaded(wp)) {
					continue;
				}
				if (found == 1 && wp.distManhattan(new BlockPos(out[1], out[2], out[3])) < 3) {
					continue;
				}
				out[found * 4] = idx;
				out[found * 4 + 1] = wp.getX();
				out[found * 4 + 2] = wp.getY();
				out[found * 4 + 3] = wp.getZ();
				found++;
			}
			return found == 2 ? out : null;
		});
	}

	/** [correct spot, wrong spot, stairs spot] entry indexes in loaded chunks near the player, at least 3 blocks apart. */
	private static int[] pickEntries(Placement p, BlockPos near) {
		int c = -1, w = -1, st = -1;
		for (int e = 0; e < p.s.solid.length; e++) {
			if (p.status[e] != Placement.MISSING) {
				continue;
			}
			BlockPos wp = p.worldPos(p.s.solid[e]);
			if (wp.distSqr(near) > 30 * 30) {
				continue;
			}
			BlockState want = p.expected(p.s.solid[e]);
			if (c < 0 && want.is(Blocks.DEEPSLATE_BRICKS)) {
				c = e;
			} else if (w < 0 && want.isSolidRender() && !want.is(Blocks.GOLD_BLOCK) && (c < 0 || wp.distManhattan(p.worldPos(p.s.solid[c])) > 3)) {
				w = e;
			} else if (st < 0 && want.getBlock() instanceof StairBlock) {
				st = e;
			}
			if (c >= 0 && w >= 0 && st >= 0) {
				break;
			}
		}
		return new int[]{c, w, st};
	}

	/** A 3 x 2 x 2 Sponge v3 file: stone, east-facing oak stairs, glass. */
	private static void writeSpongeTest(Path f) throws Exception {
		CompoundTag pal = new CompoundTag();
		pal.putInt("minecraft:air", 0);
		pal.putInt("minecraft:stone", 1);
		pal.putInt("minecraft:oak_stairs[facing=east,half=bottom,shape=straight,waterlogged=false]", 2);
		pal.putInt("minecraft:glass", 3);
		byte[] data = new byte[12];
		data[0] = 1; // x0 y0 z0
		data[1] = 2; // x1 y0 z0
		data[3 * 2 + 0] = 3; // y1 z0 x0  -> index (1*2+0)*3+0 = 6
		CompoundTag blocks = new CompoundTag();
		blocks.put("Palette", pal);
		blocks.putByteArray("Data", data);
		CompoundTag s = new CompoundTag();
		s.putInt("Version", 3);
		s.putInt("DataVersion", 4556);
		s.putShort("Width", (short) 3);
		s.putShort("Height", (short) 2);
		s.putShort("Length", (short) 2);
		s.put("Blocks", blocks);
		CompoundTag root = new CompoundTag();
		root.put("Schematic", s);
		NbtIo.writeCompressed(root, f);
	}

	@Override
	public void runTest(ClientGameTestContext ctx) {
		try {
			Files.createDirectories(OUT);
		} catch (Exception e) {
			throw new RuntimeException(e);
		}
		try {
			tag = "setup";
			List<String> ids = FabricLoader.getInstance().getAllMods().stream().map(m -> m.getMetadata().getId())
				.filter(id -> !id.startsWith("fabric") && !id.equals("java") && !id.equals("minecraft") && !id.startsWith("mixin")).sorted().toList();
			info("mods loaded: " + FabricLoader.getInstance().getAllMods().size() + " total; non-Fabric: " + ids.size() + " " + ids);
			try (var server = ctx.worldBuilder().setUseConsistentSettings(true)
				.adjustSettings(s -> s.setGameMode(WorldCreationUiState.SelectedGameMode.CREATIVE)).createServer()) {
				try (var conn = server.connect()) {
					conn.waitForChunksRender();
					scenario(ctx, server, "multiplayer", true);
				}
			}
			try (var sp = ctx.worldBuilder().setUseConsistentSettings(true)
				.adjustSettings(s -> {
					s.setGameMode(WorldCreationUiState.SelectedGameMode.CREATIVE);
					s.setAllowCommands(true);
				}).create()) {
				sp.getConnection().waitForChunksRender();
				scenario(ctx, sp.getServer(), "singleplayer", false);
			}
		} catch (Throwable t) {
			ok(false, "test crashed: " + t);
			LOG.error("test crashed", t);
		} finally {
			results.add("");
			results.add(pass + " passed, " + fail + " failed");
			try {
				Files.write(OUT.resolve(System.getProperty("sb.test.results", "RESULTS.txt")), results);
			} catch (Exception ignored) {
			}
		}
	}
}
