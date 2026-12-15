package dev.glchd.autoeat.test;

import dev.glchd.autoeat.AutoEatConfig;
import dev.glchd.autoeat.AutoEatScreen;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.gamerules.GameRules;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Real survival world: the server sets hunger and items, the client mod eats, and the SERVER state is checked. */
public class AutoEatClientGameTest implements FabricClientGameTest {
	private static final Logger LOG = LoggerFactory.getLogger("AutoEatTest");
	private static final Path OUT = Path.of("/workspace/port-26.4/test-out/auto-eat-test");
	private final List<String> results = new ArrayList<>();
	private int pass, fail;

	private void ok(boolean cond, String what) {
		if (cond) {
			pass++;
		} else {
			fail++;
		}
		results.add((cond ? "PASS  " : "FAIL  ") + what);
		LOG.info("[test] {} {}", cond ? "PASS" : "FAIL", what);
	}

	private static ServerPlayer player(MinecraftServer s) {
		return s.getPlayerList().getPlayers().getFirst();
	}

	private static int count(MinecraftServer s, Item item) {
		Inventory inv = player(s).getInventory();
		int n = 0;
		for (int i = 0; i < Inventory.INVENTORY_SIZE; i++) {
			if (inv.getItem(i).is(item)) {
				n += inv.getItem(i).getCount();
			}
		}
		if (inv.getItem(Inventory.SLOT_OFFHAND).is(item)) {
			n += inv.getItem(Inventory.SLOT_OFFHAND).getCount();
		}
		return n;
	}

	private static String where(MinecraftServer s) {
		Inventory inv = player(s).getInventory();
		StringBuilder b = new StringBuilder("sel=" + inv.getSelectedSlot());
		for (int i = 0; i < Inventory.INVENTORY_SIZE; i++) {
			if (!inv.getItem(i).isEmpty()) {
				b.append(' ').append(i).append(':').append(inv.getItem(i).getItem()).append('x').append(inv.getItem(i).getCount());
			}
		}
		return b.toString();
	}

	private void setup(ClientGameTestContext ctx, TestSingleplayerContext sp, int food, float health, Consumer<Inventory> items) {
		setup(ctx, sp, food, health, c -> {
		}, items);
	}

	private void setup(ClientGameTestContext ctx, TestSingleplayerContext sp, int food, float health, Consumer<AutoEatConfig> tweak, Consumer<Inventory> items) {
		ctx.runOnClient(mc -> {
			AutoEatConfig c = new AutoEatConfig();
			c.eatDelayTicks = 0;
			c.pauseCombat = false;
			tweak.accept(c);
			AutoEatConfig.use(c);
		});
		resetWorld(ctx, sp, food, health, items);
	}

	private void resetWorld(ClientGameTestContext ctx, TestSingleplayerContext sp, int food, float health, Consumer<Inventory> items) {
		sp.getServer().runOnServer(s -> {
			ServerPlayer p = player(s);
			p.setGameMode(GameType.SURVIVAL);
			p.removeAllEffects();
			Inventory inv = p.getInventory();
			inv.clearContent();
			inv.setSelectedSlot(0);
			items.accept(inv);
			p.inventoryMenu.broadcastChanges();
			p.setHealth(health);
			p.getFoodData().setFoodLevel(food);
			p.getFoodData().setSaturation(0f);
		});
		ctx.waitTicks(15);
	}

	private void freeze(MinecraftServer s) {
		ServerPlayer p = player(s);
		p.getFoodData().setSaturation(0f);
	}

	@Override
	public void runTest(ClientGameTestContext ctx) {
		try {
			Files.createDirectories(OUT);
		} catch (Exception e) {
			throw new RuntimeException(e);
		}
		try (TestSingleplayerContext sp = ctx.worldBuilder()
			.setUseConsistentSettings(true)
			.adjustSettings(s -> {
				s.setGameMode(WorldCreationUiState.SelectedGameMode.SURVIVAL);
				s.setAllowCommands(true);
			})
			.create()) {
			sp.getConnection().waitForChunksRender();
			ctx.getInput().resizeWindow(1280, 720);
			ctx.runOnClient(mc -> {
				mc.options.guiScale().set(2);
				mc.resizeGui();
			});
			sp.getServer().runOnServer(s -> {
				s.getGameRules().set(GameRules.ADVANCE_TIME, false, s);
				s.getGameRules().set(GameRules.SPAWN_MOBS, false, s);
				s.getGameRules().set(GameRules.ADVANCE_WEATHER, false, s);
				s.getPlayerList().op(player(s).nameAndId());
			});
			ctx.waitTicks(20);
			run(ctx, sp);
		} catch (Throwable t) {
			ok(false, "test crashed: " + t);
			LOG.error("[test] crash", t);
		}
		results.add("");
		results.add("TOTAL: " + pass + " passed, " + fail + " failed");
		for (String r : results) {
			LOG.info("[test] {}", r);
		}
		try {
			Files.writeString(OUT.resolve("RESULTS.txt"), String.join("\n", results) + "\n");
		} catch (Exception e) {
			LOG.warn("write results", e);
		}
	}

	private void run(ClientGameTestContext ctx, TestSingleplayerContext sp) {
		// 1 hotbar food in another slot: eats, slot selection comes back
		setup(ctx, sp, 8, 20f, inv -> {
			inv.setItem(0, new ItemStack(Items.DIAMOND_SWORD));
			inv.setItem(4, new ItemStack(Items.COOKED_BEEF, 3));
		});
		ctx.waitTicks(70);
		int[] r = sp.getServer().computeOnServer(s -> new int[]{player(s).getFoodData().getFoodLevel(), count(s, Items.COOKED_BEEF), player(s).getInventory().getSelectedSlot()});
		ok(r[0] > 8 && r[1] == 2 && r[2] == 0, "1 hotbar food (slot 5): hunger 8 -> " + r[0] + ", beef 3 -> " + r[1] + ", selected slot back to 1 (" + (r[2] + 1) + ")");

		// 2 inventory food: swapped into the held slot, eaten, sword swapped back
		setup(ctx, sp, 8, 20f, inv -> {
			inv.setItem(0, new ItemStack(Items.DIAMOND_SWORD));
			inv.setItem(20, new ItemStack(Items.BREAD, 4));
		});
		ctx.waitTicks(10);
		shotLater(ctx, "hud-eating-from-inventory", true);
		ctx.waitTicks(65);
		String w = sp.getServer().computeOnServer(AutoEatClientGameTest::where);
		int[] r2 = sp.getServer().computeOnServer(s -> new int[]{player(s).getFoodData().getFoodLevel(), count(s, Items.BREAD), player(s).getInventory().getItem(0).is(Items.DIAMOND_SWORD) ? 1 : 0, player(s).getInventory().getItem(20).is(Items.BREAD) ? 1 : 0});
		ok(r2[0] > 8 && r2[1] == 3 && r2[2] == 1 && r2[3] == 1, "2 inventory food: hunger 8 -> " + r2[0] + ", bread 4 -> " + r2[1] + ", sword back in hotbar slot 1 and bread back in its inventory slot (" + w + ")");

		// 2b inventory food, single item, held slot empty: ends with the slot empty again
		setup(ctx, sp, 8, 20f, inv -> inv.setItem(25, new ItemStack(Items.COOKED_BEEF, 1)));
		ctx.waitTicks(75);
		String w2b = sp.getServer().computeOnServer(AutoEatClientGameTest::where);
		int[] r2b = sp.getServer().computeOnServer(s -> new int[]{player(s).getFoodData().getFoodLevel(), count(s, Items.COOKED_BEEF)});
		ok(r2b[0] > 8 && r2b[1] == 0, "2b last inventory item eaten from an empty hand: hunger " + r2b[0] + ", beef " + r2b[1] + " (" + w2b + ")");

		// 3 blocked food is never eaten
		setup(ctx, sp, 4, 20f, inv -> {
			inv.setItem(1, new ItemStack(Items.ROTTEN_FLESH, 5));
			inv.setItem(2, new ItemStack(Items.SPIDER_EYE, 5));
			inv.setItem(12, new ItemStack(Items.GOLDEN_APPLE, 2));
			inv.setItem(13, new ItemStack(Items.PUFFERFISH, 2));
			inv.setItem(14, new ItemStack(Items.CHORUS_FRUIT, 2));
			inv.setItem(15, new ItemStack(Items.SUSPICIOUS_STEW, 2));
		});
		ctx.waitTicks(70);
		int[] r3 = sp.getServer().computeOnServer(s -> new int[]{count(s, Items.ROTTEN_FLESH), count(s, Items.SPIDER_EYE), count(s, Items.GOLDEN_APPLE), count(s, Items.PUFFERFISH), count(s, Items.CHORUS_FRUIT), count(s, Items.SUSPICIOUS_STEW), player(s).getFoodData().getFoodLevel()});
		ok(r3[0] == 5 && r3[1] == 5 && r3[2] == 2 && r3[3] == 2 && r3[4] == 2 && r3[5] == 2, "3 blocked by default: rotten flesh, spider eye, golden apple, pufferfish, chorus fruit and suspicious stew untouched at hunger " + r3[6]);

		// 3b unblocking rotten flesh in the list lets it be eaten
		setup(ctx, sp, 4, 20f, inv -> inv.setItem(1, new ItemStack(Items.ROTTEN_FLESH, 5)));
		ctx.runOnClient(mc -> dev.glchd.autoeat.FoodInfo.setAllowed(new ItemStack(Items.ROTTEN_FLESH), true, AutoEatConfig.get()));
		ctx.waitTicks(70);
		int r3b = sp.getServer().computeOnServer(s -> count(s, Items.ROTTEN_FLESH));
		ok(r3b == 4, "3b rotten flesh allowed in the food list: 5 -> " + r3b);

		// 4 above the threshold: no eating
		setup(ctx, sp, 14, 20f, inv -> inv.setItem(1, new ItemStack(Items.COOKED_BEEF, 3)));
		ctx.waitTicks(60);
		int r4 = sp.getServer().computeOnServer(s -> count(s, Items.COOKED_BEEF));
		ok(r4 == 3, "4 hunger 14 is above the threshold (6 drumsticks = 12): not eaten, beef " + r4);

		// 5 combat pause
		setup(ctx, sp, 20, 20f, c -> {
			c.pauseCombat = true;
			c.combatSeconds = 3;
		}, inv -> inv.setItem(1, new ItemStack(Items.COOKED_BEEF, 3)));
		sp.getServer().runOnServer(s -> {
			player(s).setHealth(14f);
			player(s).getFoodData().setFoodLevel(8);
		});
		ctx.waitTicks(25);
		int c1 = sp.getServer().computeOnServer(s -> count(s, Items.COOKED_BEEF));
		ctx.waitTicks(130);
		int c2 = sp.getServer().computeOnServer(s -> count(s, Items.COOKED_BEEF));
		ok(c1 == 3 && c2 == 2, "5 combat pause: beef " + c1 + " while recently hurt, then " + c2 + " after the 3 s timer");

		// 6 offhand
		setup(ctx, sp, 8, 20f, inv -> {
			inv.setItem(Inventory.SLOT_OFFHAND, new ItemStack(Items.COOKED_BEEF, 3));
			inv.setItem(0, new ItemStack(Items.DIAMOND_SWORD));
			inv.setItem(2, new ItemStack(Items.BREAD, 3));
		});
		ctx.waitTicks(70);
		int[] r6 = sp.getServer().computeOnServer(s -> new int[]{count(s, Items.COOKED_BEEF), count(s, Items.BREAD), player(s).getInventory().getSelectedSlot()});
		ok(r6[0] == 2 && r6[1] == 3 && r6[2] == 0, "6 offhand food used first: beef " + r6[0] + ", hotbar bread untouched " + r6[1] + ", selected slot " + (r6[2] + 1));

		// 7 best vs worst
		setup(ctx, sp, 8, 20f, inv -> {
			inv.setItem(1, new ItemStack(Items.BREAD, 3));
			inv.setItem(2, new ItemStack(Items.COOKED_BEEF, 3));
		});
		ctx.waitTicks(70);
		int[] r7 = sp.getServer().computeOnServer(s -> new int[]{count(s, Items.BREAD), count(s, Items.COOKED_BEEF)});
		ok(r7[1] == 2 && r7[0] == 3, "7a best food: steak chosen over bread (beef " + r7[1] + ", bread " + r7[0] + ")");
		setup(ctx, sp, 8, 20f, c -> c.foodMode = 1, inv -> {
			inv.setItem(1, new ItemStack(Items.BREAD, 3));
			inv.setItem(2, new ItemStack(Items.COOKED_BEEF, 3));
		});
		ctx.waitTicks(70);
		int[] r7b = sp.getServer().computeOnServer(s -> new int[]{count(s, Items.BREAD), count(s, Items.COOKED_BEEF)});
		ok(r7b[0] == 2 && r7b[1] == 3, "7b worst food: bread chosen over steak (bread " + r7b[0] + ", beef " + r7b[1] + ")");

		// 8 golden apple emergency
		setup(ctx, sp, 20, 6f, inv -> inv.setItem(1, new ItemStack(Items.GOLDEN_APPLE, 2)));
		ctx.waitTicks(45);
		int g0 = sp.getServer().computeOnServer(s -> count(s, Items.GOLDEN_APPLE));
		ok(g0 == 2, "8a golden apple emergency off: not eaten at 3 hearts (" + g0 + ")");
		ctx.runOnClient(mc -> {
			AutoEatConfig c = AutoEatConfig.get();
			c.goldenAppleEmergency = true;
			c.goldenAppleHearts = 4;
		});
		ctx.waitTicks(70);
		int g1 = sp.getServer().computeOnServer(s -> count(s, Items.GOLDEN_APPLE));
		ok(g1 == 1, "8b golden apple emergency on: eaten at 3 hearts while at full hunger (" + g1 + ")");

		// 9 health-low trigger above hunger threshold
		setup(ctx, sp, 17, 8f, c -> {
			c.eatWhenHealthLow = true;
			c.lowHealthHearts = 5;
		}, inv -> inv.setItem(1, new ItemStack(Items.APPLE, 3)));
		ctx.waitTicks(70);
		int h1 = sp.getServer().computeOnServer(s -> count(s, Items.APPLE));
		ok(h1 == 2, "9 health-low trigger: ate an apple at 4 hearts and hunger 17 (" + h1 + ")");

		// 10 pause while a screen is open, eats after it closes
		setup(ctx, sp, 20, 20f, c -> c.eatDelayTicks = 30, inv -> inv.setItem(1, new ItemStack(Items.COOKED_BEEF, 3)));
		ctx.runOnClient(mc -> mc.gui.setScreen(new AutoEatScreen(null)));
		sp.getServer().runOnServer(s -> player(s).getFoodData().setFoodLevel(8));
		ctx.waitTicks(45);
		int s1 = sp.getServer().computeOnServer(s -> count(s, Items.COOKED_BEEF));
		ctx.runOnClient(mc -> mc.gui.setScreen(null));
		ctx.waitTicks(110);
		int s2 = sp.getServer().computeOnServer(s -> count(s, Items.COOKED_BEEF));
		ok(s1 == 3 && s2 == 2, "10 paused while a screen is open (" + s1 + "), eats once it closes (" + s2 + ")");

		// 11 disabled switch
		setup(ctx, sp, 8, 20f, c -> c.enabled = false, inv -> inv.setItem(1, new ItemStack(Items.COOKED_BEEF, 3)));
		ctx.waitTicks(60);
		int d1 = sp.getServer().computeOnServer(s -> count(s, Items.COOKED_BEEF));
		ok(d1 == 3, "11 master switch off: nothing eaten (" + d1 + ")");

		// screenshots
		setup(ctx, sp, 20, 20f, inv -> inv.setItem(1, new ItemStack(Items.COOKED_BEEF, 3)));
		ctx.runOnClient(mc -> AutoEatConfig.get().hudMode = 2);
		ctx.waitTicks(5);
		shot(ctx, "hud-always");
		ctx.setScreen(() -> new AutoEatScreen(null));
		ctx.waitTicks(10);
		shot(ctx, "gui-menu-top");
		ctx.runOnClient(mc -> mc.gui.screen().mouseScrolled(300, 200, 0, -40));
		ctx.waitTicks(3);
		shot(ctx, "gui-menu-scrolled");
		ctx.runOnClient(mc -> mc.gui.screen().mouseScrolled(300, 200, 0, -200));
		ctx.waitTicks(3);
		shot(ctx, "gui-menu-food-list");
		ctx.setScreen(() -> null);
	}

	private void shotLater(ClientGameTestContext ctx, String name, boolean hud) {
		if (hud) {
			ctx.runOnClient(mc -> AutoEatConfig.get().hudMode = 1);
		}
		shot(ctx, name);
	}

	private void shot(ClientGameTestContext ctx, String name) {
		Path p = ctx.takeScreenshot(TestScreenshotOptions.of(name).disableCounterPrefix().withDestinationDir(OUT).withSize(1280, 720));
		results.add("  shot: " + p);
	}
}
