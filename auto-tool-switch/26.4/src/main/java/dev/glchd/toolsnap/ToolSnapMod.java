package dev.glchd.toolsnap;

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
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.state.BlockState;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class ToolSnapMod implements ClientModInitializer {
	public static final String MOD_ID = "tool_snap";
	public static final Logger LOGGER = LoggerFactory.getLogger("ToolSnap");
	private static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(Identifier.fromNamespaceAndPath(MOD_ID, "main"));
	public static KeyMapping TOGGLE;
	public static KeyMapping OPEN_MENU;

	private static final int COMBAT_TICKS = 40;

	private static int savedSlot = -1;
	private static int lastEntityAttackTick = Integer.MIN_VALUE;
	private static int pendingMineTicks = -1;
	private static BlockPos pendingMinePos;
	private static int switchBackAtTick = -1;
	private static int gameTicks;
	private static int clutchSavedSlot = -1;
	private static boolean clutchActive;


	@Override
	public void onInitializeClient() {
		ToolSnapConfig.load();
		TOGGLE = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.tool_snap.toggle", InputConstants.KEY_NUMPAD3, CATEGORY));
		OPEN_MENU = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.tool_snap.open_menu", InputConstants.KEY_NUMPAD4, CATEGORY));
		HudElementRegistry.addLast(Identifier.fromNamespaceAndPath(MOD_ID, "hud"), ToolSnapHud::render);
		ClientTickEvents.END_CLIENT_TICK.register(ToolSnapMod::onTick);
		LOGGER.info("Auto Tool Switch ready. Toggle with Numpad 3; settings with Numpad 4, or Mod Hub (F8).");
	}

	/** Called at the start of a block break. Switches tools before the break packet is sent when delay is 0. */
	public static void onStartDestroy(Minecraft mc, BlockPos pos) {
		if (!canAct(mc, false)) {
			cancelPending();
			return;
		}
		if (isUnbreakable(mc, pos)) {
			return;
		}
		ToolSnapConfig cfg = ToolSnapConfig.get();
		if (cfg.switchDelay <= 0) {
			trySwitchForBlock(mc, pos);
			pendingMineTicks = -1;
			pendingMinePos = null;
		} else {
			pendingMinePos = pos.immutable();
			pendingMineTicks = gameTicks + cfg.switchDelay;
		}
		switchBackAtTick = -1;
	}

	/** Called when the client stops destroying a block (released attack or looked away). */
	public static void onStopDestroy(Minecraft mc) {
		pendingMineTicks = -1;
		pendingMinePos = null;
		ToolSnapConfig cfg = ToolSnapConfig.get();
		if (!cfg.switchBack || savedSlot < 0 || mc.player == null) {
			return;
		}
		if (cfg.switchBackDelay <= 0) {
			restoreSlot(mc);
		} else {
			switchBackAtTick = gameTicks + cfg.switchBackDelay;
		}
	}

	/** Called just before a melee attack is sent, so a sword can be selected first. */
	public static void onAttackEntity(Minecraft mc) {
		if (!canAct(mc, true)) {
			return;
		}
		if (ToolSnapConfig.get().swordOnAttack) {
			trySwitchForSword(mc);
		}
		markCombat(mc);
	}

	public static void markCombat(Minecraft mc) {
		if (mc.player != null) {
			lastEntityAttackTick = mc.player.tickCount;
		}
	}

	private static void onTick(Minecraft mc) {
		gameTicks++;
		if (mc.gui.screen() == null) {
			while (OPEN_MENU.consumeClick()) {
				if (mc.player != null) {
					mc.gui.setScreen(new ToolSnapScreen(null));
				}
			}
			while (TOGGLE.consumeClick()) {
				ToolSnapConfig cfg = ToolSnapConfig.get();
				cfg.enabled = !cfg.enabled;
				ToolSnapConfig.save();
				say(mc, "Auto Tool Switch: " + (cfg.enabled ? "ON" : "OFF"), cfg.enabled);
			}
		} else {
			while (TOGGLE.consumeClick() || OPEN_MENU.consumeClick()) {
			}
		}

		if (mc.player == null || mc.level == null || mc.gameMode == null) {
			return;
		}

		if (pendingMineTicks >= 0 && gameTicks >= pendingMineTicks && pendingMinePos != null) {
			if (mc.gameMode.isDestroying()) {
				trySwitchForBlock(mc, pendingMinePos);
			}
			pendingMineTicks = -1;
			pendingMinePos = null;
		}

		if (switchBackAtTick >= 0 && gameTicks >= switchBackAtTick) {
			if (!mc.gameMode.isDestroying()) {
				restoreSlot(mc);
			}
			switchBackAtTick = -1;
		}

		tickClutch(mc);
	}

	/**
	 * Mid-air water-bucket clutch. Switches to a water bucket (hotbar, or SWAP
	 * from inventory into the current slot) but never places it. Uses a
	 * separate saved slot so mining switch-back is not affected.
	 */
	private static void tickClutch(Minecraft mc) {
		ToolSnapConfig cfg = ToolSnapConfig.get();
		if (!cfg.enabled || !cfg.clutchEnabled || mc.player == null || mc.level == null || mc.gameMode == null) {
			return;
		}
		if (!shouldClutch(mc)) {
			if (clutchActive) {
				if (cfg.clutchSwitchBack && clutchSavedSlot >= 0 && mc.gui.screen() == null) {
					if (mc.player.getInventory().getSelectedSlot() != clutchSavedSlot) {
						selectHotbar(mc, clutchSavedSlot);
					}
				}
				clutchSavedSlot = -1;
				clutchActive = false;
			}
			return;
		}
		if (mc.player.getMainHandItem().is(Items.WATER_BUCKET)) {
			if (!clutchActive) {
				clutchSavedSlot = mc.player.getInventory().getSelectedSlot();
				clutchActive = true;
			}
			return;
		}
		Inventory inv = mc.player.getInventory();
		int selected = inv.getSelectedSlot();
		for (int i = 0; i < Inventory.SELECTION_SIZE; i++) {
			if (inv.getItem(i).is(Items.WATER_BUCKET)) {
				if (!clutchActive) {
					clutchSavedSlot = selected;
					clutchActive = true;
				}
				selectHotbar(mc, i);
				announce(mc, inv.getItem(i));
				return;
			}
		}
		if (mc.gui.screen() != null || mc.player.containerMenu != mc.player.inventoryMenu) {
			return;
		}
		int source = -1;
		for (int i = 9; i < Inventory.INVENTORY_SIZE; i++) {
			if (inv.getItem(i).is(Items.WATER_BUCKET)) {
				source = i;
				break;
			}
		}
		if (source < 0) {
			return;
		}
		if (!clutchActive) {
			clutchSavedSlot = selected;
			clutchActive = true;
		}
		mc.gameMode.handleContainerInput(mc.player.inventoryMenu.containerId, source, selected, ContainerInput.SWAP, mc.player);
		announce(mc, mc.player.getInventory().getSelectedItem());
	}

	private static boolean shouldClutch(Minecraft mc) {
		var player = mc.player;
		if (player == null || mc.gameMode.isSpectator()) {
			return false;
		}
		if (player.getAbilities().instabuild || mc.gameMode.getPlayerMode() == GameType.CREATIVE) {
			return false;
		}
		if (mc.gui.screen() != null) {
			return false;
		}
		if (player.isInWater() || player.isFallFlying()) {
			return false;
		}
		if (player.hasEffect(MobEffects.SLOW_FALLING)) {
			return false;
		}
		if (player.fallDistance < ToolSnapConfig.get().clutchFallDistance) {
			return false;
		}
		return player.getDeltaMovement().y < 0.0;
	}

	private static boolean canAct(Minecraft mc, boolean forCombat) {
		ToolSnapConfig cfg = ToolSnapConfig.get();
		if (!cfg.enabled || mc.player == null || mc.level == null || mc.gameMode == null) {
			return false;
		}
		if (mc.gameMode.isSpectator()) {
			return false;
		}
		if (cfg.disableInCreative && (mc.player.getAbilities().instabuild || mc.gameMode.getPlayerMode() == GameType.CREATIVE)) {
			return false;
		}
		if (mc.gui.screen() != null) {
			return false;
		}
		if (cfg.sneakBypass && mc.player.isShiftKeyDown()) {
			return false;
		}
		return true;
	}

	private static boolean isInCombat(Minecraft mc) {
		return mc.player != null && mc.player.tickCount - lastEntityAttackTick <= COMBAT_TICKS;
	}

	private static boolean isUnbreakable(Minecraft mc, BlockPos pos) {
		BlockState state = mc.level.getBlockState(pos);
		return state.isAir() || state.getDestroySpeed(mc.level, pos) < 0;
	}

	private static void trySwitchForBlock(Minecraft mc, BlockPos pos) {
		BlockState state = mc.level.getBlockState(pos);
		if (state.isAir()) {
			return;
		}
		boolean canPull = canPullFromInventory(mc);
		int slot = ToolSelector.findBestTool(mc.player, state, canPull && ToolSnapConfig.get().swapFromInventory);
		if (slot < 0 && canPull && ToolSnapConfig.get().swapFromInventory) {
			// Best was in the inventory but we couldn't pull; try hotbar only (already handled by canPull).
		}
		if (slot < 0) {
			// If inventory pull is on but the target slot is blocked, still use a hotbar tool.
			if (ToolSnapConfig.get().swapFromInventory) {
				slot = ToolSelector.findBestTool(mc.player, state, false);
			}
		} else if (slot >= Inventory.SELECTION_SIZE && !canPlaceInTarget(mc)) {
			slot = ToolSelector.findBestTool(mc.player, state, false);
		}
		if (slot >= 0) {
			applySlot(mc, slot);
		}
	}

	private static void trySwitchForSword(Minecraft mc) {
		boolean canPull = canPullFromInventory(mc);
		int slot = ToolSelector.findBestSword(mc.player, canPull && ToolSnapConfig.get().swapFromInventory);
		if (slot >= Inventory.SELECTION_SIZE && !canPlaceInTarget(mc)) {
			slot = ToolSelector.findBestSword(mc.player, false);
		}
		if (slot >= 0) {
			applySlot(mc, slot);
		}
	}

	private static boolean canPullFromInventory(Minecraft mc) {
		ToolSnapConfig cfg = ToolSnapConfig.get();
		if (!cfg.swapFromInventory) {
			return false;
		}
		LocalPlayer player = mc.player;
		if (player.containerMenu != player.inventoryMenu) {
			return false;
		}
		if (mc.gui.screen() instanceof AbstractContainerScreen<?>) {
			return false;
		}
		return canPlaceInTarget(mc);
	}

	private static boolean canPlaceInTarget(Minecraft mc) {
		ToolSnapConfig cfg = ToolSnapConfig.get();
		int target = targetHotbarSlot(mc);
		if (target < 0) {
			return false;
		}
		ItemStack inSlot = mc.player.getInventory().getItem(target);
		if (cfg.onlyPullIfEmpty) {
			return inSlot.isEmpty();
		}
		return true;
	}

	/**
	 * Hotbar index 0-8 that an inventory tool should be swapped into.
	 * Returns -1 if no suitable slot exists (first-empty mode with a full hotbar).
	 */
	private static int targetHotbarSlot(Minecraft mc) {
		ToolSnapConfig cfg = ToolSnapConfig.get();
		Inventory inv = mc.player.getInventory();
		return switch (cfg.targetMode) {
			case 1 -> cfg.fixedSlot - 1;
			case 2 -> {
				for (int i = 0; i < Inventory.SELECTION_SIZE; i++) {
					if (inv.getItem(i).isEmpty()) {
						yield i;
					}
				}
				yield -1;
			}
			default -> inv.getSelectedSlot();
		};
	}

	private static void applySlot(Minecraft mc, int inventorySlot) {
		LocalPlayer player = mc.player;
		Inventory inv = player.getInventory();
		int selected = inv.getSelectedSlot();
		ItemStack chosen = inv.getItem(inventorySlot).copy();
		if (inventorySlot < Inventory.SELECTION_SIZE) {
			rememberSlot(selected);
			selectHotbar(mc, inventorySlot);
			announce(mc, chosen);
			return;
		}
		int target = targetHotbarSlot(mc);
		if (target < 0 || !canPlaceInTarget(mc)) {
			return;
		}
		if (player.containerMenu != player.inventoryMenu) {
			return;
		}
		// InventoryMenu slots 9-35 are the main inventory; SWAP button is the hotbar index 0-8.
		int menuSlot = inventorySlot; // INV_SLOT_START is 9, same as player inventory index
		if (menuSlot < InventoryMenu.INV_SLOT_START || menuSlot >= InventoryMenu.INV_SLOT_END) {
			return;
		}
		rememberSlot(selected);
		mc.gameMode.handleContainerInput(player.inventoryMenu.containerId, menuSlot, target, ContainerInput.SWAP, player);
		if (inv.getSelectedSlot() != target) {
			selectHotbar(mc, target);
		}
		announce(mc, player.getInventory().getItem(target));
	}

	private static void selectHotbar(Minecraft mc, int hotbarSlot) {
		Inventory inv = mc.player.getInventory();
		if (inv.getSelectedSlot() == hotbarSlot) {
			return;
		}
		inv.setSelectedSlot(hotbarSlot);
		mc.player.connection.send(new ServerboundSetCarriedItemPacket(hotbarSlot));
	}

	private static void rememberSlot(int current) {
		if (savedSlot < 0) {
			savedSlot = current;
		}
	}

	private static void restoreSlot(Minecraft mc) {
		if (savedSlot < 0 || mc.player == null) {
			savedSlot = -1;
			return;
		}
		int back = savedSlot;
		savedSlot = -1;
		if (mc.player.getInventory().getSelectedSlot() != back) {
			selectHotbar(mc, back);
		}
	}

	private static void cancelPending() {
		pendingMineTicks = -1;
		pendingMinePos = null;
	}

	private static void announce(Minecraft mc, ItemStack stack) {
		ToolSnapConfig cfg = ToolSnapConfig.get();
		String name = stack.isEmpty() ? "empty" : stack.getHoverName().getString();
		if (cfg.showHud) {
			ToolSnapHud.show(name);
		}
		if (cfg.playSound && mc.player != null) {
			mc.player.playSound(SoundEvents.ITEM_PICKUP, 0.25F, 1.35F);
		}
	}

	private static void say(Minecraft mc, String msg, boolean on) {
		if (mc.player != null) {
			mc.gui.hud.setOverlayMessage(Component.literal(msg).withStyle(on ? ChatFormatting.GREEN : ChatFormatting.GRAY), false);
		}
	}
}
