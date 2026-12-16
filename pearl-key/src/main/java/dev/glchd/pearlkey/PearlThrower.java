package dev.glchd.pearlkey;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Throws an ender pearl with the same packets a normal right click sends:
 * (optional inventory swap) -> carried-item packet (sent by the interaction manager) -> use-item packet,
 * then puts the hotbar / inventory back the way it was on the next tick.
 */
public final class PearlThrower {
	private static boolean pending;
	private static int prevSlot = -1;
	private static int usedSlot = -1;
	private static int swapSource = -1;
	private static ItemStack displaced = ItemStack.EMPTY;
	private static long lastCooldownMsg;

	private PearlThrower() {
	}

	public static boolean waiting() {
		return pending;
	}

	private static boolean isPearl(ItemStack s) {
		return !s.isEmpty() && s.is(Items.ENDER_PEARL);
	}

	/** Total ender pearls in the hotbar + main inventory. */
	public static int countPearls(Inventory inv) {
		int n = 0;
		for (int i = 0; i < 36; i++) {
			ItemStack s = inv.getItem(i);
			if (isPearl(s)) {
				n += s.getCount();
			}
		}
		return n;
	}

	private static void msg(Minecraft mc, String text) {
		if (PearlConfig.get().showMessages) {
			mc.gui.hud.setOverlayMessage(Component.literal(text), false);
		}
	}

	public static void tryThrow(Minecraft mc, boolean repeat) {
		PearlConfig cfg = PearlConfig.get();
		LocalPlayer p = mc.player;
		if (p == null || mc.level == null || mc.gameMode == null || pending) {
			return;
		}
		if (p.isSpectator() || !p.isAlive() || p.isHandsBusy() || p.isUsingItem() || mc.gameMode.isDestroying()) {
			return;
		}
		Inventory inv = p.getInventory();
		int sel = inv.getSelectedSlot();

		// 1. find a pearl: the held slot first, then the rest of the hotbar, then (optionally) the main inventory
		int hotbar = -1;
		if (isPearl(inv.getItem(sel))) {
			hotbar = sel;
		} else {
			for (int i = 0; i < 9; i++) {
				if (isPearl(inv.getItem(i))) {
					hotbar = i;
					break;
				}
			}
		}
		int invSlot = -1;
		if (hotbar < 0 && cfg.pullFromInventory) {
			for (int i = 9; i < 36; i++) {
				if (isPearl(inv.getItem(i))) {
					invSlot = i;
					break;
				}
			}
		}
		if (hotbar < 0 && invSlot < 0) {
			if (!repeat) {
				msg(mc, cfg.pullFromInventory ? "Pearl Key: no ender pearls" : "Pearl Key: no ender pearl in hotbar");
			}
			return;
		}

		// 2. respect the pearl cooldown, exactly like a right click would (no packet is sent)
		ItemStack pearl = inv.getItem(hotbar >= 0 ? hotbar : invSlot);
		if (p.getCooldowns().isOnCooldown(pearl)) {
			long now = System.currentTimeMillis();
			if (!repeat || now - lastCooldownMsg > 1000) {
				lastCooldownMsg = now;
				msg(mc, "Pearl Key: pearl on cooldown");
			}
			return;
		}

		// 3. inventory swaps need the player's own inventory menu to be the active one and an empty cursor
		if (invSlot >= 0) {
			if (p.containerMenu != p.inventoryMenu || !p.inventoryMenu.getCarried().isEmpty()
				|| invSlot < InventoryMenu.INV_SLOT_START || invSlot >= InventoryMenu.INV_SLOT_END) {
				if (!repeat) {
					msg(mc, "Pearl Key: can't reach inventory pearls right now");
				}
				return;
			}
		}

		prevSlot = sel;
		swapSource = -1;
		displaced = ItemStack.EMPTY;
		if (hotbar >= 0) {
			usedSlot = hotbar;
			if (hotbar != sel) {
				inv.setSelectedSlot(hotbar);
			}
		} else {
			// swap the inventory pearl into the slot you are holding (SWAP click = pressing a hotbar number over a slot)
			usedSlot = sel;
			swapSource = invSlot;
			displaced = inv.getItem(sel).copy();
			mc.gameMode.handleContainerInput(p.inventoryMenu.containerId, invSlot, sel, ContainerInput.SWAP, p);
		}
		pending = true;

		// 4. use the pearl (useItem sends the carried-item packet first if the slot changed, then the use-item packet)
		InteractionResult r = mc.gameMode.useItem(p, InteractionHand.MAIN_HAND);
		if (r instanceof InteractionResult.Success s) {
			if (s.swingSource() == InteractionResult.SwingSource.PREDICTED) {
				p.swing(InteractionHand.MAIN_HAND, p.getItemInHand(InteractionHand.MAIN_HAND).getInteractAnimation(), false);
			}
			p.itemUsed(InteractionHand.MAIN_HAND);
		}
	}

	/** Next tick: switch back to the slot you were holding and undo the inventory swap. */
	public static void tickRestore(Minecraft mc) {
		if (!pending) {
			return;
		}
		pending = false;
		LocalPlayer p = mc.player;
		if (p == null || mc.gameMode == null) {
			swapSource = -1;
			return;
		}
		Inventory inv = p.getInventory();
		if (swapSource >= 0) {
			// undo only if the inventory still looks like our swap (the displaced item sits where the pearls were)
			if (mc.gui.screen() == null && p.containerMenu == p.inventoryMenu && p.inventoryMenu.getCarried().isEmpty()
				&& ItemStack.matches(inv.getItem(swapSource), displaced)) {
				mc.gameMode.handleContainerInput(p.inventoryMenu.containerId, swapSource, usedSlot, ContainerInput.SWAP, p);
			}
			swapSource = -1;
			displaced = ItemStack.EMPTY;
		}
		// don't fight the player if they scrolled to another slot meanwhile
		if (prevSlot >= 0 && prevSlot != usedSlot && inv.getSelectedSlot() == usedSlot) {
			inv.setSelectedSlot(prevSlot);
		}
		prevSlot = -1;
	}
}
