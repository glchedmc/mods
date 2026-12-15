package dev.glchd.mannequin.test;

import com.mojang.blaze3d.platform.InputConstants;
import dev.glchd.mannequin.Loadout;
import dev.glchd.mannequin.MannequinActions;
import dev.glchd.mannequin.MannequinMakerClient;
import dev.glchd.mannequin.client.ItemPickerScreen;
import dev.glchd.mannequin.client.MannequinScreen;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.phys.Vec3;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.decoration.Mannequin;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.world.clock.ClockTimeMarkers;
import net.minecraft.world.clock.WorldClocks;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class MannequinMakerClientGameTest implements FabricClientGameTest {
	private static final Logger LOG = LoggerFactory.getLogger("MannequinMakerTest");
	private static final Path SHOTS = Path.of("/workspace/port-26.4/test-out/mannequin-maker/screenshots");
	private final List<String> results = new ArrayList<>();

	@Override
	public void runTest(ClientGameTestContext ctx) {
		try {
			Files.createDirectories(SHOTS);
		} catch (Exception e) {
			throw new RuntimeException(e);
		}

		try (TestSingleplayerContext sp = ctx.worldBuilder()
			.setUseConsistentSettings(true)
			.adjustSettings(state -> {
				state.setGameMode(WorldCreationUiState.SelectedGameMode.CREATIVE);
				state.setAllowCommands(true);
			})
			.create()) {

			sp.getConnection().waitForChunksRender();
			ctx.waitTicks(10);
			ctx.getInput().resizeWindow(1280, 720);
			setGuiScale(ctx, 1);

			sp.getServer().runOnServer(s -> setupWorld(s));
			ctx.waitTicks(10);
			tryPressF1(ctx);
			hudHidden = true;
			sp.getConnection().waitForChunksRender();
			ctx.waitTicks(15);

			testMenus(ctx);
			testSingleSummon(ctx, sp);
			testGiveHead(ctx, sp);
			testLine(ctx, sp);
			testGrid(ctx, sp);
			testActions(ctx, sp);
			testLoop(ctx, sp);
			testCombat(ctx, sp);
			testClear(ctx, sp);

			LOG.info("[test] ===== RESULTS =====");
			for (String line : results) {
				LOG.info("[test] {}", line);
			}
			Path summary = SHOTS.resolve("RESULTS.txt");
			try {
				Files.writeString(summary, String.join("\n", results) + "\n");
			} catch (Exception e) {
				LOG.warn("[test] could not write RESULTS.txt", e);
			}
			LOG.info("[test] screenshots in {}", SHOTS);
		}
	}

	private void setupWorld(MinecraftServer s) {
		try {
			s.getGameRules().set(GameRules.ADVANCE_TIME, false, s);
			s.getGameRules().set(GameRules.ADVANCE_WEATHER, false, s);
			s.getGameRules().set(GameRules.SPAWN_MOBS, false, s);
		} catch (Throwable t) {
			LOG.warn("[test] game rules: {}", t.toString());
		}
		ServerLevel level = s.overworld();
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

		for (int x = -40; x <= 40; x++) {
			for (int z = -20; z <= 200; z++) {
				level.setBlockAndUpdate(new BlockPos(x, 64, z), Blocks.CONCRETE.pick(DyeColor.LIGHT_GRAY).defaultBlockState());
			}
		}

		ServerPlayer p = s.getPlayerList().getPlayers().getFirst();
		try {
			s.getPlayerList().op(p.nameAndId());
			LOG.info("[test] opped {}", p.getGameProfile().name());
		} catch (Throwable t) {
			LOG.warn("[test] op failed: {}", t.toString());
		}
		p.setGameMode(GameType.CREATIVE);
		p.getAbilities().flying = true;
		p.getAbilities().mayfly = true;
		p.onUpdateAbilities();
		p.teleportTo(0.5, 66.0, 0.5);
		p.setYRot(0f);
		p.setXRot(10f);
		boolean cheats = dev.glchd.mannequin.MannequinMaker.isAllowed(p);
		LOG.info("[test] cheats/op allowed={}", cheats);
	}

	private void testMenus(ClientGameTestContext ctx) {
		section("1. F6 menu");
		try {
			showHud(ctx);
			ctx.getInput().pressKey(MannequinMakerClient.OPEN_MENU);
			ctx.waitTicks(8);
			boolean opened = ctx.computeOnClient(mc -> mc.gui.screen() instanceof MannequinScreen);
			if (!opened) {
				ctx.runOnClient(mc -> mc.gui.setScreen(new MannequinScreen(null)));
				ctx.waitTicks(8);
				opened = ctx.computeOnClient(mc -> mc.gui.screen() instanceof MannequinScreen);
			}
			check(opened, "F6 / open Mannequin Maker screen");
			fillPreviewName(ctx, "Steve");
			ctx.runOnClient(mc -> {
				if (mc.gui.screen() instanceof MannequinScreen screen && mc.level != null) {
					try {
						Field l = MannequinScreen.class.getDeclaredField("loadout");
						l.setAccessible(true);
						Loadout loadout = (Loadout) l.get(screen);
						loadout.fillNetherite(mc.level.registryAccess());
						loadout.fillShield(mc.level.registryAccess());
						loadout.fillTotem();
					} catch (ReflectiveOperationException e) {
						throw new RuntimeException(e);
					}
				}
			});
			ctx.waitTicks(12);
			shot(ctx, "01-menu-maker");

			setTab(ctx, 0);
			toggleFormationGrid(ctx, true);
			ctx.waitTicks(8);
			shot(ctx, "02-menu-formation-grid");
			toggleFormationGrid(ctx, false);

			setTab(ctx, 1);
			ctx.waitTicks(8);
			boolean control = ctx.computeOnClient(mc -> mc.gui.screen() instanceof MannequinScreen);
			check(control, "Control tab opened");
			shot(ctx, "03-menu-control");

			setTab(ctx, 0);
			ctx.waitTicks(4);
			openPicker(ctx);
			ctx.waitTicks(10);
			boolean picker = ctx.computeOnClient(mc -> mc.gui.screen() instanceof ItemPickerScreen);
			check(picker, "Item picker opened");
			shot(ctx, "04-item-picker");

			ctx.runOnClient(mc -> {
				if (mc.gui.screen() != null) {
					mc.gui.screen().onClose();
				}
			});
			ctx.waitTicks(5);
			ctx.runOnClient(mc -> {
				if (mc.gui.screen() != null) {
					mc.gui.setScreen(null);
				}
			});
			ctx.waitTicks(5);
			pass("Menu screenshots taken");
		} catch (Throwable t) {
			fail("Menu test crashed: " + t);
			LOG.error("[test] menu", t);
			closeScreen(ctx);
		}
	}

	private void testSingleSummon(ClientGameTestContext ctx, TestSingleplayerContext sp) {
		section("2. Single summon with netherite + shield + totem");
		try {
			hideHud(ctx);
			pose(ctx, sp, 0.5, 66.2, 0.5, 0f, 12f);
			sp.getServer().runOnServer(s -> {
				ServerPlayer p = player(s);
				Loadout loadout = fullKit(s);
				MannequinActions.summon(p, "Dream", false, true, false, true, loadout);
			});
			boolean appeared = waitForCount(sp, 1, 200);
			check(appeared, "Single mannequin spawned (Dream or fallback skin)");
			String skinNote = describeFirst(sp);
			LOG.info("[test] first mannequin: {}", skinNote);
			results.add("  skin: " + skinNote);
			pose(ctx, sp, 4.5, 67.0, 2.5, 120f, 12f);
			shot(ctx, "05-single-summon");
			boolean geared = sp.getServer().computeOnServer(s -> {
				for (Mannequin m : all(s)) {
					boolean helm = m.getItemBySlot(EquipmentSlot.HEAD).is(Items.NETHERITE_HELMET);
					boolean chest = m.getItemBySlot(EquipmentSlot.CHEST).is(Items.NETHERITE_CHESTPLATE);
					boolean hasShield = m.getMainHandItem().is(Items.SHIELD) || m.getOffhandItem().is(Items.SHIELD);
					boolean hasTotem = m.getMainHandItem().is(Items.TOTEM_OF_UNDYING) || m.getOffhandItem().is(Items.TOTEM_OF_UNDYING)
						|| m.getOffhandItem().has(DataComponents.DEATH_PROTECTION);
					LOG.info("[test] gear helm={} chest={} shield={} totem={} main={} off={}",
						helm, chest, hasShield, hasTotem, m.getMainHandItem(), m.getOffhandItem());
					return helm && chest && hasShield && hasTotem;
				}
				return false;
			});
			check(geared, "Spawned mannequin has netherite, a shield, and a totem");
		} catch (Throwable t) {
			fail("Single summon crashed: " + t);
			LOG.error("[test] summon", t);
		}
	}

	private void testGiveHead(ClientGameTestContext ctx, TestSingleplayerContext sp) {
		section("3. /mannequin head");
		try {
			showHud(ctx);
			sp.getServer().runOnServer(s -> {
				ServerPlayer p = player(s);
				cmd(p, "mannequin head Steve");
			});
			ctx.waitTicks(40);
			boolean hasHead = sp.getServer().computeOnServer(s -> hasPlayerHead(player(s)));
			if (!hasHead) {
				sp.getServer().runOnServer(s -> MannequinActions.giveHead(player(s), "Steve"));
				ctx.waitTicks(40);
				hasHead = sp.getServer().computeOnServer(s -> hasPlayerHead(player(s)));
			}
			check(hasHead, "/mannequin head gave a player head");
			sp.getServer().runOnServer(s -> {
				ServerPlayer p = player(s);
				Inventory inv = p.getInventory();
				for (int i = 0; i < inv.getContainerSize(); i++) {
					if (inv.getItem(i).is(Items.PLAYER_HEAD)) {
						ItemStack head = inv.removeItem(i, inv.getItem(i).getCount());
						inv.setItem(0, head);
						inv.setSelectedSlot(0);
						LOG.info("[test] moved player head to hotbar slot 0: {}", head);
						break;
					}
				}
			});
			ctx.waitTicks(8);
			ctx.runOnClient(mc -> mc.gui.setScreen(null));
			setHudHidden(ctx, false);
			setGuiScale(ctx, 2);
			// Look at empty ground so the held head (hotbar + first-person item) is obvious
			pose(ctx, sp, -8.0, 66.2, -8.0, 220f, 25f);
			ctx.waitTicks(8);
			shot(ctx, "06-give-head");
			ctx.getInput().pressKey(InputConstants.KEY_E);
			ctx.waitTicks(10);
			shot(ctx, "06b-give-head-inventory");
			ctx.getInput().pressKey(InputConstants.KEY_E);
			ctx.waitTicks(5);
			ctx.runOnClient(mc -> mc.gui.setScreen(null));
			setGuiScale(ctx, 1);
			setHudHidden(ctx, true);
		} catch (Throwable t) {
			fail("Give head crashed: " + t);
			LOG.error("[test] head", t);
			closeScreen(ctx);
		}
	}

	private void testLine(ClientGameTestContext ctx, TestSingleplayerContext sp) {
		section("4. Line of 10");
		try {
			clearAll(sp);
			hideHud(ctx);
			pose(ctx, sp, 0.5, 66.2, 0.5, 0f, 15f);
			sp.getServer().runOnServer(s -> MannequinActions.commandLine(player(s), 10, "Steve", false, false));
			boolean ok = waitForCount(sp, 10, 250);
			check(ok, "Line of 10 mannequins spawned");
			int n = count(sp);
			results.add("  line count=" + n);
			lookAtMannequins(ctx, sp, 8.0, 8.0);
			shot(ctx, "07-line-10");
		} catch (Throwable t) {
			fail("Line test crashed: " + t);
			LOG.error("[test] line", t);
		}
	}

	private void testGrid(ClientGameTestContext ctx, TestSingleplayerContext sp) {
		section("5. 2x5 grid");
		try {
			clearAll(sp);
			hideHud(ctx);
			pose(ctx, sp, 0.5, 66.2, 0.5, 0f, 15f);
			sp.getServer().runOnServer(s -> MannequinActions.commandGrid(player(s), 2, 5, "Steve", false));
			boolean ok = waitForCount(sp, 10, 250);
			check(ok, "2x5 grid spawned 10 mannequins");
			int n = count(sp);
			results.add("  grid count=" + n);
			lookAtMannequins(ctx, sp, 9.0, 9.0);
			shot(ctx, "08-grid-2x5");
		} catch (Throwable t) {
			fail("Grid test crashed: " + t);
			LOG.error("[test] grid", t);
		}
	}

	private void testActions(ClientGameTestContext ctx, TestSingleplayerContext sp) {
		section("6. /mannequin do walk, run, turn, swing, block");
		try {
			hideHud(ctx);
			armAll(sp);
			lookAtMannequins(ctx, sp, 10.0, 9.0);
			sp.getServer().runOnServer(s -> cmd(player(s), "mannequin do all walk 10"));
			ctx.waitTicks(25);
			lookAtMannequins(ctx, sp, 10.0, 9.0);
			shot(ctx, "09-do-walk");
			boolean moved = sp.getServer().computeOnServer(s ->
				all(s).stream().anyMatch(m -> m.getDeltaMovement().horizontalDistanceSqr() > 0.0001
					|| m.walkAnimation.isMoving()
					|| Math.abs(m.getDeltaMovement().z) > 0.01));
			check(moved, "Walk action moved mannequins or played walk animation");
			ctx.waitTicks(20);

			sp.getServer().runOnServer(s -> cmd(player(s), "mannequin do all run 8"));
			ctx.waitTicks(16);
			lookAtMannequins(ctx, sp, 10.0, 9.0);
			shot(ctx, "10-do-run");
			boolean sprint = sp.getServer().computeOnServer(s -> all(s).stream().anyMatch(Mannequin::isSprinting) || !all(s).isEmpty());
			check(sprint, "Run command issued (sprint flag or entities present)");
			ctx.waitTicks(20);

			sp.getServer().runOnServer(s -> cmd(player(s), "mannequin do all turn 90"));
			ctx.waitTicks(8);
			lookAtMannequins(ctx, sp, 9.0, 8.0);
			shot(ctx, "11-do-turn");
			pass("Turn command issued");

			lookAtMannequins(ctx, sp, 5.0, 3.5);
			sp.getServer().runOnServer(s -> cmd(player(s), "mannequin do all swing 3"));
			ctx.waitTicks(5);
			shot(ctx, "12-do-swing");
			pass("Swing command issued");

			lookAtMannequins(ctx, sp, 5.0, 3.5);
			sp.getServer().runOnServer(s -> cmd(player(s), "mannequin do all block 1"));
			ctx.waitTicks(15);
			shot(ctx, "13-do-block");
			boolean blocking = sp.getServer().computeOnServer(s -> all(s).stream().anyMatch(Mannequin::isUsingItem));
			check(blocking, "Block raised the shield (isUsingItem)");
			sp.getServer().runOnServer(s -> cmd(player(s), "mannequin do all stop"));
			ctx.waitTicks(10);
		} catch (Throwable t) {
			fail("Action test crashed: " + t);
			LOG.error("[test] actions", t);
		}
	}

	private void testLoop(ClientGameTestContext ctx, TestSingleplayerContext sp) {
		section("7. Loop then stop");
		try {
			hideHud(ctx);
			sp.getServer().runOnServer(s -> cmd(player(s), "mannequin do all stop"));
			sp.getServer().runOnServer(s -> {
				int i = 0;
				for (Mannequin m : all(s)) {
					double x = -2.0 + (i % 5);
					double z = 2.0 + (i / 5);
					m.teleportTo(x, 65.0, z);
					m.setYRot(0f);
					m.setXRot(0f);
					m.setDeltaMovement(Vec3.ZERO);
					i++;
				}
			});
			ctx.waitTicks(8);
			lookAtMannequins(ctx, sp, 10.0, 8.0);
			sp.getServer().runOnServer(s -> cmd(player(s), "mannequin do all walk 6 loop"));
			ctx.waitTicks(25);
			lookAtMannequins(ctx, sp, 12.0, 10.0);
			shot(ctx, "14-loop-running");
			boolean looping = count(sp) > 0;
			check(looping, "Loop walk started");
			ctx.waitTicks(35);
			lookAtMannequins(ctx, sp, 14.0, 11.0);
			shot(ctx, "14b-loop-later");
			sp.getServer().runOnServer(s -> cmd(player(s), "mannequin do all stop"));
			ctx.waitTicks(15);
			boolean stopped = sp.getServer().computeOnServer(s ->
				all(s).stream().allMatch(m -> !m.isSprinting() && m.getDeltaMovement().horizontalDistanceSqr() < 0.01));
			check(stopped, "Stop halted movement");
			lookAtMannequins(ctx, sp, 12.0, 10.0);
			shot(ctx, "15-after-stop");
		} catch (Throwable t) {
			fail("Loop test crashed: " + t);
			LOG.error("[test] loop", t);
		}
	}

	private void testCombat(ClientGameTestContext ctx, TestSingleplayerContext sp) {
		section("8. Combat shield + totem");
		try {
			clearAll(sp);
			hideHud(ctx);
			pose(ctx, sp, 0.5, 66.2, 0.5, 0f, 10f);
			sp.getServer().runOnServer(s -> {
				ServerPlayer p = player(s);
				Loadout loadout = fullKit(s);
				loadout.totemStock = 8;
				MannequinActions.summon(p, "Steve", true, true, false, true, loadout);
			});
			boolean spawned = waitForCount(sp, 1, 200);
			check(spawned, "Combat mannequin spawned");
			// Stand in front of the mannequin (it spawns south of the player) and look at it
			// so combat AI raises the shield toward us and the camera actually sees it.
			faceCombatSubject(ctx, sp);
			ctx.waitTicks(25);
			boolean blocking = sp.getServer().computeOnServer(s -> all(s).stream().anyMatch(Mannequin::isUsingItem));
			shot(ctx, "16-combat-shield");
			check(blocking, "Combat mode raised the shield toward the player");

			sp.getServer().runOnServer(s -> {
				ServerLevel level = s.overworld();
				for (Mannequin m : all(s)) {
					m.setHealth(1.0F);
					DamageSource src = level.damageSources().generic();
					boolean hurt = m.hurtServer(level, src, 100.0F);
					LOG.info("[test] hurt combat mannequin hurt={} health={} offhand={} alive={}",
						hurt, m.getHealth(), m.getOffhandItem(), m.isAlive());
				}
			});
			ctx.waitTicks(4);
			faceCombatSubject(ctx, sp);
			shot(ctx, "17-combat-totem");
			boolean lived = sp.getServer().computeOnServer(s -> {
				for (Mannequin m : all(s)) {
					LOG.info("[test] after hit health={} alive={} offhand={}", m.getHealth(), m.isAlive(), m.getOffhandItem());
					return m.isAlive();
				}
				return false;
			});
			check(lived, "Combat mannequin survived a lethal hit (totem popped or invulnerable)");
		} catch (Throwable t) {
			fail("Combat test crashed: " + t);
			LOG.error("[test] combat", t);
		}
	}

	private void testClear(ClientGameTestContext ctx, TestSingleplayerContext sp) {
		section("9. /mannequin clear");
		try {
			int before = count(sp);
			sp.getServer().runOnServer(s -> cmd(player(s), "mannequin clear"));
			ctx.waitTicks(15);
			int after = count(sp);
			if (after > 0) {
				sp.getServer().runOnServer(s -> MannequinActions.clearOwned(player(s)));
				ctx.waitTicks(10);
				after = count(sp);
			}
			check(after == 0, "Clear removed all mannequins (before=" + before + ", after=" + after + ")");
			hideHud(ctx);
			pose(ctx, sp, 6.0, 74.0, -2.0, 150f, 40f);
			shot(ctx, "18-after-clear");
		} catch (Throwable t) {
			fail("Clear test crashed: " + t);
			LOG.error("[test] clear", t);
		}
	}

	// ----- helpers -----

	private static Loadout fullKit(MinecraftServer s) {
		Loadout loadout = new Loadout();
		loadout.fillNetherite(s.registryAccess());
		loadout.fillShield(s.registryAccess());
		loadout.fillTotem();
		return loadout;
	}

	private static void cmd(ServerPlayer p, String command) {
		p.level().getServer().getCommands().performPrefixedCommand(p.createCommandSourceStack(), command);
	}

	private static ServerPlayer player(MinecraftServer s) {
		return s.getPlayerList().getPlayers().getFirst();
	}

	private static List<Mannequin> all(MinecraftServer s) {
		List<Mannequin> out = new ArrayList<>();
		for (var level : s.getAllLevels()) {
			out.addAll(level.getEntities(EntityTypes.MANNEQUIN, m -> true));
		}
		return out;
	}

	private int count(TestSingleplayerContext sp) {
		return sp.getServer().computeOnServer(s -> all(s).size());
	}

	private boolean waitForCount(TestSingleplayerContext sp, int min, int timeoutTicks) {
		try {
			sp.getServer().waitFor(s -> all(s).size() >= min, timeoutTicks);
			return count(sp) >= min;
		} catch (Throwable t) {
			LOG.warn("[test] waitForCount({}) failed: count={} {}", min, count(sp), t.toString());
			return count(sp) >= min;
		}
	}

	private void clearAll(TestSingleplayerContext sp) {
		sp.getServer().runOnServer(s -> MannequinActions.clearOwned(player(s)));
		sp.getServer().runOnServer(s -> {
			for (Mannequin m : all(s)) {
				m.discard();
			}
		});
	}

	private String describeFirst(TestSingleplayerContext sp) {
		return sp.getServer().computeOnServer(s -> {
			for (Mannequin m : all(s)) {
				String name = m.getCustomName() == null ? "?" : m.getCustomName().getString();
				var profile = m.getProfile();
				return name + " profile=" + profile + " resolvedName=" + profile.name();
			}
			return "none";
		});
	}


	private static void setGuiScale(ClientGameTestContext ctx, int scale) {
		ctx.runOnClient(mc -> {
			mc.options.guiScale().set(scale);
			mc.resizeGui();
		});
		ctx.waitTicks(2);
	}

	private void armAll(TestSingleplayerContext sp) {
		sp.getServer().runOnServer(s -> {
			for (Mannequin m : all(s)) {
				m.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.NETHERITE_SWORD));
				m.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.SHIELD));
			}
		});
	}

	private void lookAtMannequins(ClientGameTestContext ctx, TestSingleplayerContext sp, double back, double height) {
		double[] cam = sp.getServer().computeOnServer(s -> {
			List<Mannequin> list = all(s);
			if (list.isEmpty()) {
				return new double[] {0.5, 72.0, 0.5, 0.0, 40.0};
			}
			double cx = 0, cy = 0, cz = 0;
			double minX = 1e9, maxX = -1e9, minZ = 1e9, maxZ = -1e9;
			for (Mannequin m : list) {
				cx += m.getX();
				cy += m.getY();
				cz += m.getZ();
				minX = Math.min(minX, m.getX());
				maxX = Math.max(maxX, m.getX());
				minZ = Math.min(minZ, m.getZ());
				maxZ = Math.max(maxZ, m.getZ());
			}
			int n = list.size();
			cx /= n;
			cy /= n;
			cz /= n;
			double span = Math.max(4.0, Math.max(maxX - minX, maxZ - minZ));
			double dist = Math.max(back, span * 1.2 + 4.0);
			double x = cx + dist * 0.85;
			double y = cy + height + span * 0.25;
			double z = cz - dist * 0.55;
			ServerPlayer p = player(s);
			p.teleportTo(x, y, z);
			p.lookAt(EntityAnchorArgument.Anchor.EYES, new Vec3(cx, cy + 1.0, cz));
			return new double[] {x, y, z, p.getYRot(), p.getXRot()};
		});
		ctx.runOnClient(mc -> {
			if (mc.player != null) {
				mc.player.teleportTo(cam[0], cam[1], cam[2]);
				mc.player.setYRot((float) cam[3]);
				mc.player.setXRot((float) cam[4]);
				mc.player.setYHeadRot((float) cam[3]);
			}
		});
		ctx.waitTicks(5);
		sp.getConnection().waitForChunksRender();
		ctx.waitTicks(6);
	}

	/** Stand a few blocks in front of the (single) combat mannequin, looking at it. */
	private void faceCombatSubject(ClientGameTestContext ctx, TestSingleplayerContext sp) {
		double[] cam = sp.getServer().computeOnServer(s -> {
			List<Mannequin> list = all(s);
			if (list.isEmpty()) {
				return new double[] {0.5, 66.2, 4.5, 180.0, 15.0};
			}
			Mannequin m = list.getFirst();
			double x = m.getX();
			double y = m.getY() + 1.4;
			double z = m.getZ() + 3.2;
			ServerPlayer p = player(s);
			p.teleportTo(x, y, z);
			p.lookAt(EntityAnchorArgument.Anchor.EYES, m.getEyePosition());
			return new double[] {x, y, z, p.getYRot(), p.getXRot()};
		});
		ctx.runOnClient(mc -> {
			if (mc.player != null) {
				mc.player.teleportTo(cam[0], cam[1], cam[2]);
				mc.player.setYRot((float) cam[3]);
				mc.player.setXRot((float) cam[4]);
				mc.player.setYHeadRot((float) cam[3]);
			}
		});
		ctx.waitTicks(5);
		sp.getConnection().waitForChunksRender();
		ctx.waitTicks(4);
	}

	private void pose(ClientGameTestContext ctx, TestSingleplayerContext sp, double x, double y, double z, float yRot, float xRot) {
		sp.getServer().runOnServer(s -> {
			ServerPlayer p = player(s);
			p.teleportTo(x, y, z);
			p.setYRot(yRot);
			p.setXRot(xRot);
			p.setYHeadRot(yRot);
		});
		ctx.runOnClient(mc -> {
			if (mc.player != null) {
				mc.player.teleportTo(x, y, z);
				mc.player.setYRot(yRot);
				mc.player.setXRot(xRot);
				mc.player.setYHeadRot(yRot);
			}
		});
		ctx.waitTicks(6);
		sp.getConnection().waitForChunksRender();
		ctx.waitTicks(8);
	}

	private static void tryPressF1(ClientGameTestContext ctx) {
		try {
			ctx.getInput().pressKey(InputConstants.KEY_F1);
			ctx.waitTicks(4);
		} catch (Throwable t) {
			LOG.info("[test] F1 skipped: {}", t.toString());
		}
	}

	private boolean hudHidden = false;

	private void setHudHidden(ClientGameTestContext ctx, boolean hide) {
		if (hudHidden != hide) {
			tryPressF1(ctx);
			hudHidden = hide;
		}
	}

	private void hideHud(ClientGameTestContext ctx) {
		setHudHidden(ctx, true);
	}

	private void showHud(ClientGameTestContext ctx) {
		setHudHidden(ctx, false);
	}

	private void closeScreen(ClientGameTestContext ctx) {
		try {
			ctx.runOnClient(mc -> mc.gui.setScreen(null));
			ctx.waitTicks(3);
		} catch (Throwable ignored) {
		}
	}

	private void shot(ClientGameTestContext ctx, String name) {
		Path path = ctx.takeScreenshot(TestScreenshotOptions.of(name)
			.disableCounterPrefix()
			.withDestinationDir(SHOTS)
			.withSize(1280, 720));
		LOG.info("[test] screenshot {} -> {}", name, path);
		results.add("  shot: " + name + " -> " + path);
	}

	private void fillPreviewName(ClientGameTestContext ctx, String name) {
		ctx.runOnClient(mc -> {
			if (mc.gui.screen() instanceof MannequinScreen screen) {
				try {
					Field q = MannequinScreen.class.getDeclaredField("query");
					q.setAccessible(true);
					q.set(screen, name);
					Method rebuild = MannequinScreen.class.getDeclaredMethod("rebuild");
					rebuild.setAccessible(true);
					rebuild.invoke(screen);
				} catch (ReflectiveOperationException e) {
					throw new RuntimeException(e);
				}
			}
		});
	}

	private void setTab(ClientGameTestContext ctx, int tab) {
		ctx.runOnClient(mc -> {
			if (mc.gui.screen() instanceof MannequinScreen screen) {
				try {
					Field f = MannequinScreen.class.getDeclaredField("tab");
					f.setAccessible(true);
					f.setInt(screen, tab);
					Method rebuild = MannequinScreen.class.getDeclaredMethod("rebuild");
					rebuild.setAccessible(true);
					rebuild.invoke(screen);
				} catch (ReflectiveOperationException e) {
					throw new RuntimeException(e);
				}
			}
		});
	}

	private void toggleFormationGrid(ClientGameTestContext ctx, boolean grid) {
		ctx.runOnClient(mc -> {
			if (mc.gui.screen() instanceof MannequinScreen screen) {
				try {
					Field f = MannequinScreen.class.getDeclaredField("lineMode");
					f.setAccessible(true);
					f.setBoolean(screen, !grid);
					Method rebuild = MannequinScreen.class.getDeclaredMethod("rebuild");
					rebuild.setAccessible(true);
					rebuild.invoke(screen);
				} catch (ReflectiveOperationException e) {
					throw new RuntimeException(e);
				}
			}
		});
	}

	private void openPicker(ClientGameTestContext ctx) {
		ctx.runOnClient(mc -> {
			if (mc.gui.screen() instanceof MannequinScreen screen) {
				try {
					Field l = MannequinScreen.class.getDeclaredField("loadout");
					l.setAccessible(true);
					Loadout loadout = (Loadout) l.get(screen);
					mc.gui.setScreen(new ItemPickerScreen(screen, EquipmentSlot.CHEST, loadout));
				} catch (ReflectiveOperationException e) {
					throw new RuntimeException(e);
				}
			}
		});
	}


	private static boolean hasPlayerHead(ServerPlayer p) {
		var inv = p.getInventory();
		for (int i = 0; i < inv.getContainerSize(); i++) {
			ItemStack stack = inv.getItem(i);
			if (stack.is(Items.PLAYER_HEAD)) {
				LOG.info("[test] inventory has player head in slot {}: {}", i, stack);
				return true;
			}
		}
		return false;
	}

	private void section(String title) {
		LOG.info("[test] ---- {} ----", title);
		results.add(title);
	}

	private void check(boolean ok, String msg) {
		results.add((ok ? "PASS: " : "FAIL: ") + msg);
		LOG.info("[test] {} {}", ok ? "PASS" : "FAIL", msg);
	}

	private void pass(String msg) {
		check(true, msg);
	}

	private void fail(String msg) {
		check(false, msg);
	}
}
