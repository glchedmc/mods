package dev.glchd.rapidrampart.test;

import dev.glchd.rapidrampart.Builder;
import dev.glchd.rapidrampart.Preset;
import dev.glchd.rapidrampart.RampartConfig;
import dev.glchd.rapidrampart.RapidRampartMod;
import dev.glchd.rapidrampart.Shapes;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Real in-game test: a survival player in an integrated-server world aims and right-clicks point A and point B
 * for every shape and axis, the mod places blocks with real packets, and the SERVER world is checked.
 */
public class RampartClientGameTest implements FabricClientGameTest {
	private static final Logger LOG = LoggerFactory.getLogger("RampartTest");
	private static final Path OUT = Path.of("/workspace/port-26.4/test-out/rapid-rampart-test");
	private final List<String> results = new ArrayList<>();
	private int pass, fail;
	private final List<Object[]> shotSpots = new ArrayList<>();

	private void ok(boolean cond, String what) {
		if (cond) {
			pass++;
			results.add("PASS  " + what);
			LOG.info("[test] PASS {}", what);
		} else {
			fail++;
			results.add("FAIL  " + what);
			LOG.info("[test] FAIL {}", what);
		}
	}

	@Override
	public void runTest(ClientGameTestContext ctx) {
		try {
			Files.createDirectories(OUT);
		} catch (Exception e) {
			throw new RuntimeException(e);
		}
		shapeMatrix();
		Builder.debug = true;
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
			sp.getServer().runOnServer(this::setupWorld);
			ctx.waitTicks(20);
			sp.getConnection().waitForChunksRender();
			ctx.runOnClient(mc -> RapidRampartMod.buildMode = true);

			runCases(ctx, sp);

			guiShots(ctx, sp);

			// overview screenshots from spectator
			sp.getServer().runOnServer(s -> player(s).setGameMode(GameType.SPECTATOR));
			ctx.waitTicks(5);
			ctx.getInput().pressKey(com.mojang.blaze3d.platform.InputConstants.KEY_F1);
			ctx.waitTicks(3);
			for (Object[] spot : shotSpots) {
				String name = (String) spot[0];
				BlockPos c = (BlockPos) spot[1];
				Vec3 cam = new Vec3(c.getX() + 7.5, c.getY() + 6, c.getZ() + 9.5);
				poseLook(ctx, sp, cam, Vec3.atCenterOf(c));
				shot(ctx, name);
			}
			ctx.getInput().pressKey(com.mojang.blaze3d.platform.InputConstants.KEY_F1);
		} catch (Throwable t) {
			ok(false, "test crashed: " + t);
			LOG.error("[test] crash", t);
		}
		results.add("");
		results.add("TOTAL: " + pass + " passed, " + fail + " failed");
		LOG.info("[test] ===== RESULTS ===== {} passed, {} failed", pass, fail);
		for (String r : results) {
			LOG.info("[test] {}", r);
		}
		try {
			Files.writeString(OUT.resolve("RESULTS.txt"), String.join("\n", results) + "\n");
		} catch (Exception e) {
			LOG.warn("write results", e);
		}
	}

	// ------------------------------------------------------------------ pure shape checks (every direction)

	private static boolean faceConnected(List<BlockPos> path) {
		if (path.isEmpty()) {
			return false;
		}
		Set<BlockPos> set = new HashSet<>(path);
		ArrayDeque<BlockPos> q = new ArrayDeque<>();
		Set<BlockPos> seen = new HashSet<>();
		q.add(path.get(0));
		seen.add(path.get(0));
		while (!q.isEmpty()) {
			BlockPos p = q.poll();
			for (Direction d : Direction.values()) {
				BlockPos n = p.relative(d);
				if (set.contains(n) && seen.add(n)) {
					q.add(n);
				}
			}
		}
		return seen.size() == set.size();
	}

	private static Preset preset(int shape, int h, int t) {
		Preset p = new Preset("t", shape, h, t, false, false, false);
		return p;
	}

	private void shapeMatrix() {
		int[][] dirs = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}, {1, 1}, {1, -1}, {-1, 1}, {-1, -1}, {3, 1}, {-1, -4}};
		BlockPos a = new BlockPos(-1000, -30, -2000);
		int bad = 0, checks = 0;
		StringBuilder why = new StringBuilder();
		for (int[] d : dirs) {
			for (int len : new int[]{1, 5, 12}) {
				BlockPos b = a.offset(d[0] * len, 0, d[1] * len);
				for (boolean conn : new boolean[]{true, false}) {
					// wall, height 1, free axis: must contain A and B, and be face-connected when conn
					List<BlockPos> w = Shapes.compute(preset(Preset.WALL, 1, 1), a, b, a, Shapes.AXIS_FREE, conn);
					checks++;
					int ax = Math.abs(b.getX() - a.getX()), az = Math.abs(b.getZ() - a.getZ());
					int expect = conn ? ax + az + 1 : Math.max(ax, az) + 1;
					if (!w.contains(a) || !w.contains(b) || w.size() != expect || (conn && !faceConnected(w))) {
						bad++;
						why.append(" wall").append(d[0]).append(',').append(d[1]).append('x').append(len).append(conn ? "c" : "t").append('=').append(w.size()).append("/").append(expect);
					}
					// bridge must be flat at A.y
					List<BlockPos> br = Shapes.compute(preset(Preset.BRIDGE, 1, 1), a, b.above(3), a, Shapes.AXIS_FREE, conn);
					checks++;
					if (br.stream().anyMatch(p -> p.getY() != a.getY()) || !br.contains(a)) {
						bad++;
						why.append(" bridgeY");
					}
				}
				// floor: A/B order must not matter
				List<BlockPos> f1 = Shapes.compute(preset(Preset.FLOOR, 1, 1), a, b, a, Shapes.AXIS_FREE, true);
				List<BlockPos> f2 = Shapes.compute(preset(Preset.FLOOR, 1, 1), b, a, a, Shapes.AXIS_FREE, true);
				checks++;
				int area = (Math.abs(b.getX() - a.getX()) + 1) * (Math.abs(b.getZ() - a.getZ()) + 1);
				if (!new HashSet<>(f1).equals(new HashSet<>(f2)) || f1.size() != area) {
					bad++;
					why.append(" floor");
				}
				// stairs: endpoints, one block up per step, face-connected with support
				List<BlockPos> st = Shapes.compute(preset(Preset.STAIRS, 1, 1), a, b.above(Math.max(Math.abs(d[0]), Math.abs(d[1])) * len), a, Shapes.AXIS_AUTO, true);
				checks++;
				if (!st.contains(a) || !faceConnected(st)) {
					bad++;
					why.append(" stairsUp").append(d[0]).append(',').append(d[1]);
				}
				List<BlockPos> sd = Shapes.compute(preset(Preset.STAIRS, 1, 1), a, b.below(len), a, Shapes.AXIS_AUTO, true);
				checks++;
				if (!sd.contains(a) || !faceConnected(sd) || sd.stream().anyMatch(p -> p.getY() > a.getY())) {
					bad++;
					why.append(" stairsDown").append(d[0]).append(',').append(d[1]);
				}
			}
		}
		// 3D lines: up, down, sloped, all octants
		int[][] d3 = {{0, 1, 0}, {0, -1, 0}, {2, 1, 0}, {-2, -1, 3}, {1, 3, -2}, {-3, 2, -1}, {4, -4, 4}};
		for (int[] d : d3) {
			for (int len : new int[]{1, 3, 7}) {
				BlockPos b = a.offset(d[0] * len, d[1] * len, d[2] * len);
				List<BlockPos> l = Shapes.compute(preset(Preset.LINE, 1, 1), a, b, a, Shapes.AXIS_FREE, true);
				checks++;
				int expect = Math.abs(b.getX() - a.getX()) + Math.abs(b.getY() - a.getY()) + Math.abs(b.getZ() - a.getZ()) + 1;
				if (!l.contains(a) || !l.contains(b) || !faceConnected(l) || l.size() != expect) {
					bad++;
					why.append(" line3d").append(java.util.Arrays.toString(d)).append(len);
				}
				List<BlockPos> lt = Shapes.compute(preset(Preset.LINE, 1, 1), a, b, a, Shapes.AXIS_FREE, false);
				checks++;
				int dm = Math.max(Math.abs(b.getX() - a.getX()), Math.max(Math.abs(b.getY() - a.getY()), Math.abs(b.getZ() - a.getZ())));
				if (!lt.contains(a) || !lt.contains(b) || lt.size() != dm + 1) {
					bad++;
					why.append(" line3dThin").append(java.util.Arrays.toString(d)).append(len);
				}
			}
		}
		// axis locks
		BlockPos b = a.offset(-6, 3, 2);
		checks++;
		boolean locks = Shapes.compute(preset(Preset.WALL, 2, 1), a, b, a, Shapes.AXIS_X, true).stream().allMatch(p -> p.getZ() == a.getZ())
			&& Shapes.compute(preset(Preset.WALL, 2, 1), a, b, a, Shapes.AXIS_Z, true).stream().allMatch(p -> p.getX() == a.getX())
			&& Shapes.compute(preset(Preset.LINE, 1, 1), a, b, a, Shapes.AXIS_Y, true).stream().allMatch(p -> p.getX() == a.getX() && p.getZ() == a.getZ())
			&& Shapes.compute(preset(Preset.WALL, 2, 1), a, b, a, Shapes.AXIS_AUTO, true).stream().allMatch(p -> p.getZ() == a.getZ());
		if (!locks) {
			bad++;
			why.append(" axisLocks");
		}
		// wall height 0 spans the full Y range both ways
		checks++;
		List<BlockPos> v1 = Shapes.compute(preset(Preset.WALL, 0, 1), a, a.offset(3, 5, 0), a, Shapes.AXIS_AUTO, true);
		List<BlockPos> v2 = Shapes.compute(preset(Preset.WALL, 0, 1), a, a.offset(-3, -5, 0), a, Shapes.AXIS_AUTO, true);
		if (v1.size() != 24 || v2.size() != 24 || v2.stream().noneMatch(p -> p.getY() == a.getY() - 5)) {
			bad++;
			why.append(" wallY0=").append(v1.size()).append('/').append(v2.size());
		}
		// pillar down
		checks++;
		List<BlockPos> pd = Shapes.compute(preset(Preset.PILLAR, 0, 1), a, a.offset(2, -4, 1), a, Shapes.AXIS_AUTO, true);
		if (pd.size() != 5 || pd.stream().anyMatch(p -> p.getX() != a.getX() || p.getZ() != a.getZ()) || !pd.get(0).equals(a)) {
			bad++;
			why.append(" pillarDown");
		}
		ok(bad == 0, "shape matrix: " + checks + " shape checks over 10 compass/diagonal directions, up/down and 3D slopes at negative coords, A/B swapped" + (bad == 0 ? "" : " -> " + bad + " bad:" + why));
	}

	// ------------------------------------------------------------------ world

	private static ServerPlayer player(MinecraftServer s) {
		return s.getPlayerList().getPlayers().getFirst();
	}

	private void setupWorld(MinecraftServer s) {
		s.getGameRules().set(GameRules.ADVANCE_TIME, false, s);
		s.getGameRules().set(GameRules.ADVANCE_WEATHER, false, s);
		s.getGameRules().set(GameRules.SPAWN_MOBS, false, s);
		ServerLevel level = s.overworld();
		BlockState floor = Blocks.SMOOTH_STONE.defaultBlockState();
		for (int x = -62; x <= 62; x++) {
			for (int z = -62; z <= 62; z++) {
				level.setBlock(new BlockPos(x, 64, z), floor, 2);
			}
		}
		// pit for the bridge test
		for (int x = 39; x <= 45; x++) {
			for (int z = -45; z <= -41; z++) {
				level.setBlock(new BlockPos(x, 64, z), Blocks.AIR.defaultBlockState(), 2);
			}
		}
		// gold targets (aim helpers) and the ceiling support
		for (BlockPos g : new BlockPos[]{
			new BlockPos(-25, 69, 20), new BlockPos(31, 70, 30), new BlockPos(-44, 67, -37), new BlockPos(25, 69, -3),
			new BlockPos(46, 68, 0), new BlockPos(0, 68, 40), new BlockPos(-50, 70, 10)}) {
			level.setBlock(g, Blocks.GOLD_BLOCK.defaultBlockState(), 2);
		}
		// raised ledge for the downward stairs test
		for (int x = -1; x <= 3; x++) {
			for (int z = 37; z <= 40; z++) {
				level.setBlock(new BlockPos(x, 68, z), Blocks.GOLD_BLOCK.defaultBlockState(), 2);
			}
		}
		ServerPlayer p = player(s);
		s.getPlayerList().op(p.nameAndId());
		p.setGameMode(GameType.SURVIVAL);
		p.teleportTo(0.5, 65, 0.5);
	}

	private static void giveStone(MinecraftServer s) {
		ServerPlayer p = player(s);
		Inventory inv = p.getInventory();
		inv.clearContent();
		inv.setItem(0, new ItemStack(Items.STONE, 64));
		for (int i = 9; i < 18; i++) {
			inv.setItem(i, new ItemStack(Items.STONE, 64));
		}
		inv.setSelectedSlot(0);
		p.inventoryMenu.broadcastChanges();
	}

	private static int countStone(MinecraftServer s) {
		Inventory inv = player(s).getInventory();
		int n = 0;
		for (int i = 0; i < Inventory.INVENTORY_SIZE; i++) {
			if (inv.getItem(i).is(Items.STONE)) {
				n += inv.getItem(i).getCount();
			}
		}
		return n;
	}

	private void tp(ClientGameTestContext ctx, TestSingleplayerContext sp, double x, double y, double z) {
		sp.getServer().runOnServer(s -> player(s).teleportTo(x, y, z));
		ctx.waitTicks(3);
	}

	private void poseLook(ClientGameTestContext ctx, TestSingleplayerContext sp, Vec3 at, Vec3 target) {
		tp(ctx, sp, at.x, at.y, at.z);
		ctx.waitTicks(3);
		look(ctx, target);
		sp.getConnection().waitForChunksRender();
		ctx.waitTicks(5);
	}

	private void look(ClientGameTestContext ctx, Vec3 target) {
		ctx.runOnClient(mc -> {
			var pl = mc.player;
			Vec3 e = pl.getEyePosition();
			Vec3 d = target.subtract(e);
			float yaw = (float) (Math.toDegrees(Math.atan2(d.z, d.x)) - 90.0);
			float pitch = (float) -Math.toDegrees(Math.atan2(d.y, Math.sqrt(d.x * d.x + d.z * d.z)));
			pl.setYRot(yaw);
			pl.setXRot(pitch);
			pl.yRotO = yaw;
			pl.xRotO = pitch;
			pl.setYHeadRot(yaw);
		});
		ctx.waitTicks(2);
	}

	private static Vec3 face(BlockPos block, Direction face) {
		return Vec3.atCenterOf(block).add(face.getStepX() * 0.5, face.getStepY() * 0.5, face.getStepZ() * 0.5);
	}

	private void click(ClientGameTestContext ctx) {
		ctx.getInput().pressKey(o -> o.keyUse);
		ctx.waitTicks(3);
	}

	private void usePreset(ClientGameTestContext ctx, Preset p, int axis, boolean conn) {
		ctx.runOnClient(mc -> {
			RampartConfig c = RampartConfig.get();
			c.presets.clear();
			c.presets.add(p);
			c.activePreset = 0;
			c.axisLock = axis;
			c.connectDiagonals = conn;
			c.maxBlocks = 512;
			RapidRampartMod.clearSelection();
			RapidRampartMod.buildMode = true;
		});
	}

	/** Waits for the build, "walking" (teleporting along the floor) next to unfinished blocks when nothing is in reach. */
	private int waitBuild(ClientGameTestContext ctx, TestSingleplayerContext sp, int maxTicks) {
		int t = 0;
		int lastLeft = -1, still = 0;
		while (t < maxTicks) {
			ctx.waitTicks(5);
			t += 5;
			boolean active = ctx.computeOnClient(mc -> Builder.active());
			if (!active) {
				return t;
			}
			int left = ctx.computeOnClient(mc -> Builder.remaining().size());
			still = left == lastLeft ? still + 5 : 0;
			lastLeft = left;
			if (still >= 15) {
				BlockPos spot = ctx.computeOnClient(mc -> walkSpot(mc));
				LOG.info("[test] walk to {}", spot);
				if (spot != null) {
					tp(ctx, sp, spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5);
				}
				still = 0;
			}
		}
		return t;
	}

	private static BlockPos walkSpot(net.minecraft.client.Minecraft mc) {
		List<BlockPos> rem = Builder.remaining();
		if (rem.isEmpty()) {
			return null;
		}
		Set<BlockPos> remSet = new HashSet<>(rem);
		BlockPos target = Builder.nextSupported(mc);
		if (target == null) {
			return null;
		}
		BlockPos best = null;
		double bestD = Double.MAX_VALUE;
		for (int dx = -4; dx <= 4; dx++) {
			for (int dz = -4; dz <= 4; dz++) {
				if (dx == 0 && dz == 0) {
					continue;
				}
				BlockPos s = new BlockPos(target.getX() + dx, 65, target.getZ() + dz);
				if (mc.level.getBlockState(s).isAir() && mc.level.getBlockState(s.above()).isAir()
					&& !mc.level.getBlockState(s.below()).isAir() && !remSet.contains(s) && !remSet.contains(s.above())) {
					double d = s.distSqr(target);
					if (d < bestD) {
						bestD = d;
						best = s;
					}
				}
			}
		}
		return best;
	}

	/** Counts stone placed by the mod in a box on the server, and checks each expected position. */
	private void verify(TestSingleplayerContext sp, String name, Set<BlockPos> expected, BlockPos min, BlockPos max) {
		String r = sp.getServer().computeOnServer(s -> {
			ServerLevel lv = s.overworld();
			int have = 0, extra = 0;
			List<BlockPos> missing = new ArrayList<>();
			for (BlockPos e : expected) {
				if (lv.getBlockState(e).is(Blocks.STONE)) {
					have++;
				} else {
					missing.add(e);
				}
			}
			for (BlockPos p : BlockPos.betweenClosed(min, max)) {
				if (lv.getBlockState(p).is(Blocks.STONE) && !expected.contains(p)) {
					extra++;
				}
			}
			return have + "/" + expected.size() + " placed server-side, " + extra + " extra"
				+ (missing.isEmpty() ? "" : ", missing " + missing.subList(0, Math.min(5, missing.size())));
		});
		boolean good = r.startsWith(expected.size() + "/" + expected.size()) && r.contains(" 0 extra");
		ok(good, name + ": " + r);
	}

	private static Set<BlockPos> box(int x0, int y0, int z0, int x1, int y1, int z1) {
		Set<BlockPos> s = new HashSet<>();
		for (BlockPos p : BlockPos.betweenClosed(Math.min(x0, x1), Math.min(y0, y1), Math.min(z0, z1), Math.max(x0, x1), Math.max(y0, y1), Math.max(z0, z1))) {
			s.add(p.immutable());
		}
		return s;
	}

	private Set<BlockPos> stoneIn(TestSingleplayerContext sp, BlockPos min, BlockPos max) {
		return sp.getServer().computeOnServer(s -> {
			Set<BlockPos> out = new HashSet<>();
			for (BlockPos p : BlockPos.betweenClosed(min, max)) {
				if (s.overworld().getBlockState(p).is(Blocks.STONE)) {
					out.add(p.immutable());
				}
			}
			return out;
		});
	}

	/** Standard two-click case: stand, click A on a face, click B on a face, wait, verify. */
	private void twoClick(ClientGameTestContext ctx, TestSingleplayerContext sp, String name, Preset p, int axis, boolean conn,
						  Vec3 stand, Vec3 aimA, Vec3 aimB, Set<BlockPos> expected, BlockPos min, BlockPos max, String wantAxis) {
		String only = System.getenv("RR_ONLY");
		if (only != null && !name.startsWith(only)) {
			return;
		}
		try {
			sp.getServer().runOnServer(RampartClientGameTest::giveStone);
			usePreset(ctx, p, axis, conn);
			tp(ctx, sp, stand.x, stand.y, stand.z);
			ctx.waitTicks(5);
			look(ctx, aimA);
			click(ctx);
			BlockPos a = ctx.computeOnClient(mc -> RapidRampartMod.pointA);
			look(ctx, aimB);
			ctx.waitTicks(3);
			String axisNow = ctx.computeOnClient(mc -> RapidRampartMod.axisLabel);
			int pv = ctx.computeOnClient(mc -> RapidRampartMod.preview.size());
			if (wantAxis != null) {
				ok(wantAxis.equals(axisNow), name + ": preview axis '" + axisNow + "' (want " + wantAxis + "), preview " + pv + " blocks, A=" + a);
			}
			click(ctx);
			int took = waitBuild(ctx, sp, 900);
			ctx.waitTicks(10); // let the server finish processing the last packets
			verify(sp, name + " (" + took + " ticks)", expected, min, max);
			shotSpots.add(new Object[]{name.replaceAll("[^A-Za-z0-9]+", "-").toLowerCase(), BlockPos.containing(
				(min.getX() + max.getX()) / 2.0, (min.getY() + max.getY()) / 2.0, (min.getZ() + max.getZ()) / 2.0)});
		} catch (Throwable t) {
			ok(false, name + " crashed: " + t);
			LOG.error("[test] " + name, t);
		}
	}

	private void runCases(ClientGameTestContext ctx, TestSingleplayerContext sp) {
		// 1. X wall built in the -X direction
		twoClick(ctx, sp, "01 X wall toward -X, 3 high", preset(Preset.WALL, 3, 1), Shapes.AXIS_AUTO, true,
			new Vec3(0.5, 65, -23.5), face(new BlockPos(3, 64, -20), Direction.UP), face(new BlockPos(-3, 64, -20), Direction.UP),
			box(-3, 65, -20, 3, 67, -20), new BlockPos(-6, 65, -23), new BlockPos(6, 70, -17), "X");

		// 2. Z wall toward -Z
		twoClick(ctx, sp, "02 Z wall toward -Z, 3 high", preset(Preset.WALL, 3, 1), Shapes.AXIS_AUTO, true,
			new Vec3(-33.5, 65, -7.5), face(new BlockPos(-30, 64, -5), Direction.UP), face(new BlockPos(-30, 64, -11), Direction.UP),
			box(-30, 65, -11, -30, 67, -5), new BlockPos(-33, 65, -14), new BlockPos(-27, 70, -2), "Z");

		// 3. diagonal wall, connected (mob-tight): checked as a face-connected path containing both ends
		try {
			twoClick(ctx, sp, "03 diagonal wall +X+Z connected, 2 high", preset(Preset.WALL, 2, 1), Shapes.AXIS_AUTO, true,
				new Vec3(9.5, 65, 14.5), face(new BlockPos(10, 64, 10), Direction.UP), face(new BlockPos(14, 64, 14), Direction.UP),
				new HashSet<>(Shapes.compute(preset(Preset.WALL, 2, 1), new BlockPos(10, 65, 10), new BlockPos(14, 65, 14), BlockPos.ZERO, Shapes.AXIS_FREE, true)),
				new BlockPos(8, 65, 8), new BlockPos(16, 68, 16), "diagonal");
			Set<BlockPos> got = stoneIn(sp, new BlockPos(8, 65, 8), new BlockPos(16, 65, 16));
			ok(got.size() == 9 && faceConnected(new ArrayList<>(got)) && got.contains(new BlockPos(10, 65, 10)) && got.contains(new BlockPos(14, 65, 14)),
				"03 diagonal layer is mob-tight: " + got.size() + " blocks, face-connected=" + faceConnected(new ArrayList<>(got)));
		} catch (Throwable t) {
			ok(false, "03 crashed " + t);
		}

		// 4. thin diagonal toward +X-Z (connected off): exactly the 45-degree blocks
		Set<BlockPos> diag = new HashSet<>();
		for (int i = 0; i <= 4; i++) {
			for (int y = 65; y <= 66; y++) {
				diag.add(new BlockPos(10 + i, y, -30 - i));
			}
		}
		twoClick(ctx, sp, "04 thin diagonal wall +X-Z, 2 high", preset(Preset.WALL, 2, 1), Shapes.AXIS_FREE, false,
			new Vec3(14.5, 65, -28.5), face(new BlockPos(10, 64, -30), Direction.UP), face(new BlockPos(14, 64, -34), Direction.UP),
			diag, new BlockPos(8, 65, -36), new BlockPos(16, 68, -28), "diagonal");

		// 5. vertical wall, height 0: spans from A's Y up to B's Y
		twoClick(ctx, sp, "05 wall to point B height (Y 65-69) toward -X", preset(Preset.WALL, 0, 1), Shapes.AXIS_AUTO, true,
			new Vec3(-21.5, 65, 23.5), face(new BlockPos(-20, 64, 20), Direction.UP), face(new BlockPos(-25, 69, 20), Direction.EAST),
			box(-24, 65, 20, -20, 69, 20), new BlockPos(-27, 65, 17), new BlockPos(-17, 72, 23), "X");

		// 6. line straight up (auto snaps to Y)
		twoClick(ctx, sp, "06 line straight up (auto Y)", preset(Preset.LINE, 1, 1), Shapes.AXIS_AUTO, true,
			new Vec3(28.5, 65, 31.5), face(new BlockPos(30, 64, 30), Direction.UP), face(new BlockPos(31, 70, 30), Direction.WEST),
			box(30, 65, 30, 30, 70, 30), new BlockPos(27, 65, 27), new BlockPos(33, 72, 33), "Y");

		// 7. sloped 3D line toward -X +Y +Z (connected): face-connected path end to end
		twoClick(ctx, sp, "07 sloped 3D line -X+Y+Z", preset(Preset.LINE, 1, 1), Shapes.AXIS_FREE, true,
			new Vec3(-40.5, 65, -36.5), face(new BlockPos(-40, 64, -40), Direction.UP), face(new BlockPos(-44, 67, -37), Direction.EAST),
			new HashSet<>(Shapes.compute(preset(Preset.LINE, 1, 1), new BlockPos(-40, 65, -40), new BlockPos(-43, 67, -37), BlockPos.ZERO, Shapes.AXIS_FREE, true)),
			new BlockPos(-46, 65, -42), new BlockPos(-38, 70, -35), "3D");
		Set<BlockPos> l7 = stoneIn(sp, new BlockPos(-46, 65, -42), new BlockPos(-38, 70, -35));
		ok(l7.size() == 9 && faceConnected(new ArrayList<>(l7)) && l7.contains(new BlockPos(-43, 67, -37)),
			"07 slope reaches B=(-43,67,-37) as one face-connected line: " + l7.size() + " blocks");

		// 8. bridge over a pit toward -Z
		twoClick(ctx, sp, "08 bridge over a pit toward -Z", preset(Preset.BRIDGE, 1, 1), Shapes.AXIS_AUTO, true,
			new Vec3(42.5, 65, -37.5), face(new BlockPos(42, 64, -40), Direction.UP), face(new BlockPos(42, 64, -46), Direction.UP),
			box(42, 65, -46, 42, 65, -40), new BlockPos(39, 65, -48), new BlockPos(45, 67, -38), "Z");

		// 9. floor with A at the +X+Z corner and B at the -X-Z corner
		twoClick(ctx, sp, "09 floor, A>B corners (toward -X-Z)", preset(Preset.FLOOR, 1, 1), Shapes.AXIS_AUTO, true,
			new Vec3(27.5, 65, -7.5), face(new BlockPos(25, 64, -10), Direction.UP), face(new BlockPos(22, 64, -13), Direction.UP),
			box(22, 65, -13, 25, 65, -10), new BlockPos(20, 65, -15), new BlockPos(27, 67, -8), "XZ");

		// 10. ceiling at Y 68 hanging off a gold block
		twoClick(ctx, sp, "10 ceiling floor at Y 68", preset(Preset.FLOOR, 1, 1), Shapes.AXIS_AUTO, true,
			new Vec3(23.5, 65, 2.5), face(new BlockPos(25, 69, -3), Direction.DOWN), face(new BlockPos(22, 64, 0), Direction.UP),
			box(22, 68, -3, 25, 68, 0), new BlockPos(20, 65, -5), new BlockPos(27, 70, 2), "XZ");

		// 11. stairs toward -X going up (steps + support under each step)
		Set<BlockPos> up = new HashSet<>();
		for (int i = 0; i <= 4; i++) {
			up.add(new BlockPos(50 - i, 65 + i, 0));
			if (i > 0 && i < 4) {
				up.add(new BlockPos(50 - i, 64 + i, 0));
			}
		}
		twoClick(ctx, sp, "11 stairs toward -X going up", preset(Preset.STAIRS, 1, 1), Shapes.AXIS_AUTO, true,
			new Vec3(48.5, 65, 3.5), face(new BlockPos(50, 64, 0), Direction.UP), face(new BlockPos(46, 68, 0), Direction.UP),
			up, new BlockPos(44, 65, -2), new BlockPos(52, 71, 2), "X");

		// 12. stairs toward +Z going down from a ledge
		Set<BlockPos> down = new HashSet<>();
		for (int i = 0; i <= 4; i++) {
			down.add(new BlockPos(0, 69 - i, 40 + i));
			if (i >= 2) {
				down.add(new BlockPos(0, 69 - i, 40 + i - 1));
			}
		}
		twoClick(ctx, sp, "12 stairs toward +Z going down", preset(Preset.STAIRS, 1, 1), Shapes.AXIS_AUTO, true,
			new Vec3(1.5, 69, 40.5), face(new BlockPos(0, 68, 40), Direction.UP), face(new BlockPos(0, 64, 44), Direction.UP),
			down, new BlockPos(-2, 65, 38), new BlockPos(2, 71, 46), "Z");

		// 13. pillar downward from the underside of a block
		twoClick(ctx, sp, "13 pillar downward (Y 69 to 65)", preset(Preset.PILLAR, 0, 1), Shapes.AXIS_AUTO, true,
			new Vec3(-48.5, 65, 8.5), face(new BlockPos(-50, 70, 10), Direction.DOWN), face(new BlockPos(-50, 64, 12), Direction.UP),
			box(-50, 65, 10, -50, 69, 10), new BlockPos(-53, 65, 7), new BlockPos(-47, 69, 13), "Y");

		// 14. axis lock X with sloppy aim
		twoClick(ctx, sp, "14 axis lock X, aim off to the side", preset(Preset.WALL, 2, 1), Shapes.AXIS_X, true,
			new Vec3(37.5, 65, 22.5), face(new BlockPos(35, 64, 25), Direction.UP), face(new BlockPos(40, 64, 28), Direction.UP),
			box(35, 65, 25, 40, 66, 25), new BlockPos(33, 65, 23), new BlockPos(42, 68, 30), "X");

		// 15. axis lock Z
		twoClick(ctx, sp, "15 axis lock Z, aim off to the side", preset(Preset.WALL, 2, 1), Shapes.AXIS_Z, true,
			new Vec3(-12.5, 65, -40.5), face(new BlockPos(-10, 64, -38), Direction.UP), face(new BlockPos(-14, 64, -44), Direction.UP),
			box(-10, 65, -44, -10, 66, -38), new BlockPos(-16, 65, -46), new BlockPos(-8, 68, -36), "Z");

		// 16. long wall: 90 blocks, needs walking and inventory refill (more than one stack)
		try {
			int before = 640;
			twoClick(ctx, sp, "16 long X wall 30x3 (walk + refill)", preset(Preset.WALL, 3, 1), Shapes.AXIS_AUTO, true,
				new Vec3(-14.5, 65, 47.5), face(new BlockPos(-15, 64, 50), Direction.UP), face(new BlockPos(14, 64, 50), Direction.UP),
				box(-15, 65, 50, 14, 67, 50), new BlockPos(-18, 65, 48), new BlockPos(17, 70, 52), "X");
			int after = sp.getServer().computeOnServer(RampartClientGameTest::countStone);
			ok(before - after == 90, "16 inventory used exactly 90 stone across several stacks (" + before + " -> " + after + ")");
		} catch (Throwable t) {
			ok(false, "16 crashed " + t);
		}

		// 17. panic box
		try {
			sp.getServer().runOnServer(RampartClientGameTest::giveStone);
			usePreset(ctx, new Preset("Panic", Preset.PANIC, 1, 1, false, true, true), Shapes.AXIS_AUTO, true);
			tp(ctx, sp, 55.5, 65, 55.5);
			look(ctx, new Vec3(60, 66, 55.5));
			click(ctx);
			waitBuild(ctx, sp, 200);
			Set<BlockPos> pb = new HashSet<>();
			BlockPos f = new BlockPos(55, 65, 55);
			for (int y = 0; y <= 1; y++) {
				pb.add(f.offset(1, y, 0));
				pb.add(f.offset(-1, y, 0));
				pb.add(f.offset(0, y, 1));
				pb.add(f.offset(0, y, -1));
			}
			pb.add(f.offset(1, 2, 0));
			pb.add(f.above(2));
			verify(sp, "17 panic box around the player", pb, new BlockPos(53, 65, 53), new BlockPos(57, 68, 57));
			shotSpots.add(new Object[]{"17-panic-box", f});
		} catch (Throwable t) {
			ok(false, "17 crashed " + t);
		}

		// preview screenshot with HUD: A set, aiming B, action bar shows size + axis
		try {
			sp.getServer().runOnServer(RampartClientGameTest::giveStone);
			usePreset(ctx, preset(Preset.WALL, 3, 1), Shapes.AXIS_AUTO, true);
			tp(ctx, sp, -4.5, 65, 25.5);
			look(ctx, face(new BlockPos(-8, 64, 30), Direction.UP));
			click(ctx);
			look(ctx, face(new BlockPos(2, 64, 33), Direction.UP));
			ctx.waitTicks(25);
			shot(ctx, "00-preview-ghost-and-action-bar");
			ok(ctx.computeOnClient(mc -> RapidRampartMod.preview.size()) > 3, "preview ghost shows the wall before point B");
			ctx.runOnClient(mc -> RapidRampartMod.clearSelection());
		} catch (Throwable t) {
			ok(false, "preview crashed " + t);
		}
	}

	private void guiShots(ClientGameTestContext ctx, TestSingleplayerContext sp) {
		try {
			ctx.runOnClient(mc -> {
				RampartConfig.get().resetPresets();
				RampartConfig.get().axisLock = Shapes.AXIS_AUTO;
				RapidRampartMod.clearSelection();
			});
			sp.getServer().runOnServer(RampartClientGameTest::giveStone);
			poseLook(ctx, sp, new Vec3(-3.5, 65, 33.5), new Vec3(4, 66, 50.5));
			// (a) settings menu with the preset list
			ctx.setScreen(() -> new dev.glchd.rapidrampart.RampartScreen(null));
			ctx.waitTicks(10);
			shot(ctx, "gui-settings-menu");
			ctx.setScreen(() -> null);
			ctx.waitTicks(5);
			// (b) action bar after cycling presets with Numpad -
			ctx.getInput().pressKey(RapidRampartMod.CYCLE);
			ctx.waitTicks(3);
			ctx.getInput().pressKey(RapidRampartMod.CYCLE);
			ctx.waitTicks(3);
			int active = ctx.computeOnClient(mc -> RampartConfig.get().activePreset);
			String name = ctx.computeOnClient(mc -> RampartConfig.get().active().name);
			ok(active == 2, "Numpad - cycles presets: now #" + (active + 1) + " " + name);
			shot(ctx, "gui-action-bar-preset-cycle");
			// (c) radial wheel, hovering segment 4
			ctx.setScreen(() -> new dev.glchd.rapidrampart.RampartWheelScreen(true));
			ctx.waitTicks(5);
			double[] c = ctx.computeOnClient(mc -> ((dev.glchd.rapidrampart.RampartWheelScreen) mc.gui.screen()).segmentCentre(4));
			int scale = ctx.computeOnClient(mc -> (int) mc.getWindow().getGuiScale());
			ctx.getInput().setCursorPos(c[0] * scale, c[1] * scale);
			ctx.waitTicks(5);
			shot(ctx, "gui-wheel");
			ctx.getInput().scroll(-1);
			ctx.waitTicks(3);
			int afterScroll = ctx.computeOnClient(mc -> RampartConfig.get().activePreset);
			ok(afterScroll == 3, "wheel: scrolling down moves to the next preset (" + (afterScroll + 1) + ")");
			// click segment 6 (Floor) picks it and closes the wheel
			double[] c6 = ctx.computeOnClient(mc -> ((dev.glchd.rapidrampart.RampartWheelScreen) mc.gui.screen()).segmentCentre(6));
			ctx.getInput().setCursorPos(c6[0] * scale, c6[1] * scale);
			ctx.waitTicks(3);
			ctx.getInput().pressMouse(0);
			ctx.waitTicks(5);
			boolean closed = ctx.computeOnClient(mc -> mc.gui.screen() == null);
			String picked = ctx.computeOnClient(mc -> RampartConfig.get().active().name);
			ok(closed && "Floor".equals(picked), "wheel: clicking a segment picks it and closes (" + picked + ", closed=" + closed + ")");
			// axis buttons in the wheel
			ctx.setScreen(() -> new dev.glchd.rapidrampart.RampartWheelScreen(true));
			ctx.waitTicks(5);
			shot(ctx, "gui-wheel-floor-selected");
			ctx.setScreen(() -> null);
			ctx.waitTicks(3);
		} catch (Throwable t) {
			ok(false, "gui screenshots crashed: " + t);
			LOG.error("[test] gui", t);
		}
	}

	private void shot(ClientGameTestContext ctx, String name) {
		Path p = ctx.takeScreenshot(TestScreenshotOptions.of(name).disableCounterPrefix().withDestinationDir(OUT).withSize(1280, 720));
		results.add("  shot: " + p);
	}
}
