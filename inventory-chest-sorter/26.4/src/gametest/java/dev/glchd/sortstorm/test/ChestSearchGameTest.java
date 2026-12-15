package dev.glchd.sortstorm.test;

import com.mojang.blaze3d.platform.InputConstants;
import dev.glchd.sortstorm.ContainerScreenAccess;
import dev.glchd.sortstorm.SortStormConfig;
import dev.glchd.sortstorm.search.ItemMatcher;
import dev.glchd.sortstorm.search.LegacyGuard;
import dev.glchd.sortstorm.search.SearchConfig;
import dev.glchd.sortstorm.search.SearchHooks;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import javax.imageio.ImageIO;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.HopperBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import org.lwjgl.sdl.SDLKeyboard;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 1.3.2 chest-search tests on a dedicated (multiplayer) server. Everything goes through the REAL input path:
 * KeyboardHandler.keyPress / textInput (what the window's SDL callbacks call) and real mouse presses at real positions.
 * Covers chest, double chest, barrel, shulker box, ender chest, hopper and server-made menus with custom titles and
 * colour-coded item names, Mac-style focus (Command+F, click, Option/Command+Backspace), late server syncs, menu refreshes,
 * big GUI scales, the old standalone mod's config and key conflicts with the other mods in the folder.
 */
public class ChestSearchGameTest implements FabricClientGameTest {
	private static final Logger LOG = LoggerFactory.getLogger("SorterChestSearchTest");
	private static final Path OUT = Path.of(System.getProperty("sorter.test.out", "/workspace/port-26.4/test-out/sorter-1.3.2-test"));
	private static final int SDL_NUM = 0x1000;
	private static final int MOD_CTRL = 0x40;
	private static final int MOD_ALT = 0x100;
	private static final int MOD_CMD = 0x400;
	private static final int PRESS = 1;
	private static final int RELEASE = 0;
	private static final BlockPos CHEST = new BlockPos(0, 65, 3);
	private static final BlockPos DBL_L = new BlockPos(3, 65, 3);
	private static final BlockPos DBL_R = new BlockPos(4, 65, 3);
	private static final BlockPos BARREL = new BlockPos(-3, 65, 3);
	private static final BlockPos SHULKER = new BlockPos(-4, 65, 3);
	private static final BlockPos HOPPER = new BlockPos(5, 65, 2);

	private final List<String> results = new ArrayList<>();
	private int pass, fail;
	private String tag = "";
	private int droppedChars = 0;
	private int scale = 2;

	private void ok(boolean cond, String what) {
		if (cond) {
			pass++;
		} else {
			fail++;
		}
		results.add((cond ? "PASS  " : "FAIL  ") + "[" + tag + "] " + what);
		LOG.info("[test] {} [{}] {}", cond ? "PASS" : "FAIL", tag, what);
	}

	private Path shot(ClientGameTestContext ctx, String name) {
		ctx.runOnClient(mc -> mc.gui.toastManager().clear());
		ctx.waitTicks(2);
		Path p = ctx.takeScreenshot(TestScreenshotOptions.of(tag + "-" + name).disableCounterPrefix().withDestinationDir(OUT).withSize(1280, 720));
		results.add("  shot: " + p);
		return p;
	}

	// ------------------------------------------------------------------ real input
	private void rawKey(ClientGameTestContext ctx, int action, int scancode, int keycode, int mods) {
		ctx.runOnClient(mc -> mc.keyboardHandler.keyPress(mc.getWindow().handle(), action, new KeyEvent(scancode, keycode, mods, false)));
	}

	private void keyTap(ClientGameTestContext ctx, int scancode, int keycode, int mods) {
		rawKey(ctx, PRESS, scancode, keycode, mods);
		ctx.waitTicks(1);
		rawKey(ctx, RELEASE, scancode, keycode, mods);
		ctx.waitTicks(1);
	}

	/** A chord the way the keyboard sends it: modifier down, key down and up, modifier up. */
	private void chord(ClientGameTestContext ctx, int modScancode, int modKeycode, int mods, int scancode, int keycode) {
		rawKey(ctx, PRESS, modScancode, modKeycode, mods);
		ctx.waitTicks(1);
		keyTap(ctx, scancode, keycode, mods);
		rawKey(ctx, RELEASE, modScancode, modKeycode, 0);
		ctx.waitTicks(2);
	}

	private void cmd(ClientGameTestContext ctx, int scancode, int keycode) {
		chord(ctx, 227, 0x400000E3, MOD_CMD, scancode, keycode);
	}

	private void ctrl(ClientGameTestContext ctx, int scancode, int keycode) {
		chord(ctx, 224, 0x400000E0, MOD_CTRL, scancode, keycode);
	}

	private void alt(ClientGameTestContext ctx, int scancode, int keycode) {
		chord(ctx, 226, 0x400000E2, MOD_ALT, scancode, keycode);
	}

	private void typeChar(ClientGameTestContext ctx, char ch) {
		int sc;
		if (ch >= 'a' && ch <= 'z') {
			sc = 4 + (ch - 'a');
		} else if (ch == ' ') {
			sc = 44;
		} else if (ch >= '1' && ch <= '9') {
			sc = 30 + (ch - '1');
		} else if (ch == '=') {
			sc = 46;
		} else {
			sc = 0;
		}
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

	private void clickGui(ClientGameTestContext ctx, double guiX, double guiY, int button) {
		ctx.getInput().setCursorPos(guiX * scale, guiY * scale);
		ctx.waitTicks(2);
		ctx.getInput().pressMouse(button);
		ctx.waitTicks(2);
	}

	private void moveGui(ClientGameTestContext ctx, double guiX, double guiY) {
		ctx.getInput().setCursorPos(guiX * scale, guiY * scale);
		ctx.waitTicks(2);
	}

	private String text(ClientGameTestContext ctx) {
		return ctx.computeOnClient(mc -> SearchHooks.text());
	}

	private int matches(ClientGameTestContext ctx) {
		return ctx.computeOnClient(mc -> SearchHooks.matchCount());
	}

	private boolean focused(ClientGameTestContext ctx) {
		return ctx.computeOnClient(mc -> SearchHooks.focused());
	}

	private boolean inContainer(ClientGameTestContext ctx) {
		return ctx.computeOnClient(mc -> mc.gui.screen() instanceof AbstractContainerScreen<?>);
	}

	private void reset(ClientGameTestContext ctx) {
		ctx.runOnClient(mc -> {
			SearchHooks.setText("");
			SearchHooks.setFocused(false);
		});
		ctx.waitTicks(2);
	}

	private void closeScreen(ClientGameTestContext ctx) {
		ctx.runOnClient(mc -> {
			if (mc.gui.screen() instanceof AbstractContainerScreen<?>) {
				mc.player.closeContainer();
			} else {
				mc.gui.setScreen(null);
			}
		});
		ctx.waitTicks(4);
	}

	private void setScale(ClientGameTestContext ctx, int s) {
		ctx.runOnClient(mc -> {
			mc.options.guiScale().set(s);
			mc.resizeGui();
		});
		ctx.waitTicks(2);
		// The game caps the scale so the GUI is never smaller than 320x240: use what it really chose.
		scale = ctx.computeOnClient(mc -> (int) mc.getWindow().getGuiScale());
	}

	// ------------------------------------------------------------------ world and menus
	private static ItemStack named(ItemStack s, String name) {
		s.set(DataComponents.CUSTOM_NAME, Component.literal(name));
		return s;
	}

	/** Same layout everywhere: 2 swords (diamond, iron), stone, 3 diamonds, apples; fancy = server-style colour-coded names. */
	private static void fill(Container c, boolean fancy) {
		c.clearContent();
		ItemStack ds = new ItemStack(Items.DIAMOND_SWORD);
		if (fancy) {
			named(ds, "\u00a76\u00a7lExcalibur \u00a7bBlade");
		}
		int o = c.getContainerSize() < 9 ? 0 : 2;
		c.setItem(o, ds);
		c.setItem(o + 1, new ItemStack(Items.IRON_SWORD));
		c.setItem(o + 2, new ItemStack(Items.STONE, 64));
		c.setItem(o + 3, new ItemStack(Items.DIAMOND, 3));
		c.setItem(o + 4, new ItemStack(Items.APPLE, 12));
		if (fancy && c.getContainerSize() > 8) {
			c.setItem(8, named(new ItemStack(Items.COOKIE, 5), "\u00a7eCaf\u00e9  D\u00e9j\u00e0"));
		}
		if (fancy && c.getContainerSize() >= 54) {
			for (int i = 9; i < 54; i++) {
				if (c.getItem(i).isEmpty() && i % 2 == 0) {
					c.setItem(i, named(new ItemStack(Items.GLASS_PANE), " "));
				}
			}
		}
	}

	private static void fillPlayer(ServerPlayer p) {
		p.getInventory().clearContent();
		p.getInventory().setItem(0, new ItemStack(Items.NETHERITE_SWORD));
		p.getInventory().setItem(10, new ItemStack(Items.DIAMOND_PICKAXE));
		p.getInventory().setItem(12, new ItemStack(Items.DIAMOND_BLOCK, 4));
		p.inventoryMenu.broadcastChanges();
	}

	private void setupWorld(ClientGameTestContext ctx, TestServerContext srv) {
		srv.runOnServer(s -> {
			ServerLevel lvl = s.overworld();
			for (int x = -8; x <= 8; x++) {
				for (int z = -6; z <= 8; z++) {
					lvl.setBlock(new BlockPos(x, 64, z), Blocks.SMOOTH_STONE.defaultBlockState(), 2);
					for (int y = 65; y <= 67; y++) {
						lvl.setBlock(new BlockPos(x, y, z), Blocks.AIR.defaultBlockState(), 2);
					}
				}
			}
			lvl.setBlock(CHEST, Blocks.CHEST.defaultBlockState(), 2);
			BlockState base = Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, Direction.SOUTH);
			lvl.setBlock(DBL_L, base.setValue(ChestBlock.TYPE, ChestType.RIGHT), 2);
			lvl.setBlock(DBL_R, base.setValue(ChestBlock.TYPE, ChestType.LEFT), 2);
			lvl.setBlock(BARREL, Blocks.BARREL.defaultBlockState(), 2);
			lvl.setBlock(SHULKER, Blocks.SHULKER_BOX.defaultBlockState(), 2);
			lvl.setBlock(HOPPER, Blocks.HOPPER.defaultBlockState().setValue(HopperBlock.ENABLED, false), 2);
			fill((Container) lvl.getBlockEntity(CHEST), false);
			fill((Container) lvl.getBlockEntity(BARREL), false);
			fill((Container) lvl.getBlockEntity(SHULKER), false);
			fill((Container) lvl.getBlockEntity(HOPPER), false);
			Container l = (Container) lvl.getBlockEntity(DBL_L);
			Container r = (Container) lvl.getBlockEntity(DBL_R);
			l.clearContent();
			r.clearContent();
			l.setItem(2, new ItemStack(Items.DIAMOND_SWORD));
			l.setItem(4, new ItemStack(Items.STONE, 64));
			r.setItem(3, new ItemStack(Items.IRON_SWORD));
			r.setItem(5, new ItemStack(Items.DIAMOND, 3));
			r.setItem(6, new ItemStack(Items.APPLE, 12));
			ServerPlayer p = s.getPlayerList().getPlayers().getFirst();
			p.setGameMode(GameType.SURVIVAL);
			p.teleportTo(0.5, 65, 0.5);
			fillPlayer(p);
		});
		ctx.waitTicks(20);
	}

	private static MenuProvider custom(int rows, String title, boolean fancy) {
		SimpleContainer c = new SimpleContainer(rows * 9);
		fill(c, fancy);
		return new SimpleMenuProvider((id, inv, pl) -> rows == 6 ? ChestMenu.sixRows(id, inv, c) : ChestMenu.threeRows(id, inv, c), Component.literal(title));
	}

	private void openKind(ClientGameTestContext ctx, TestServerContext srv, String kind) {
		srv.runOnServer(s -> {
			ServerLevel lvl = s.overworld();
			ServerPlayer p = s.getPlayerList().getPlayers().getFirst();
			if (p.containerMenu != p.inventoryMenu) {
				p.closeContainer();
			}
			MenuProvider mp = switch (kind) {
				case "chest" -> lvl.getBlockState(CHEST).getMenuProvider(lvl, CHEST);
				case "double chest" -> lvl.getBlockState(DBL_L).getMenuProvider(lvl, DBL_L);
				case "barrel" -> (MenuProvider) lvl.getBlockEntity(BARREL);
				case "shulker box" -> (MenuProvider) lvl.getBlockEntity(SHULKER);
				case "hopper" -> (MenuProvider) lvl.getBlockEntity(HOPPER);
				case "ender chest" -> {
					fill(p.getEnderChestInventory(), false);
					yield new SimpleMenuProvider((id, inv, pl) -> ChestMenu.threeRows(id, inv, p.getEnderChestInventory()), Component.translatable("container.enderchest"));
				}
				case "server menu 3 rows" -> custom(3, "\u00a76\u00a7l\u2726 Server Shop \u2726 \u00a77Page 1", true);
				case "server menu 6 rows" -> custom(6, "\u00a78\u00a7lAuction House", true);
				default -> throw new IllegalArgumentException(kind);
			};
			p.openMenu(mp);
		});
		ctx.waitTicks(12);
		ctx.getInput().setCursorPos(10, 10);
		ctx.waitTicks(1);
	}

	// ------------------------------------------------------------------ pixels
	private int[] slotPx(ClientGameTestContext ctx, String itemId, boolean containerSide) {
		return ctx.computeOnClient(mc -> {
			if (!(mc.gui.screen() instanceof AbstractContainerScreen<?> sc)) {
				return null;
			}
			ContainerScreenAccess acc = (ContainerScreenAccess) sc;
			for (Slot sl : sc.getMenu().slots) {
				boolean inv = sl.container instanceof Inventory;
				if (inv == containerSide || !sl.hasItem()) {
					continue;
				}
				if (net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(sl.getItem().getItem()).getPath().equals(itemId)) {
					return new int[] {(acc.sortStorm$leftPos() + sl.x) * scale, (acc.sortStorm$topPos() + sl.y) * scale};
				}
			}
			return null;
		});
	}

	private static double lum(BufferedImage img, int x, int y, int w, int h) {
		double sum = 0;
		int n = 0;
		for (int i = x; i < x + w && i < img.getWidth(); i++) {
			for (int j = y; j < y + h && j < img.getHeight(); j++) {
				int rgb = img.getRGB(i, j);
				sum += 0.299 * ((rgb >> 16) & 255) + 0.587 * ((rgb >> 8) & 255) + 0.114 * (rgb & 255);
				n++;
			}
		}
		return n == 0 ? 0 : sum / n;
	}

	/** Compares screenshots taken before and after a search: non-matching items must be darker, matching ones outlined in the highlight colour. */
	private void pixelCheck(ClientGameTestContext ctx, Path before, Path after, String itemNoMatch, boolean noMatchInContainer, String itemMatch, String label) {
		try {
			BufferedImage a = ImageIO.read(before.toFile());
			BufferedImage b = ImageIO.read(after.toFile());
			int[] nm = slotPx(ctx, itemNoMatch, noMatchInContainer);
			int[] m = slotPx(ctx, itemMatch, true);
			if (nm == null || m == null) {
				ok(false, label + ": found slots for the pixel check");
				return;
			}
			int sz = 16 * scale;
			double lb = lum(a, nm[0], nm[1], sz, sz);
			double la = lum(b, nm[0], nm[1], sz, sz);
			ok(la < lb * 0.7, label + ": non-matching " + itemNoMatch + " slot is dimmed on screen (brightness " + Math.round(lb) + " -> " + Math.round(la) + ")");
			int px = m[0] - scale / 2 - 1;
			int rgb = b.getRGB(Math.max(0, px), m[1] + sz / 2);
			int r = (rgb >> 16) & 255, g = (rgb >> 8) & 255, bl = rgb & 255;
			ok(r > 200 && g > 150 && bl < 140, label + ": matching " + itemMatch + " slot has the gold outline on screen (rgb " + r + "," + g + "," + bl + ")");
			double mb = lum(a, m[0], m[1], sz, sz);
			double ma = lum(b, m[0], m[1], sz, sz);
			ok(ma > mb * 0.85, label + ": matching slot is not dimmed (brightness " + Math.round(mb) + " -> " + Math.round(ma) + ")");
		} catch (Exception e) {
			ok(false, label + ": pixel check crashed " + e);
		}
	}

	/** Counts slots on the container side whose search result is a match / a non-match with an item. */
	private int[] containerResults(ClientGameTestContext ctx) {
		return ctx.computeOnClient(mc -> {
			int hit = 0;
			int miss = 0;
			int total = 0;
			if (mc.gui.screen() instanceof AbstractContainerScreen<?> sc) {
				for (Slot sl : sc.getMenu().slots) {
					if (sl.container instanceof Inventory) {
						continue;
					}
					total++;
					if (!sl.hasItem()) {
						continue;
					}
					if (SearchHooks.resultFor(sl) == ItemMatcher.Result.NONE) {
						miss++;
					} else {
						hit++;
					}
				}
			}
			return new int[] {hit, miss, total};
		});
	}

	// ------------------------------------------------------------------ scenarios
	private void kindScenario(ClientGameTestContext ctx, TestServerContext srv, String kind, boolean pixels) {
		String k = kind;
		reset(ctx);
		openKind(ctx, srv, kind);
		boolean isScreen = inContainer(ctx);
		ok(isScreen, k + ": the container screen opened (" + ctx.computeOnClient(mc -> mc.gui.screen() == null ? "none" : mc.gui.screen().getClass().getSimpleName() + ", title '" + mc.gui.screen().getTitle().getString() + "'") + ")");
		if (!isScreen) {
			return;
		}
		ok(ctx.computeOnClient(mc -> SDLKeyboard.SDL_TextInputActive(mc.getWindow().handle())), k + ": SDL text input is on, so typed characters arrive");
		int[] bar = ctx.computeOnClient(mc -> SearchHooks.barRect());
		boolean barOk = bar != null && ctx.computeOnClient(mc -> {
			int[] b = SearchHooks.barRect();
			return b[0] >= 0 && b[1] >= 0 && b[0] + b[2] <= mc.getWindow().getGuiScaledWidth() && b[1] + b[3] <= mc.getWindow().getGuiScaledHeight();
		});
		ok(barOk, k + ": the search bar is drawn fully inside the window (" + java.util.Arrays.toString(bar) + ")");
		Path before = pixels ? shot(ctx, "before-" + k.replace(' ', '-')) : null;
		droppedChars = 0;
		type(ctx, "sword");
		ok(droppedChars == 0, k + ": no typed character was dropped");
		ok("sword".equals(text(ctx)), k + ": just typing 'sword' starts a search (text='" + text(ctx) + "')");
		int[] cr = containerResults(ctx);
		ok(matches(ctx) == 3, k + ": 'sword' matches 3 items in total (" + matches(ctx) + ")");
		boolean doubleOrHopper = k.equals("hopper");
		ok(cr[0] == 2, k + ": 2 of the matches are in the container's own slots (" + cr[0] + "), " + cr[1] + " other items there are dimmed, " + cr[2] + " container slots");
		if (pixels) {
			Path after = shot(ctx, "sword-" + k.replace(' ', '-'));
			pixelCheck(ctx, before, after, "stone", true, "diamond_sword", k + " chest slots");
			pixelCheck(ctx, before, after, "diamond_pickaxe", false, "diamond_sword", k + " player slots");
		}
		reset(ctx);
		type(ctx, "diamond sword");
		ok(matches(ctx) == 1, k + ": 'diamond sword' (two words, name written with colour codes on servers) matches 1 (" + matches(ctx) + ")");
		if (k.startsWith("server menu")) {
			
			reset(ctx);
			cmd(ctx, 9, 'f');
			type(ctx, "excalibur blade");
			ok(matches(ctx) == 1, k + ": 'excalibur blade' finds an item a server named '\u00a76\u00a7lExcalibur \u00a7bBlade' with colour codes (" + matches(ctx) + ", text='" + text(ctx) + "')");
			reset(ctx);
			cmd(ctx, 9, 'f');
			type(ctx, "cafe");

			ok(matches(ctx) == 1, k + ": 'cafe' finds the cookie named 'Café' (" + matches(ctx) + ", text='" + text(ctx) + "', in container=" + inContainer(ctx) + ")");
			reset(ctx);
			cmd(ctx, 9, 'f');
			type(ctx, "cookie");
			ok(matches(ctx) == 1, k + ": 'cookie' finds the cookie by its item name (" + matches(ctx) + ", text='" + text(ctx) + "')");
			reset(ctx);
			cmd(ctx, 9, 'f');
			type(ctx, "cafe deja");
			ok(matches(ctx) == 1, k + ": 'cafe deja' finds 'Caf\u00e9  D\u00e9j\u00e0' (accents and double spaces ignored) (" + matches(ctx) + ")");
		}
		reset(ctx);
		closeScreen(ctx);
		ok(!ctx.computeOnClient(mc -> SDLKeyboard.SDL_TextInputActive(mc.getWindow().handle())), k + ": SDL text input is off again after closing");
	}

	private void macScenario(ClientGameTestContext ctx, TestServerContext srv) {
		tag = "multiplayer-mac";
		openKind(ctx, srv, "chest");
		// Command+F
		cmd(ctx, 9, 'f');
		ok(focused(ctx), "Command+F focuses the bar (no numpad needed)");
		type(ctx, "dia");
		ok("dia".equals(text(ctx)), "after Command+F, typing works (text='" + text(ctx) + "')");
		keyTap(ctx, 42, 8, SDL_NUM);
		ok("di".equals(text(ctx)), "Backspace (the Mac delete key) removes one letter (text='" + text(ctx) + "')");
		type(ctx, "amond sword");
		alt(ctx, 42, 8);
		ok("di".equals(text(ctx).substring(0, 2)) && "diamond ".equals(text(ctx)), "Option+Backspace removes a word (text='" + text(ctx) + "')");
		type(ctx, "sword");
		cmd(ctx, 42, 8);
		ok(text(ctx).isEmpty(), "Command+Backspace clears the whole search (text='" + text(ctx) + "')");
		ok(inContainer(ctx), "the chest is still open");
		// Control+F, which is what the Control key does on a Mac
		ctrl(ctx, 9, 'f');
		ok(focused(ctx), "Control+F focuses the bar");
		type(ctx, "e");
		ok(inContainer(ctx) && "e".equals(text(ctx)), "'e' types into the bar and does not close the chest (text='" + text(ctx) + "')");
		// Escape clears
		keyTap(ctx, 41, 27, SDL_NUM);
		ok(text(ctx).isEmpty() && !focused(ctx), "Esc clears the search");
		ok(inContainer(ctx), "the chest is still open after the first Esc");
		// Command+F then a word that starts with a container key: with the mouse over an item
		int[] stone = slotPx(ctx, "stone", true);
		moveGui(ctx, stone[0] / (double) scale + 8, stone[1] / (double) scale + 8);
		cmd(ctx, 9, 'f');
		type(ctx, "furnace");
		ok("furnace".equals(text(ctx)), "hovering an item, Command+F then 'furnace' types the whole word (text='" + text(ctx) + "')");
		boolean offhandEmpty = srv.computeOnServer(s -> s.getPlayerList().getPlayers().getFirst().getOffhandItem().isEmpty());
		ok(offhandEmpty, "...and the F did not swap the hovered item into the offhand");
		ok(inContainer(ctx), "the chest is still open");
		reset(ctx);
		ctx.getInput().setCursorPos(10, 10);
		// Other keyboard layouts: the typed letter is not 'f' (here a Cyrillic letter), the physical F key is used
		chord(ctx, 227, 0x400000E3, MOD_CMD, 9, 0x0444);
		ok(focused(ctx), "Command + the physical F key on a non-Latin layout focuses the bar");
		reset(ctx);
		// Click the bar
		int[] b = ctx.computeOnClient(mc -> SearchHooks.barRect());
		clickGui(ctx, b[0] + b[2] / 2.0, b[1] + b[3] / 2.0, InputConstants.MOUSE_BUTTON_LEFT);
		ok(focused(ctx), "clicking the bar focuses it (trackpad tap)");
		type(ctx, "apple");
		ok("apple".equals(text(ctx)) && matches(ctx) == 1, "typing after clicking the bar works (text='" + text(ctx) + "', " + matches(ctx) + ")");
		// click elsewhere (on empty gui space) unfocuses
		clickGui(ctx, 20, 20, InputConstants.MOUSE_BUTTON_LEFT);
		ok(!focused(ctx) && "apple".equals(text(ctx)), "clicking elsewhere stops typing but keeps the search showing");
		ok(inContainer(ctx), "the chest is still open");
		reset(ctx);
		// paste
		ctx.runOnClient(mc -> mc.keyboardHandler.setClipboard("emerald"));
		cmd(ctx, 9, 'f');
		cmd(ctx, 25, 'v');
		String pasted = text(ctx);
		ok("emerald".equals(pasted), "Command+V pastes into the bar (text='" + pasted + "')");
		reset(ctx);
		closeScreen(ctx);
	}

	private void lateSyncScenario(ClientGameTestContext ctx, TestServerContext srv) {
		tag = "multiplayer-sync";
		openKind(ctx, srv, "server menu 3 rows");
		type(ctx, "sword");
		ok(matches(ctx) == 3, "search shows 3 matches");
		// the server puts one more sword into the open menu
		srv.runOnServer(s -> {
			ServerPlayer p = s.getPlayerList().getPlayers().getFirst();
			p.containerMenu.getSlot(10).set(new ItemStack(Items.WOODEN_SWORD));
			p.containerMenu.broadcastChanges();
		});
		ctx.waitTicks(6);
		ok(matches(ctx) == 4, "a sword that the server adds later lights up without retyping (" + matches(ctx) + ")");
		srv.runOnServer(s -> {
			ServerPlayer p = s.getPlayerList().getPlayers().getFirst();
			p.containerMenu.getSlot(10).set(ItemStack.EMPTY);
			p.containerMenu.getSlot(2).set(ItemStack.EMPTY);
			p.containerMenu.broadcastChanges();
		});
		ctx.waitTicks(6);
		ok(matches(ctx) == 2, "removed swords stop matching (" + matches(ctx) + ")");
		// the player's own items change too
		srv.runOnServer(s -> {
			ServerPlayer p = s.getPlayerList().getPlayers().getFirst();
			p.getInventory().setItem(20, new ItemStack(Items.STONE_SWORD));
			p.containerMenu.broadcastChanges();
		});
		ctx.waitTicks(6);
		ok(matches(ctx) == 3, "a sword that arrives in your own inventory lights up too (" + matches(ctx) + ")");
		srv.runOnServer(s -> {
			ServerPlayer p = s.getPlayerList().getPlayers().getFirst();
			p.getInventory().setItem(20, ItemStack.EMPTY);
			p.containerMenu.broadcastChanges();
		});
		ctx.waitTicks(4);
		reset(ctx);

		// menu refresh, the way plugin servers do it: only an "open screen" packet, no close packet
		type(ctx, "sword");
		int before = ctx.computeOnClient(mc -> System.identityHashCode(mc.gui.screen()));
		srv.runOnServer(s -> {
			ServerPlayer p = s.getPlayerList().getPlayers().getFirst();
			p.containerMenu = p.inventoryMenu;
			p.openMenu(custom(3, "\u00a76\u00a7l\u2726 Server Shop \u2726 \u00a77Page 2", true));
		});
		ctx.waitTicks(12);
		int after = ctx.computeOnClient(mc -> System.identityHashCode(mc.gui.screen()));
		ok(before != after && inContainer(ctx), "the server replaced the menu with a fresh screen (page flip)");
		ok("sword".equals(text(ctx)) && matches(ctx) == 3, "the search survives a page flip that only sends an open-screen packet (text='" + text(ctx) + "', " + matches(ctx) + ")");
		// the vanilla way: close packet then open packet
		srv.runOnServer(s -> {
			ServerPlayer p = s.getPlayerList().getPlayers().getFirst();
			p.openMenu(custom(3, "\u00a76\u00a7l\u2726 Server Shop \u2726 \u00a77Page 3", true));
		});
		ctx.waitTicks(12);
		ok("sword".equals(text(ctx)) && matches(ctx) == 3, "the search survives a close+open refresh from the server too (text='" + text(ctx) + "')");
		// another kind of menu: nothing carries over
		srv.runOnServer(s -> {
			ServerPlayer p = s.getPlayerList().getPlayers().getFirst();
			p.containerMenu = p.inventoryMenu;
			p.openMenu(custom(6, "\u00a78\u00a7lAuction House", true));
		});
		ctx.waitTicks(12);
		ok(text(ctx).isEmpty(), "a different kind of menu (6 rows instead of 3) starts with an empty search (text='" + text(ctx) + "')");
		// closing yourself and opening again starts fresh
		reset(ctx);
		openKind(ctx, srv, "server menu 3 rows");
		type(ctx, "sword");
		closeScreen(ctx);
		openKind(ctx, srv, "server menu 3 rows");
		ok(text(ctx).isEmpty(), "closing the menu yourself and opening it again starts with an empty search");
		reset(ctx);
		closeScreen(ctx);
	}

	private void bigScaleScenario(ClientGameTestContext ctx, TestServerContext srv) {
		for (int sc : new int[] {3}) {
			tag = "multiplayer-scale" + sc;
			setScale(ctx, sc);
			openKind(ctx, srv, "server menu 6 rows");
			int[] bar = ctx.computeOnClient(mc -> SearchHooks.barRect());
			boolean inside = bar != null && ctx.computeOnClient(mc -> {
				int[] b = SearchHooks.barRect();
				return b[0] >= 0 && b[1] >= 0 && b[0] + b[2] <= mc.getWindow().getGuiScaledWidth() && b[1] + b[3] <= mc.getWindow().getGuiScaledHeight();
			});
			ok(inside, "GUI scale " + scale + " (window shows " + ctx.computeOnClient(mc -> mc.getWindow().getGuiScaledWidth() + "x" + mc.getWindow().getGuiScaledHeight()) + "): the bar of a 6-row menu is fully on screen " + java.util.Arrays.toString(bar));
			shot(ctx, "bar");
			if (bar != null) {
				clickGui(ctx, bar[0] + bar[2] / 2.0, bar[1] + bar[3] / 2.0, InputConstants.MOUSE_BUTTON_LEFT);
				ok(focused(ctx), "GUI scale " + sc + ": clicking the bar focuses it");
				type(ctx, "diamond");
				ok(matches(ctx) == 4, "GUI scale " + sc + ": typing finds 4 diamond items (" + matches(ctx) + ")");
				shot(ctx, "diamond");
			}
			reset(ctx);
			closeScreen(ctx);
		}
		setScale(ctx, 2);
	}

	private void conflictScenario(ClientGameTestContext ctx, TestServerContext srv) {
		tag = "multiplayer-keys";
		List<String> modIds = ctx.computeOnClient(mc -> FabricLoader.getInstance().getAllMods().stream().map(m -> m.getMetadata().getId()).filter(id -> !id.startsWith("fabric") && !id.startsWith("java") && !id.startsWith("mixin")).sorted().toList());
		results.add("INFO  mods loaded: " + modIds.size() + " " + modIds);
		Map<String, List<String>> byKey = new TreeMap<>();
		ctx.runOnClient(mc -> {
			for (KeyMapping km : mc.options.keyMappings) {
				byKey.computeIfAbsent(km.saveString(), x -> new ArrayList<>()).add(km.getName());
			}
		});
		List<String> clashes = new ArrayList<>();
		for (var e : byKey.entrySet()) {
			if (e.getValue().size() > 1 && e.getValue().stream().anyMatch(n -> n.contains("sort_storm"))) {
				clashes.add(e.getKey() + " = " + e.getValue());
			}
		}
		ok(clashes.isEmpty(), "no other mod's key is on the same key as one of the sorter's keys " + clashes);
		boolean hasBuilder = FabricLoader.getInstance().isModLoaded("glchd_schematic_builder");
		results.add("INFO  GLCHD Schematic Builder loaded: " + hasBuilder + ", Structure 3D Printer loaded: " + FabricLoader.getInstance().isModLoaded("structure_printer"));
		StringBuilder others = new StringBuilder();
		for (var e : byKey.entrySet()) {
			String k = e.getKey();
			if (k.equals("key.keyboard.m") || k.equals("key.keyboard.r") || k.equals("key.keyboard.equal") || k.equals("key.keyboard.f8")) {
				others.append(k).append("=").append(e.getValue()).append("  ");
			}
		}
		results.add("INFO  keys the other mods use that are also letters you type: " + others);
		// type the keys of the Schematic Builder (M, R, =) into a chest search
		openKind(ctx, srv, "chest");
		type(ctx, "mr");
		ok(inContainer(ctx) && "mr".equals(text(ctx)), "typing 'mr' (Schematic Builder's M and R keys) starts a search and does not open its menu (text='" + text(ctx) + "', screen " + ctx.computeOnClient(mc -> mc.gui.screen().getClass().getSimpleName()) + ")");
		type(ctx, "=");
		ok(inContainer(ctx) && "mr=".equals(text(ctx)), "'=' (swap key) types into the focused search (text='" + text(ctx) + "')");
		reset(ctx);
		cmd(ctx, 9, 'f');
		type(ctx, "=mr");
		ok(inContainer(ctx) && "=mr".equals(text(ctx)), "after Command+F, '=mr' types in full (text='" + text(ctx) + "')");
		reset(ctx);
		// the keys of the sorter still work next to the search: Numpad / focuses
		keyTap(ctx, 84, 0x40000054, SDL_NUM);
		ok(focused(ctx), "Numpad / still focuses the bar");
		reset(ctx);
		keyTap(ctx, 85, 0x40000055, SDL_NUM);
		ctx.waitTicks(2);
		ok(inContainer(ctx), "Numpad * inside a container does not break it");
		reset(ctx);
		closeScreen(ctx);
	}

	private void legacyScenario(ClientGameTestContext ctx, TestServerContext srv) {
		tag = "multiplayer-legacy";
		Path dir = FabricLoader.getInstance().getConfigDir();
		Path legacy = dir.resolve("inventory-and-chest-search.json");
		try {
			// 1) the old standalone mod's file says "off" (the sorter switches the old mod off in memory and the old mod may have saved that)
			Files.writeString(legacy, "{\"enabled\":false,\"typeToSearch\":true,\"hideNonMatches\":true,\"dimStrength\":40}");
			boolean[] r1 = ctx.computeOnClient(mc -> {
				SortStormConfig c = SortStormConfig.get();
				c.searchImported = false;
				c.search.enabled = true;
				SortStormConfig.save();
				SortStormConfig.load();
				SearchConfig s = SearchConfig.get();
				return new boolean[] {s.enabled, s.hideNonMatches, s.dimStrength == 40};
			});
			ok(r1[1] && r1[2], "the old mod's other settings are still imported (hide non-matches, dim 40)");
			ok(r1[0], "the old mod's 'enabled=false' is NOT imported: built-in search stays on");
			// 2) a config saved by 1.3.0/1.3.1 that already carries "search off" because of that import is repaired once
			Path cfgFile = dir.resolve("sort-storm.json");
			ctx.runOnClient(mc -> {
				SortStormConfig.get().search.enabled = false;
				SortStormConfig.save();
			});
			String json = Files.readString(cfgFile).replaceAll("\"configVersion\": *5", "\"configVersion\": 4");
			Files.writeString(cfgFile, json);
			boolean repaired = ctx.computeOnClient(mc -> {
				SortStormConfig.load();
				return SearchConfig.get().enabled;
			});
			ok(repaired, "a 1.3.1 config with search off (from the old mod's file) is switched back on once");
			// 3) after that, a deliberate off stays off
			ctx.runOnClient(mc -> {
				SortStormConfig.get().search.enabled = false;
				SortStormConfig.save();
				SortStormConfig.load();
			});
			ok(!ctx.computeOnClient(mc -> SearchConfig.get().enabled), "turning search off yourself afterwards is respected");
			ctx.runOnClient(mc -> {
				SortStormConfig.get().search.enabled = true;
				SortStormConfig.get().search.hideNonMatches = false;
				SortStormConfig.get().search.dimStrength = 65;
				SortStormConfig.save();
			});
		} catch (Exception e) {
			ok(false, "legacy config scenario crashed " + e);
		} finally {
			try {
				Files.deleteIfExists(legacy);
			} catch (Exception ignored) {
			}
		}
		// 4) the old mod is detected as installed: built-in search still works fully
		ctx.runOnClient(mc -> LegacyGuard.forceInstalled = true);
		ctx.waitTicks(25);
		openKind(ctx, srv, "chest");
		type(ctx, "sword");
		ok(ctx.computeOnClient(mc -> LegacyGuard.oldModInstalled()) && "sword".equals(text(ctx)) && matches(ctx) == 3,
			"with the old Inventory and Chest Search jar detected, the built-in search still works (text='" + text(ctx) + "', " + matches(ctx) + ")");
		reset(ctx);
		closeScreen(ctx);
		ctx.runOnClient(mc -> LegacyGuard.forceInstalled = false);
	}

	private void scenarios(ClientGameTestContext ctx, TestServerContext srv) {
		tag = "multiplayer";
		ctx.getInput().resizeWindow(1280, 720);
		setScale(ctx, 2);
		setupWorld(ctx, srv);
		ok(ctx.computeOnClient(mc -> SearchConfig.get().enabled && SearchConfig.get().typeToSearch), "search and start-typing are on in the loaded config");
		String[] kinds = {"chest", "double chest", "barrel", "shulker box", "ender chest", "hopper", "server menu 3 rows", "server menu 6 rows"};
		for (String k : kinds) {
			tag = "multiplayer-" + k.replace(' ', '-');
			kindScenario(ctx, srv, k, k.equals("chest") || k.equals("server menu 6 rows") || k.equals("double chest"));
		}
		macScenario(ctx, srv);
		lateSyncScenario(ctx, srv);
		bigScaleScenario(ctx, srv);
		conflictScenario(ctx, srv);
		legacyScenario(ctx, srv);
	}

	@Override
	public void runTest(ClientGameTestContext ctx) {
		try {
			Files.createDirectories(OUT);
		} catch (Exception e) {
			throw new RuntimeException(e);
		}
		boolean all = FabricLoader.getInstance().isModLoaded("glchd_schematic_builder");
		try {
			try (var server = ctx.worldBuilder().setUseConsistentSettings(true)
				.adjustSettings(s -> s.setGameMode(WorldCreationUiState.SelectedGameMode.SURVIVAL)).createServer()) {
				try (var conn = server.connect()) {
					conn.waitForChunksRender();
					scenarios(ctx, server);
				}
			}
		} catch (Throwable t) {
			ok(false, "test crashed: " + t);
			LOG.error("test crashed", t);
		} finally {
			results.add("");
			results.add(pass + " passed, " + fail + " failed");
			try {
				Files.write(OUT.resolve(all ? "CHEST-SEARCH-RESULTS-allmods.txt" : "CHEST-SEARCH-RESULTS.txt"), results);
			} catch (Exception ignored) {
			}
		}
	}
}
