package dev.glchd.sortstorm;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import java.util.function.IntPredicate;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/**
 * Plans a whole sort/organize up front on a copy of the slots, then returns the shortest click list it can find:
 * partial stacks are merged in one pass, slots that are already right are skipped, and every misplaced item is
 * moved along its permutation cycle. A cycle through a hotbar slot (or the offhand) is done with number-key SWAP
 * clicks (one click per item); other cycles use one pickup and one click per item. Only PICKUP and SWAP clicks
 * are used, the same as a player would send.
 */
public final class ClickPlanner {
	public record Click(int slotId, int button, ContainerInput input, boolean expectEmptyAfter) {
	}

	private final List<Slot> slots;
	private final Player player;
	private final ItemStack[] cur;
	private ItemStack cursor = ItemStack.EMPTY;
	private final List<Click> out = new ArrayList<>();

	private ClickPlanner(List<Slot> slots, Player player) {
		this.slots = slots;
		this.player = player;
		this.cur = new ItemStack[slots.size()];
		for (int i = 0; i < cur.length; i++) {
			cur[i] = slots.get(i).getItem().copy();
		}
	}

	/**
	 * @param mergeable which slot positions may take part in stack merging
	 * @param layout    builds the target layout from the (merged) stacks
	 */
	public static List<Click> plan(List<Slot> slots, Player player, IntPredicate mergeable, Function<ItemStack[], ItemStack[]> layout) {
		ClickPlanner p = new ClickPlanner(slots, player);
		p.merge(mergeable);
		ItemStack[] desired = layout.apply(copy(p.cur));
		p.permute(desired);
		return p.out;
	}

	/** Target layout after merging, without clicks (for checks). */
	public static boolean matches(List<Slot> slots, ItemStack[] desired) {
		for (int i = 0; i < slots.size(); i++) {
			if (!ItemCategory.same(slots.get(i).getItem(), desired[i])) {
				return false;
			}
		}
		return true;
	}

	private static ItemStack[] copy(ItemStack[] a) {
		ItemStack[] b = new ItemStack[a.length];
		for (int i = 0; i < a.length; i++) {
			b[i] = a[i].copy();
		}
		return b;
	}

	private int max(int i, ItemStack stack) {
		return Math.min(stack.getMaxStackSize(), slots.get(i).getMaxStackSize(stack));
	}

	// ------------------------------------------------------------------ merge
	private void merge(IntPredicate mergeable) {
		int n = cur.length;
		boolean[] done = new boolean[n];
		for (int i = 0; i < n; i++) {
			if (done[i] || !mergeable.test(i) || !partial(i)) {
				continue;
			}
			List<Integer> group = new ArrayList<>();
			for (int j = i; j < n; j++) {
				if (!done[j] && mergeable.test(j) && partial(j) && ItemStack.isSameItemSameComponents(cur[i], cur[j]) && pickable(j)) {
					group.add(j);
					done[j] = true;
				}
			}
			if (group.size() < 2) {
				continue;
			}
			int t = 0;
			int s = group.size() - 1;
			while (t < s) {
				int src = group.get(s);
				click(src, 0, ContainerInput.PICKUP); // pick up the last partial stack
				while (!cursor.isEmpty() && t < s) {
					int dst = group.get(t);
					click(dst, 0, ContainerInput.PICKUP); // top up an earlier stack
					if (cur[dst].getCount() >= max(dst, cur[dst])) {
						t++;
					}
				}
				if (!cursor.isEmpty()) {
					click(src, 0, ContainerInput.PICKUP); // put the rest back
					break;
				}
				s--;
			}
		}
	}

	private boolean partial(int i) {
		ItemStack s = cur[i];
		return !s.isEmpty() && s.isStackable() && s.getCount() < max(i, s);
	}

	private boolean pickable(int i) {
		Slot s = slots.get(i);
		return s.isActive() && !s.isFake() && s.mayPickup(player);
	}

	// ------------------------------------------------------------------ permutation
	private void permute(ItemStack[] des) {
		int n = cur.length;
		boolean[] wrong = new boolean[n];
		for (int d = 0; d < n; d++) {
			wrong[d] = !ItemCategory.same(cur[d], des[d]);
		}
		int[] next = new int[n];
		int[] prev = new int[n];
		java.util.Arrays.fill(next, -1);
		java.util.Arrays.fill(prev, -1);
		// pass 1: direct swaps (2-cycles), pass 2: anything that fits
		for (int pass = 0; pass < 2; pass++) {
			for (int d = 0; d < n; d++) {
				if (!wrong[d] || prev[d] >= 0) {
					continue;
				}
				for (int s = 0; s < n; s++) {
					if (s == d || !wrong[s] || next[s] >= 0 || !ItemCategory.same(cur[s], des[d])) {
						continue;
					}
					if (pass == 0 && !(ItemCategory.same(des[s], cur[d]) && prev[s] < 0 && next[d] < 0)) {
						continue;
					}
					next[s] = d;
					prev[d] = s;
					if (pass == 0) {
						next[d] = s;
						prev[s] = d;
					}
					break;
				}
			}
		}
		// close open paths into cycles (only if the target was not a perfect permutation)
		for (int s = 0; s < n; s++) {
			if (wrong[s] && prev[s] < 0 && next[s] >= 0) {
				int e = s;
				while (next[e] >= 0) {
					e = next[e];
				}
				next[e] = s;
				prev[s] = e;
			}
		}
		boolean[] seen = new boolean[n];
		for (int s = 0; s < n; s++) {
			if (seen[s] || next[s] < 0) {
				continue;
			}
			List<Integer> cycle = new ArrayList<>();
			int e = s;
			while (!seen[e]) {
				seen[e] = true;
				cycle.add(e);
				e = next[e];
				if (e < 0) {
					break;
				}
			}
			if (cycle.size() >= 2) {
				runCycle(cycle);
			}
		}
	}

	private int swapButton(int i) {
		Slot s = slots.get(i);
		if (s.container != player.getInventory()) {
			return -1;
		}
		int c = s.getContainerSlot();
		if (c >= 0 && c < 9) {
			return c;
		}
		return c == 40 ? 40 : -1;
	}

	/** cycle.get(k)'s item goes to cycle.get(k + 1). */
	private void runCycle(List<Integer> cycle) {
		int L = cycle.size();
		// prefer a hotbar slot, then the offhand, as the hub of number-key swaps
		int hub = -1;
		for (int k = 0; k < L; k++) {
			int b = swapButton(cycle.get(k));
			if (b >= 0 && b < 9) {
				hub = k;
				break;
			}
			if (b == 40 && hub < 0) {
				hub = k;
			}
		}
		if (hub >= 0 && starValid(cycle, hub)) {
			int h = cycle.get(hub);
			int button = swapButton(h);
			for (int k = 1; k < L; k++) {
				int x = cycle.get((hub + k) % L);
				click(x, button, ContainerInput.SWAP);
			}
			return;
		}
		if (chainValid(cycle)) {
			runChain(cycle);
		}
	}

	private boolean starValid(List<Integer> cycle, int hub) {
		int L = cycle.size();
		int h = cycle.get(hub);
		ItemStack inHub = cur[h];
		if (!inHub.isEmpty() && !pickable(h)) {
			return false;
		}
		for (int k = 1; k < L; k++) {
			int x = cycle.get((hub + k) % L);
			if (!cur[x].isEmpty() && !pickable(x)) {
				return false;
			}
			if (!inHub.isEmpty() && !slots.get(x).mayPlace(inHub)) {
				return false;
			}
			if (!cur[x].isEmpty() && !slots.get(h).mayPlace(cur[x])) {
				return false;
			}
			inHub = cur[x];
		}
		return true;
	}

	private boolean chainValid(List<Integer> cycle) {
		int L = cycle.size();
		for (int k = 0; k < L; k++) {
			int x = cycle.get(k);
			int to = cycle.get((k + 1) % L);
			if (!cur[x].isEmpty() && (!pickable(x) || !slots.get(to).mayPlace(cur[x]) || cur[x].getCount() > max(to, cur[x]))) {
				return false;
			}
		}
		return true;
	}

	private void runChain(List<Integer> cycle) {
		int L = cycle.size();
		int firstEmpty = -1;
		for (int k = 0; k < L; k++) {
			if (cur[cycle.get(k)].isEmpty()) {
				firstEmpty = k;
				break;
			}
		}
		if (firstEmpty < 0) {
			// pick up one item, then each click drops the held item home and picks up the next
			click(cycle.get(0), 0, ContainerInput.PICKUP);
			for (int k = 1; k <= L; k++) {
				click(cycle.get(k % L), 0, ContainerInput.PICKUP);
			}
			return;
		}
		// segments: start right after an empty slot, end when the held item lands in an empty slot
		boolean[] empty = new boolean[L];
		for (int k = 0; k < L; k++) {
			empty[k] = cur[cycle.get(k)].isEmpty();
		}
		int k = (firstEmpty + 1) % L;
		int steps = 0;
		while (steps < L) {
			if (empty[k]) {
				k = (k + 1) % L;
				steps++;
				continue;
			}
			click(cycle.get(k), 0, ContainerInput.PICKUP);
			int j = k;
			do {
				j = (j + 1) % L;
				steps++;
				click(cycle.get(j), 0, ContainerInput.PICKUP);
			} while (!empty[j]);
			k = (j + 1) % L;
			steps++;
		}
	}

	// ------------------------------------------------------------------ simulated click
	private void click(int i, int button, ContainerInput input) {
		Slot slot = slots.get(i);
		if (input == ContainerInput.SWAP) {
			int hub = -1;
			for (int k = 0; k < slots.size(); k++) {
				if (swapButton(k) == button) {
					hub = k;
					break;
				}
			}
			ItemStack t = cur[i];
			cur[i] = cur[hub];
			cur[hub] = t;
			out.add(new Click(slot.index, button, ContainerInput.SWAP, cursor.isEmpty()));
			return;
		}
		ItemStack there = cur[i];
		if (cursor.isEmpty()) {
			cursor = there;
			cur[i] = ItemStack.EMPTY;
		} else if (there.isEmpty()) {
			cur[i] = cursor;
			cursor = ItemStack.EMPTY;
		} else if (ItemStack.isSameItemSameComponents(there, cursor)) {
			int move = Math.min(cursor.getCount(), max(i, there) - there.getCount());
			if (move > 0) {
				there = there.copyWithCount(there.getCount() + move);
				cur[i] = there;
				cursor = cursor.getCount() - move <= 0 ? ItemStack.EMPTY : cursor.copyWithCount(cursor.getCount() - move);
			}
		} else {
			cur[i] = cursor;
			cursor = there;
		}
		out.add(new Click(slot.index, 0, ContainerInput.PICKUP, cursor.isEmpty()));
	}
}
