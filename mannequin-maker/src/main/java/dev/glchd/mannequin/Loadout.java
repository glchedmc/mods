package dev.glchd.mannequin;

import net.minecraft.core.RegistryAccess;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;

/** Client (and packet) loadout: six equipment slots plus a totem restock count. */
public final class Loadout {
	public ItemStack head = ItemStack.EMPTY;
	public ItemStack chest = ItemStack.EMPTY;
	public ItemStack legs = ItemStack.EMPTY;
	public ItemStack feet = ItemStack.EMPTY;
	public ItemStack mainhand = ItemStack.EMPTY;
	public ItemStack offhand = ItemStack.EMPTY;
	public int totemStock = 8;

	public ItemStack get(EquipmentSlot slot) {
		return switch (slot) {
			case HEAD -> head;
			case CHEST -> chest;
			case LEGS -> legs;
			case FEET -> feet;
			case MAINHAND -> mainhand;
			case OFFHAND -> offhand;
			default -> ItemStack.EMPTY;
		};
	}

	public void set(EquipmentSlot slot, ItemStack stack) {
		ItemStack copy = stack == null || stack.isEmpty() ? ItemStack.EMPTY : stack.copy();
		switch (slot) {
			case HEAD -> head = copy;
			case CHEST -> chest = copy;
			case LEGS -> legs = copy;
			case FEET -> feet = copy;
			case MAINHAND -> mainhand = copy;
			case OFFHAND -> offhand = copy;
			default -> {
			}
		}
	}

	public void fillNetherite(RegistryAccess access) {
		head = Gear.netherite(EquipmentSlot.HEAD, access);
		chest = Gear.netherite(EquipmentSlot.CHEST, access);
		legs = Gear.netherite(EquipmentSlot.LEGS, access);
		feet = Gear.netherite(EquipmentSlot.FEET, access);
	}

	public void fillShield(RegistryAccess access) {
		ItemStack shield = Gear.shield(access);
		if (offhand.isEmpty() || offhand.is(net.minecraft.world.item.Items.SHIELD)) {
			offhand = shield;
		} else {
			mainhand = shield;
		}
	}

	public void fillTotem() {
		if (!offhand.isEmpty() && offhand.is(net.minecraft.world.item.Items.SHIELD) && mainhand.isEmpty()) {
			mainhand = offhand.copy();
		}
		offhand = Gear.totem();
		if (totemStock < 1) {
			totemStock = 8;
		}
	}

	public Loadout copy() {
		Loadout out = new Loadout();
		out.head = head.copy();
		out.chest = chest.copy();
		out.legs = legs.copy();
		out.feet = feet.copy();
		out.mainhand = mainhand.copy();
		out.offhand = offhand.copy();
		out.totemStock = totemStock;
		return out;
	}
}
