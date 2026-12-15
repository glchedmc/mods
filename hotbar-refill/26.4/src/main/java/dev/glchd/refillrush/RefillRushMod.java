package dev.glchd.refillrush;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Watches the hotbar and offhand. When a stack in a slot runs out, or a tool is
 * about to break, SWAP-clicks a replacement from the main inventory into that
 * same slot. Never changes the selected hotbar slot, so Auto Tool Switch can still
 * pick the best tool for a block.
 */
public class RefillRushMod implements ClientModInitializer {
	public static final String MOD_ID = "refill_rush";
	public static final Logger LOGGER = LoggerFactory.getLogger("RefillRush");
	private static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(Identifier.fromNamespaceAndPath(MOD_ID, "main"));
	public static KeyMapping TOGGLE;
	public static KeyMapping OPEN_MENU;

	private static final int OFFHAND = -1;

	private static final ItemStack[] lastHotbar = new ItemStack[9];
	private static ItemStack lastOffhand = ItemStack.EMPTY;
	private static boolean snapshotReady;
	private static int delayTicks;
	private static int pendingSlot = Integer.MIN_VALUE;
	private static ItemStack pendingWanted = ItemStack.EMPTY;
	private static String pendingReason = "Refilled";

	@Override
	public void onInitializeClient() {
		RefillRushConfig.load();
		TOGGLE = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.refill_rush.toggle", InputConstants.KEY_NUMPAD5, CATEGORY));
		OPEN_MENU = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.refill_rush.open_menu", InputConstants.KEY_NUMPAD6, CATEGORY));
		HudElementRegistry.addLast(Identifier.fromNamespaceAndPath(MOD_ID, "hud"), RefillRushHud::render);
		ClientTickEvents.END_CLIENT_TICK.register(RefillRushMod::onTick);
		LOGGER.info("Hotbar Refill ready. Toggle with Numpad 5; settings with Numpad 6, or Mod Hub (F8).");
	}

	/** Swap a nearly-broken tool out of the used hand before the action damages it. */
	public static void protectHand(Minecraft mc, InteractionHand hand) {
		if (!canAct(mc)) {
			return;
		}
		RefillRushConfig cfg = RefillRushConfig.get();
		if (!cfg.refillTools || !cfg.swapBeforeBreak || mc.player == null) {
			return;
		}
		int slot = hand == InteractionHand.OFF_HAND ? OFFHAND : mc.player.getInventory().getSelectedSlot();
		if (hand == InteractionHand.OFF_HAND && !cfg.refillOffhand) {
			return;
		}
		ItemStack stack = mc.player.getItemInHand(hand);
		if (!RefillItems.isTool(stack) || RefillItems.remainingDurability(stack) > cfg.swapBeforeDurability) {
			return;
		}
		tryRefill(mc, slot, stack, true, "Saved");
	}


	/** Called after a use so a placed water (or other) bucket is restocked immediately. */
	public static void onItemUsed(Minecraft mc, InteractionHand hand) {
		if (!canAct(mc) || mc.player == null || !snapshotReady) {
			return;
		}
		RefillRushConfig cfg = RefillRushConfig.get();
		int slot = hand == InteractionHand.OFF_HAND ? OFFHAND : mc.player.getInventory().getSelectedSlot();
		if (hand == InteractionHand.OFF_HAND && !cfg.refillOffhand) {
			return;
		}
		ItemStack last = slot == OFFHAND ? lastOffhand : lastHotbar[slot];
		ItemStack now = mc.player.getItemInHand(hand);
		if (considerBucket(mc, slot, last, now, cfg)) {
			captureSlot(mc, slot);
		}
	}

	private static void onTick(Minecraft mc) {
		if (mc.gui.screen() == null) {
			while (OPEN_MENU.consumeClick()) {
				if (mc.player != null) {
					mc.gui.setScreen(new RefillRushScreen(null));
				}
			}
			while (TOGGLE.consumeClick()) {
				RefillRushConfig cfg = RefillRushConfig.get();
				cfg.enabled = !cfg.enabled;
				RefillRushConfig.save();
				say(mc, "Hotbar Refill: " + (cfg.enabled ? "ON" : "OFF"), cfg.enabled);
			}
		} else {
			while (TOGGLE.consumeClick() || OPEN_MENU.consumeClick()) {
			}
		}

		if (mc.player == null || mc.level == null) {
			clearSnapshot();
			return;
		}

		if (mc.gui.screen() instanceof AbstractContainerScreen<?> || mc.player.containerMenu != mc.player.inventoryMenu) {
			// Keep the snapshot in sync so closing a chest does not look like a stack ran out.
			capture(mc);
			pendingSlot = Integer.MIN_VALUE;
			delayTicks = 0;
			return;
		}

		if (!snapshotReady) {
			capture(mc);
			return;
		}

		if (canAct(mc)) {
			scanForRefills(mc);
			if (mc.gameMode != null && mc.gameMode.isDestroying()) {
				protectHand(mc, InteractionHand.MAIN_HAND);
			}
		} else {
			capture(mc);
			pendingSlot = Integer.MIN_VALUE;
			return;
		}

		if (pendingSlot != Integer.MIN_VALUE) {
			if (delayTicks > 0) {
				delayTicks--;
			} else {
				int slot = pendingSlot;
				ItemStack wanted = pendingWanted;
				String reason = pendingReason;
				pendingSlot = Integer.MIN_VALUE;
				pendingWanted = ItemStack.EMPTY;
				tryRefill(mc, slot, wanted, false, reason);
			}
		}

		capture(mc);
	}

	private static void scanForRefills(Minecraft mc) {
		Inventory inv = mc.player.getInventory();
		RefillRushConfig cfg = RefillRushConfig.get();
		for (int i = 0; i < 9; i++) {
			consider(mc, i, lastHotbar[i], inv.getItem(i), cfg);
		}
		if (cfg.refillOffhand) {
			consider(mc, OFFHAND, lastOffhand, inv.getItem(Inventory.SLOT_OFFHAND), cfg);
		}
	}

	private static boolean considerBucket(Minecraft mc, int slot, ItemStack last, ItemStack now, RefillRushConfig cfg) {
		if (last != null && RefillItems.isFilledBucket(last) && RefillItems.isEmptyBucket(now) && RefillItems.bucketRefillEnabled(last, cfg)) {
			queueOrDo(mc, slot, last.copy(), "Bucket");
			return true;
		}
		if (cfg.refillEmptyBucketWithWater && RefillItems.isEmptyBucket(now)
			&& (last == null || last.isEmpty() || RefillItems.isEmptyBucket(last))) {
			queueOrDo(mc, slot, new ItemStack(Items.WATER_BUCKET), "Bucket");
			return true;
		}
		return false;
	}

	private static void consider(Minecraft mc, int slot, ItemStack last, ItemStack now, RefillRushConfig cfg) {
		if (considerBucket(mc, slot, last, now, cfg)) {
			return;
		}
		if (last == null || last.isEmpty()) {
			return;
		}
		RefillItems.Kind kind = RefillItems.kind(last);
		if (RefillItems.isFilledBucket(last) || RefillItems.isEmptyBucket(last)) {
			return;
		}
		if (!RefillItems.isEnabledKind(kind, cfg)) {
			return;
		}
		if (kind == RefillItems.Kind.TOOL && cfg.swapBeforeBreak && !RefillItems.isSpent(now)
			&& RefillItems.isTool(now) && RefillItems.sameToolType(last, now)
			&& RefillItems.remainingDurability(now) <= cfg.swapBeforeDurability
			&& RefillItems.remainingDurability(last) > cfg.swapBeforeDurability) {
			queueOrDo(mc, slot, last.copy(), "Saved");
			return;
		}
		if (shouldRestock(last, now, kind, cfg)) {
			queueOrDo(mc, slot, last.copy(), "Refilled");
		}
	}

	private static boolean shouldRestock(ItemStack last, ItemStack now, RefillItems.Kind kind, RefillRushConfig cfg) {
		if (RefillItems.isSpent(now)) {
			return true;
		}
		// Only restock the same item (or same tool type) that just ran down in this slot.
		// A different item appearing here is a user or Auto Tool Switch swap, so leave it alone.
		if (kind == RefillItems.Kind.TOOL) {
			if (!RefillItems.isTool(now) || !RefillItems.sameToolType(last, now)) {
				return false;
			}
		} else if (!now.is(last.getItem())) {
			return false;
		}
		if (cfg.refillEarly <= 0 || last.isDamageableItem()) {
			return false;
		}
		return last.getCount() > cfg.refillEarly && now.getCount() <= cfg.refillEarly;
	}

	private static void queueOrDo(Minecraft mc, int slot, ItemStack wanted, String reason) {
		RefillRushConfig cfg = RefillRushConfig.get();
		if (cfg.clickDelay <= 0 || "Saved".equals(reason) || "Bucket".equals(reason)) {
			tryRefill(mc, slot, wanted, false, reason);
			return;
		}
		pendingSlot = slot;
		pendingWanted = wanted;
		pendingReason = reason;
		delayTicks = cfg.clickDelay;
	}

	/**
	 * @param urgent when true, skip the click-delay path (already immediate) and
	 * still swap if the nearly-broken tool is in the slot.
	 */
	private static void tryRefill(Minecraft mc, int destSlot, ItemStack wanted, boolean urgent, String reason) {
		if (!canAct(mc) || wanted.isEmpty() || mc.player == null || mc.gameMode == null) {
			return;
		}
		LocalPlayer player = mc.player;
		Inventory inv = player.getInventory();
		ItemStack current = currentIn(inv, destSlot);
		// Only fill a slot that is empty, still holds a remnant of the same stack, or
		// still holds the nearly-broken tool we want to save. Never overwrite a new item.
		if (!RefillItems.isSpent(current)) {
			boolean sameRemnant = current.is(wanted.getItem())
				|| (RefillItems.isTool(wanted) && RefillItems.sameToolType(wanted, current))
				|| (RefillItems.isFilledBucket(wanted) && RefillItems.isEmptyBucket(current));
			if (!sameRemnant) {
				return;
			}
			if ("Saved".equals(reason) || urgent) {
				if (!RefillItems.isTool(current) || RefillItems.remainingDurability(current) > RefillRushConfig.get().swapBeforeDurability) {
					return;
				}
			}
		}
		int source = RefillItems.findSource(inv, wanted, destInvIndex(destSlot), RefillRushConfig.get());
		if (source < 0) {
			return;
		}
		if (!swap(mc, source, destSlot)) {
			return;
		}
		ItemStack placed = currentIn(player.getInventory(), destSlot);
		announce(mc, reason, placed.isEmpty() ? wanted : placed);
	}

	private static boolean swap(Minecraft mc, int sourceInvSlot, int destSlot) {
		LocalPlayer player = mc.player;
		if (player.containerMenu != player.inventoryMenu) {
			return false;
		}
		if (sourceInvSlot < InventoryMenu.INV_SLOT_START || sourceInvSlot >= InventoryMenu.INV_SLOT_END) {
			return false;
		}
		int button = destSlot == OFFHAND ? Inventory.SLOT_OFFHAND : destSlot;
		if (destSlot != OFFHAND && (destSlot < 0 || destSlot > 8)) {
			return false;
		}
		mc.gameMode.handleContainerInput(player.inventoryMenu.containerId, sourceInvSlot, button, ContainerInput.SWAP, player);
		return true;
	}

	private static ItemStack currentIn(Inventory inv, int slot) {
		return slot == OFFHAND ? inv.getItem(Inventory.SLOT_OFFHAND) : inv.getItem(slot);
	}

	private static int destInvIndex(int slot) {
		return slot == OFFHAND ? Inventory.SLOT_OFFHAND : slot;
	}

	private static void captureSlot(Minecraft mc, int slot) {
		if (mc.player == null) {
			return;
		}
		ItemStack copy = currentIn(mc.player.getInventory(), slot).copy();
		if (slot == OFFHAND) {
			lastOffhand = copy;
		} else if (slot >= 0 && slot < 9) {
			lastHotbar[slot] = copy;
		}
	}

	private static void capture(Minecraft mc) {
		if (mc.player == null) {
			clearSnapshot();
			return;
		}
		Inventory inv = mc.player.getInventory();
		for (int i = 0; i < 9; i++) {
			lastHotbar[i] = inv.getItem(i).copy();
		}
		lastOffhand = inv.getItem(Inventory.SLOT_OFFHAND).copy();
		snapshotReady = true;
	}

	private static void clearSnapshot() {
		for (int i = 0; i < 9; i++) {
			lastHotbar[i] = ItemStack.EMPTY;
		}
		lastOffhand = ItemStack.EMPTY;
		snapshotReady = false;
		pendingSlot = Integer.MIN_VALUE;
	}

	static boolean canAct(Minecraft mc) {
		RefillRushConfig cfg = RefillRushConfig.get();
		if (!cfg.enabled || mc.player == null || mc.level == null || mc.gameMode == null) {
			return false;
		}
		if (mc.gameMode.isSpectator()) {
			return false;
		}
		if (cfg.disableInCreative && (mc.player.getAbilities().instabuild || mc.gameMode.getPlayerMode() == GameType.CREATIVE)) {
			return false;
		}
		if (mc.gui.screen() != null || mc.player.containerMenu != mc.player.inventoryMenu) {
			return false;
		}
		if (cfg.sneakBypass && mc.player.isShiftKeyDown()) {
			return false;
		}
		return true;
	}

	private static void announce(Minecraft mc, String reason, ItemStack stack) {
		RefillRushConfig cfg = RefillRushConfig.get();
		String name = stack.isEmpty() ? "item" : stack.getHoverName().getString();
		if (cfg.showHud) {
			RefillRushHud.show(reason + " " + name);
		}
		if (cfg.playSound && mc.player != null) {
			mc.player.playSound(SoundEvents.ITEM_PICKUP, 0.25F, 1.4F);
		}
	}

	private static void say(Minecraft mc, String msg, boolean on) {
		if (mc.player != null) {
			mc.gui.hud.setOverlayMessage(Component.literal(msg).withStyle(on ? ChatFormatting.GREEN : ChatFormatting.GRAY), false);
		}
	}
}
