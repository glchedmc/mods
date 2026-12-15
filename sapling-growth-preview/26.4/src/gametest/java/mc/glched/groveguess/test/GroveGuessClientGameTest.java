package mc.glched.groveguess.test;

import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.BoneMealItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SaplingBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.clock.ClockTimeMarkers;
import net.minecraft.world.clock.WorldClocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class GroveGuessClientGameTest implements FabricClientGameTest {
	private static final Logger LOG = LoggerFactory.getLogger("GroveGuessTest");
	private static final Path SHOTS = Path.of("/workspace/port-26.4/test-out/tree-test/screenshots");
	private static final Path REPORT = Path.of("/workspace/port-26.4/test-out/tree-test/report.txt");
	private static final int SOIL_Y = 64;
	private static final int PLACE_Y = 65;
	private static final int PLOT = 24;

	private final List<String> report = new ArrayList<>();
	private final List<String> failures = new ArrayList<>();

	private record Case(
			String id,
			String expectedShape,
			Item item,
			Block plant,
			Block soil,
			boolean mega,
			boolean expectGrow
	) {}

	@Override
	public void runTest(ClientGameTestContext ctx) {
		try {
			Files.createDirectories(SHOTS);
		} catch (Exception e) {
			throw new RuntimeException(e);
		}

		List<Case> cases = List.of(
				new Case("oak", "Oak", Items.OAK_SAPLING, Blocks.OAK_SAPLING, Blocks.GRASS_BLOCK, false, true),
				new Case("birch", "Birch", Items.BIRCH_SAPLING, Blocks.BIRCH_SAPLING, Blocks.GRASS_BLOCK, false, true),
				new Case("spruce", "Spruce", Items.SPRUCE_SAPLING, Blocks.SPRUCE_SAPLING, Blocks.GRASS_BLOCK, false, true),
				new Case("jungle", "Jungle", Items.JUNGLE_SAPLING, Blocks.JUNGLE_SAPLING, Blocks.GRASS_BLOCK, false, true),
				new Case("acacia", "Acacia", Items.ACACIA_SAPLING, Blocks.ACACIA_SAPLING, Blocks.GRASS_BLOCK, false, true),
				new Case("dark-oak-single", "Dark oak", Items.DARK_OAK_SAPLING, Blocks.DARK_OAK_SAPLING, Blocks.GRASS_BLOCK, false, false),
				new Case("dark-oak-2x2", "Dark oak", Items.DARK_OAK_SAPLING, Blocks.DARK_OAK_SAPLING, Blocks.GRASS_BLOCK, true, true),
				new Case("cherry", "Cherry", Items.CHERRY_SAPLING, Blocks.CHERRY_SAPLING, Blocks.GRASS_BLOCK, false, true),
				new Case("mangrove", "Mangrove", Items.MANGROVE_PROPAGULE, Blocks.MANGROVE_PROPAGULE, Blocks.MUD, false, true),
				new Case("pale-oak-2x2", "Pale oak", Items.PALE_OAK_SAPLING, Blocks.PALE_OAK_SAPLING, Blocks.GRASS_BLOCK, true, true),
				new Case("spruce-2x2", "Mega spruce", Items.SPRUCE_SAPLING, Blocks.SPRUCE_SAPLING, Blocks.GRASS_BLOCK, true, true),
				new Case("jungle-2x2", "Mega jungle", Items.JUNGLE_SAPLING, Blocks.JUNGLE_SAPLING, Blocks.GRASS_BLOCK, true, true),
				new Case("poplar", "Poplar", Items.POPLAR_SAPLING, Blocks.POPLAR_SAPLING, Blocks.GRASS_BLOCK, false, true)
		);

		try (TestSingleplayerContext sp = ctx.worldBuilder()
				.setUseConsistentSettings(true)
				.adjustSettings(state -> {
					for (var list : List.of(state.getNormalPresetList(), state.getAltPresetList())) {
						for (var entry : list) {
							if (entry.preset() != null && entry.preset().is(WorldPresets.FLAT)) {
								state.setWorldType(entry);
								LOG.info("[test] selected FLAT world preset");
								return;
							}
						}
					}
					LOG.warn("[test] FLAT preset not found; using default world type");
				})
				.create()) {

			sp.getConnection().waitForChunksRender();
			ctx.waitTicks(10);
			ctx.getInput().resizeWindow(1280, 720);

			sp.getServer().runOnServer(s -> {
				try {
					s.getGameRules().set(GameRules.ADVANCE_TIME, false, s);
					s.getGameRules().set(GameRules.ADVANCE_WEATHER, false, s);
				} catch (Throwable t) {
					LOG.warn("[test] could not set game rules: {}", t.toString());
				}
				try {
					s.clockManager().moveToTimeMarker(s.registryAccess().getOrThrow(WorldClocks.OVERWORLD), ClockTimeMarkers.NOON);
				} catch (Throwable t) {
					LOG.warn("[test] moveToTimeMarker failed: {}", t.toString());
				}
				try {
					s.setWeatherParameters(999999, 0, false, false);
				} catch (Throwable t) {
					LOG.warn("[test] setWeatherParameters failed: {}", t.toString());
				}
				ServerLevel level = s.overworld();
				ServerPlayer p = s.getPlayerList().getPlayers().getFirst();
				p.setGameMode(GameType.CREATIVE);
				p.getAbilities().flying = true;
				p.getAbilities().mayfly = true;
				p.onUpdateAbilities();
				extendReach(p);
				buildPlots(level, cases);
			});
			ctx.runOnClient(mc -> {
				if (mc.player != null) {
					mc.player.getAbilities().flying = true;
					mc.player.getAbilities().mayfly = true;
					extendReach(mc.player);
				}
			});

			ctx.waitTicks(10);
			sp.getConnection().waitForChunksRender();

			for (int i = 0; i < cases.size(); i++) {
				runCase(ctx, sp, cases.get(i), i);
			}

			writeReport();
			if (!failures.isEmpty()) {
				throw new AssertionError("Sapling Growth Preview failures: " + String.join(" | ", failures));
			}
			LOG.info("[test] all cases passed, screenshots in {}", SHOTS);
		}
	}

	private static void buildPlots(ServerLevel level, List<Case> cases) {
		int minX = -16;
		int maxX = cases.size() * PLOT + 16;
		int minZ = -20;
		int maxZ = 24;
		for (int x = minX; x <= maxX; x++) {
			for (int z = minZ; z <= maxZ; z++) {
				level.setBlockAndUpdate(new BlockPos(x, SOIL_Y, z), Blocks.GRASS_BLOCK.defaultBlockState());
				for (int y = PLACE_Y; y <= SOIL_Y + 40; y++) {
					level.setBlockAndUpdate(new BlockPos(x, y, z), Blocks.AIR.defaultBlockState());
				}
			}
		}
		for (int i = 0; i < cases.size(); i++) {
			Case c = cases.get(i);
			int ox = i * PLOT;
			int size = c.mega ? 2 : 1;
			for (int dx = -2; dx <= size + 2; dx++) {
				for (int dz = -2; dz <= size + 2; dz++) {
					level.setBlockAndUpdate(new BlockPos(ox + dx, SOIL_Y, dz), c.soil.defaultBlockState());
				}
			}
		}
	}

	private void runCase(ClientGameTestContext ctx, TestSingleplayerContext sp, Case c, int index) {
		int originX = index * PLOT;
		int originZ = 0;
		BlockPos placePos = new BlockPos(originX, PLACE_Y, originZ);
		LOG.info("[test] ===== {} at {} =====", c.id, placePos);

		if (c.mega && c.expectGrow) {
			sp.getServer().runOnServer(s -> {
				ServerLevel level = s.overworld();
				level.setBlockAndUpdate(placePos.offset(1, 0, 0), c.plant.defaultBlockState());
				level.setBlockAndUpdate(placePos.offset(0, 0, 1), c.plant.defaultBlockState());
				level.setBlockAndUpdate(placePos.offset(1, 0, 1), c.plant.defaultBlockState());
			});
			ctx.waitTicks(5);
		}

		giveAndLook(ctx, sp, c.item, placePos);
		ctx.waitTicks(8);
		sp.getConnection().waitForChunksRender();
		ctx.waitTicks(12);

		PreviewSnap snap = ctx.computeOnClient(GroveGuessClientGameTest::readPreview);
		String hit = ctx.computeOnClient(mc -> describeHit(mc));
		LOG.info("[test] {} hit={} preview={}", c.id, hit, snap);
		note(c.id + " preview: " + snap + " hit=" + hit);

		if (snap == null) {
			fail(c.id + ": no preview while holding " + c.id + " and looking at soil");
		} else {
			if (snap.canGrow != c.expectGrow) {
				fail(c.id + ": expected canGrow=" + c.expectGrow + " but got " + snap.canGrow + " (" + snap.headline + "; " + snap.reasons + ")");
			}
			if (snap.shapeName == null || !snap.shapeName.toLowerCase().contains(c.expectedShape.toLowerCase())) {
				fail(c.id + ": expected shape '" + c.expectedShape + "' but got '" + snap.shapeName + "'");
			}
		}

		shot(ctx, String.format("%02d-%s-preview", index + 1, c.id));

		if (!c.expectGrow) {
			return;
		}

		sp.getServer().runOnServer(s -> {
			ServerLevel level = s.overworld();
			level.setBlockAndUpdate(placePos, c.plant.defaultBlockState());
			if (c.mega) {
				level.setBlockAndUpdate(placePos.offset(1, 0, 0), c.plant.defaultBlockState());
				level.setBlockAndUpdate(placePos.offset(0, 0, 1), c.plant.defaultBlockState());
				level.setBlockAndUpdate(placePos.offset(1, 0, 1), c.plant.defaultBlockState());
			}
			boolean grew = forceGrow(level, placePos, c.plant, c.mega);
			LOG.info("[test] {} grew={}", c.id, grew);
			if (!grew) {
				clearPlotAir(level, originX, c.mega);
				level.setBlockAndUpdate(placePos, c.plant.defaultBlockState());
				if (c.mega) {
					level.setBlockAndUpdate(placePos.offset(1, 0, 0), c.plant.defaultBlockState());
					level.setBlockAndUpdate(placePos.offset(0, 0, 1), c.plant.defaultBlockState());
					level.setBlockAndUpdate(placePos.offset(1, 0, 1), c.plant.defaultBlockState());
				}
				grew = forceGrow(level, placePos, c.plant, c.mega);
				LOG.info("[test] {} retry grew={}", c.id, grew);
			}
		});
		ctx.waitTicks(10);
		sp.getConnection().waitForChunksRender();

		giveAndLookFromBack(ctx, sp, placePos, c.mega, snap);
		ctx.waitTicks(8);
		sp.getConnection().waitForChunksRender();
		ctx.waitTicks(12);
		shot(ctx, String.format("%02d-%s-grown", index + 1, c.id));

		final GrowStats[] box = new GrowStats[1];
		sp.getServer().runOnServer(s -> box[0] = measureServer(s.overworld(), placePos, c.mega, snap));
		GrowStats stats = box[0];
		LOG.info("[test] {} grow stats {}", c.id, stats);
		note(c.id + " grown: " + stats);

		if (stats == null || stats.treeBlocks == 0) {
			fail(c.id + ": tree did not grow after bonemeal");
		} else {
			double inside = stats.inside / (double) stats.treeBlocks;
			if (inside < 0.5 && stats.inside < 8) {
				fail(c.id + ": grown tree barely overlaps typical envelope " + stats);
			} else if (inside < 0.7) {
				note(c.id + ": loose match (" + percent(inside) + " inside typical envelope; random variants can overflow)");
			} else {
				note(c.id + ": envelope match " + percent(inside) + " inside typical bounds");
			}
		}
	}

	private static void clearPlotAir(ServerLevel level, int originX, boolean mega) {
		int size = mega ? 2 : 1;
		for (int x = originX - 10; x <= originX + size + 10; x++) {
			for (int z = -10; z <= size + 10; z++) {
				for (int y = PLACE_Y; y <= SOIL_Y + 40; y++) {
					level.setBlockAndUpdate(new BlockPos(x, y, z), Blocks.AIR.defaultBlockState());
				}
			}
		}
	}

	private static boolean forceGrow(ServerLevel level, BlockPos placePos, Block plant, boolean mega) {
		ItemStack meal = new ItemStack(Items.BONE_MEAL, 64);
		for (int attempt = 0; attempt < 40; attempt++) {
			if (!isPlant(level.getBlockState(placePos), plant)) {
				return hasTree(level, placePos, mega);
			}
			BlockState state = level.getBlockState(placePos);
			if (state.getBlock() instanceof SaplingBlock sapling) {
				sapling.advanceTree(level, placePos, state, level.getRandom());
			} else {
				BoneMealItem.growCrop(meal, level, placePos);
			}
		}
		return hasTree(level, placePos, mega);
	}

	private static boolean isPlant(BlockState state, Block plant) {
		return state.is(plant);
	}

	private static boolean hasTree(ServerLevel level, BlockPos origin, boolean mega) {
		int radius = mega ? 10 : 8;
		int height = mega ? 36 : 20;
		for (int x = origin.getX() - radius; x <= origin.getX() + radius + 1; x++) {
			for (int z = origin.getZ() - radius; z <= origin.getZ() + radius + 1; z++) {
				for (int y = origin.getY(); y <= origin.getY() + height; y++) {
					if (isTreeBlock(level.getBlockState(new BlockPos(x, y, z)))) {
						return true;
					}
				}
			}
		}
		return false;
	}

	private static boolean isTreeBlock(BlockState state) {
		return state.is(BlockTags.LOGS)
				|| state.is(BlockTags.LEAVES)
				|| state.is(Blocks.MANGROVE_ROOTS)
				|| state.is(Blocks.MUDDY_MANGROVE_ROOTS)
				|| state.is(Blocks.MANGROVE_PROPAGULE);
	}


	private static void extendReach(net.minecraft.world.entity.player.Player p) {
		var inst = p.getAttribute(Attributes.BLOCK_INTERACTION_RANGE);
		if (inst == null) {
			return;
		}
		inst.addOrUpdateTransientModifier(new AttributeModifier(
				Identifier.fromNamespaceAndPath("grove-guess-test", "long_reach"),
				20.0,
				AttributeModifier.Operation.ADD_VALUE
		));
	}

	private void giveAndLook(ClientGameTestContext ctx, TestSingleplayerContext sp, Item item, BlockPos placePos) {
		// Stand northwest of the empty spot so pre-placed 2x2 saplings (+x/+z) do not block the ray.
		// Stay high and back far enough that the typical envelope is in frame, but steep enough
		// to still hit the top face of the soil.
		BlockPos soil = placePos.below();
		double px = placePos.getX() - 3.2;
		double py = PLACE_Y + 4.2;
		double pz = placePos.getZ() - 4.4;
		Vec3 target = new Vec3(soil.getX() + 0.5, soil.getY() + 0.99, soil.getZ() + 0.5);

		sp.getServer().runOnServer(s -> {
			ServerPlayer p = s.getPlayerList().getPlayers().getFirst();
			p.getAbilities().flying = true;
			p.onUpdateAbilities();
			p.getInventory().setItem(0, new ItemStack(item, 16));
			p.getInventory().setSelectedSlot(0);
			p.teleportTo(px, py, pz);
			p.lookAt(EntityAnchorArgument.Anchor.EYES, target);
		});
		ctx.runOnClient(mc -> {
			if (mc.player == null) {
				return;
			}
			mc.player.getAbilities().flying = true;
			mc.player.getInventory().setItem(0, new ItemStack(item, 16));
			mc.player.getInventory().setSelectedSlot(0);
			mc.player.teleportTo(px, py, pz);
			mc.player.lookAt(EntityAnchorArgument.Anchor.EYES, target);
		});
	}

	private void giveAndLookFromBack(ClientGameTestContext ctx, TestSingleplayerContext sp, BlockPos placePos, boolean mega, PreviewSnap snap) {
		int height = snap != null ? Math.max(8, snap.maxHeight + 2) : (mega ? 22 : 10);
		double back = mega ? 22.0 : 11.0;
		double px = placePos.getX() + (mega ? 1.0 : 0.5) + back * 0.35;
		double py = PLACE_Y + Math.max(6.0, height * 0.35);
		double pz = placePos.getZ() + (mega ? 1.0 : 0.5) + back;
		Vec3 target = new Vec3(
				placePos.getX() + (mega ? 1.0 : 0.5),
				PLACE_Y + height * 0.4,
				placePos.getZ() + (mega ? 1.0 : 0.5)
		);
		sp.getServer().runOnServer(s -> {
			ServerPlayer p = s.getPlayerList().getPlayers().getFirst();
			p.getInventory().setItem(0, ItemStack.EMPTY);
			p.getInventory().setSelectedSlot(0);
			p.teleportTo(px, py, pz);
			p.lookAt(EntityAnchorArgument.Anchor.EYES, target);
		});
		ctx.runOnClient(mc -> {
			if (mc.player == null) {
				return;
			}
			mc.player.getInventory().setItem(0, ItemStack.EMPTY);
			mc.player.getInventory().setSelectedSlot(0);
			mc.player.teleportTo(px, py, pz);
			mc.player.lookAt(EntityAnchorArgument.Anchor.EYES, target);
		});
	}

	private static String describeHit(Minecraft mc) {
		if (mc.hitResult == null) {
			return "null";
		}
		if (mc.hitResult.getType() != HitResult.Type.BLOCK) {
			return mc.hitResult.getType().name();
		}
		BlockHitResult hit = (BlockHitResult) mc.hitResult;
		BlockState state = mc.level != null ? mc.level.getBlockState(hit.getBlockPos()) : null;
		return hit.getBlockPos() + " face=" + hit.getDirection() + " block=" + (state == null ? "?" : state.getBlock());
	}


	private static Field fieldOf(Class<?> cls, String name) throws Exception {
		Field f = cls.getDeclaredField(name);
		f.setAccessible(true);
		return f;
	}

	private static PreviewSnap readPreview(Minecraft mc) {
		try {
			Class<?> cls = Class.forName("mc.glched.groveguess.GroveGuessClient");
			Field field = cls.getDeclaredField("preview");
			field.setAccessible(true);
			Object preview = field.get(null);
			if (preview == null) {
				return null;
			}
			Class<?> pcls = preview.getClass();
			Field canGrowF = fieldOf(pcls, "canGrow");
			Field headlineF = fieldOf(pcls, "headline");
			Field shapeF = fieldOf(pcls, "shape");
			Field originF = fieldOf(pcls, "origin");
			Field placeF = fieldOf(pcls, "placePos");
			Field reasonsF = fieldOf(pcls, "reasons");
			boolean canGrow = canGrowF.getBoolean(preview);
			String headline = String.valueOf(headlineF.get(preview));
			Object shape = shapeF.get(preview);
			String shapeName = shape == null ? null : String.valueOf(fieldOf(shape.getClass(), "name").get(shape));
			int minHeight = shape == null ? 0 : fieldOf(shape.getClass(), "minHeight").getInt(shape);
			int maxHeight = shape == null ? 0 : fieldOf(shape.getClass(), "maxHeight").getInt(shape);
			int canopy = shape == null ? 0 : fieldOf(shape.getClass(), "canopyRadius").getInt(shape);
			int trunkW = shape == null ? 1 : fieldOf(shape.getClass(), "trunkWidth").getInt(shape);
			int rootR = shape == null ? 0 : fieldOf(shape.getClass(), "rootRadius").getInt(shape);
			int rootD = shape == null ? 0 : fieldOf(shape.getClass(), "rootDepth").getInt(shape);
			BlockPos origin = (BlockPos) originF.get(preview);
			BlockPos placePos = (BlockPos) placeF.get(preview);
			@SuppressWarnings("unchecked")
			List<String> reasons = (List<String>) reasonsF.get(preview);
			return new PreviewSnap(canGrow, headline, shapeName, minHeight, maxHeight, canopy, trunkW, rootR, rootD, origin, placePos, reasons);
		} catch (Exception e) {
			LOG.warn("[test] reflection failed: {}", e.toString());
			return null;
		}
	}

	private static GrowStats measureServer(ServerLevel level, BlockPos placePos, boolean mega, PreviewSnap snap) {
		PreviewSnap env = snap;
		if (env == null) {
			int maxH = mega ? 29 : 12;
			int canopy = mega ? 6 : 4;
			int trunk = mega ? 2 : 1;
			env = new PreviewSnap(true, "?", "unknown", 4, maxH, canopy, trunk, mega ? 0 : 0, 0, placePos, placePos, List.of());
		}
		BlockPos origin = env.origin != null ? env.origin : placePos;
		int radius = Math.max(env.canopy + env.trunkW + 8, env.rootR + 4);
		int minY = origin.getY() - Math.max(0, env.rootD);
		int maxY = origin.getY() + Math.max(env.maxHeight + 8, 16);
		int tree = 0;
		int inside = 0;
		int maxTY = Integer.MIN_VALUE;
		for (int x = origin.getX() - radius; x <= origin.getX() + radius; x++) {
			for (int z = origin.getZ() - radius; z <= origin.getZ() + radius; z++) {
				for (int y = minY; y <= maxY; y++) {
					BlockPos pos = new BlockPos(x, y, z);
					if (!isTreeBlock(level.getBlockState(pos))) {
						continue;
					}
					tree++;
					if (y > maxTY) maxTY = y;
					if (insideEnvelope(pos, origin, env)) {
						inside++;
					}
				}
			}
		}
		int height = tree == 0 ? 0 : (maxTY - origin.getY() + 1);
		return new GrowStats(tree, inside, height, env.minHeight, env.maxHeight, env.shapeName);
	}

	private static boolean insideEnvelope(BlockPos pos, BlockPos origin, PreviewSnap snap) {
		int trunkW = Math.max(1, snap.trunkW);
		int minX = origin.getX() - snap.canopy;
		int maxX = origin.getX() + trunkW + snap.canopy - 1;
		int minZ = origin.getZ() - snap.canopy;
		int maxZ = origin.getZ() + trunkW + snap.canopy - 1;
		int minY = origin.getY();
		int maxY = origin.getY() + snap.maxHeight + 1;
		if (snap.rootR > 0 && pos.getY() < origin.getY()) {
			minX = origin.getX() - snap.rootR;
			maxX = origin.getX() + snap.rootR;
			minZ = origin.getZ() - snap.rootR;
			maxZ = origin.getZ() + snap.rootR;
			minY = origin.getY() - snap.rootD;
			maxY = origin.getY();
		}
		minX -= 1;
		minZ -= 1;
		maxX += 1;
		maxZ += 1;
		maxY += 2;
		return pos.getX() >= minX && pos.getX() <= maxX
				&& pos.getZ() >= minZ && pos.getZ() <= maxZ
				&& pos.getY() >= minY && pos.getY() <= maxY;
	}

	private static void shot(ClientGameTestContext ctx, String name) {
		Path path = ctx.takeScreenshot(TestScreenshotOptions.of(name)
				.disableCounterPrefix()
				.withDestinationDir(SHOTS)
				.withSize(1280, 720));
		LOG.info("[test] screenshot {} -> {}", name, path);
	}

	private void note(String line) {
		report.add(line);
		LOG.info("[test] {}", line);
	}

	private void fail(String line) {
		failures.add(line);
		report.add("FAIL: " + line);
		LOG.error("[test] FAIL: {}", line);
	}

	private void writeReport() {
		try {
			StringBuilder sb = new StringBuilder();
			for (String line : report) {
				sb.append(line).append('\n');
			}
			if (failures.isEmpty()) {
				sb.append("RESULT: PASS\n");
			} else {
				sb.append("RESULT: FAIL (").append(failures.size()).append(")\n");
			}
			Files.writeString(REPORT, sb.toString());
		} catch (Exception e) {
			LOG.warn("[test] could not write report: {}", e.toString());
		}
	}

	private static String percent(double v) {
		return String.format("%.0f%%", v * 100);
	}

	private record PreviewSnap(
			boolean canGrow,
			String headline,
			String shapeName,
			int minHeight,
			int maxHeight,
			int canopy,
			int trunkW,
			int rootR,
			int rootD,
			BlockPos origin,
			BlockPos placePos,
			List<String> reasons
	) {
		@Override
		public String toString() {
			return "canGrow=" + canGrow + " shape=" + shapeName + " h=" + minHeight + "-" + maxHeight
					+ " canopy=" + canopy + " trunk=" + trunkW + " origin=" + origin + " place=" + placePos
					+ " headline=" + headline + " reasons=" + reasons;
		}
	}

	private record GrowStats(int treeBlocks, int inside, int height, int predMin, int predMax, String shape) {
		@Override
		public String toString() {
			return "blocks=" + treeBlocks + " inside=" + inside + " height=" + height
					+ " predicted=" + predMin + "-" + predMax + " shape=" + shape;
		}
	}
}
