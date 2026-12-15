package dev.glchd.sortstorm;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * Sorts or organizes slots by sending normal PICKUP / SWAP clicks through
 * {@link MultiPlayerGameMode#handleContainerInput}, never by moving items on the client alone.
 */
public final class SortEngine {
	private static final int MAX_CLICKS_PER_TICK = 256;

	private static @Nullable Session session;
	/** Test switch: use the 1.1.x slot-by-slot planner (for click-count comparisons). */
	public static boolean legacyPlanner = false;
	/** Clicks sent since start, and the size of the last finished run. */
	public static int clicksSent;
	public static int lastRunClicks;
	public static int lastRunTicks;

	private SortEngine() {
	}

	public static boolean isBusy() {
		return session != null;
	}

	public static boolean isTargetingPlayer() {
		return session != null && session.playerInventory;
	}

	public static boolean isOrganizing() {
		return session != null && session.organize;
	}

	public static boolean isSessionFor(AbstractContainerScreen<?> screen, boolean playerInventory) {
		return session != null && session.screen == screen && session.playerInventory == playerInventory;
	}

	public static void start(Minecraft mc, AbstractContainerScreen<?> screen, boolean playerInventory) {
		if (mc.player == null || mc.gameMode == null) {
			return;
		}
		if (session != null) {
			if (session.screen == screen && session.playerInventory == playerInventory && !session.organize) {
				abort(mc, "stopped");
				return;
			}
			abort(mc, "stopped");
		}
		if (!SortStormConfig.get().enabled) {
			return;
		}
		if (!SortTargets.isSupportedScreen(screen) || screen.getMenu() != mc.player.containerMenu) {
			return;
		}
		if (!screen.getMenu().getCarried().isEmpty()) {
			say(mc, "Empty your cursor first", false);
			return;
		}
		List<Slot> slots = playerInventory
			? SortTargets.playerSlots(screen, mc.player, SortStormConfig.get().sortHotbar)
			: SortTargets.containerSlots(screen, mc.player);
		if (slots.isEmpty()) {
			say(mc, playerInventory ? "No inventory slots to sort" : "No container slots to sort", false);
			return;
		}
		session = new Session(screen, screen.getMenu(), screen.getMenu().containerId, playerInventory, slots, false);
		if (!legacyPlanner && !planAll(mc, session)) {
			session = null;
			say(mc, "Already sorted", true);
			return;
		}
		if (legacyPlanner && !planNext(mc, session)) {
			session = null;
			say(mc, "Already sorted", true);
			return;
		}
		say(mc, "Sorting…", true);
	}

	public static void startOrganize(Minecraft mc) {
		if (mc.player == null || mc.gameMode == null) {
			return;
		}
		if (session != null) {
			if (session.organize) {
				abort(mc, "stopped");
				return;
			}
			abort(mc, "stopped");
		}
		if (!SortStormConfig.get().enabled) {
			return;
		}
		if (mc.gui.screen() instanceof CreativeModeInventoryScreen || mc.player.hasInfiniteMaterials() && mc.gui.screen() instanceof AbstractContainerScreen<?> s && !SortTargets.isSupportedScreen(s)) {
			say(mc, "Can't organize in Creative", false);
			return;
		}
		AbstractContainerMenu menu = mc.player.containerMenu;
		if (menu == null) {
			return;
		}
		AbstractContainerScreen<?> screen = mc.gui.screen() instanceof AbstractContainerScreen<?> cs && cs.getMenu() == menu ? cs : null;
		if (screen != null && !SortTargets.isSupportedScreen(screen) && menu != mc.player.inventoryMenu) {
			return;
		}
		if (!menu.getCarried().isEmpty()) {
			say(mc, "Empty your cursor first", false);
			return;
		}
		List<Slot> slots = SortTargets.organizeSlots(menu, mc.player, true);
		if (slots.isEmpty()) {
			say(mc, "No inventory slots to organize", false);
			return;
		}
		session = new Session(screen, menu, menu.containerId, true, slots, true);
		if (!legacyPlanner && !planAll(mc, session)) {
			session = null;
			say(mc, "Already organized", true);
			return;
		}
		if (legacyPlanner && !planNext(mc, session)) {
			session = null;
			say(mc, "Already organized", true);
			return;
		}
		say(mc, "Organizing " + SortStormConfig.get().preset.label + "…", true);
	}

	public static void tick(Minecraft mc) {
		Session current = session;
		if (current == null) {
			return;
		}
		if (!valid(mc, current)) {
			abort(mc, "stopped");
			return;
		}
		if (current.waitTicks > 0) {
			current.waitTicks--;
			return;
		}
		current.ticks++;
		if (!legacyPlanner) {
			tickPlanned(mc, current);
			return;
		}
		int delay = Math.max(0, Math.min(5, SortStormConfig.get().clickDelay));
		int budget = delay == 0 ? MAX_CLICKS_PER_TICK : 1;
		for (int i = 0; i < budget; i++) {
			if (session != current) {
				return;
			}
			if (!valid(mc, current)) {
				abort(mc, "stopped");
				return;
			}
			if (current.clicks.isEmpty() && !planNext(mc, current)) {
				finish(mc, current);
				return;
			}
			if (current.clicks.isEmpty()) {
				return;
			}
			if (!clickNext(mc, current)) {
				return;
			}
			if (delay > 0) {
				current.waitTicks = delay;
				return;
			}
		}
	}

	/** Sends up to clicksPerTick planned clicks, then waits clickDelay ticks. Re-plans if the result is off. */
	private static void tickPlanned(Minecraft mc, Session current) {
		SortStormConfig c = SortStormConfig.get();
		int budget = Math.max(1, c.clicksPerTick);
		for (int i = 0; i < budget; i++) {
			if (session != current) {
				return;
			}
			if (current.clicks.isEmpty()) {
				if (current.replans < 2 && planAll(mc, current)) {
					current.replans++;
					// a server correction changed something: carry on next tick with the fresh plan
					return;
				}
				finish(mc, current);
				return;
			}
			if (!clickNext(mc, current)) {
				return;
			}
		}
		current.waitTicks = Math.max(0, Math.min(5, c.clickDelay));
	}

	/** Plans the whole run on a copy of the slots. False when nothing needs to move. */
	private static boolean planAll(Minecraft mc, Session current) {
		Player player = mc.player;
		List<Slot> slots = current.slots;
		java.util.function.IntPredicate mergeable = i -> {
			Slot s = slots.get(i);
			if (!current.organize || s.container != player.getInventory()) {
				return true;
			}
			int c = s.getContainerSlot();
			return c < 36; // never pull from armor or the offhand when merging
		};
		java.util.function.Function<ItemStack[], ItemStack[]> layout = current.organize
			? cur -> InventoryOrganizer.desired(slots, cur, player, SortStormConfig.get())
			: SortEngine::sortedLayout;
		List<ClickPlanner.Click> plan = ClickPlanner.plan(slots, player, mergeable, layout);
		current.clicks.clear();
		for (ClickPlanner.Click c : plan) {
			current.clicks.add(new PlannedClick(c.slotId(), c.button(), c.input(), c.expectEmptyAfter()));
		}
		current.expectEmptyNow = current.menu.getCarried().isEmpty();
		return !plan.isEmpty();
	}

	private static ItemStack[] sortedLayout(ItemStack[] cur) {
		Comparator<ItemStack> order = comparator();
		Integer[] idx = new Integer[cur.length];
		for (int i = 0; i < idx.length; i++) {
			idx[i] = i;
		}
		java.util.Arrays.sort(idx, (a, b) -> {
			int cmp = order.compare(cur[a], cur[b]);
			return cmp != 0 ? cmp : Integer.compare(a, b);
		});
		ItemStack[] out = new ItemStack[cur.length];
		for (int i = 0; i < out.length; i++) {
			out[i] = cur[idx[i]].copy();
		}
		InventoryOrganizer.normalize(cur, out);
		return out;
	}

	private static boolean planNext(Minecraft mc, Session current) {
		if (!current.clicks.isEmpty()) {
			return true;
		}
		if (current.phase == Phase.MERGE) {
			if (planMerge(mc.player, current)) {
				return true;
			}
			if (current.organize) {
				current.desired = InventoryOrganizer.desired(current.slots, mc.player, SortStormConfig.get());
				if (InventoryOrganizer.alreadyMatches(current.slots, current.desired)) {
					return false;
				}
			}
			current.phase = Phase.SORT;
		}
		if (current.phase == Phase.SORT) {
			if (current.organize && current.desired != null) {
				return planDesiredSwap(mc.player, current);
			}
			return planSwap(mc.player, current);
		}
		return false;
	}

	private static boolean planMerge(Player player, Session current) {
		List<Slot> slots = current.slots;
		int n = slots.size();
		for (int i = 0; i < n; i++) {
			Slot source = slots.get(i);
			ItemStack stack = source.getItem();
			if (!canPick(source, player) || !isPartial(source, stack)) {
				continue;
			}
			List<Integer> plan = new ArrayList<>();
			int remaining = stack.getCount();
			for (int j = 0; j < n && remaining > 0; j++) {
				if (j == i) {
					continue;
				}
				Slot dest = slots.get(j);
				ItemStack there = dest.getItem();
				if (there.isEmpty() || !ItemStack.isSameItemSameComponents(stack, there)) {
					continue;
				}
				int space = spaceFor(dest, stack);
				if (space <= 0 || !dest.mayPlace(stack)) {
					continue;
				}
				plan.add(dest.index);
				remaining -= Math.min(space, remaining);
			}
			if (plan.isEmpty()) {
				continue;
			}
			addPickup(current, source.index, false);
			for (int p = 0; p < plan.size(); p++) {
				boolean last = p == plan.size() - 1;
				addPickup(current, plan.get(p), last && remaining <= 0);
			}
			if (remaining > 0) {
				addPickup(current, source.index, true);
			}
			current.putBackSlot = source.index;
			return true;
		}
		return false;
	}

	private static boolean planDesiredSwap(Player player, Session current) {
		List<Slot> slots = current.slots;
		ItemStack[] desired = current.desired;
		int n = slots.size();
		for (int dest = 0; dest < n; dest++) {
			if (ItemCategory.same(slots.get(dest).getItem(), desired[dest])) {
				continue;
			}
			int best = -1;
			for (int k = dest + 1; k < n; k++) {
				if (ItemCategory.same(slots.get(k).getItem(), desired[dest])) {
					best = k;
					break;
				}
			}
			if (best < 0) {
				continue;
			}
			if (planPair(player, current, slots.get(dest), slots.get(best))) {
				return true;
			}
		}
		return false;
	}

	private static boolean planSwap(Player player, Session current) {
		List<Slot> slots = current.slots;
		int n = slots.size();
		Comparator<ItemStack> order = comparator();
		for (int dest = 0; dest < n; dest++) {
			int best = dest;
			for (int k = dest + 1; k < n; k++) {
				if (better(slots.get(k).getItem(), slots.get(best).getItem(), slots.get(k).index, slots.get(best).index, order)) {
					best = k;
				}
			}
			if (best == dest) {
				continue;
			}
			if (planPair(player, current, slots.get(dest), slots.get(best))) {
				return true;
			}
		}
		return false;
	}

	private static boolean planPair(Player player, Session current, Slot a, Slot b) {
		ItemStack sa = a.getItem();
		ItemStack sb = b.getItem();
		if (sa.isEmpty() && sb.isEmpty()) {
			return false;
		}
		if (!sb.isEmpty() && !a.mayPlace(sb)) {
			return false;
		}
		if (!sa.isEmpty() && !b.mayPlace(sa)) {
			return false;
		}
		if (!sa.isEmpty() && !canPick(a, player)) {
			return false;
		}
		if (!sb.isEmpty() && !canPick(b, player)) {
			return false;
		}
		int hbA = SortTargets.hotbarIndex(a, player);
		int hbB = SortTargets.hotbarIndex(b, player);
		if (hbA >= 0 || hbB >= 0) {
			if (hbA >= 0 && hbB >= 0) {
				addSwap(current, a.index, hbB);
			} else if (hbA >= 0) {
				addSwap(current, b.index, hbA);
			} else {
				addSwap(current, a.index, hbB);
			}
			current.putBackSlot = -1;
			return true;
		}
		if (sa.isEmpty()) {
			addPickup(current, b.index, false);
			addPickup(current, a.index, true);
			current.putBackSlot = a.index;
		} else if (sb.isEmpty()) {
			addPickup(current, a.index, false);
			addPickup(current, b.index, true);
			current.putBackSlot = b.index;
		} else {
			addPickup(current, a.index, false);
			addPickup(current, b.index, false);
			addPickup(current, a.index, true);
			current.putBackSlot = a.index;
		}
		return true;
	}

	private static void addPickup(Session current, int slotId, boolean expectEmpty) {
		current.clicks.add(new PlannedClick(slotId, 0, ContainerInput.PICKUP, expectEmpty));
	}

	private static void addSwap(Session current, int slotId, int hotbar) {
		current.clicks.add(new PlannedClick(slotId, hotbar, ContainerInput.SWAP, true));
	}

	private static boolean clickNext(Minecraft mc, Session current) {
		PlannedClick click = current.clicks.pollFirst();
		if (click == null) {
			return false;
		}
		AbstractContainerMenu menu = current.menu;
		if (click.slotId < 0 || click.slotId >= menu.slots.size()) {
			abort(mc, "stopped");
			return false;
		}
		if (menu.getCarried().isEmpty() != current.expectEmptyNow) {
			abort(mc, "stopped");
			return false;
		}
		mc.gameMode.handleContainerInput(menu.containerId, click.slotId, click.button, click.input, mc.player);
		clicksSent++;
		current.clicksSent++;
		if (session != current) {
			return false;
		}
		boolean empty = menu.getCarried().isEmpty();
		current.expectEmptyNow = empty;
		if (empty != click.expectEmptyAfter) {
			if (!empty) {
				putBack(mc, current);
			}
			abort(mc, "stopped");
			return false;
		}
		current.putBackSlot = empty ? -1 : click.slotId;
		return true;
	}

	private static boolean valid(Minecraft mc, Session current) {
		if (mc.player == null || mc.gameMode == null) {
			return false;
		}
		if (mc.player.containerMenu != current.menu || current.menu.containerId != current.containerId) {
			return false;
		}
		if (current.screen != null && mc.gui.screen() != current.screen && !current.organize) {
			return false;
		}
		if (!current.menu.getCarried().isEmpty() && current.clicks.isEmpty() && current.expectEmptyNow) {
			return false;
		}
		return true;
	}

	private static void finish(Minecraft mc, Session current) {
		if (!current.menu.getCarried().isEmpty()) {
			putBack(mc, current);
		}
		boolean organize = current.organize;
		lastRunClicks = current.clicksSent;
		lastRunTicks = current.ticks;
		session = null;
		say(mc, organize ? "Organized (" + SortStormConfig.get().preset.label + ")" : "Sorted", true);
	}

	private static void abort(Minecraft mc, String reason) {
		Session current = session;
		session = null;
		if (current != null && mc.player != null && mc.gameMode != null && mc.player.containerMenu == current.menu) {
			if (!current.menu.getCarried().isEmpty()) {
				putBack(mc, current);
			}
		}
		say(mc, reason.equals("stopped") ? "Sorting stopped" : reason, false);
	}

	private static void putBack(Minecraft mc, Session current) {
		if (mc.player == null || mc.gameMode == null) {
			return;
		}
		AbstractContainerMenu menu = current.menu;
		ItemStack carried = menu.getCarried();
		if (carried.isEmpty()) {
			return;
		}
		int target = current.putBackSlot;
		if (target >= 0 && target < menu.slots.size()) {
			Slot slot = menu.slots.get(target);
			if ((slot.getItem().isEmpty() || ItemStack.isSameItemSameComponents(slot.getItem(), carried) && spaceFor(slot, carried) > 0)
				&& slot.mayPlace(carried)) {
				mc.gameMode.handleContainerInput(menu.containerId, target, 0, ContainerInput.PICKUP, mc.player);
				if (menu.getCarried().isEmpty()) {
					return;
				}
			}
		}
		for (Slot slot : current.slots) {
			ItemStack there = slot.getItem();
			if ((there.isEmpty() || ItemStack.isSameItemSameComponents(there, carried) && spaceFor(slot, carried) > 0)
				&& slot.mayPlace(carried)
				&& slot.mayPickup(mc.player)) {
				mc.gameMode.handleContainerInput(menu.containerId, slot.index, 0, ContainerInput.PICKUP, mc.player);
				if (menu.getCarried().isEmpty()) {
					return;
				}
			}
		}
	}

	private static boolean canPick(Slot slot, Player player) {
		return slot.isActive() && !slot.isFake() && slot.mayPickup(player) && slot.hasItem();
	}

	private static boolean isPartial(Slot slot, ItemStack stack) {
		if (stack.isEmpty() || !stack.isStackable()) {
			return false;
		}
		return stack.getCount() < Math.min(stack.getMaxStackSize(), slot.getMaxStackSize(stack));
	}

	private static int spaceFor(Slot slot, ItemStack stack) {
		int max = Math.min(stack.getMaxStackSize(), slot.getMaxStackSize(stack));
		ItemStack there = slot.getItem();
		if (there.isEmpty()) {
			return max;
		}
		return Math.max(0, max - there.getCount());
	}

	private static boolean better(ItemStack a, ItemStack b, int aIndex, int bIndex, Comparator<ItemStack> order) {
		int cmp = order.compare(a, b);
		if (cmp != 0) {
			return cmp < 0;
		}
		return aIndex < bIndex;
	}

	private static Comparator<ItemStack> comparator() {
		SortStormConfig.SortMode mode = SortStormConfig.get().sortMode;
		return (a, b) -> {
			boolean ae = a.isEmpty();
			boolean be = b.isEmpty();
			if (ae && be) {
				return 0;
			}
			if (ae) {
				return 1;
			}
			if (be) {
				return -1;
			}
			int cmp = switch (mode) {
				case NAME -> compareName(a, b);
				case COUNT -> Integer.compare(b.getCount(), a.getCount());
				case ITEM_ID -> compareId(a, b);
				case CATEGORY -> compareCategory(a, b);
			};
			if (cmp != 0) {
				return cmp;
			}
			cmp = compareName(a, b);
			if (cmp != 0) {
				return cmp;
			}
			cmp = compareId(a, b);
			if (cmp != 0) {
				return cmp;
			}
			cmp = Integer.compare(b.getCount(), a.getCount());
			if (cmp != 0) {
				return cmp;
			}
			return Integer.compare(a.getComponents().hashCode(), b.getComponents().hashCode());
		};
	}

	private static int compareName(ItemStack a, ItemStack b) {
		return a.getHoverName().getString().compareToIgnoreCase(b.getHoverName().getString());
	}

	private static int compareId(ItemStack a, ItemStack b) {
		return itemId(a).compareTo(itemId(b));
	}

	private static String itemId(ItemStack stack) {
		Identifier id = BuiltInRegistries.ITEM.getKey(stack.getItem());
		return id == null ? "" : id.toString();
	}

	private static int compareCategory(ItemStack a, ItemStack b) {
		int[] ca = category(a);
		int[] cb = category(b);
		int cmp = Integer.compare(ca[0], cb[0]);
		if (cmp != 0) {
			return cmp;
		}
		return Integer.compare(ca[1], cb[1]);
	}

	private static int[] category(ItemStack stack) {
		int tabIndex = 0;
		try {
			for (CreativeModeTab tab : CreativeModeTabs.tabs()) {
				if (tab.getType() != CreativeModeTab.Type.CATEGORY) {
					continue;
				}
				if (tab.contains(stack) || containsIgnoreCount(tab, stack)) {
					int order = 0;
					for (ItemStack display : tab.getDisplayItems()) {
						if (ItemStack.isSameItemSameComponents(display, stack) || ItemStack.isSameItem(display, stack)) {
							return new int[] {tabIndex, order};
						}
						order++;
					}
					return new int[] {tabIndex, Integer.MAX_VALUE};
				}
				tabIndex++;
			}
		} catch (Exception ignored) {
		}
		return new int[] {Integer.MAX_VALUE, 0};
	}

	private static boolean containsIgnoreCount(CreativeModeTab tab, ItemStack stack) {
		for (ItemStack display : tab.getSearchTabDisplayItems()) {
			if (ItemStack.isSameItemSameComponents(display, stack) || ItemStack.isSameItem(display, stack)) {
				return true;
			}
		}
		return false;
	}

	private static void say(Minecraft mc, String msg, boolean on) {
		if (mc.gui != null) {
			mc.gui.hud.setOverlayMessage(Component.literal("Inventory & Chest Sorter: " + msg).withStyle(on ? ChatFormatting.AQUA : ChatFormatting.GRAY), false);
		}
	}

	private enum Phase {
		MERGE,
		SORT
	}

	private record PlannedClick(int slotId, int button, ContainerInput input, boolean expectEmptyAfter) {
	}

	private static final class Session {
		final @Nullable AbstractContainerScreen<?> screen;
		final AbstractContainerMenu menu;
		final int containerId;
		final boolean playerInventory;
		final boolean organize;
		final List<Slot> slots;
		final ArrayDeque<PlannedClick> clicks = new ArrayDeque<>();
		Phase phase = Phase.MERGE;
		int waitTicks;
		boolean expectEmptyNow = true;
		int putBackSlot = -1;
		ItemStack @Nullable [] desired;
		int clicksSent;
		int ticks;
		int replans;

		Session(@Nullable AbstractContainerScreen<?> screen, AbstractContainerMenu menu, int containerId, boolean playerInventory, List<Slot> slots, boolean organize) {
			this.screen = screen;
			this.menu = menu;
			this.containerId = containerId;
			this.playerInventory = playerInventory;
			this.organize = organize;
			this.slots = List.copyOf(slots);
		}
	}
}
