package dev.glchd.sortstorm.test;

import com.mojang.blaze3d.platform.InputConstants;
import dev.glchd.sortstorm.search.SearchConfig;
import dev.glchd.sortstorm.search.SearchHooks;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;
import net.fabricmc.loader.api.FabricLoader;
import org.lwjgl.sdl.SDLKeyboard;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Drives the search through the REAL input path: KeyboardHandler.keyPress / textInput (what the window's SDL callbacks call),
 * and real mouse presses. It never calls Screen.charTyped / keyPressed directly.
 * Runs on a dedicated (multiplayer) server and on singleplayer, with every mod from the shared Mods folder when the
 * project is built with them (see run notes).
 */
public class InputPathGameTest implements FabricClientGameTest {
	private static final Logger LOG = LoggerFactory.getLogger("SorterInputTest");
	private static final Path OUT = Path.of(System.getProperty("sorter.test.out", "/workspace/port-26.4/test-out/sorter-1.3.2-test"));
	private static final int SCALE = 2;
	private static final BlockPos CHEST = new BlockPos(0, 65, 3);
	private final List<String> results = new ArrayList<>();
	private int pass, fail;
	private String tag = "";
	private int droppedChars = 0;

	private void ok(boolean cond, String what) {
		if (cond) {
			pass++;
		} else {
			fail++;
		}
		results.add((cond ? "PASS  " : "FAIL  ") + "[" + tag + "] " + what);
		LOG.info("[test] {} [{}] {}", cond ? "PASS" : "FAIL", tag, what);
	}

	private void shot(ClientGameTestContext ctx, String name) {
		ctx.runOnClient(mc -> mc.gui.toastManager().clear());
		ctx.waitTicks(2);
		Path p = ctx.takeScreenshot(TestScreenshotOptions.of(tag + "-" + name).disableCounterPrefix().withDestinationDir(OUT).withSize(1280, 720));
		results.add("  shot: " + p);
	}

	// ------------------------------------------------------------------ real input
	private static final int PRESS = 1;
	private static final int RELEASE = 0;
	private static final int SDL_NUM = 0x1000;

	private void rawKey(ClientGameTestContext ctx, int action, int scancode, int keycode, int mods) {
		ctx.runOnClient(mc -> mc.keyboardHandler.keyPress(mc.getWindow().handle(), action, new KeyEvent(scancode, keycode, mods, false)));
	}

	private void realKeyTap(ClientGameTestContext ctx, int scancode, int keycode, int mods) {
		rawKey(ctx, PRESS, scancode, keycode, mods);
		ctx.waitTicks(1);
		rawKey(ctx, RELEASE, scancode, keycode, mods);
	}

	/** One typed letter the way the OS delivers it: key press, text input, key release. */
	private void realTypeChar(ClientGameTestContext ctx, char ch) {
		int sc;
		if (ch >= 'a' && ch <= 'z') {
			sc = 4 + (ch - 'a');
		} else if (ch == ' ') {
			sc = 44;
		} else if (ch >= '1' && ch <= '9') {
			sc = 30 + (ch - '1');
		} else {
			sc = 0;
		}
		rawKey(ctx, PRESS, sc, ch, SDL_NUM);
		// SDL only delivers typed characters while text input is active (vanilla turns it on only for focused text boxes).
		// Mirror that, so a mod that never turns it on gets no characters here, exactly like in the real game.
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

	private void realType(ClientGameTestContext ctx, String s) {
		for (char c : s.toCharArray()) {
			realTypeChar(ctx, c);
		}
		ctx.waitTicks(2);
	}

	private void realClick(ClientGameTestContext ctx, double guiX, double guiY) {
		ctx.getInput().setCursorPos(guiX * SCALE, guiY * SCALE);
		ctx.waitTicks(2);
		String pos = ctx.computeOnClient(mc -> mc.mouseHandler.getScaledXPos(mc.getWindow()) + "," + mc.mouseHandler.getScaledYPos(mc.getWindow())
			+ " bar=" + java.util.Arrays.toString(SearchHooks.barRect()) + " screen=" + mc.gui.screen().getClass().getSimpleName() + " grabbed=" + mc.mouseHandler.isMouseGrabbed());
		results.add("INFO  click at gui " + guiX + "," + guiY + " -> mouse " + pos);
		ctx.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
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

	private void openChest(ClientGameTestContext ctx, TestServerContext srv) {
		srv.runOnServer(s -> {
			ServerPlayer p = s.getPlayerList().getPlayers().getFirst();
			p.openMenu(s.overworld().getBlockState(CHEST).getMenuProvider(s.overworld(), CHEST));
		});
		ctx.waitTicks(10);
		ctx.getInput().setCursorPos(10, 10);
		ctx.waitTicks(1);
	}

	private void scenario(ClientGameTestContext ctx, TestServerContext srv, String label) {
		tag = label;
		ctx.getInput().resizeWindow(1280, 720);
		ctx.runOnClient(mc -> {
			mc.options.guiScale().set(SCALE);
			mc.resizeGui();
		});
		srv.runOnServer(s -> {
			for (int x = -6; x <= 6; x++) {
				for (int z = -6; z <= 8; z++) {
					s.overworld().setBlock(new BlockPos(x, 64, z), Blocks.SMOOTH_STONE.defaultBlockState(), 2);
				}
			}
			s.overworld().setBlock(CHEST, Blocks.CHEST.defaultBlockState(), 2);
			ChestBlockEntity chest = (ChestBlockEntity) s.overworld().getBlockEntity(CHEST);
			chest.clearContent();
			chest.setItem(2, new ItemStack(Items.DIAMOND_SWORD));
			chest.setItem(3, new ItemStack(Items.STONE, 64));
			chest.setItem(4, new ItemStack(Items.DIAMOND, 3));
			chest.setItem(5, new ItemStack(Items.APPLE, 12));
			ServerPlayer p = s.getPlayerList().getPlayers().getFirst();
			p.setGameMode(GameType.SURVIVAL);
			p.teleportTo(0.5, 65, 0.5);
			p.getInventory().clearContent();
			p.getInventory().setItem(0, new ItemStack(Items.NETHERITE_SWORD));
			p.getInventory().setItem(10, new ItemStack(Items.DIAMOND_PICKAXE));
			p.getInventory().setItem(12, new ItemStack(Items.DIAMOND_BLOCK, 4));
			p.inventoryMenu.broadcastChanges();
		});
		ctx.waitTicks(20);
		ok(ctx.computeOnClient(mc -> SearchConfig.get().enabled), "search is enabled in the loaded config");

		// ---- chest: just start typing, straight after opening
		openChest(ctx, srv);
		ok(ctx.computeOnClient(mc -> mc.gui.screen() instanceof AbstractContainerScreen<?>), "chest screen is open");
		ok(ctx.computeOnClient(mc -> SDLKeyboard.SDL_TextInputActive(mc.getWindow().handle())), "chest: SDL text input is switched on while the container is open (otherwise the OS sends no characters)");
		realType(ctx, "sword");
		ok(droppedChars == 0, "no typed character was dropped because SDL text input was off (" + droppedChars + ")");
		ok("sword".equals(text(ctx)), "chest: typing 'sword' with real key+text events starts a search (text='" + text(ctx) + "')");
		ok(matches(ctx) == 2, "chest: 'sword' matches 2 items (" + matches(ctx) + ")");
		shot(ctx, "chest-typed-sword");

		// ---- chest: click on the bar, then type
		reset(ctx);
		int[] bar = ctx.computeOnClient(mc -> SearchHooks.barRect());
		ok(bar != null, "chest: the search bar is drawn");
		if (bar != null) {
			realClick(ctx, bar[0] + bar[2] / 2.0, bar[1] + bar[3] / 2.0);
			ok(focused(ctx), "chest: clicking the bar focuses it");
			realType(ctx, "e");
			ok(ctx.computeOnClient(mc -> mc.gui.screen() instanceof AbstractContainerScreen<?>) && "e".equals(text(ctx)),
				"chest: after clicking the bar, 'e' types (and does not close the chest) (text='" + text(ctx) + "')");
			realType(ctx, "xx");
			shot(ctx, "chest-clicked-bar-typed");
		}

		// ---- chest: Ctrl+F (real Ctrl press, then F with the Ctrl modifier)
		reset(ctx);
		rawKey(ctx, PRESS, 224, 0x400000E0, 0x40);
		ctx.waitTicks(1);
		realKeyTap(ctx, 9, 'f', 0x40);
		rawKey(ctx, RELEASE, 224, 0x400000E0, 0);
		ctx.waitTicks(2);
		ok(focused(ctx), "chest: Ctrl+F focuses the bar");
		realType(ctx, "diamond");
		ok("diamond".equals(text(ctx)) && matches(ctx) == 4, "chest: after Ctrl+F, 'diamond' is typed and finds 4 (text='" + text(ctx) + "', " + matches(ctx) + ")");
		shot(ctx, "chest-ctrl-f-diamond");

		// ---- chest: Numpad /
		reset(ctx);
		realKeyTap(ctx, 84, 0x40000054, SDL_NUM);
		ctx.waitTicks(2);
		ok(focused(ctx), "chest: Numpad / focuses the bar");
		realType(ctx, "apple");
		ok("apple".equals(text(ctx)) && matches(ctx) == 1, "chest: after Numpad /, 'apple' is typed (text='" + text(ctx) + "')");
		reset(ctx);
		closeScreen(ctx);
		ok(!ctx.computeOnClient(mc -> SDLKeyboard.SDL_TextInputActive(mc.getWindow().handle())), "SDL text input is switched off again after the container closes");

		// ---- right click on the bar clears
		openChest(ctx, srv);
		realType(ctx, "apple");
		int[] rbar = ctx.computeOnClient(mc -> SearchHooks.barRect());
		ctx.getInput().setCursorPos((rbar[0] + rbar[2] / 2.0) * SCALE, (rbar[1] + rbar[3] / 2.0) * SCALE);
		ctx.waitTicks(2);
		ctx.getInput().pressMouse(InputConstants.MOUSE_BUTTON_RIGHT);
		ctx.waitTicks(2);
		ok(text(ctx).isEmpty(), "chest: right-clicking the bar clears the search (text='" + text(ctx) + "')");
		reset(ctx);
		closeScreen(ctx);

		// ---- player inventory opened with the real inventory key (E)
		ctx.runOnClient(mc -> mc.gui.setScreen(null));
		ctx.waitTicks(3);
		realKeyTap(ctx, 8, 'e', SDL_NUM);
		ctx.waitTicks(6);
		ok(ctx.computeOnClient(mc -> mc.gui.screen() instanceof InventoryScreen), "inventory opens with the real E key press");
		ctx.getInput().setCursorPos(10, 10);
		ctx.waitTicks(1);
		realType(ctx, "sword");
		ok("sword".equals(text(ctx)) && matches(ctx) == 1, "inventory: typing 'sword' starts a search and finds the netherite sword (text='" + text(ctx) + "', " + matches(ctx) + ")");
		shot(ctx, "inventory-typed-sword");
		reset(ctx);
		bar = ctx.computeOnClient(mc -> SearchHooks.barRect());
		if (bar != null) {
			realClick(ctx, bar[0] + bar[2] / 2.0, bar[1] + bar[3] / 2.0);
			ok(focused(ctx), "inventory: clicking the bar focuses it");
			realType(ctx, "diamond");
			ok("diamond".equals(text(ctx)) && matches(ctx) == 2, "inventory: after clicking the bar, 'diamond' finds the pickaxe and block (text='" + text(ctx) + "', " + matches(ctx) + ")");
			shot(ctx, "inventory-clicked-bar-diamond");
		} else {
			ok(false, "inventory: the search bar is drawn");
		}
		reset(ctx);
		rawKey(ctx, PRESS, 224, 0x400000E0, 0x40);
		ctx.waitTicks(1);
		realKeyTap(ctx, 9, 'f', 0x40);
		rawKey(ctx, RELEASE, 224, 0x400000E0, 0);
		ctx.waitTicks(2);
		ok(focused(ctx), "inventory: Ctrl+F focuses the bar");
		reset(ctx);
		realKeyTap(ctx, 84, 0x40000054, SDL_NUM);
		ctx.waitTicks(2);
		ok(focused(ctx), "inventory: Numpad / focuses the bar");
		reset(ctx);
		closeScreen(ctx);
	}

	@Override
	public void runTest(ClientGameTestContext ctx) {
		try {
			Files.createDirectories(OUT);
		} catch (Exception e) {
			throw new RuntimeException(e);
		}
		try {
			ctx.runOnClient(mc -> LOG.info("[test] loaded mods: {}", FabricLoader.getInstance().getAllMods().stream()
				.filter(m -> !m.getMetadata().getId().startsWith("fabric") && !m.getMetadata().getId().startsWith("java") && !m.getMetadata().getId().startsWith("mixin"))
				.map(m -> m.getMetadata().getId()).toList()));
			results.add("INFO  mods loaded: " + FabricLoader.getInstance().getAllMods().size());
			// 1) dedicated server = real multiplayer connection
			try (var server = ctx.worldBuilder().setUseConsistentSettings(true)
				.adjustSettings(s -> s.setGameMode(WorldCreationUiState.SelectedGameMode.SURVIVAL)).createServer()) {
				try (var conn = server.connect()) {
					conn.waitForChunksRender();
					scenario(ctx, server, "multiplayer");
				}
			}
			// 2) singleplayer
			try (var sp = ctx.worldBuilder().setUseConsistentSettings(true)
				.adjustSettings(s -> s.setGameMode(WorldCreationUiState.SelectedGameMode.SURVIVAL)).create()) {
				sp.getConnection().waitForChunksRender();
				scenario(ctx, sp.getServer(), "singleplayer");
			}
		} catch (Throwable t) {
			ok(false, "test crashed: " + t);
			LOG.error("test crashed", t);
		} finally {
			results.add("");
			results.add(pass + " passed, " + fail + " failed");
			try {
				Files.write(OUT.resolve("INPUT-PATH-RESULTS.txt"), results);
			} catch (Exception ignored) {
			}
		}
	}
}
