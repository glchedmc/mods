package dev.glchd.sortstorm;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Builds the target layout for a smart player-inventory organize pass. */
public final class InventoryOrganizer {
	private InventoryOrganizer() {
	}

	public static ItemStack[] desired(List<Slot> slots, Player player, SortStormConfig config) {
		ItemStack[] cur = new ItemStack[slots.size()];
		for (int i = 0; i < cur.length; i++) {
			cur[i] = slots.get(i).getItem();
		}
		return desired(slots, cur, player, config);
	}

	/**
	 * Target layout for the stacks in {@code cur} (one per entry of {@code slots}). Always a permutation of
	 * {@code cur}, so every item ends up somewhere.
	 */
	public static ItemStack[] desired(List<Slot> slots, ItemStack[] cur, Player player, SortStormConfig config) {
		int n = slots.size();
		ItemStack[] desired = new ItemStack[n];
		boolean[] used = new boolean[n];
		for (int i = 0; i < n; i++) {
			desired[i] = ItemStack.EMPTY;
		}
		SortStormConfig.PresetLayout layout = config.layout();
		boolean axeIsWeapon = config.axeIsWeapon();

		// 1) armor (39 helmet .. 36 boots) and offhand (40)
		for (int inv = 39; inv >= 36; inv--) {
			int dest = indexOf(slots, player, inv);
			if (dest < 0) {
				continue;
			}
			SortStormConfig.SlotRule rule = layout.rule(inv);
			if (rule != null) {
				placeRule(slots, cur, desired, used, dest, rule, axeIsWeapon, true);
			} else if (config.includeArmorOffhand) {
				net.minecraft.tags.TagKey<net.minecraft.world.item.Item> tag = switch (inv) {
					case 39 -> net.minecraft.tags.ItemTags.HEAD_ARMOR;
					case 38 -> net.minecraft.tags.ItemTags.CHEST_ARMOR;
					case 37 -> net.minecraft.tags.ItemTags.LEG_ARMOR;
					default -> net.minecraft.tags.ItemTags.FOOT_ARMOR;
				};
				placeInto(slots, cur, desired, used, dest, stack -> stack.is(tag));
			} else {
				stay(cur, desired, used, dest);
			}
		}
		int off = indexOf(slots, player, 40);
		if (off >= 0) {
			SortStormConfig.SlotRule rule = layout.rule(40);
			if (rule != null) {
				placeRule(slots, cur, desired, used, off, rule, axeIsWeapon, false);
			} else if (config.includeArmorOffhand) {
				placeInto(slots, cur, desired, used, off, stack -> ItemCategory.isTotem(stack) || stack.is(Items.SHIELD));
			} else {
				stay(cur, desired, used, off);
			}
		}

		// 2) hotbar rules, then main inventory rules
		for (int inv = 0; inv < 36; inv++) {
			int dest = indexOf(slots, player, inv);
			if (dest < 0) {
				continue;
			}
			SortStormConfig.SlotRule rule = layout.rule(inv);
			if (rule == null) {
				continue;
			}
			if (rule.category != null && rule.item.isEmpty() && rule.type == null && !config.categoryEnabled(zoneFor(rule.category))) {
				continue;
			}
			placeRule(slots, cur, desired, used, dest, rule, axeIsWeapon, false);
		}

		List<Integer> main = indices(slots, player, 9, 36);
		if (layout.fillFromBottom) {
			main = reversed(main);
		}
		int cursor = 0;
		for (ItemCategory zone : layout.zones) {
			if (zone == null || zone == ItemCategory.NONE || !config.categoryEnabled(zone)) {
				continue;
			}
			List<Integer> group = new ArrayList<>();
			for (int i = 0; i < n; i++) {
				if (used[i] || cur[i].isEmpty()) {
					continue;
				}
				if (ItemCategory.zoneOf(cur[i], axeIsWeapon) == zone) {
					group.add(i);
				}
			}
			group.sort((a, b) -> compareGroup(cur[a], cur[b]));
			for (int src : group) {
				int dest = nextOpen(main, desired, cursor);
				if (dest < 0) {
					break;
				}
				desired[dest] = cur[src].copy();
				used[src] = true;
				cursor = after(main, dest);
			}
		}

		// Leftovers: disabled categories and anything that did not fit a zone.
		List<Integer> leftovers = new ArrayList<>();
		for (int i = 0; i < n; i++) {
			if (!used[i] && !cur[i].isEmpty()) {
				leftovers.add(i);
			}
		}
		leftovers.sort((a, b) -> compareGroup(cur[a], cur[b]));
		List<Integer> overflow = new ArrayList<>(main);
		for (int hb = 0; hb < 9; hb++) {
			int dest = indexOf(slots, player, hb);
			if (dest >= 0) {
				overflow.add(dest);
			}
		}
		if (off >= 0) {
			overflow.add(off);
		}
		int oc = 0;
		for (int src : leftovers) {
			// prefer leaving an item where it is when that slot is still free
			int dest = overflow.contains(src) && desired[src].isEmpty() ? src : nextOpen(overflow, desired, oc);
			if (dest < 0) {
				// no room left (should not happen): keep it in its own slot if free
				if (desired[src].isEmpty()) {
					desired[src] = cur[src].copy();
					used[src] = true;
				}
				continue;
			}
			desired[dest] = cur[src].copy();
			used[src] = true;
			if (dest != src) {
				oc = after(overflow, dest);
			}
		}
		normalize(cur, desired);
		return desired;
	}

	/**
	 * Where a slot wants the same item it already has (only the count differs), keep the stack in place and
	 * hand the wanted stack to whoever wanted this one. Same layout, fewer clicks, and no same-item cursor clicks.
	 */
	static void normalize(ItemStack[] cur, ItemStack[] desired) {
		int n = cur.length;
		for (int d = 0; d < n; d++) {
			if (cur[d].isEmpty() || desired[d].isEmpty() || ItemCategory.same(cur[d], desired[d])
				|| !ItemStack.isSameItemSameComponents(cur[d], desired[d])) {
				continue;
			}
			for (int e = 0; e < n; e++) {
				if (e != d && ItemCategory.same(desired[e], cur[d]) && !ItemCategory.same(cur[e], desired[e])) {
					desired[e] = desired[d];
					desired[d] = cur[d].copy();
					break;
				}
			}
		}
	}

	private static void stay(ItemStack[] cur, ItemStack[] desired, boolean[] used, int dest) {
		if (!cur[dest].isEmpty() && !used[dest]) {
			desired[dest] = cur[dest].copy();
			used[dest] = true;
		}
	}

	private static void placeRule(List<Slot> slots, ItemStack[] cur, ItemStack[] desired, boolean[] used, int dest,
		SortStormConfig.SlotRule rule, boolean axeIsWeapon, boolean armor) {
		if (!desired[dest].isEmpty()) {
			return;
		}
		Slot destSlot = slots.get(dest);
		int best = -1;
		long bestScore = Long.MIN_VALUE;
		for (int i = 0; i < slots.size(); i++) {
			if (used[i]) {
				continue;
			}
			ItemStack stack = cur[i];
			if (!SlotRules.matches(stack, rule, axeIsWeapon) || !destSlot.mayPlace(stack)) {
				continue;
			}
			long score = SlotRules.score(stack, rule);
			if (i == dest) {
				score += 1; // ties: leave it where it is
			}
			if (score > bestScore) {
				bestScore = score;
				best = i;
			}
		}
		if (armor) {
			ItemStack worn = cur[dest];
			boolean wornFree = !worn.isEmpty() && !used[dest];
			if (wornFree && (best < 0 || best != dest && !rule.replaceBetter && !SlotRules.matches(worn, rule, axeIsWeapon)
				&& SlotRules.armorQuality(worn) > SlotRules.armorQuality(cur[best]))) {
				// nothing matches, or what you wear is better and the rule did not ask to replace it
				stay(cur, desired, used, dest);
				return;
			}
		}
		if (best >= 0) {
			desired[dest] = cur[best].copy();
			used[best] = true;
		}
	}

	public static boolean alreadyMatches(List<Slot> slots, ItemStack[] desired) {
		for (int i = 0; i < slots.size(); i++) {
			if (!ItemCategory.same(slots.get(i).getItem(), desired[i])) {
				return false;
			}
		}
		return true;
	}

	private static void placeInto(List<Slot> slots, ItemStack[] cur, ItemStack[] desired, boolean[] used, int dest, java.util.function.Predicate<ItemStack> match) {
		if (dest < 0 || !desired[dest].isEmpty()) {
			return;
		}
		int best = -1;
		int bestScore = Integer.MIN_VALUE;
		for (int i = 0; i < slots.size(); i++) {
			if (used[i]) {
				continue;
			}
			ItemStack stack = cur[i];
			if (stack.isEmpty() || !match.test(stack) || !slots.get(dest).mayPlace(stack)) {
				continue;
			}
			int score = ItemCategory.score(stack, ItemCategory.ARMOR) + (i == dest ? 1 : 0);
			if (score > bestScore) {
				bestScore = score;
				best = i;
			}
		}
		if (best >= 0) {
			desired[dest] = cur[best].copy();
			used[best] = true;
		} else {
			stay(cur, desired, used, dest);
		}
	}

	private static int indexOf(List<Slot> slots, Player player, int containerSlot) {
		for (int i = 0; i < slots.size(); i++) {
			Slot slot = slots.get(i);
			if (slot.container == player.getInventory() && slot.getContainerSlot() == containerSlot) {
				return i;
			}
		}
		return -1;
	}

	private static List<Integer> indices(List<Slot> slots, Player player, int startIncl, int endExcl) {
		List<Integer> out = new ArrayList<>();
		for (int inv = startIncl; inv < endExcl; inv++) {
			int i = indexOf(slots, player, inv);
			if (i >= 0) {
				out.add(i);
			}
		}
		return out;
	}

	private static List<Integer> reversed(List<Integer> in) {
		List<Integer> out = new ArrayList<>(in.size());
		for (int i = in.size() - 1; i >= 0; i--) {
			out.add(in.get(i));
		}
		return out;
	}

	private static int nextOpen(List<Integer> order, ItemStack[] desired, int startAt) {
		for (int i = startAt; i < order.size(); i++) {
			int dest = order.get(i);
			if (desired[dest].isEmpty()) {
				return dest;
			}
		}
		for (int i = 0; i < startAt && i < order.size(); i++) {
			int dest = order.get(i);
			if (desired[dest].isEmpty()) {
				return dest;
			}
		}
		return -1;
	}

	private static int after(List<Integer> order, int dest) {
		for (int i = 0; i < order.size(); i++) {
			if (order.get(i) == dest) {
				return i + 1;
			}
		}
		return order.size();
	}

	private static ItemCategory zoneFor(ItemCategory hotbar) {
		return switch (hotbar) {
			case SWORD, AXE, BOW, MACE, TRIDENT, WEAPONS -> ItemCategory.WEAPONS;
			case PICKAXE, SHOVEL, HOE, SHEARS, TOOLS -> ItemCategory.TOOLS;
			case GOLDEN_APPLE, FOOD -> ItemCategory.FOOD;
			case PEARLS, WATER_BUCKET, TOTEM, UTILITY -> ItemCategory.UTILITY;
			default -> hotbar;
		};
	}

	private static int compareGroup(ItemStack a, ItemStack b) {
		int cmp = Integer.compare(ItemCategory.score(b, ItemCategory.MISC), ItemCategory.score(a, ItemCategory.MISC));
		if (cmp != 0) {
			return cmp;
		}
		cmp = a.getHoverName().getString().compareToIgnoreCase(b.getHoverName().getString());
		if (cmp != 0) {
			return cmp;
		}
		cmp = SlotRules.itemId(a).compareTo(SlotRules.itemId(b));
		if (cmp != 0) {
			return cmp;
		}
		cmp = Integer.compare(b.getCount(), a.getCount());
		if (cmp != 0) {
			return cmp;
		}
		return Integer.compare(a.getComponents().hashCode(), b.getComponents().hashCode());
	}
}
