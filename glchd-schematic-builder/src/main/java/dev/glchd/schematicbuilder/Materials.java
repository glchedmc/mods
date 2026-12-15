package dev.glchd.schematicbuilder;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FlowerPotBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.material.Fluids;

/** Material list: for every block type, how many items you need in total, still need to place, have, and are missing. */
public final class Materials {
	public static final class Row {
		public final Block block;
		public final String name;
		public final Item item;
		/** Raw number of schematic positions with this block (what most block counters show). */
		public int blocks;
		/** Items needed for the whole schematic (a door is 1 item for 2 blocks, a double slab is 2). */
		public int total;
		/** Items still needed: blocks not placed correctly yet. */
		public int left;
		public int have;

		Row(Block block, Item item) {
			this.block = block;
			this.item = item;
			this.name = block.getName().getString();
		}

		public int missing() {
			return Math.max(0, left - have);
		}

		public int stackSize() {
			return item == Items.AIR ? 64 : new ItemStack(item).getMaxStackSize();
		}
	}

	private Materials() {
	}

	/** Item and count for one placed block state; count 0 = nothing to place for this half. */
	public static Item itemFor(BlockState st) {
		Block b = st.getBlock();
		if (b == Blocks.WATER) {
			return Items.WATER_BUCKET;
		}
		if (b == Blocks.LAVA) {
			return Items.LAVA_BUCKET;
		}
		if (b instanceof FlowerPotBlock) {
			return Items.FLOWER_POT;
		}
		if (b == Blocks.BUBBLE_COLUMN) {
			return Items.WATER_BUCKET;
		}
		return b.asItem();
	}

	public static int countFor(BlockState st) {
		if (st.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF) && st.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) == DoubleBlockHalf.UPPER) {
			return 0;
		}
		if (st.hasProperty(BlockStateProperties.BED_PART) && st.getValue(BlockStateProperties.BED_PART) == BedPart.HEAD) {
			return 0;
		}
		if (st.hasProperty(BlockStateProperties.SLAB_TYPE) && st.getValue(BlockStateProperties.SLAB_TYPE) == SlabType.DOUBLE) {
			return 2;
		}
		if (st.getBlock() == Blocks.WATER || st.getBlock() == Blocks.LAVA) {
			return st.getFluidState().isSource() ? 1 : 0;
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

	/** Counts items in the player's inventory (and inside shulker boxes / bundles they carry when asked). */
	public static Map<Item, Integer> inventory(Player player, boolean shulkers) {
		Map<Item, Integer> m = new HashMap<>();
		if (player == null) {
			return m;
		}
		Inventory inv = player.getInventory();
		for (int i = 0; i < inv.getContainerSize(); i++) {
			ItemStack st = inv.getItem(i);
			if (st.isEmpty()) {
				continue;
			}
			m.merge(st.getItem(), st.getCount(), Integer::sum);
			if (shulkers) {
				ItemContainerContents c = st.get(DataComponents.CONTAINER);
				if (c != null) {
					c.nonEmptyItemCopyStream().forEach(in -> m.merge(in.getItem(), in.getCount(), Integer::sum));
				}
			}
		}
		return m;
	}

	public static List<Row> compute(Placement p, Player player, boolean shulkers, boolean visibleLayersOnly) {
		Map<Block, Row> rows = new LinkedHashMap<>();
		for (int e = 0; e < p.s.solid.length; e++) {
			int idx = p.s.solid[e];
			if (visibleLayersOnly && !p.layerVisible(p.s.yOf(idx))) {
				continue;
			}
			BlockState st = p.swappedState(idx);
			Row r = rows.computeIfAbsent(st.getBlock(), b -> new Row(b, itemFor(st)));
			r.blocks++;
			int c = countFor(st);
			r.total += c;
			if (p.status[e] != Placement.CORRECT) {
				r.left += c;
			}
		}
		Map<Item, Integer> inv = inventory(player, shulkers);
		List<Row> out = new ArrayList<>(rows.values());
		for (Row r : out) {
			r.have = r.item == Items.AIR ? 0 : inv.getOrDefault(r.item, 0);
		}
		out.sort((a, b) -> a.blocks != b.blocks ? Integer.compare(b.blocks, a.blocks) : a.name.compareTo(b.name));
		return out;
	}

	/** "2 shulkers + 10 stacks + 14", "3 stacks + 5", "12". */
	public static String breakdown(int n, int stack) {
		if (n <= 0) {
			return "0";
		}
		int box = stack * 27;
		int sb = n / box;
		int rest = n % box;
		int st = rest / stack;
		int one = rest % stack;
		StringBuilder b = new StringBuilder();
		if (sb > 0) {
			b.append(sb).append(sb == 1 ? " shulker" : " shulkers");
		}
		if (st > 0) {
			if (!b.isEmpty()) {
				b.append(" + ");
			}
			b.append(st).append(st == 1 ? " stack" : " stacks");
		}
		if (one > 0 || b.isEmpty()) {
			if (!b.isEmpty()) {
				b.append(" + ");
			}
			b.append(one);
		}
		return b.toString();
	}

	@SuppressWarnings("unused")
	private static boolean unused() {
		return Fluids.WATER == null;
	}
}
