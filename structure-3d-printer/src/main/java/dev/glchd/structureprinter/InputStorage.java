package dev.glchd.structureprinter;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.DispenserBlockEntity;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.level.block.entity.ShulkerBoxBlockEntity;

/**
 * The printer's material input: every chest, trapped chest, barrel, shulker box, hopper, dispenser or dropper that
 * touches the printer, plus containers touching those (a wall of chests works), up to the configured limit.
 * Only runs on the server thread, so a count followed by an extract in the same tick is exact (no duplication).
 */
public final class InputStorage {
	public final List<Container> containers = new ArrayList<>();

	private InputStorage() {}

	public static boolean isInput(BlockEntity be) {
		return be instanceof ChestBlockEntity || be instanceof BarrelBlockEntity || be instanceof ShulkerBoxBlockEntity
				|| be instanceof HopperBlockEntity || be instanceof DispenserBlockEntity;
	}

	public static InputStorage scan(Level level, BlockPos printer, int max) {
		InputStorage s = new InputStorage();
		Set<BlockPos> seen = new HashSet<>();
		ArrayDeque<BlockPos> queue = new ArrayDeque<>();
		seen.add(printer);
		for (Direction d : Direction.values()) {
			queue.add(printer.relative(d));
		}
		while (!queue.isEmpty() && s.containers.size() < max) {
			BlockPos p = queue.poll();
			if (!seen.add(p) || !level.isLoaded(p)) {
				continue;
			}
			BlockEntity be = level.getBlockEntity(p);
			if (be == null || be.isRemoved() || !isInput(be) || !(be instanceof Container c)) {
				continue;
			}
			s.containers.add(c);
			for (Direction d : Direction.values()) {
				BlockPos n = p.relative(d);
				if (!seen.contains(n)) {
					queue.add(n);
				}
			}
		}
		return s;
	}

	public int slots() {
		int n = 0;
		for (Container c : containers) {
			n += c.getContainerSize();
		}
		return n;
	}

	public Map<Item, Integer> totals() {
		Map<Item, Integer> m = new HashMap<>();
		for (Container c : containers) {
			for (int i = 0; i < c.getContainerSize(); i++) {
				ItemStack st = c.getItem(i);
				if (!st.isEmpty()) {
					m.merge(st.getItem(), st.getCount(), Integer::sum);
				}
			}
		}
		return m;
	}

	public int count(Item item) {
		int n = 0;
		for (Container c : containers) {
			for (int i = 0; i < c.getContainerSize(); i++) {
				ItemStack st = c.getItem(i);
				if (!st.isEmpty() && st.is(item)) {
					n += st.getCount();
				}
			}
		}
		return n;
	}

	/** Removes up to n of item; returns how many were removed. */
	public int extract(Item item, int n) {
		int left = n;
		for (Container c : containers) {
			boolean changed = false;
			for (int i = 0; i < c.getContainerSize() && left > 0; i++) {
				ItemStack st = c.getItem(i);
				if (!st.isEmpty() && st.is(item)) {
					int take = Math.min(left, st.getCount());
					c.removeItem(i, take);
					left -= take;
					changed = true;
				}
			}
			if (changed) {
				c.setChanged();
			}
			if (left <= 0) {
				break;
			}
		}
		return n - left;
	}

	/** Puts items back (used only if an extract came up short); returns what did not fit. */
	public ItemStack insert(ItemStack stack) {
		ItemStack left = stack.copy();
		for (Container c : containers) {
			for (int i = 0; i < c.getContainerSize() && !left.isEmpty(); i++) {
				ItemStack st = c.getItem(i);
				if (st.isEmpty()) {
					int n = Math.min(left.getCount(), Math.min(c.getMaxStackSize(), left.getMaxStackSize()));
					c.setItem(i, left.split(n));
					c.setChanged();
				} else if (ItemStack.isSameItemSameComponents(st, left) && st.getCount() < st.getMaxStackSize()) {
					int n = Math.min(left.getCount(), st.getMaxStackSize() - st.getCount());
					st.grow(n);
					left.shrink(n);
					c.setChanged();
				}
			}
		}
		return left;
	}
}
