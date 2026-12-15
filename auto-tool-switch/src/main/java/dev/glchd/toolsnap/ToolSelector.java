package dev.glchd.toolsnap;

import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Picks the best inventory slot (0-35) for mining a given block, or the best
 * sword for attacking. Returns -1 if nothing is better than what is already in hand.
 */
public final class ToolSelector {
	private ToolSelector() {
	}

	public static int findBestTool(Player player, BlockState state, boolean allowInventory) {
		ToolSnapConfig cfg = ToolSnapConfig.get();
		Inventory inv = player.getInventory();
		int selected = inv.getSelectedSlot();
		ItemStack current = inv.getSelectedItem();
		Score bestScore = scoreTool(current, state, cfg);
		int bestSlot = selected;
		boolean found = isUsable(current, cfg) && !current.isEmpty();

		int end = allowInventory ? Inventory.INVENTORY_SIZE : Inventory.SELECTION_SIZE;
		for (int slot = 0; slot < end; slot++) {
			if (slot == selected) {
				continue;
			}
			ItemStack stack = inv.getItem(slot);
			if (stack.isEmpty() || !isCandidate(stack, state, cfg) || !isUsable(stack, cfg)) {
				continue;
			}
			Score score = scoreTool(stack, state, cfg);
			if (!found || score.compareTo(bestScore) > 0) {
				bestScore = score;
				bestSlot = slot;
				found = true;
			}
		}

		if (!found || bestSlot == selected) {
			return -1;
		}
		if (scoreTool(current, state, cfg).compareTo(bestScore) >= 0) {
			return -1;
		}
		return bestSlot;
	}

	public static int findBestSword(Player player, boolean allowInventory) {
		ToolSnapConfig cfg = ToolSnapConfig.get();
		Inventory inv = player.getInventory();
		int selected = inv.getSelectedSlot();
		ItemStack current = inv.getSelectedItem();
		float bestDmg = isSword(current) && isUsable(current, cfg) ? attackDamage(current) : -1f;
		int bestSlot = bestDmg >= 0 ? selected : -1;

		int end = allowInventory ? Inventory.INVENTORY_SIZE : Inventory.SELECTION_SIZE;
		for (int slot = 0; slot < end; slot++) {
			if (slot == selected) {
				continue;
			}
			ItemStack stack = inv.getItem(slot);
			if (!isSword(stack) || !isUsable(stack, cfg)) {
				continue;
			}
			float dmg = attackDamage(stack);
			if (dmg > bestDmg || (dmg == bestDmg && bestSlot >= 0 && preferOver(stack, inv.getItem(bestSlot)))) {
				bestDmg = dmg;
				bestSlot = slot;
			}
		}

		if (bestSlot < 0 || bestSlot == selected) {
			return -1;
		}
		return bestSlot;
	}

	public static boolean isMiningTool(ItemStack stack) {
		return !stack.isEmpty() && stack.has(DataComponents.TOOL);
	}

	public static boolean isSword(ItemStack stack) {
		return !stack.isEmpty() && stack.is(ItemTags.SWORDS);
	}

	public static boolean isWeapon(ItemStack stack) {
		if (stack.isEmpty()) {
			return false;
		}
		return stack.has(DataComponents.WEAPON)
			|| stack.has(DataComponents.PIERCING_WEAPON)
			|| stack.has(DataComponents.KINETIC_WEAPON)
			|| stack.is(ItemTags.SWORDS);
	}

	public static boolean isUsable(ItemStack stack, ToolSnapConfig cfg) {
		if (stack.isEmpty() || stack.isBroken()) {
			return false;
		}
		if (!stack.isDamageableItem()) {
			return true;
		}
		if (cfg.neverUseLastDurability && stack.nextDamageWillBreak()) {
			return false;
		}
		if (cfg.minDurability <= 0) {
			return true;
		}
		return stack.getMaxDamage() - stack.getDamageValue() > cfg.minDurability;
	}

	/**
	 * Whether we may switch <em>to</em> this item. The item already in hand is
	 * always scored, so a good tool is not swapped away just because its type toggle is off.
	 */
	private static boolean isCandidate(ItemStack stack, BlockState state, ToolSnapConfig cfg) {
		if (!isMiningTool(stack)) {
			return false;
		}
		if (stack.is(ItemTags.PICKAXES)) {
			return cfg.allowPickaxe;
		}
		if (stack.is(ItemTags.AXES)) {
			return cfg.allowAxe;
		}
		if (stack.is(ItemTags.SHOVELS)) {
			return cfg.allowShovel;
		}
		if (stack.is(ItemTags.HOES)) {
			return cfg.allowHoe && isHoeBlock(state);
		}
		if (stack.is(ItemTags.SWORDS)) {
			return cfg.allowSword && state.is(Blocks.COBWEB);
		}
		if (stack.is(Items.SHEARS)) {
			return cfg.allowShears && isShearsBlock(state);
		}
		// Unknown tool with a TOOL component (modded): allow if any standard type is on.
		return cfg.allowPickaxe || cfg.allowAxe || cfg.allowShovel;
	}

	private static boolean isShearsBlock(BlockState state) {
		return state.is(BlockTags.LEAVES)
			|| state.is(BlockTags.WOOL)
			|| state.is(BlockTags.WOOL_CARPETS)
			|| state.is(BlockTags.WOOL_SLABS)
			|| state.is(BlockTags.WOOL_STAIRS)
			|| state.is(BlockTags.SHEARS_EXTREME_BREAKING_SPEED)
			|| state.is(BlockTags.SHEARS_MAJOR_BREAKING_SPEED)
			|| state.is(BlockTags.SHEARS_MINOR_BREAKING_SPEED)
			|| state.is(Blocks.COBWEB);
	}

	private static boolean isHoeBlock(BlockState state) {
		return state.is(BlockTags.LEAVES)
			|| state.is(BlockTags.CROPS)
			|| state.is(BlockTags.WART_BLOCKS)
			|| state.is(BlockTags.MINEABLE_WITH_HOE);
	}

	private static Score scoreTool(ItemStack stack, BlockState state, ToolSnapConfig cfg) {
		if (stack.isEmpty()) {
			return new Score(1.0F, false, 0, 0, 0);
		}
		float speed = miningSpeed(stack, state);
		boolean correct = stack.isCorrectToolForDrops(state);
		int enchant = enchantScore(stack, state, cfg);
		int tier = stack.isDamageableItem() ? stack.getMaxDamage() : 0;
		int remain = stack.isDamageableItem() ? stack.getMaxDamage() - stack.getDamageValue() : Integer.MAX_VALUE;
		return new Score(speed, correct, enchant, tier, remain);
	}

	public static float miningSpeed(ItemStack stack, BlockState state) {
		float speed = stack.getDestroySpeed(state);
		if (speed > 1.0F) {
			double[] add = {0};
			double[] mulBase = {0};
			double[] mulTotal = {1};
			stack.forEachModifier(EquipmentSlot.MAINHAND, (attribute, modifier) -> {
				if (!attribute.is(Attributes.MINING_EFFICIENCY)) {
					return;
				}
				switch (modifier.operation()) {
					case ADD_VALUE -> add[0] += modifier.amount();
					case ADD_MULTIPLIED_BASE -> mulBase[0] += modifier.amount();
					case ADD_MULTIPLIED_TOTAL -> mulTotal[0] *= 1.0 + modifier.amount();
				}
			});
			speed += (float) ((add[0] * (1.0 + mulBase[0])) * mulTotal[0]);
		}
		return speed;
	}

	public static float attackDamage(ItemStack stack) {
		double[] add = {0};
		double[] mulBase = {0};
		double[] mulTotal = {1};
		stack.forEachModifier(EquipmentSlot.MAINHAND, (attribute, modifier) -> {
			if (!attribute.is(Attributes.ATTACK_DAMAGE)) {
				return;
			}
			switch (modifier.operation()) {
				case ADD_VALUE -> add[0] += modifier.amount();
				case ADD_MULTIPLIED_BASE -> mulBase[0] += modifier.amount();
				case ADD_MULTIPLIED_TOTAL -> mulTotal[0] *= 1.0 + modifier.amount();
			}
		});
		// Player base attack damage is 1; item modifiers are typically added on top.
		double base = 1.0 + add[0];
		return (float) ((base * (1.0 + mulBase[0])) * mulTotal[0]);
	}

	private static boolean preferOver(ItemStack a, ItemStack b) {
		int ra = a.isDamageableItem() ? a.getMaxDamage() - a.getDamageValue() : Integer.MAX_VALUE;
		int rb = b.isDamageableItem() ? b.getMaxDamage() - b.getDamageValue() : Integer.MAX_VALUE;
		return ra > rb;
	}

	/** Positive favors the preferred enchant, used only as a tie-break. */
	private static int enchantScore(ItemStack stack, BlockState state, ToolSnapConfig cfg) {
		boolean silk = hasEnchant(stack, Enchantments.SILK_TOUCH);
		boolean fortune = hasEnchant(stack, Enchantments.FORTUNE);
		if (!silk && !fortune) {
			return 0;
		}
		int prefer = preferenceFor(state, cfg);
		if (prefer < 0) {
			return silk ? 1 : (fortune ? -1 : 0);
		}
		if (prefer > 0) {
			return fortune ? 1 : (silk ? -1 : 0);
		}
		return 0;
	}

	/** -1 silk, 0 none, 1 fortune. Overrides beat the general preference. */
	private static int preferenceFor(BlockState state, ToolSnapConfig cfg) {
		if (cfg.alwaysSilkGlass && isGlass(state)) {
			return -1;
		}
		if (cfg.alwaysSilkEnderChest && state.is(Blocks.ENDER_CHEST)) {
			return -1;
		}
		if (cfg.alwaysSilkOres && isOre(state)) {
			return -1;
		}
		if (cfg.enchantPrefer == 1) {
			return -1;
		}
		if (cfg.enchantPrefer == 2) {
			return 1;
		}
		return 0;
	}

	private static boolean isGlass(BlockState state) {
		String path = BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath();
		return path.contains("glass");
	}

	private static boolean isOre(BlockState state) {
		if (state.is(BlockTags.ORES)) {
			return true;
		}
		String path = BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath();
		return path.contains("ore") || path.equals("ancient_debris");
	}

	private static boolean hasEnchant(ItemStack stack, ResourceKey<Enchantment> key) {
		for (var holder : stack.getEnchantments().keySet()) {
			if (holder.is(key)) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Higher is better. Order: speed, correct-for-drops, enchant preference,
	 * lower tier (save better tools), higher remaining durability.
	 */
	private record Score(float speed, boolean correct, int enchant, int tier, int remain) implements Comparable<Score> {
		@Override
		public int compareTo(Score o) {
			int c = Float.compare(speed, o.speed);
			if (c != 0) {
				return c;
			}
			c = Boolean.compare(correct, o.correct);
			if (c != 0) {
				return c;
			}
			c = Integer.compare(enchant, o.enchant);
			if (c != 0) {
				return c;
			}
			c = Integer.compare(o.tier, tier);
			if (c != 0) {
				return c;
			}
			return Integer.compare(remain, o.remain);
		}
	}
}
