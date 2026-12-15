package mc.glched.groveguess;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.AzaleaBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.MangrovePropaguleBlock;
import net.minecraft.world.level.block.MushroomBlock;
import net.minecraft.world.level.block.NetherFungusBlock;
import net.minecraft.world.level.block.SaplingBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.feature.TreeFeature;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

final class GroveGuessAnalyzer {
	private GroveGuessAnalyzer() {
	}

	static GroveGuessPreview analyze(Minecraft client) {
		if (client.level == null || client.player == null || client.hitResult == null) {
			return null;
		}
		if (client.hitResult.getType() != HitResult.Type.BLOCK) {
			return null;
		}

		ItemStack held = heldPlant(client.player);
		if (held.isEmpty() || !(held.getItem() instanceof BlockItem blockItem)) {
			return null;
		}
		Block plant = blockItem.getBlock();
		if (!isSupportedPlant(plant)) {
			return null;
		}

		BlockHitResult hit = (BlockHitResult) client.hitResult;
		Level level = client.level;
		Placement placement = resolvePlacement(level, plant, hit);
		if (placement == null) {
			return null;
		}

		return evaluate(level, plant, placement);
	}

	private static ItemStack heldPlant(LocalPlayer player) {
		ItemStack main = player.getMainHandItem();
		if (isPlantStack(main)) {
			return main;
		}
		ItemStack off = player.getOffhandItem();
		if (isPlantStack(off)) {
			return off;
		}
		return ItemStack.EMPTY;
	}

	private static boolean isPlantStack(ItemStack stack) {
		return !stack.isEmpty()
				&& stack.getItem() instanceof BlockItem blockItem
				&& isSupportedPlant(blockItem.getBlock());
	}

	static boolean isSupportedPlant(Block block) {
		return block instanceof SaplingBlock
				|| block instanceof AzaleaBlock
				|| block instanceof MushroomBlock
				|| block instanceof NetherFungusBlock;
	}

	private static Placement resolvePlacement(Level level, Block plant, BlockHitResult hit) {
		BlockPos clicked = hit.getBlockPos();
		Direction face = hit.getDirection();
		BlockState clickedState = level.getBlockState(clicked);

		if (plant instanceof MangrovePropaguleBlock && face == Direction.DOWN
				&& clickedState.is(BlockTags.SUPPORTS_HANGING_MANGROVE_PROPAGULE)) {
			BlockPos placePos = clicked.relative(face);
			if (!isReplaceable(level.getBlockState(placePos))) {
				return null;
			}
			BlockState hanging = plant.defaultBlockState().setValue(MangrovePropaguleBlock.HANGING, true);
			if (!hanging.canSurvive(level, placePos)) {
				return null;
			}
			return new Placement(placePos, true);
		}

		BlockPos placePos;
		if (clickedState.canBeReplaced()) {
			placePos = clicked;
		} else {
			placePos = clicked.relative(face);
		}
		BlockState at = level.getBlockState(placePos);
		if (!isReplaceable(at)) {
			return null;
		}
		BlockState placeState = plant.defaultBlockState();
		if (!placeState.canSurvive(level, placePos)) {
			return null;
		}
		if (!at.getFluidState().isEmpty() && !(plant instanceof MangrovePropaguleBlock)) {
			return null;
		}
		return new Placement(placePos, false);
	}

	private static boolean isReplaceable(BlockState state) {
		return state.isAir() || state.canBeReplaced();
	}

	private static GroveGuessPreview evaluate(Level level, Block plant, Placement placement) {
		BlockPos placePos = placement.pos;
		boolean hanging = placement.hanging;
		int light = level.getMaxLocalRawBrightness(placePos.above());
		List<String> reasons = new ArrayList<>();
		boolean canGrow = true;

		boolean megaReady = false;
		BlockPos origin = placePos;
		if (TreeShape.canBeMega(plant) && !hanging) {
			MegaFit fit = findMegaFit(level, plant, placePos);
			megaReady = fit.complete;
			origin = fit.origin;
			if (TreeShape.isMegaOnly(plant)) {
				if (megaReady) {
					reasons.add("2x2: yes, three matching saplings are already in place.");
				} else {
					reasons.add("2x2: no, this tree needs three more matching saplings in a 2x2 with this spot.");
					canGrow = false;
				}
			} else if (megaReady) {
				reasons.add("2x2: yes, a mega tree can grow here.");
			} else {
				reasons.add("2x2: no matching 2x2, so a single tree would grow.");
			}
		}

		TreeShape shape = TreeShape.forBlock(plant, megaReady && TreeShape.canBeMega(plant));
		shape = refineHeight(level, shape);

		if (hanging) {
			reasons.add("Hanging: a hanging propagule only matures; plant it on soil to grow a mangrove.");
			canGrow = false;
		} else {
			addSoilReason(reasons, level, plant, placePos);
			canGrow &= addLightReason(reasons, level, plant, placePos, light);
			canGrow &= addSpecialReasons(reasons, level, plant, placePos, shape);
			canGrow &= addRoomReason(reasons, level, origin, shape);
		}

		String headline = canGrow ? "Can grow: yes" : "Can grow: no";
		if (!hanging) {
			reasons.add(shape.note);
		}
		return new GroveGuessPreview(placePos, origin, plant, shape, canGrow, hanging, megaReady, light, reasons, headline);
	}

	private static void addSoilReason(List<String> reasons, Level level, Block plant, BlockPos placePos) {
		BlockState soil = level.getBlockState(placePos.below());
		String soilName = soil.getBlock().getName().getString();
		if (plant instanceof AzaleaBlock) {
			reasons.add("Soil: yes, " + soilName + " is in the azalea support tag.");
		} else if (plant instanceof MangrovePropaguleBlock) {
			reasons.add("Soil: yes, " + soilName + " is in the mangrove propagule support tag.");
		} else if (plant instanceof NetherFungusBlock) {
			boolean growBlock = isFungusGrowBlock(plant, soil);
			if (growBlock) {
				reasons.add("Soil: yes, " + soilName + " is the matching nylium this fungus grows on.");
			} else {
				reasons.add("Soil: placeable on " + soilName + ", but huge fungi only grow on matching nylium.");
			}
		} else if (plant instanceof MushroomBlock) {
			if (soil.is(BlockTags.OVERRIDES_MUSHROOM_LIGHT_REQUIREMENT)) {
				reasons.add("Soil: yes, " + soilName + " supports mushrooms and skips the light cap.");
			} else {
				reasons.add("Soil: yes, " + soilName + " is a solid surface mushrooms can sit on.");
			}
		} else {
			// VegetationBlock.mayPlaceOn uses BlockTags.SUPPORTS_VEGETATION in 26.3 (not the dirt tag).
			reasons.add("Soil: yes, " + soilName + " is in the vegetation support tag.");
		}
	}

	private static boolean addLightReason(List<String> reasons, Level level, Block plant, BlockPos placePos, int light) {
		if (plant instanceof MushroomBlock) {
			int raw = level.getRawBrightness(placePos, 0);
			BlockState soil = level.getBlockState(placePos.below());
			if (soil.is(BlockTags.OVERRIDES_MUSHROOM_LIGHT_REQUIREMENT)) {
				reasons.add("Light: " + raw + " (this soil overrides the mushroom light cap).");
				return true;
			}
			// canSurvive already required raw < 13 to place.
			reasons.add("Light: " + raw + " (mushrooms need less than 13 to stay planted).");
			return raw < 13;
		}
		if (plant instanceof NetherFungusBlock || plant instanceof AzaleaBlock || plant instanceof MangrovePropaguleBlock) {
			reasons.add("Light: " + light + " at the block above (this plant does not use the sapling light >= 9 rule).");
			return true;
		}
		// SaplingBlock.randomTick: getMaxLocalRawBrightness(pos.above()) >= 9
		if (light >= SaplingBlock.BRIGHTNESS_FOR_SAPLING_GROWTH) {
			reasons.add("Light: " + light + " at the block above (need >= " + SaplingBlock.BRIGHTNESS_FOR_SAPLING_GROWTH + ").");
			return true;
		}
		reasons.add("Light: " + light + " at the block above (need >= " + SaplingBlock.BRIGHTNESS_FOR_SAPLING_GROWTH + ").");
		return false;
	}

	private static boolean addSpecialReasons(List<String> reasons, Level level, Block plant, BlockPos placePos, TreeShape shape) {
		boolean ok = true;
		if (plant instanceof AzaleaBlock) {
			// AzaleaBlock.isValidBonemealTarget: pos.above(minHeight + 2) in build height, and fluid above is empty.
			BlockPos ceiling = placePos.above(shape.minHeight + 2);
			if (!level.isInsideBuildHeight(ceiling)) {
				reasons.add("Azalea: no, there is not enough height for the minimum trunk plus two extra blocks.");
				ok = false;
			} else if (!level.getFluidState(placePos.above()).isEmpty()) {
				reasons.add("Azalea: no, the block above must be empty of fluid.");
				ok = false;
			} else {
				reasons.add("Azalea: yes, the block above is clear and there is room for the minimum trunk plus two blocks.");
			}
		}
		if (plant instanceof NetherFungusBlock) {
			BlockState soil = level.getBlockState(placePos.below());
			if (!isFungusGrowBlock(plant, soil)) {
				ok = false;
			}
			if (!level.isInsideBuildHeight(placePos.above())) {
				reasons.add("Room: no, the block above is outside the world.");
				ok = false;
			}
		}
		if (plant instanceof MushroomBlock) {
			int needed = 4 + shape.canopyRadius;
			if (!level.isInsideBuildHeight(placePos.above(needed))) {
				reasons.add("Room: no, a huge mushroom needs about " + needed + " blocks of height.");
				ok = false;
			}
		}
		return ok;
	}

	private static boolean addRoomReason(List<String> reasons, Level level, BlockPos origin, TreeShape shape) {
		int free = getMaxFreeTreeHeight(level, origin, shape, shape.minHeight);
		int needed = shape.minHeight;
		if (shape.minClippedHeight >= 0) {
			needed = shape.minClippedHeight;
		}
		boolean inWorld = level.isInsideBuildHeight(origin) && level.isInsideBuildHeight(origin.above(Math.max(0, shape.minHeight - 1)));
		if (!inWorld) {
			reasons.add("Room: no, the minimum trunk would leave the world.");
			return false;
		}
		if (free < needed) {
			reasons.add("Room: no, only " + Math.max(0, free) + " blocks are free (need " + needed + " for the typical trunk, including the FeatureSize clearance).");
			return false;
		}
		reasons.add("Room: yes, at least " + free + " blocks of trunk clearance (typical trunk " + shape.minHeight + "-" + shape.maxHeight + ").");
		return true;
	}

	/**
	 * Mirrors TreeFeature.getMaxFreeTreeHeight for the minimum trunk height:
	 * at each y, FeatureSize.getSizeAtHeight is a square, and TrunkPlacer.isFree
	 * must pass (air, #replaceable_by_trees, or logs; vines fail unless ignored).
	 */
	static int getMaxFreeTreeHeight(Level level, BlockPos origin, TreeShape shape, int height) {
		for (int y = 0; y <= height + 1; y++) {
			int size = shape.sizeAt(y);
			for (int dx = -size; dx <= size; dx++) {
				for (int dz = -size; dz <= size; dz++) {
					BlockPos pos = origin.offset(dx, y, dz);
					if (!isFree(level, pos, shape.ignoreVines)) {
						return y - 2;
					}
				}
			}
		}
		return height;
	}

	static boolean isFree(Level level, BlockPos pos, boolean ignoreVines) {
		if (!level.isInsideBuildHeight(pos)) {
			return false;
		}
		BlockState state = level.getBlockState(pos);
		// TreeGrower removes the saplings before the tree feature runs, so existing
		// saplings (and azaleas / fungi) must be treated as free during preview.
		boolean valid = state.isAir()
				|| state.is(BlockTags.REPLACEABLE_BY_TREES)
				|| state.is(BlockTags.LOGS)
				|| isSupportedPlant(state.getBlock());
		if (!valid) {
			return false;
		}
		if (!ignoreVines && state.is(Blocks.VINE)) {
			return false;
		}
		return true;
	}

	static boolean isTrunkCellFree(Level level, BlockPos pos) {
		// When previewing placement the sapling isn't there yet; treat the
		// empty place-pos (and existing saplings) as free, same as REPLACEABLE_BY_TREES.
		return isFree(level, pos, true);
	}

	private static boolean isFungusGrowBlock(Block plant, BlockState soil) {
		if (plant == Blocks.CRIMSON_FUNGUS) {
			return soil.is(Blocks.CRIMSON_NYLIUM);
		}
		if (plant == Blocks.WARPED_FUNGUS) {
			return soil.is(Blocks.WARPED_NYLIUM);
		}
		return false;
	}

	/**
	 * Mirrors TreeGrower.findTwoByTwoSaplingPos: the four 2x2s that include
	 * this spot, with offsets (0,0), (0,-1), (-1,0), (-1,-1). Completing the
	 * square means the other three cells already have the same sapling block.
	 */
	static MegaFit findMegaFit(Level level, Block plant, BlockPos placePos) {
		MegaFit best = new MegaFit(placePos, 0, false);
		int[] offs = {0, -1};
		for (int ox : offs) {
			for (int oz : offs) {
				int matching = 0;
				boolean complete = true;
				for (int dx = 0; dx <= 1; dx++) {
					for (int dz = 0; dz <= 1; dz++) {
						BlockPos cell = placePos.offset(ox + dx, 0, oz + dz);
						boolean here = cell.equals(placePos);
						boolean match = here || level.getBlockState(cell).is(plant);
						if (match) {
							matching++;
						} else {
							complete = false;
						}
					}
				}
				BlockPos origin = placePos.offset(ox, 0, oz);
				if (complete) {
					return new MegaFit(origin, matching, true);
				}
				if (matching > best.matching) {
					best = new MegaFit(origin, matching, false);
				}
			}
		}
		return best;
	}

	private static TreeShape refineHeight(Level level, TreeShape shape) {
		try {
			var feature = level.registryAccess()
					.lookupOrThrow(Registries.FEATURE)
					.getOptional(shape.featureKey)
					.orElse(null);
			if (feature instanceof TreeFeature tree) {
				int base = tree.trunkPlacer().getBaseHeight();
				if (base > 0) {
					return shape.withMinHeight(base);
				}
			}
		} catch (Exception ignored) {
			// Feature registry is not always present on the client; hardcoded values stay.
		}
		return shape;
	}

	private record Placement(BlockPos pos, boolean hanging) {
	}

	static final class MegaFit {
		final BlockPos origin;
		final int matching;
		final boolean complete;

		MegaFit(BlockPos origin, int matching, boolean complete) {
			this.origin = origin;
			this.matching = matching;
			this.complete = complete;
		}
	}
}
