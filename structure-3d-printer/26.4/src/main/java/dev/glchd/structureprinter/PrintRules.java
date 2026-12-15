package dev.glchd.structureprinter;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FlowerPotBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.SlabType;

/** Which item (and how many) a block costs, and how two-part blocks (doors, beds, tall plants) are paired. */
public final class PrintRules {
	private PrintRules() {}

	/** True for water / lava / bubble columns: never printed in survival (buckets would have to come back). */
	public static boolean isFluidBlock(BlockState st) {
		Block b = st.getBlock();
		return b == Blocks.WATER || b == Blocks.LAVA || b == Blocks.BUBBLE_COLUMN;
	}

	public static Item itemFor(BlockState st) {
		Block b = st.getBlock();
		if (b == Blocks.WATER || b == Blocks.BUBBLE_COLUMN) {
			return Items.WATER_BUCKET;
		}
		if (b == Blocks.LAVA) {
			return Items.LAVA_BUCKET;
		}
		if (b instanceof FlowerPotBlock) {
			return Items.FLOWER_POT;
		}
		return b.asItem();
	}

	/** Items one block of this state costs; 0 = the free half of a two-part block (paid by its other half). */
	public static int countFor(BlockState st) {
		if (isFreeHalf(st)) {
			return 0;
		}
		if (st.hasProperty(BlockStateProperties.SLAB_TYPE) && st.getValue(BlockStateProperties.SLAB_TYPE) == SlabType.DOUBLE) {
			return 2;
		}
		if (st.hasProperty(BlockStateProperties.CANDLES)) {
			return st.getValue(BlockStateProperties.CANDLES);
		}
		if (st.hasProperty(BlockStateProperties.PICKLES)) {
			return st.getValue(BlockStateProperties.PICKLES);
		}
		if (st.hasProperty(BlockStateProperties.EGGS)) {
			return st.getValue(BlockStateProperties.EGGS);
		}
		if (st.hasProperty(BlockStateProperties.LAYERS) && st.getBlock() == Blocks.SNOW) {
			return st.getValue(BlockStateProperties.LAYERS);
		}
		if (st.hasProperty(BlockStateProperties.FLOWER_AMOUNT)) {
			return st.getValue(BlockStateProperties.FLOWER_AMOUNT);
		}
		if (st.hasProperty(BlockStateProperties.SEGMENT_AMOUNT)) {
			return st.getValue(BlockStateProperties.SEGMENT_AMOUNT);
		}
		return 1;
	}

	public static boolean isFreeHalf(BlockState st) {
		if (st.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF) && st.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) == DoubleBlockHalf.UPPER) {
			return true;
		}
		return st.hasProperty(BlockStateProperties.BED_PART) && st.getValue(BlockStateProperties.BED_PART) == BedPart.HEAD;
	}

	/** Where the other half of a two-part block is, or null for a normal block. */
	public static BlockPos partnerOf(BlockState st, BlockPos pos) {
		if (st.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF)) {
			return st.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) == DoubleBlockHalf.LOWER ? pos.above() : pos.below();
		}
		if (st.hasProperty(BlockStateProperties.BED_PART) && st.hasProperty(BedBlock.FACING)) {
			Direction f = st.getValue(BedBlock.FACING);
			return st.getValue(BlockStateProperties.BED_PART) == BedPart.FOOT ? pos.relative(f) : pos.relative(f.getOpposite());
		}
		return null;
	}

	/** Blocks the printer may print over: air, water, grass, snow layers and other replaceable plants. */
	public static boolean replaceable(BlockState st) {
		return st.isAir() || st.canBeReplaced();
	}
}
