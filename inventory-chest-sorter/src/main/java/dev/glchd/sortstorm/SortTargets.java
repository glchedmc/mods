package dev.glchd.sortstorm;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.DispenserMenu;
import net.minecraft.world.inventory.HopperMenu;
import net.minecraft.world.inventory.ShulkerBoxMenu;
import net.minecraft.world.inventory.Slot;

/** Which screens we support, and which slots belong to the container vs the player's inventory. */
public final class SortTargets {
	public enum Area {
		CONTAINER,
		PLAYER
	}

	private SortTargets() {
	}

	public static boolean isSupportedScreen(AbstractContainerScreen<?> screen) {
		if (screen instanceof CreativeModeInventoryScreen) {
			return false;
		}
		if (screen instanceof InventoryScreen) {
			return true;
		}
		AbstractContainerMenu menu = screen.getMenu();
		return menu instanceof ChestMenu
			|| menu instanceof ShulkerBoxMenu
			|| menu instanceof HopperMenu
			|| menu instanceof DispenserMenu;
	}

	public static boolean hasContainer(AbstractContainerScreen<?> screen) {
		return !(screen instanceof InventoryScreen) && isSupportedScreen(screen);
	}

	public static List<Slot> containerSlots(AbstractContainerScreen<?> screen, Player player) {
		List<Slot> out = new ArrayList<>();
		if (!hasContainer(screen)) {
			return out;
		}
		Inventory inv = player.getInventory();
		for (Slot slot : screen.getMenu().slots) {
			if (isUsable(slot, player) && slot.container != inv) {
				out.add(slot);
			}
		}
		return out;
	}

	public static List<Slot> playerSlots(AbstractContainerScreen<?> screen, Player player, boolean includeHotbar) {
		return playerSlots(screen.getMenu(), player, includeHotbar, false);
	}

	public static List<Slot> playerSlots(AbstractContainerMenu menu, Player player, boolean includeHotbar, boolean includeArmorOffhand) {
		List<Slot> out = new ArrayList<>();
		Inventory inv = player.getInventory();
		for (Slot slot : menu.slots) {
			if (!isUsable(slot, player) || slot.container != inv) {
				continue;
			}
			int index = slot.getContainerSlot();
			if (index >= 9 && index < 36) {
				out.add(slot);
			} else if (includeHotbar && index >= 0 && index < 9) {
				out.add(slot);
			} else if (includeArmorOffhand && index >= 36 && index <= 40) {
				out.add(slot);
			}
		}
		return out;
	}

	/** Main 27 + hotbar, plus armor/offhand when allowed. Used by the smart organizer. */
	public static List<Slot> organizeSlots(AbstractContainerMenu menu, Player player, boolean includeArmorOffhand) {
		return playerSlots(menu, player, true, includeArmorOffhand);
	}

	public static boolean isPlayerHotbar(Slot slot, Player player) {
		return slot.container == player.getInventory() && slot.getContainerSlot() >= 0 && slot.getContainerSlot() < 9;
	}

	public static int hotbarIndex(Slot slot, Player player) {
		return isPlayerHotbar(slot, player) ? slot.getContainerSlot() : -1;
	}

	public static Area areaAt(AbstractContainerScreen<?> screen, Player player, double mouseX, double mouseY) {
		Inventory inv = player.getInventory();
		for (Slot slot : screen.getMenu().slots) {
			if (!slot.isActive()) {
				continue;
			}
			if (isHovering(screen, slot, mouseX, mouseY)) {
				if (slot.container == inv) {
					return Area.PLAYER;
				}
				if (hasContainer(screen)) {
					return Area.CONTAINER;
				}
			}
		}
		int left = screenAccessLeft(screen);
		int top = screenAccessTop(screen);
		int width = screenAccessWidth(screen);
		int height = screenAccessHeight(screen);
		int invLabelY = screenAccessInvLabelY(screen);
		if (mouseX >= left && mouseX < left + width && mouseY >= top && mouseY < top + height) {
			if (hasContainer(screen) && mouseY < top + invLabelY) {
				return Area.CONTAINER;
			}
			return Area.PLAYER;
		}
		return hasContainer(screen) ? Area.CONTAINER : Area.PLAYER;
	}

	public static boolean isHovering(AbstractContainerScreen<?> screen, Slot slot, double mouseX, double mouseY) {
		int left = screenAccessLeft(screen) + slot.x;
		int top = screenAccessTop(screen) + slot.y;
		return mouseX >= left - 1 && mouseX < left + 17 && mouseY >= top - 1 && mouseY < top + 17;
	}

	private static boolean isUsable(Slot slot, Player player) {
		return slot.isActive() && !slot.isFake() && slot.mayPickup(player);
	}

	public static int screenAccessLeft(AbstractContainerScreen<?> screen) {
		return ((ContainerScreenAccess) screen).sortStorm$leftPos();
	}

	public static int screenAccessTop(AbstractContainerScreen<?> screen) {
		return ((ContainerScreenAccess) screen).sortStorm$topPos();
	}

	public static int screenAccessWidth(AbstractContainerScreen<?> screen) {
		return ((ContainerScreenAccess) screen).sortStorm$imageWidth();
	}

	public static int screenAccessHeight(AbstractContainerScreen<?> screen) {
		return ((ContainerScreenAccess) screen).sortStorm$imageHeight();
	}

	public static int screenAccessInvLabelY(AbstractContainerScreen<?> screen) {
		return ((ContainerScreenAccess) screen).sortStorm$inventoryLabelY();
	}

	public static int screenAccessTitleX(AbstractContainerScreen<?> screen) {
		return ((ContainerScreenAccess) screen).sortStorm$titleLabelX();
	}

	public static int screenAccessTitleY(AbstractContainerScreen<?> screen) {
		return ((ContainerScreenAccess) screen).sortStorm$titleLabelY();
	}
}
