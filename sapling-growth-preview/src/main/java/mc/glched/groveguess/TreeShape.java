package mc.glched.groveguess;

import net.minecraft.data.worldgen.features.TreeFeatures;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.grower.TreeGrower;
import net.minecraft.world.level.levelgen.feature.Feature;

/**
 * Typical vanilla 26.3 envelopes taken from {@code data/minecraft/worldgen/feature}
 * (TreeFeature trunk_placer / foliage_placer / minimum_size). The real grown
 * shape is random.
 */
final class TreeShape {
	final String name;
	final ResourceKey<Feature> featureKey;
	final int minHeight;
	final int maxHeight;
	final int canopyRadius;
	final int trunkWidth;
	final int sizeLimit;
	final int sizeLower;
	final int sizeUpper;
	final int minClippedHeight;
	final int rootRadius;
	final int rootDepth;
	final boolean ignoreVines;
	final boolean requiresMega;
	final boolean hasMega;
	final String note;

	private TreeShape(
			String name,
			ResourceKey<Feature> featureKey,
			int minHeight,
			int maxHeight,
			int canopyRadius,
			int trunkWidth,
			int sizeLimit,
			int sizeLower,
			int sizeUpper,
			int minClippedHeight,
			int rootRadius,
			int rootDepth,
			boolean ignoreVines,
			boolean requiresMega,
			boolean hasMega,
			String note
	) {
		this.name = name;
		this.featureKey = featureKey;
		this.minHeight = minHeight;
		this.maxHeight = maxHeight;
		this.canopyRadius = canopyRadius;
		this.trunkWidth = trunkWidth;
		this.sizeLimit = sizeLimit;
		this.sizeLower = sizeLower;
		this.sizeUpper = sizeUpper;
		this.minClippedHeight = minClippedHeight;
		this.rootRadius = rootRadius;
		this.rootDepth = rootDepth;
		this.ignoreVines = ignoreVines;
		this.requiresMega = requiresMega;
		this.hasMega = hasMega;
		this.note = note;
	}

	int sizeAt(int y) {
		return y < sizeLimit ? sizeLower : sizeUpper;
	}

	TreeShape withMinHeight(int minHeight) {
		if (minHeight <= 0 || minHeight == this.minHeight) {
			return this;
		}
		return new TreeShape(
				name, featureKey, minHeight, Math.max(maxHeight, minHeight),
				canopyRadius, trunkWidth, sizeLimit, sizeLower, sizeUpper,
				minClippedHeight, rootRadius, rootDepth, ignoreVines, requiresMega, hasMega, note
		);
	}

	static TreeShape forBlock(Block block, boolean mega) {
		if (block == Blocks.OAK_SAPLING) {
			return oak();
		}
		if (block == Blocks.SPRUCE_SAPLING) {
			return mega ? megaSpruce() : spruce();
		}
		if (block == Blocks.BIRCH_SAPLING) {
			return birch();
		}
		if (block == Blocks.JUNGLE_SAPLING) {
			return mega ? megaJungle() : jungle();
		}
		if (block == Blocks.ACACIA_SAPLING) {
			return acacia();
		}
		if (block == Blocks.CHERRY_SAPLING) {
			return cherry();
		}
		if (block == Blocks.DARK_OAK_SAPLING) {
			return darkOak();
		}
		if (block == Blocks.PALE_OAK_SAPLING) {
			return paleOak();
		}
		if (block == Blocks.POPLAR_SAPLING) {
			return poplar();
		}
		if (block == Blocks.MANGROVE_PROPAGULE) {
			return mangrove();
		}
		if (block == Blocks.AZALEA || block == Blocks.FLOWERING_AZALEA) {
			return azalea();
		}
		if (block == Blocks.BROWN_MUSHROOM) {
			return brownMushroom();
		}
		if (block == Blocks.RED_MUSHROOM) {
			return redMushroom();
		}
		if (block == Blocks.CRIMSON_FUNGUS) {
			return fungus("Crimson fungus", TreeFeatures.CRIMSON_FUNGUS_PLANTED);
		}
		if (block == Blocks.WARPED_FUNGUS) {
			return fungus("Warped fungus", TreeFeatures.WARPED_FUNGUS_PLANTED);
		}
		return oak();
	}

	static TreeGrower growerFor(Block block) {
		if (block == Blocks.OAK_SAPLING) {
			return TreeGrower.OAK;
		}
		if (block == Blocks.SPRUCE_SAPLING) {
			return TreeGrower.SPRUCE;
		}
		if (block == Blocks.BIRCH_SAPLING) {
			return TreeGrower.BIRCH;
		}
		if (block == Blocks.JUNGLE_SAPLING) {
			return TreeGrower.JUNGLE;
		}
		if (block == Blocks.ACACIA_SAPLING) {
			return TreeGrower.ACACIA;
		}
		if (block == Blocks.CHERRY_SAPLING) {
			return TreeGrower.CHERRY;
		}
		if (block == Blocks.DARK_OAK_SAPLING) {
			return TreeGrower.DARK_OAK;
		}
		if (block == Blocks.PALE_OAK_SAPLING) {
			return TreeGrower.PALE_OAK;
		}
		if (block == Blocks.POPLAR_SAPLING) {
			return TreeGrower.POPLAR;
		}
		if (block == Blocks.MANGROVE_PROPAGULE) {
			return TreeGrower.MANGROVE;
		}
		if (block == Blocks.AZALEA || block == Blocks.FLOWERING_AZALEA) {
			return TreeGrower.AZALEA;
		}
		return null;
	}

	static boolean isMegaOnly(Block block) {
		return block == Blocks.DARK_OAK_SAPLING || block == Blocks.PALE_OAK_SAPLING;
	}

	static boolean canBeMega(Block block) {
		return isMegaOnly(block) || block == Blocks.SPRUCE_SAPLING || block == Blocks.JUNGLE_SAPLING;
	}

	private static TreeShape oak() {
		// oak: straight 4+0-2, blob radius 2, two_layers defaults (limit 1, lower 0, upper 1)
		return new TreeShape("Oak", TreeFeatures.OAK, 4, 6, 2, 1, 1, 0, 1, -1, 0, 0, true, false, false,
				"Oak may also grow into a taller fancy oak (about 3-14 tall). The real shape is random.");
	}

	private static TreeShape spruce() {
		return new TreeShape("Spruce", TreeFeatures.SPRUCE, 5, 8, 3, 1, 2, 0, 2, -1, 0, 0, true, false, true,
				"A 2x2 of spruce saplings can grow a mega spruce instead. The real shape is random.");
	}

	private static TreeShape megaSpruce() {
		return new TreeShape("Mega spruce", TreeFeatures.MEGA_SPRUCE, 13, 29, 6, 2, 1, 1, 2, -1, 0, 0, false, false, true,
				"The real mega spruce or mega pine shape is random.");
	}

	private static TreeShape birch() {
		return new TreeShape("Birch", TreeFeatures.BIRCH, 5, 7, 2, 1, 1, 0, 1, -1, 0, 0, true, false, false,
				"The real shape is random.");
	}

	private static TreeShape jungle() {
		return new TreeShape("Jungle", TreeFeatures.JUNGLE_TREE_NO_VINE, 4, 12, 2, 1, 1, 0, 1, -1, 0, 0, true, false, true,
				"A 2x2 of jungle saplings can grow a mega jungle tree instead. The real shape is random.");
	}

	private static TreeShape megaJungle() {
		return new TreeShape("Mega jungle", TreeFeatures.MEGA_JUNGLE_TREE, 10, 31, 4, 2, 1, 1, 2, -1, 0, 0, false, false, true,
				"The real shape is random.");
	}

	private static TreeShape acacia() {
		return new TreeShape("Acacia", TreeFeatures.ACACIA, 5, 9, 4, 1, 1, 0, 2, -1, 0, 0, true, false, false,
				"Acacia trunks fork, so the canopy can sit off to one side. The real shape is random.");
	}

	private static TreeShape cherry() {
		// trunk 7-8, branches 2-4 out, foliage radius 4
		return new TreeShape("Cherry", TreeFeatures.CHERRY, 7, 8, 6, 1, 1, 0, 2, -1, 0, 0, true, false, false,
				"Cherry trees branch sideways, so the canopy is wider than the trunk. The real shape is random.");
	}

	private static TreeShape darkOak() {
		return new TreeShape("Dark oak", TreeFeatures.DARK_OAK, 6, 9, 3, 2, 1, 0, 2, -1, 0, 0, true, true, true,
				"Dark oak only grows from a 2x2 of matching saplings. The real shape is random.");
	}

	private static TreeShape paleOak() {
		return new TreeShape("Pale oak", TreeFeatures.PALE_OAK_BONEMEAL, 6, 9, 3, 2, 1, 0, 2, -1, 0, 0, true, true, true,
				"Pale oak only grows from a 2x2 of matching saplings. The real shape is random.");
	}

	private static TreeShape poplar() {
		return new TreeShape("Poplar", TreeFeatures.RED_POPLAR, 7, 11, 6, 1, 1, 0, 2, -1, 0, 0, true, false, false,
				"Poplar color (red, orange, or yellow) is chosen at random. The real shape is random.");
	}

	private static TreeShape mangrove() {
		// trunk 2+0-1+0-4, plus root trunk_offset_y 1-3; roots up to width 8, length 15
		return new TreeShape("Mangrove", TreeFeatures.MANGROVE, 4, 12, 4, 1, 2, 0, 2, -1, 8, 8, true, false, false,
				"Mangrove may also grow tall (much taller, with wider roots). Roots spread through mud and water. The real shape is random.");
	}

	private static TreeShape azalea() {
		return new TreeShape("Azalea", TreeFeatures.AZALEA_TREE, 4, 6, 3, 1, 1, 0, 1, -1, 0, 0, true, false, false,
				"Azalea trees only grow from bonemeal, and need clear space two blocks above the minimum trunk height. The real shape is random.");
	}

	private static TreeShape brownMushroom() {
		return new TreeShape("Huge brown mushroom", TreeFeatures.HUGE_BROWN_MUSHROOM, 5, 7, 3, 1, 1, 0, 1, -1, 0, 0, true, false, false,
				"Huge mushrooms grow from bonemeal. The real height is random.");
	}

	private static TreeShape redMushroom() {
		return new TreeShape("Huge red mushroom", TreeFeatures.HUGE_RED_MUSHROOM, 5, 7, 2, 1, 1, 0, 1, -1, 0, 0, true, false, false,
				"Huge mushrooms grow from bonemeal. The real height is random.");
	}

	private static TreeShape fungus(String name, ResourceKey<Feature> key) {
		// HugeFungusFeature planted height is Mth.nextInt(random, 4, 13)
		return new TreeShape(name, key, 4, 13, 3, 1, 1, 0, 1, -1, 0, 0, true, false, false,
				"Huge fungi grow from bonemeal only when planted on matching nylium. The real height is random (4-13).");
	}
}
