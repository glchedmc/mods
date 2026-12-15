package dev.glchd.autoominous.test;

import com.mojang.blaze3d.platform.InputConstants;
import dev.glchd.autoominous.AutoOminousConfig;
import dev.glchd.autoominous.AutoOminousMod;
import dev.glchd.autoominous.AutoOminousScreen;
import dev.glchd.autoominous.Sounds;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.BossEvent;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.gamerules.GameRules;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Real survival world. The server sends real raid boss bars (the exact translatable names a raid uses), the client mod
 * reacts, and the SERVER state (item counts, effects, slots) is checked. The last test uses a real village and a real raid.
 */
public class AutoOminousClientGameTest implements FabricClientGameTest {
	private static final Logger LOG = LoggerFactory.getLogger("AutoOminousTest");
	private static final Path OUT = Path.of("/workspace/port-26.4/test-out/auto-ominous-bottle-test");
	private final List<String> results = new ArrayList<>();
	private int pass, fail;
	private ServerBossEvent fake;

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

	private static int bottles(MinecraftServer s) {
		return count(s, Items.OMINOUS_BOTTLE);
	}

	private static boolean omen(MinecraftServer s) {
		return player(s).hasEffect(MobEffects.BAD_OMEN) || player(s).hasEffect(MobEffects.RAID_OMEN);
	}

	private static String where(MinecraftServer s) {
		Inventory inv = player(s).getInventory();
		StringBuilder b = new StringBuilder("sel=" + inv.getSelectedSlot());
		for (int i = 0; i < Inventory.INVENTORY_SIZE; i++) {
			if (!inv.getItem(i).isEmpty()) {
				b.append(' ').append(i).append(':').append(inv.getItem(i).getItem()).append('x').append(inv.getItem(i).getCount());
			}
		}
		if (!inv.getItem(Inventory.SLOT_OFFHAND).isEmpty()) {
			b.append(" off:").append(inv.getItem(Inventory.SLOT_OFFHAND).getItem()).append('x').append(inv.getItem(Inventory.SLOT_OFFHAND).getCount());
		}
		return b.toString();
	}

	// ----------------------------------------------------------------------------------------- fake raid bars

	private static final Component ACTIVE = Component.translatable("event.minecraft.raid");
	private static final Component VICTORY = Component.translatable("event.minecraft.raid.victory.full");
	private static final Component DEFEAT = Component.translatable("event.minecraft.raid.defeat.full");

	private void barShow(TestSingleplayerContext sp, Component name) {
		sp.getServer().runOnServer(s -> {
			if (fake == null) {
				fake = new ServerBossEvent(UUID.randomUUID(), name, BossEvent.BossBarColor.RED, BossEvent.BossBarOverlay.NOTCHED_10);
			}
			fake.setName(name);
			fake.addPlayer(player(s));
		});
	}

	private void barHide(TestSingleplayerContext sp) {
		sp.getServer().runOnServer(s -> {
			if (fake != null) {
				fake.removeAllPlayers();
				fake = null;
			}
		});
	}

	// ----------------------------------------------------------------------------------------- setup

	private void setup(ClientGameTestContext ctx, TestSingleplayerContext sp, Consumer<AutoOminousConfig> tweak, Consumer<Inventory> items) {
		barHide(sp);
		ctx.waitTicks(6);
		ctx.runOnClient(mc -> {
			mc.gui.setScreen(null);
			AutoOminousConfig c = new AutoOminousConfig();
			tweak.accept(c);
			AutoOminousConfig.use(c);
			AutoOminousMod.resetSession();
			Sounds.playedFinish = 0;
			Sounds.playedWarn = 0;
		});
		sp.getServer().runOnServer(s -> {
			ServerPlayer p = player(s);
			p.setGameMode(GameType.SURVIVAL);
			p.removeAllEffects();
			Inventory inv = p.getInventory();
			inv.clearContent();
			inv.setSelectedSlot(0);
			items.accept(inv);
			p.inventoryMenu.broadcastChanges();
		});
		ctx.waitTicks(12);
	}

	private static ItemStack bottle(int n) {
		return new ItemStack(Items.OMINOUS_BOTTLE, n);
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
		if (Files.exists(Path.of("/tmp/aob-only-real"))) {
			try {
				realRaid(ctx, sp);
			} catch (Throwable t) {
				ok(false, "real raid crashed: " + t);
			}
			return;
		}
		runAll(ctx, sp);
	}

	private void runAll(ClientGameTestContext ctx, TestSingleplayerContext sp) {
		// 0 defaults and the delay slider range
		AutoOminousConfig d = new AutoOminousConfig();
		ok(d.delaySeconds == 10 && d.finishSoundOn && !d.anyEnd && d.hotbarSlot == 9 && !d.drinkOnEnable, "0 defaults: delay 10 s, finish sound on, victory only, hotbar slot 9, drink-on-enable off");
		d.delaySeconds = 999;
		d.sanitize();
		int hi = d.delaySeconds;
		d.delaySeconds = -5;
		d.sanitize();
		ok(hi == 300 && d.delaySeconds == 0, "0b delay clamps to 0..300 s (999 -> " + hi + ", -5 -> " + d.delaySeconds + ")");
		ok(AutoOminousConfig.formatSeconds(0).equals("0s") && AutoOminousConfig.formatSeconds(45).equals("45s")
			&& AutoOminousConfig.formatSeconds(150).equals("2m 30s") && AutoOminousConfig.formatSeconds(300).equals("5m") && AutoOminousConfig.formatSeconds(60).equals("1m"),
			"0c delay display: 0s, 45s, 2m 30s, 5m, 1m");

		// 1 default delay (10 s): does nothing while the raid runs, plays the sound at the end, waits 10 s, then drinks from the hotbar
		setup(ctx, sp, c -> {
		}, inv -> {
			inv.setItem(0, new ItemStack(Items.DIAMOND_SWORD));
			inv.setItem(4, bottle(3));
		});
		barShow(sp, ACTIVE);
		ctx.waitTicks(100);
		int a1 = sp.getServer().computeOnServer(AutoOminousClientGameTest::bottles);
		boolean om1 = sp.getServer().computeOnServer(AutoOminousClientGameTest::omen);
		int snd1 = ctx.computeOnClient(mc -> Sounds.playedFinish);
		String st1 = ctx.computeOnClient(mc -> AutoOminousMod.status());
		shot(ctx, "01-hud-during-raid");
		ok(a1 == 3 && !om1 && snd1 == 0, "1a raid running: no drink (bottles " + a1 + "), no omen, no finish sound yet (" + snd1 + "), status '" + st1 + "'");
		barShow(sp, VICTORY);
		ctx.waitTicks(25);
		int snd2 = ctx.computeOnClient(mc -> Sounds.playedFinish);
		int raids2 = ctx.computeOnClient(mc -> AutoOminousMod.raidsFinished);
		ok(snd2 == 1 && raids2 == 1, "1b raid finished: sound played once (" + snd2 + "), raid count " + raids2);
		ctx.waitTicks(100);
		int a3 = sp.getServer().computeOnServer(AutoOminousClientGameTest::bottles);
		String st3 = ctx.computeOnClient(mc -> AutoOminousMod.status());
		shot(ctx, "02-hud-waiting-delay");
		ok(a3 == 3, "1c 6 s after the end: still waiting (bottles " + a3 + "), status '" + st3 + "'");
		ctx.waitTicks(80);
		int a4 = sp.getServer().computeOnServer(AutoOminousClientGameTest::bottles);
		ok(a4 == 3, "1d 10 s after the end: not yet drunk or only now starting (bottles " + a4 + ")");
		ctx.waitTicks(25);
		sp.getServer().waitFor(s -> bottles(s) < 3 || omen(s), 120);
		ctx.waitTicks(5);
		String w1 = sp.getServer().computeOnServer(AutoOminousClientGameTest::where);
		int[] r1 = sp.getServer().computeOnServer(s -> new int[]{bottles(s), omen(s) ? 1 : 0, player(s).getInventory().getSelectedSlot()});
		shot(ctx, "03-hud-after-drinking");
		ok(r1[0] == 2 && r1[1] == 1 && r1[2] == 0, "1e drank after the 10 s delay: bottles 3 -> " + r1[0] + ", Bad Omen " + (r1[1] == 1) + ", selected slot restored to 1 (" + w1 + ")");
		int msgDrinks = ctx.computeOnClient(mc -> AutoOminousMod.drinks);
		String msg = ctx.computeOnClient(mc -> AutoOminousMod.lastMessage);
		ok(msgDrinks == 1 && msg.startsWith("Drank an ominous bottle"), "1f message for the drink: '" + msg + "'");
		// still a victory bar showing and omen present: must not drink again
		ctx.waitTicks(60);
		int a5 = sp.getServer().computeOnServer(AutoOminousClientGameTest::bottles);
		ok(a5 == 2, "1g does nothing while the omen is active (bottles " + a5 + ")");

		// 2 delay 0: drinks right away, sound still plays
		setup(ctx, sp, c -> c.delaySeconds = 0, inv -> inv.setItem(2, bottle(2)));
		barShow(sp, ACTIVE);
		ctx.waitTicks(20);
		barShow(sp, VICTORY);
		int took = sp.getServer().waitFor(s -> bottles(s) < 2, 200);
		ctx.waitTicks(6);
		int snd = ctx.computeOnClient(mc -> Sounds.playedFinish);
		int[] r2 = sp.getServer().computeOnServer(s -> new int[]{bottles(s), omen(s) ? 1 : 0, player(s).getInventory().getSelectedSlot()});
		ok(r2[0] == 1 && r2[1] == 1 && r2[2] == 0 && took < 100 && snd == 1, "2 delay 0 s: drank within " + took + " ticks (bottles 2 -> " + r2[0] + ", omen " + (r2[1] == 1) + ", slot back to 1, finish sound " + snd + ")");

		// 3 delay 30 s sanity of the middle of the slider: nothing at 5 s, config accepts it
		setup(ctx, sp, c -> c.delaySeconds = 45, inv -> inv.setItem(1, bottle(2)));
		barShow(sp, ACTIVE);
		ctx.waitTicks(10);
		barShow(sp, VICTORY);
		ctx.waitTicks(200);
		int a6 = sp.getServer().computeOnServer(AutoOminousClientGameTest::bottles);
		String st6 = ctx.computeOnClient(mc -> AutoOminousMod.status());
		ok(a6 == 2 && st6.startsWith("Drinking in "), "3 delay 45 s: still waiting after 10 s (bottles " + a6 + "), status '" + st6 + "'");

		// 4 omen active: waits; drinks when it is gone
		setup(ctx, sp, c -> c.delaySeconds = 0, inv -> inv.setItem(3, bottle(2)));
		sp.getServer().runOnServer(s -> player(s).addEffect(new MobEffectInstance(MobEffects.BAD_OMEN, 6000, 0)));
		barShow(sp, ACTIVE);
		ctx.waitTicks(10);
		barShow(sp, VICTORY);
		ctx.waitTicks(90);
		int b1 = sp.getServer().computeOnServer(AutoOminousClientGameTest::bottles);
		String stb = ctx.computeOnClient(mc -> AutoOminousMod.status());
		sp.getServer().runOnServer(s -> player(s).removeAllEffects());
		sp.getServer().waitFor(s -> bottles(s) < 2, 200);
		ctx.waitTicks(3);
		int b2 = sp.getServer().computeOnServer(AutoOminousClientGameTest::bottles);
		ok(b1 == 2 && b2 == 1, "4 Bad Omen active: waited (bottles " + b1 + ", status '" + stb + "'), drank once it was gone (" + b2 + ")");

		// 5 new raid starts during the wait: the pending drink is cancelled
		setup(ctx, sp, c -> c.delaySeconds = 6, inv -> inv.setItem(3, bottle(2)));
		barShow(sp, ACTIVE);
		ctx.waitTicks(10);
		barShow(sp, VICTORY);
		ctx.waitTicks(30);
		barShow(sp, ACTIVE);
		ctx.waitTicks(200);
		int c1 = sp.getServer().computeOnServer(AutoOminousClientGameTest::bottles);
		ok(c1 == 2, "5 a raid bar is active again during the wait: no drink (bottles " + c1 + ")");

		// 6 swap from the main inventory into hotbar slot 9, then everything goes back
		setup(ctx, sp, c -> c.delaySeconds = 0, inv -> {
			inv.setItem(0, new ItemStack(Items.DIAMOND_SWORD));
			inv.setItem(8, new ItemStack(Items.DIRT, 20));
			inv.setItem(20, bottle(3));
		});
		barShow(sp, ACTIVE);
		ctx.waitTicks(10);
		barShow(sp, VICTORY);
		ctx.waitTicks(8);
		shot(ctx, "04-hud-drinking-from-inventory");
		sp.getServer().waitFor(s -> bottles(s) < 3, 200);
		ctx.waitTicks(6);
		String w6 = sp.getServer().computeOnServer(AutoOminousClientGameTest::where);
		int[] r6 = sp.getServer().computeOnServer(s -> {
			Inventory inv = player(s).getInventory();
			return new int[]{bottles(s), omen(s) ? 1 : 0, inv.getSelectedSlot(), inv.getItem(0).is(Items.DIAMOND_SWORD) ? 1 : 0,
				inv.getItem(8).is(Items.DIRT) && inv.getItem(8).getCount() == 20 ? 1 : 0, inv.getItem(20).is(Items.OMINOUS_BOTTLE) && inv.getItem(20).getCount() == 2 ? 1 : 0};
		});
		ok(r6[0] == 2 && r6[1] == 1 && r6[2] == 0 && r6[3] == 1 && r6[4] == 1 && r6[5] == 1, "6 inventory bottle: drank (3 -> " + r6[0] + "), omen " + (r6[1] == 1) + ", slot 1 reselected, sword/dirt/bottles back where they were (" + w6 + ")");

		// 6b configurable hotbar slot: slot 3
		setup(ctx, sp, c -> {
			c.delaySeconds = 0;
			c.hotbarSlot = 3;
		}, inv -> {
			inv.setItem(2, new ItemStack(Items.COBBLESTONE, 5));
			inv.setItem(8, new ItemStack(Items.DIRT, 20));
			inv.setItem(30, bottle(1));
		});
		barShow(sp, ACTIVE);
		ctx.waitTicks(10);
		barShow(sp, VICTORY);
		sp.getServer().waitFor(s -> bottles(s) < 1, 200);
		ctx.waitTicks(6);
		String w6b = sp.getServer().computeOnServer(AutoOminousClientGameTest::where);
		int[] r6b = sp.getServer().computeOnServer(s -> new int[]{bottles(s), omen(s) ? 1 : 0, player(s).getInventory().getItem(2).is(Items.COBBLESTONE) ? 1 : 0, player(s).getInventory().getItem(8).is(Items.DIRT) ? 1 : 0});
		ok(r6b[0] == 0 && r6b[1] == 1 && r6b[2] == 1 && r6b[3] == 1, "6b hotbar slot set to 3: last bottle drunk via slot 3, cobblestone returned (" + w6b + ")");

		// 7 offhand bottle
		setup(ctx, sp, c -> c.delaySeconds = 0, inv -> {
			inv.setItem(0, new ItemStack(Items.DIAMOND_SWORD));
			inv.setItem(Inventory.SLOT_OFFHAND, bottle(2));
		});
		barShow(sp, ACTIVE);
		ctx.waitTicks(10);
		barShow(sp, VICTORY);
		sp.getServer().waitFor(s -> bottles(s) < 2, 200);
		ctx.waitTicks(3);
		int[] r7 = sp.getServer().computeOnServer(s -> new int[]{bottles(s), omen(s) ? 1 : 0, player(s).getInventory().getSelectedSlot()});
		ok(r7[0] == 1 && r7[1] == 1 && r7[2] == 0, "7 offhand bottle drunk without touching the hotbar (bottles " + r7[0] + ")");

		// 8 out of bottles: stops, warns, plays the warning sound (not the finish sound again)
		setup(ctx, sp, c -> c.delaySeconds = 0, inv -> inv.setItem(0, new ItemStack(Items.DIAMOND_SWORD)));
		barShow(sp, ACTIVE);
		ctx.waitTicks(10);
		barShow(sp, VICTORY);
		ctx.waitTicks(40);
		boolean oob = ctx.computeOnClient(mc -> AutoOminousMod.outOfBottles);
		int warn = ctx.computeOnClient(mc -> Sounds.playedWarn);
		int fin = ctx.computeOnClient(mc -> Sounds.playedFinish);
		String m8 = ctx.computeOnClient(mc -> AutoOminousMod.lastMessage);
		String s8 = ctx.computeOnClient(mc -> AutoOminousMod.status());
		shot(ctx, "05-hud-out-of-bottles");
		ctx.waitTicks(60);
		int warn2 = ctx.computeOnClient(mc -> Sounds.playedWarn);
		boolean om8 = sp.getServer().computeOnServer(AutoOminousClientGameTest::omen);
		ok(oob && warn == 1 && warn2 == 1 && fin == 1 && !om8 && m8.startsWith("Out of ominous bottles"), "8 out of bottles: stopped (status '" + s8 + "'), warning sound " + warn + " (still " + warn2 + " later), finish sound " + fin + ", message '" + m8 + "'");

		// 8b warning sound off
		setup(ctx, sp, c -> {
			c.delaySeconds = 0;
			c.warnSoundOn = false;
		}, inv -> inv.setItem(0, new ItemStack(Items.DIAMOND_SWORD)));
		barShow(sp, ACTIVE);
		ctx.waitTicks(10);
		barShow(sp, VICTORY);
		ctx.waitTicks(40);
		int warnOff = ctx.computeOnClient(mc -> Sounds.playedWarn);
		boolean oob2 = ctx.computeOnClient(mc -> AutoOminousMod.outOfBottles);
		ok(oob2 && warnOff == 0, "8b warning sound switched off: stopped quietly (warn sounds " + warnOff + ")");

		// 9 finish sound can be switched off
		setup(ctx, sp, c -> {
			c.delaySeconds = 0;
			c.finishSoundOn = false;
		}, inv -> inv.setItem(1, bottle(2)));
		barShow(sp, ACTIVE);
		ctx.waitTicks(10);
		barShow(sp, VICTORY);
		sp.getServer().waitFor(s -> bottles(s) < 2, 200);
		int sf = ctx.computeOnClient(mc -> Sounds.playedFinish);
		ok(sf == 0 && sp.getServer().computeOnServer(AutoOminousClientGameTest::bottles) == 1, "9 finish sound toggled off: no sound (" + sf + "), still drinks");

		// 10 defeat: victory-only mode plays the finish sound but does not drink; any-end mode drinks
		setup(ctx, sp, c -> c.delaySeconds = 0, inv -> inv.setItem(1, bottle(2)));
		barShow(sp, ACTIVE);
		ctx.waitTicks(10);
		barShow(sp, DEFEAT);
		ctx.waitTicks(80);
		int e1 = sp.getServer().computeOnServer(AutoOminousClientGameTest::bottles);
		int sd = ctx.computeOnClient(mc -> Sounds.playedFinish);
		ok(e1 == 2 && sd == 1, "10a defeat, victory-only: finish sound " + sd + ", no drink (bottles " + e1 + ")");
		setup(ctx, sp, c -> {
			c.delaySeconds = 0;
			c.anyEnd = true;
		}, inv -> inv.setItem(1, bottle(2)));
		barShow(sp, ACTIVE);
		ctx.waitTicks(10);
		barShow(sp, DEFEAT);
		sp.getServer().waitFor(s -> bottles(s) < 2, 200);
		ok(sp.getServer().computeOnServer(AutoOminousClientGameTest::bottles) == 1, "10b defeat, any-end mode: drinks");

		// 11 bar removed after being present
		setup(ctx, sp, c -> c.delaySeconds = 0, inv -> inv.setItem(1, bottle(2)));
		barShow(sp, ACTIVE);
		ctx.waitTicks(10);
		barHide(sp);
		ctx.waitTicks(80);
		ok(sp.getServer().computeOnServer(AutoOminousClientGameTest::bottles) == 2, "11a bar vanishes, victory-only: no drink");
		setup(ctx, sp, c -> {
			c.delaySeconds = 0;
			c.anyEnd = true;
		}, inv -> inv.setItem(1, bottle(2)));
		barShow(sp, ACTIVE);
		ctx.waitTicks(10);
		barHide(sp);
		sp.getServer().waitFor(s -> bottles(s) < 2, 200);
		ok(sp.getServer().computeOnServer(AutoOminousClientGameTest::bottles) == 1, "11b bar vanishes, any-end mode: drinks");

		// 12 screen open: waits, drinks once it closes
		setup(ctx, sp, c -> c.delaySeconds = 0, inv -> inv.setItem(1, bottle(2)));
		barShow(sp, ACTIVE);
		ctx.waitTicks(10);
		ctx.runOnClient(mc -> mc.gui.setScreen(new AutoOminousScreen(null)));
		barShow(sp, VICTORY);
		ctx.waitTicks(60);
		int g1 = sp.getServer().computeOnServer(AutoOminousClientGameTest::bottles);
		ctx.runOnClient(mc -> mc.gui.setScreen(null));
		sp.getServer().waitFor(s -> bottles(s) < 2, 200);
		int g2 = sp.getServer().computeOnServer(AutoOminousClientGameTest::bottles);
		ok(g1 == 2 && g2 == 1, "12 screen open: no drink (" + g1 + "), drinks after it closes (" + g2 + ")");

		// 13 master switch off: nothing happens; the hub methods flip the same field
		setup(ctx, sp, c -> {
			c.delaySeconds = 0;
			c.enabled = false;
		}, inv -> inv.setItem(1, bottle(2)));
		barShow(sp, ACTIVE);
		ctx.waitTicks(10);
		barShow(sp, VICTORY);
		ctx.waitTicks(80);
		int h1 = sp.getServer().computeOnServer(AutoOminousClientGameTest::bottles);
		int snd13 = ctx.computeOnClient(mc -> Sounds.playedFinish);
		ok(h1 == 2 && snd13 == 0, "13a master switch off: no drink (" + h1 + "), no sound (" + snd13 + ")");
		ctx.runOnClient(mc -> dev.glchd.autoominous.HubControl.setEnabled(true));
		boolean hubOn = ctx.computeOnClient(mc -> dev.glchd.autoominous.HubControl.isEnabled() && AutoOminousConfig.get().enabled);
		ok(hubOn, "13b Mod Hub control: setEnabled(true) flips the same master switch");

		// 14 drink on enable
		setup(ctx, sp, c -> {
			c.enabled = false;
			c.drinkOnEnable = true;
		}, inv -> inv.setItem(1, bottle(2)));
		ctx.waitTicks(10);
		ctx.runOnClient(mc -> AutoOminousConfig.get().enabled = true);
		sp.getServer().waitFor(s -> bottles(s) < 2, 200);
		ok(sp.getServer().computeOnServer(AutoOminousClientGameTest::bottles) == 1 && sp.getServer().computeOnServer(AutoOminousClientGameTest::omen), "14a drink-on-enable: kicked off the first raid when switched on");
		setup(ctx, sp, c -> {
			c.enabled = false;
			c.drinkOnEnable = true;
		}, inv -> inv.setItem(1, bottle(2)));
		sp.getServer().runOnServer(s -> player(s).addEffect(new MobEffectInstance(MobEffects.RAID_OMEN, 6000, 0)));
		ctx.waitTicks(10);
		ctx.runOnClient(mc -> AutoOminousConfig.get().enabled = true);
		ctx.waitTicks(100);
		ok(sp.getServer().computeOnServer(AutoOminousClientGameTest::bottles) == 2, "14b drink-on-enable: does nothing while an omen is already active");
		setup(ctx, sp, c -> {
			c.enabled = false;
			c.drinkOnEnable = true;
		}, inv -> inv.setItem(1, bottle(2)));
		barShow(sp, ACTIVE);
		ctx.waitTicks(10);
		ctx.runOnClient(mc -> AutoOminousConfig.get().enabled = true);
		ctx.waitTicks(100);
		ok(sp.getServer().computeOnServer(AutoOminousClientGameTest::bottles) == 2, "14c drink-on-enable: does nothing while a raid bar is active");
		setup(ctx, sp, c -> c.enabled = true, inv -> inv.setItem(1, bottle(2)));
		ctx.waitTicks(100);
		ok(sp.getServer().computeOnServer(AutoOminousClientGameTest::bottles) == 2, "14d drink-on-enable off (default): enabling does nothing by itself");

		// 15 keys and menu
		setup(ctx, sp, c -> c.enabled = true, inv -> {
		});
		ctx.getInput().pressKey(AutoOminousMod.TOGGLE);
		ctx.waitTicks(3);
		boolean off15 = !ctx.computeOnClient(mc -> AutoOminousConfig.get().enabled);
		ctx.getInput().pressKey(AutoOminousMod.TOGGLE);
		ctx.waitTicks(3);
		boolean on15 = ctx.computeOnClient(mc -> AutoOminousConfig.get().enabled);
		ok(off15 && on15, "15a toggle key '-' flips the master switch off and on");
		ctx.getInput().pressKey(AutoOminousMod.OPEN_MENU);
		ctx.waitTicks(5);
		boolean menu = ctx.computeOnClient(mc -> mc.gui.screen() instanceof AutoOminousScreen);
		ok(menu, "15b settings key (Pause) opens the menu");
		ctx.runOnClient(mc -> mc.gui.setScreen(null));
		ctx.waitTicks(3);

		// 16 menu screenshots
		ctx.runOnClient(mc -> AutoOminousConfig.get().delaySeconds = 150);
		ctx.setScreen(() -> new AutoOminousScreen(null));
		ctx.waitTicks(10);
		shot(ctx, "06-menu-top");
		ctx.runOnClient(mc -> mc.gui.screen().mouseScrolled(300, 200, 0, -40));
		ctx.waitTicks(3);
		shot(ctx, "07-menu-sounds");
		ctx.runOnClient(mc -> mc.gui.screen().mouseScrolled(300, 200, 0, -200));
		ctx.waitTicks(3);
		shot(ctx, "08-menu-bottom");
		ctx.setScreen(() -> null);
		ctx.waitTicks(3);

		// 17 real village and a real raid: drink -> Raid Omen -> raid -> victory -> sound -> delay -> drink again -> new raid
		try {
			realRaid(ctx, sp);
		} catch (Throwable t) {
			ok(false, "17 real raid test crashed: " + t);
			LOG.error("[test] real raid", t);
		}
	}

	private void realRaid(ClientGameTestContext ctx, TestSingleplayerContext sp) {
		setup(ctx, sp, c -> {
			c.delaySeconds = 4;
			c.drinkOnEnable = false;
		}, inv -> {
			inv.setItem(0, new ItemStack(Items.DIAMOND_SWORD));
			inv.setItem(20, bottle(4));
		});
		sp.getServer().runOnServer(s -> {
			s.getGameRules().set(GameRules.SPAWN_MOBS, true, s);
			player(s).getAbilities().invulnerable = true;
			player(s).teleportTo(0.5, 100, 0.5);
		});
		ctx.waitTicks(40);
		sp.getServer().runCommand("place structure minecraft:village_plains 0 70 0");
		ctx.waitTicks(100);
		boolean[] village = new boolean[1];
		int[] pos = new int[3];
		for (int i = 0; i < 20 && !village[0]; i++) {
			sp.getServer().runOnServer(s -> {
				ServerPlayer p = player(s);
				var level = p.level();
				var poi = level.getPoiManager().getInRange(e -> e.is(net.minecraft.tags.PoiTypeTags.VILLAGE), p.blockPosition(), 128, net.minecraft.world.entity.ai.village.poi.PoiManager.Occupancy.ANY).findFirst();
				if (poi.isPresent()) {
					var bp = poi.get().getPos();
					p.teleportTo(bp.getX() + 0.5, bp.getY() + 1, bp.getZ() + 0.5);
					// villagers would claim these beds and job sites; claim them here so the village counts as lived in
					for (int k = 0; k < 40; k++) {
						if (level.getPoiManager().take(e -> e.is(net.minecraft.tags.PoiTypeTags.VILLAGE), (h, q) -> true, bp, 64).isEmpty()) {
							break;
						}
					}
					village[0] = true;
					pos[0] = bp.getX();
					pos[1] = bp.getY();
					pos[2] = bp.getZ();
				}
			});
			ctx.waitTicks(20);
		}
		ctx.waitTicks(40);
		boolean inVillage = sp.getServer().computeOnServer(s -> player(s).level().isVillage(player(s).blockPosition()));
		ok(inVillage, "17a test village placed, player stands in it at " + pos[0] + " " + pos[1] + " " + pos[2] + " (poiVillage=" + village[0] + ")");
		if (!inVillage) {
			return;
		}
		// kick the first raid off with the mod itself (drink on enable)
		ctx.runOnClient(mc -> {
			AutoOminousConfig.get().drinkOnEnable = true;
			AutoOminousConfig.get().enabled = false;
		});
		ctx.waitTicks(5);
		ctx.runOnClient(mc -> AutoOminousConfig.get().enabled = true);
		boolean omenSeen = sp.getServer().waitFor(s -> player(s).hasEffect(MobEffects.RAID_OMEN), 300) < 300;
		int bl = sp.getServer().computeOnServer(AutoOminousClientGameTest::bottles);
		ok(omenSeen && bl == 3, "17b drank in the village: Raid Omen appeared, bottles 4 -> " + bl);
		shot(ctx, "09-raid-omen-after-drink");
		// the raid starts when the omen runs out (30 s)
		int waited = ctx.waitFor(mc -> AutoOminousMod.bar == AutoOminousMod.Bar.ACTIVE, 1500);
		boolean active = ctx.computeOnClient(mc -> AutoOminousMod.bar == AutoOminousMod.Bar.ACTIVE);
		ok(active, "17c a real raid started and the raid bar showed up (after " + waited + " ticks)");
		shot(ctx, "10-hud-real-raid-running");
		int bDuring = sp.getServer().computeOnServer(AutoOminousClientGameTest::bottles);
		// keep killing raiders until the raid is won
		boolean won = false;
		for (int i = 0; i < 200 && !won; i++) {
			sp.getServer().runCommand("kill @e[type=#minecraft:raiders]");
			ctx.waitTicks(20);
			won = ctx.computeOnClient(mc -> AutoOminousMod.bar == AutoOminousMod.Bar.VICTORY || AutoOminousMod.raidsFinished > 0);
		}
		int fin = ctx.computeOnClient(mc -> Sounds.playedFinish);
		int bAtWin = sp.getServer().computeOnServer(AutoOminousClientGameTest::bottles);
		ok(won && fin >= 1 && bDuring == 3, "17d raiders killed, real Victory bar seen, finish sound " + fin + ", no drink while the raid ran (bottles " + bDuring + ")");
		shot(ctx, "11-hud-real-victory-waiting");
		// after the 4 s delay it drinks the next bottle and a new Raid Omen starts
		int took = sp.getServer().waitFor(s -> bottles(s) < 3, 400);
		boolean omen2 = sp.getServer().waitFor(s -> player(s).hasEffect(MobEffects.RAID_OMEN), 200) < 200;
		int b2 = sp.getServer().computeOnServer(AutoOminousClientGameTest::bottles);
		ok(b2 == 2 && omen2, "17e after the raid: drank the next bottle after the delay (" + took + " ticks), new Raid Omen " + omen2 + ", bottles " + bAtWin + " -> " + b2);
		shot(ctx, "12-second-raid-omen");
		int waited2 = ctx.waitFor(mc -> AutoOminousMod.bar == AutoOminousMod.Bar.ACTIVE, 1500);
		boolean active2 = ctx.computeOnClient(mc -> AutoOminousMod.bar == AutoOminousMod.Bar.ACTIVE);
		ok(active2, "17f a second real raid began (after " + waited2 + " ticks): the loop works");
	}

	private void shot(ClientGameTestContext ctx, String name) {
		Path p = ctx.takeScreenshot(TestScreenshotOptions.of(name).disableCounterPrefix().withDestinationDir(OUT).withSize(1280, 720));
		results.add("  shot: " + p);
	}
}
