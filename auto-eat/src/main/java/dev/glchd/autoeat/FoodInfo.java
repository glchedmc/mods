package dev.glchd.autoeat;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.Consumable;
import net.minecraft.world.item.consume_effects.ConsumeEffect;
import net.minecraft.world.item.consume_effects.PlaySoundConsumeEffect;

/** Food helpers: what counts as food, whether it has side effects, and whether the user allows it. */
public final class FoodInfo {
	private FoodInfo() {
	}

	public static String id(Item item) {
		return BuiltInRegistries.ITEM.getKey(item).toString();
	}

	public static FoodProperties food(ItemStack stack) {
		return stack == null || stack.isEmpty() ? null : stack.get(DataComponents.FOOD);
	}

	public static boolean isFood(ItemStack stack) {
		return food(stack) != null;
	}

	/** True for food that does more than feed you: poison, hunger, teleporting, buffs, clearing effects. */
	public static boolean hasSideEffects(ItemStack stack) {
		if (stack.is(Items.SUSPICIOUS_STEW) || stack.has(DataComponents.SUSPICIOUS_STEW_EFFECTS)) {
			return true;
		}
		Consumable c = stack.get(DataComponents.CONSUMABLE);
		if (c == null) {
			return false;
		}
		for (ConsumeEffect e : c.onConsumeEffects()) {
			if (!(e instanceof PlaySoundConsumeEffect)) {
				return true;
			}
		}
		return false;
	}

	public static boolean isGoldenApple(ItemStack stack) {
		return stack.is(Items.GOLDEN_APPLE);
	}

	public static boolean isEnchantedGoldenApple(ItemStack stack) {
		return stack.is(Items.ENCHANTED_GOLDEN_APPLE);
	}

	/** Side-effect food is blocked by default. A user toggle overrides that either way. */
	public static boolean isAllowed(ItemStack stack, AutoEatConfig cfg) {
		String id = id(stack.getItem());
		if (cfg.forceAllow.contains(id)) {
			return true;
		}
		if (cfg.forceBlock.contains(id)) {
			return false;
		}
		return !hasSideEffects(stack);
	}

	public static void setAllowed(ItemStack stack, boolean allowed, AutoEatConfig cfg) {
		String id = id(stack.getItem());
		cfg.forceAllow.remove(id);
		cfg.forceBlock.remove(id);
		boolean byDefault = !hasSideEffects(stack);
		if (allowed && !byDefault) {
			cfg.forceAllow.add(id);
		} else if (!allowed && byDefault) {
			cfg.forceBlock.add(id);
		}
	}

	private static List<ItemStack> all;

	/** Every edible item in the game, sorted by name, for the food list in the menu. */
	public static List<ItemStack> allFoods() {
		if (all == null) {
			List<ItemStack> list = new ArrayList<>();
			for (Item item : BuiltInRegistries.ITEM) {
				ItemStack s = new ItemStack(item);
				if (isFood(s)) {
					list.add(s);
				}
			}
			list.sort(Comparator.comparing((ItemStack s) -> s.getHoverName().getString()));
			all = list;
		}
		return all;
	}
}
