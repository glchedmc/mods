package dev.glchd.mannequin;

import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.item.equipment.Equippable;

/** Presets and max-enchant helpers for the loadout editor. */
public final class Gear {
	public enum Category {
		ALL("All"),
		COMBAT("Combat"),
		ARMOR("Armor"),
		TOOLS("Tools"),
		BLOCKS("Blocks"),
		FOOD("Food"),
		MISC("Misc");

		public final String label;

		Category(String label) {
			this.label = label;
		}
	}

	private Gear() {
	}

	public static ItemStack netherite(EquipmentSlot slot, RegistryAccess access) {
		Item item = switch (slot) {
			case HEAD -> Items.NETHERITE_HELMET;
			case CHEST -> Items.NETHERITE_CHESTPLATE;
			case LEGS -> Items.NETHERITE_LEGGINGS;
			case FEET -> Items.NETHERITE_BOOTS;
			default -> Items.AIR;
		};
		if (item == Items.AIR) {
			return ItemStack.EMPTY;
		}
		ItemStack stack = new ItemStack(item);
		applyMaxEnchants(stack, access);
		return stack;
	}

	public static ItemStack shield(RegistryAccess access) {
		ItemStack stack = new ItemStack(Items.SHIELD);
		applyMaxEnchants(stack, access);
		return stack;
	}

	public static ItemStack totem() {
		return new ItemStack(Items.TOTEM_OF_UNDYING);
	}

	public static void applyMaxEnchants(ItemStack stack, RegistryAccess access) {
		if (stack.isEmpty() || access == null) {
			return;
		}
		var lookup = access.lookupOrThrow(Registries.ENCHANTMENT);
		Holder<Enchantment> protection = lookup.get(Enchantments.PROTECTION).orElse(null);
		Holder<Enchantment> unbreaking = lookup.get(Enchantments.UNBREAKING).orElse(null);
		Holder<Enchantment> mending = lookup.get(Enchantments.MENDING).orElse(null);
		Holder<Enchantment> thorns = lookup.get(Enchantments.THORNS).orElse(null);
		Holder<Enchantment> feather = lookup.get(Enchantments.FEATHER_FALLING).orElse(null);
		Holder<Enchantment> depth = lookup.get(Enchantments.DEPTH_STRIDER).orElse(null);
		Holder<Enchantment> sharpness = lookup.get(Enchantments.SHARPNESS).orElse(null);
		EquipmentSlot slot = armorSlot(stack);

		EnchantmentHelper.updateEnchantments(stack, mut -> {
			if (unbreaking != null) {
				mut.set(unbreaking, 3);
			}
			if (mending != null) {
				mut.set(mending, 1);
			}
			if (slot != null) {
				if (protection != null) {
					mut.set(protection, 4);
				}
				if (thorns != null) {
					mut.set(thorns, 3);
				}
				if (slot == EquipmentSlot.FEET) {
					if (feather != null) {
						mut.set(feather, 4);
					}
					if (depth != null) {
						mut.set(depth, 3);
					}
				}
			} else if (sharpness != null && isWeapon(stack)) {
				mut.set(sharpness, 5);
			}
		});
	}

	public static EquipmentSlot armorSlot(ItemStack stack) {
		Equippable eq = stack.get(DataComponents.EQUIPPABLE);
		if (eq == null) {
			return null;
		}
		EquipmentSlot slot = eq.slot();
		return slot.isArmor() ? slot : null;
	}

	public static boolean isWeapon(ItemStack stack) {
		String path = stack.getItem().builtInRegistryHolder().unwrapKey().map(k -> k.identifier().getPath()).orElse("");
		return path.contains("sword") || path.contains("axe") || path.contains("trident")
			|| path.contains("mace") || path.contains("spear");
	}

	public static Category categoryOf(Item item) {
		ItemStack stack = new ItemStack(item);
		if (item instanceof BlockItem) {
			return Category.BLOCKS;
		}
		if (stack.has(DataComponents.FOOD)) {
			return Category.FOOD;
		}
		if (armorSlot(stack) != null) {
			return Category.ARMOR;
		}
		String path = item.builtInRegistryHolder().unwrapKey().map(k -> k.identifier().getPath()).orElse("");
		if (item == Items.SHIELD || item == Items.TOTEM_OF_UNDYING || item == Items.BOW || item == Items.CROSSBOW
			|| item == Items.TRIDENT || item == Items.MACE || path.contains("sword") || path.endsWith("_axe")) {
			return Category.COMBAT;
		}
		if (path.contains("pickaxe") || path.contains("shovel") || path.contains("hoe")
			|| item == Items.SHEARS || item == Items.FLINT_AND_STEEL || item == Items.FISHING_ROD
			|| item == Items.BRUSH || path.contains("hammer")) {
			return Category.TOOLS;
		}
		return Category.MISC;
	}

	public static boolean inCategory(Item item, Category category) {
		return category == Category.ALL || categoryOf(item) == category;
	}
}
