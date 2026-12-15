package com.glchd.playeresp.test;

import com.glchd.playeresp.EspConfigScreen;
import com.glchd.playeresp.EspLabels;
import com.glchd.playeresp.PespConfig;
import com.glchd.playeresp.PlayerEspClient.Target;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.clock.ClockTimeMarkers;
import net.minecraft.world.clock.WorldClocks;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Spawns a packed pile of zombies and checks that their ESP tags stack into one "Zombie xN" label. */
public class PlayerEspClientGameTest implements FabricClientGameTest {
	private static final Logger LOG = LoggerFactory.getLogger("PlayerEspTest");
	private static final Path OUT = Path.of("/workspace/port-26.4/test-out/playeresp-test");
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
				try {
					s.clockManager().moveToTimeMarker(s.registryAccess().getOrThrow(WorldClocks.OVERWORLD), ClockTimeMarkers.NOON);
				} catch (Throwable t) {
					LOG.warn("[test] noon: {}", t.toString());
				}
				try {
					s.setWeatherParameters(999999, 0, false, false);
				} catch (Throwable t) {
					LOG.warn("[test] weather: {}", t.toString());
				}
			});
			ctx.waitTicks(5);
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
		sp.getServer().runOnServer(s -> {
			ServerLevel level = s.overworld();
			ServerPlayer p = player(s);
			p.setGameMode(GameType.CREATIVE);
			for (int x = -16; x <= 16; x++) {
				for (int z = -8; z <= 16; z++) {
					level.setBlockAndUpdate(new BlockPos(x, 64, z), Blocks.SMOOTH_STONE.defaultBlockState());
					for (int y = 65; y <= 72; y++) {
						level.setBlockAndUpdate(new BlockPos(x, y, z), Blocks.AIR.defaultBlockState());
					}
				}
			}
			// 3x3x3 glass box around the zombie pile (interior x=-1..1, y=65..67, z=8..10)
			for (int x = -2; x <= 2; x++) {
				for (int y = 64; y <= 68; y++) {
					for (int z = 7; z <= 11; z++) {
						boolean shell = x == -2 || x == 2 || y == 64 || y == 68 || z == 7 || z == 11;
						boolean interior = x >= -1 && x <= 1 && y >= 65 && y <= 67 && z >= 8 && z <= 10;
						if (shell && !interior) {
							level.setBlockAndUpdate(new BlockPos(x, y, z), Blocks.GLASS.defaultBlockState());
						}
					}
				}
			}
			for (int n = 0; n < 30; n++) {
				double x = -1.0 + (n % 6) * 0.4;
				double z = 8.2 + (n / 6) * 0.4;
				spawn(level, EntityTypes.ZOMBIE, x, 65.0, z, 180);
			}
			spawn(level, EntityTypes.COW, -6.2, 65.0, 8.0, 90);
			spawn(level, EntityTypes.COW, -5.8, 65.0, 8.3, 100);
			spawn(level, EntityTypes.COW, -5.9, 65.0, 7.7, 80);
			level.addFreshEntity(new ItemEntity(level, 6.0, 65.2, 8.0, new ItemStack(Items.DIAMOND, 2)));
			level.addFreshEntity(new ItemEntity(level, 6.2, 65.2, 8.2, new ItemStack(Items.DIAMOND, 2)));
			level.addFreshEntity(new ItemEntity(level, 5.8, 65.2, 8.1, new ItemStack(Items.DIAMOND, 1)));
			p.connection.teleport(0.5, 66.0, -3.5, 0.0F, 12.0F);
		});
		ctx.waitTicks(20);
		sp.getConnection().waitForChunksRender();
		ctx.waitTicks(10);

		ctx.runOnClient(mc -> {
			PespConfig c = PespConfig.get();
			c.enabled = true;
			c.hud = false;
			c.players = false;
			c.items = true;
			c.itemLabels = true;
			c.mobLabels = true;
			c.playerLabels = false;
			c.mobTracers = false;
			c.itemTracers = false;
			c.tagStacking = true;
			c.clusterDistance = 3.0f;
			c.clusterByOverlap = true;
			c.minStackCount = 2;
			c.stackFullName = true;
			c.stackItems = true;
			c.stackPlayers = false;
			c.stackCountOnBox = false;
			c.labelScale = 1.2f;
			c.maxLabels = 200;
			c.radius = 64;
			c.rangeLimitsEntities = false;
			c.pickOnly(null, true);
			PespConfig.save();
		});
		ctx.waitTicks(15);

		int zombies = countClient(ctx, Zombie.class);
		ok(zombies >= 28, "client sees the packed zombies (" + zombies + " of 30)");

		List<String> stacked = titles(ctx);
		int stackedZ = countPrefixed(stacked, "Zombie x");
		int singleZ = exact(stacked, "Zombie");
		int stackedCount = parseCount(stacked, "Zombie x");
		ok(stackedZ == 1 && stackedCount >= 20 && singleZ == 0,
			"stacked tags: one \"Zombie xN\" with N>=20 (titles=" + stacked + ", N=" + stackedCount + ")");
		boolean cowStacked = countPrefixed(stacked, "Cow x") == 1;
		ok(cowStacked, "three packed cows share one \"Cow x3\" tag (titles=" + stacked + ")");
		boolean itemStacked = stacked.stream().anyMatch(t -> t.startsWith("Diamond x") && t.contains("stacks"));
		ok(itemStacked, "three diamond stacks share one \"Diamond x5 (3 stacks)\" tag (titles=" + stacked + ")");
		shot(ctx, "stacked-tags");

		// same scene, stacking off: a pile of individual tags
		ctx.runOnClient(mc -> {
			PespConfig c = PespConfig.get();
			c.tagStacking = false;
			PespConfig.save();
		});
		ctx.waitTicks(15);
		List<String> unstacked = titles(ctx);
		int unZ = exact(unstacked, "Zombie") + countPrefixed(unstacked, "Zombie x");
		ok(unZ >= 20 && exact(unstacked, "Zombie") >= 15,
			"unstacked tags: many individual \"Zombie\" labels (titles=" + unstacked.size() + " labels, zombies=" + unZ + ")");
		ok(unstacked.stream().noneMatch(t -> t.startsWith("Zombie x") && t.length() > "Zombie x".length()),
			"unstacked: no combined \"Zombie xN\" tag (titles=" + unstacked + ")");
		shot(ctx, "unstacked-tags");

		// restore stacking and open the settings menu
		ctx.runOnClient(mc -> {
			PespConfig c = PespConfig.get();
			c.tagStacking = true;
			PespConfig.save();
		});
		ctx.setScreen(() -> new EspConfigScreen(null));
		ctx.waitTicks(10);
		shot(ctx, "gui-menu-top");
		boolean jumped = ctx.computeOnClient(mc -> mc.gui.screen() instanceof EspConfigScreen s && s.scrollToSection("TAG STACKING"));
		ok(jumped, "settings menu can scroll to the TAG STACKING section");
		ctx.waitTicks(3);
		shot(ctx, "gui-menu-tag-stacking");
		ctx.setScreen(() -> null);
		ctx.waitTicks(5);

		ok(PespConfig.get().tagStacking, "tag stacking setting stays on after the menu");
	}

	private static void spawn(ServerLevel level, net.minecraft.world.entity.EntityType<?> type, double x, double y, double z, float yaw) {
		Entity e = type.create(level, EntitySpawnReason.COMMAND);
		e.setPos(x, y, z);
		e.setYRot(yaw);
		e.setYHeadRot(yaw);
		if (e instanceof Mob m) {
			m.setNoAi(true);
			m.setPersistenceRequired();
		}
		level.addFreshEntity(e);
	}

	private static int countClient(ClientGameTestContext ctx, Class<?> type) {
		return ctx.computeOnClient(mc -> {
			int n = 0;
			for (Entity e : mc.level.entitiesForRendering()) {
				if (type.isInstance(e) && e.isAlive()) n++;
			}
			return n;
		});
	}

	private static List<String> titles(ClientGameTestContext ctx) {
		return ctx.computeOnClient(mc -> new ArrayList<>(EspLabels.debugTitles));
	}

	private static int exact(List<String> titles, String name) {
		int n = 0;
		for (String t : titles) {
			if (t.equals(name)) n++;
		}
		return n;
	}

	private static int countPrefixed(List<String> titles, String prefix) {
		int n = 0;
		for (String t : titles) {
			if (t.startsWith(prefix)) n++;
		}
		return n;
	}

	private static int parseCount(List<String> titles, String prefix) {
		int best = 0;
		for (String t : titles) {
			if (!t.startsWith(prefix)) continue;
			String rest = t.substring(prefix.length()).trim();
			int end = 0;
			while (end < rest.length() && Character.isDigit(rest.charAt(end))) end++;
			if (end > 0) {
				try {
					best = Math.max(best, Integer.parseInt(rest.substring(0, end)));
				} catch (NumberFormatException ignored) {
				}
			}
		}
		return best;
	}

	private void shot(ClientGameTestContext ctx, String name) {
		Path p = ctx.takeScreenshot(TestScreenshotOptions.of(name).disableCounterPrefix().withDestinationDir(OUT).withSize(1280, 720));
		results.add("  shot: " + p);
	}
}
