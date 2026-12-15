package dev.glchd.sortstorm;

import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.PotionItem;
import net.minecraft.world.item.ShearsItem;
import net.minecraft.world.item.ShieldItem;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

/** Player-inventory categories for smart organize and hotbar presets. */
public enum ItemCategory {
	NONE("None"),
	SWORD("Sword"),
	AXE("Axe"),
	BOW("Bow"),
	MACE("Mace"),
	TRIDENT("Trident"),
	PICKAXE("Pickaxe"),
	SHOVEL("Shovel"),
	HOE("Hoe"),
	SHEARS("Shears"),
	TOOLS("Tools"),
	WEAPONS("Weapons"),
	ARMOR("Armor"),
	FOOD("Food"),
	GOLDEN_APPLE("Gapples"),
	PEARLS("Pearls"),
	POTIONS("Potions"),
	WATER_BUCKET("Water"),
	TOTEM("Totem"),
	LOGS("Logs"),
	STONE("Stone"),
	BLOCKS("Blocks"),
	ORES("Ores"),
	UTILITY("Utility"),
	MISC("Misc");

	public final String label;

	ItemCategory(String label) {
		this.label = label;
	}

	/** Categories that fill inventory zones (not hotbar-specific types). */
	public static final ItemCategory[] ZONES = {
		TOOLS, WEAPONS, ARMOR, FOOD, LOGS, STONE, BLOCKS, ORES, POTIONS, UTILITY, MISC
	};

	/** Categories the player can assign to a hotbar slot. */
	public static final ItemCategory[] HOTBAR_OPTIONS = {
		NONE, SWORD, AXE, BOW, MACE, TRIDENT, PEARLS, GOLDEN_APPLE, POTIONS, WATER_BUCKET, TOTEM,
		FOOD, PICKAXE, SHOVEL, HOE, SHEARS, LOGS, STONE, BLOCKS, ORES, UTILITY, WEAPONS, TOOLS, ARMOR, MISC
	};

	public ItemCategory nextHotbar() {
		return step(HOTBAR_OPTIONS, 1);
	}

	public ItemCategory prevHotbar() {
		return step(HOTBAR_OPTIONS, -1);
	}

	private ItemCategory step(ItemCategory[] options, int dir) {
		int i = 0;
		for (int k = 0; k < options.length; k++) {
			if (options[k] == this) {
				i = k;
				break;
			}
		}
		int n = options.length;
		return options[Math.floorMod(i + dir, n)];
	}

	public static ItemCategory zoneOf(ItemStack stack, boolean axeIsWeapon) {
		if (stack.isEmpty()) {
			return NONE;
		}
		if (isTotem(stack) || isPearl(stack) || isWaterBucket(stack) || isUtility(stack)) {
			if (isTotem(stack) || isPearl(stack) || isWaterBucket(stack) || isPureUtility(stack)) {
				return UTILITY;
			}
		}
		if (isPotion(stack)) {
			return POTIONS;
		}
		if (isFood(stack)) {
			return FOOD;
		}
		if (isArmor(stack)) {
			return ARMOR;
		}
		if (isSword(stack) || isBow(stack) || isMace(stack) || isTrident(stack)) {
			return WEAPONS;
		}
		if (isAxe(stack)) {
			return axeIsWeapon ? WEAPONS : TOOLS;
		}
		if (isTool(stack)) {
			return TOOLS;
		}
		if (isOre(stack)) {
			return ORES;
		}
		if (isLog(stack)) {
			return LOGS;
		}
		if (isStone(stack)) {
			return STONE;
		}
		if (isBuildingBlock(stack)) {
			return BLOCKS;
		}
		if (isPureUtility(stack) || isUtility(stack)) {
			return UTILITY;
		}
		return MISC;
	}

	/** True if this stack can be placed in a hotbar slot assigned to {@code want}. */
	public static boolean matchesHotbar(ItemStack stack, ItemCategory want, boolean axeIsWeapon) {
		if (stack.isEmpty() || want == null || want == NONE) {
			return false;
		}
		return switch (want) {
			case SWORD -> isSword(stack);
			case AXE -> isAxe(stack);
			case BOW -> isBow(stack);
			case MACE -> isMace(stack);
			case TRIDENT -> isTrident(stack);
			case PICKAXE -> isPickaxe(stack);
			case SHOVEL -> isShovel(stack);
			case HOE -> isHoe(stack);
			case SHEARS -> isShears(stack);
			case PEARLS -> isPearl(stack);
			case GOLDEN_APPLE -> isGoldenApple(stack);
			case POTIONS -> isPotion(stack);
			case WATER_BUCKET -> isWaterBucket(stack);
			case TOTEM -> isTotem(stack);
			case FOOD -> isFood(stack);
			case LOGS -> isLog(stack);
			case STONE -> isStone(stack);
			case BLOCKS -> isBuildingBlock(stack) || isStone(stack) || isLog(stack);
			case ORES -> isOre(stack);
			case UTILITY -> isUtility(stack) || isPearl(stack) || isWaterBucket(stack) || isTotem(stack);
			case WEAPONS -> isSword(stack) || isAxe(stack) || isBow(stack) || isMace(stack) || isTrident(stack);
			case TOOLS -> isTool(stack) || isAxe(stack);
			case ARMOR -> isArmor(stack);
			case MISC -> zoneOf(stack, axeIsWeapon) == MISC;
			case NONE -> false;
		};
	}

	/** Higher is better when picking which stack fills a hotbar slot. */
	public static int score(ItemStack stack, ItemCategory want) {
		if (stack.isEmpty()) {
			return Integer.MIN_VALUE;
		}
		int score = 0;
		if (want == BLOCKS && isBuildingBlock(stack) && !isStone(stack) && !isLog(stack)) {
			score += 50;
		} else if (want == BLOCKS && isStone(stack)) {
			score += 20;
		} else if (want == FOOD && isGoldenApple(stack)) {
			score += 40;
		} else if (want == GOLDEN_APPLE && stack.is(Items.ENCHANTED_GOLDEN_APPLE)) {
			score += 80;
		}
		score += materialTier(stack) * 100;
		ItemEnchantments enchants = stack.getEnchantments();
		score += enchants.size() * 8;
		score += Math.min(32, stack.getCount());
		if (stack.isDamageableItem()) {
			int max = Math.max(1, stack.getMaxDamage());
			score += (int) (20.0 * (max - stack.getDamageValue()) / max);
		}
		return score;
	}

	public static boolean isSword(ItemStack stack) {
		return stack.is(ItemTags.SWORDS);
	}

	public static boolean isAxe(ItemStack stack) {
		return stack.is(ItemTags.AXES);
	}

	public static boolean isPickaxe(ItemStack stack) {
		return stack.is(ItemTags.PICKAXES);
	}

	public static boolean isShovel(ItemStack stack) {
		return stack.is(ItemTags.SHOVELS);
	}

	public static boolean isHoe(ItemStack stack) {
		return stack.is(ItemTags.HOES);
	}

	public static boolean isShears(ItemStack stack) {
		return stack.getItem() instanceof ShearsItem || stack.is(Items.SHEARS);
	}

	public static boolean isBow(ItemStack stack) {
		Item item = stack.getItem();
		return item instanceof BowItem || item instanceof CrossbowItem;
	}

	public static boolean isMace(ItemStack stack) {
		return stack.is(Items.MACE);
	}

	public static boolean isTrident(ItemStack stack) {
		return stack.is(Items.TRIDENT) || stack.is(ItemTags.SPEARS);
	}

	public static boolean isTool(ItemStack stack) {
		return isPickaxe(stack)
			|| isShovel(stack)
			|| isHoe(stack)
			|| isShears(stack)
			|| isAxe(stack)
			|| stack.is(Items.FISHING_ROD)
			|| stack.is(Items.FLINT_AND_STEEL)
			|| stack.is(Items.BRUSH);
	}

	public static boolean isArmor(ItemStack stack) {
		return stack.is(ItemTags.HEAD_ARMOR)
			|| stack.is(ItemTags.CHEST_ARMOR)
			|| stack.is(ItemTags.LEG_ARMOR)
			|| stack.is(ItemTags.FOOT_ARMOR)
			|| stack.is(Items.ELYTRA)
			|| stack.getItem() instanceof ShieldItem;
	}

	public static boolean isFood(ItemStack stack) {
		return stack.has(DataComponents.FOOD);
	}

	public static boolean isGoldenApple(ItemStack stack) {
		return stack.is(Items.GOLDEN_APPLE) || stack.is(Items.ENCHANTED_GOLDEN_APPLE);
	}

	public static boolean isPearl(ItemStack stack) {
		return stack.is(Items.ENDER_PEARL);
	}

	public static boolean isPotion(ItemStack stack) {
		return stack.getItem() instanceof PotionItem;
	}

	public static boolean isWaterBucket(ItemStack stack) {
		return stack.is(Items.WATER_BUCKET);
	}

	public static boolean isTotem(ItemStack stack) {
		return stack.is(Items.TOTEM_OF_UNDYING);
	}

	public static boolean isLog(ItemStack stack) {
		if (stack.is(ItemTags.LOGS) || stack.is(ItemTags.PLANKS)) {
			return true;
		}
		String path = path(stack);
		return path.contains("_log")
			|| path.contains("_wood")
			|| path.contains("_stem")
			|| path.contains("_hyphae")
			|| path.endsWith("_planks")
			|| path.contains("stripped_");
	}

	public static boolean isStone(ItemStack stack) {
		if (stack.is(ItemTags.STONE_CRAFTING_MATERIALS)
			|| stack.is(ItemTags.STONE_BRICKS)
			|| stack.is(ItemTags.STONE_TOOL_MATERIALS)) {
			return true;
		}
		if (isOre(stack)) {
			return false;
		}
		String path = path(stack);
		return containsAny(path,
			"cobblestone", "cobbled", "stone", "deepslate", "granite", "diorite", "andesite",
			"tuff", "basalt", "blackstone", "netherrack", "calcite", "dripstone", "sandstone",
			"end_stone", "prismarine");
	}

	public static boolean isOre(ItemStack stack) {
		if (stack.is(ItemTags.COAL_ORES)
			|| stack.is(ItemTags.IRON_ORES)
			|| stack.is(ItemTags.GOLD_ORES)
			|| stack.is(ItemTags.DIAMOND_ORES)
			|| stack.is(ItemTags.REDSTONE_ORES)
			|| stack.is(ItemTags.LAPIS_ORES)
			|| stack.is(ItemTags.EMERALD_ORES)
			|| stack.is(ItemTags.COPPER_ORES)
			|| stack.is(ItemTags.COALS)) {
			return true;
		}
		if (stack.is(Items.DIAMOND)
			|| stack.is(Items.EMERALD)
			|| stack.is(Items.IRON_INGOT)
			|| stack.is(Items.GOLD_INGOT)
			|| stack.is(Items.COPPER_INGOT)
			|| stack.is(Items.NETHERITE_INGOT)
			|| stack.is(Items.NETHERITE_SCRAP)
			|| stack.is(Items.ANCIENT_DEBRIS)
			|| stack.is(Items.RAW_IRON)
			|| stack.is(Items.RAW_GOLD)
			|| stack.is(Items.RAW_COPPER)
			|| stack.is(Items.LAPIS_LAZULI)
			|| stack.is(Items.REDSTONE)
			|| stack.is(Items.AMETHYST_SHARD)
			|| stack.is(Items.QUARTZ)
			|| stack.is(Items.GOLD_NUGGET)
			|| stack.is(Items.IRON_NUGGET)) {
			return true;
		}
		String path = path(stack);
		return path.endsWith("_ore")
			|| path.contains("_ingot")
			|| path.startsWith("raw_")
			|| path.contains("netherite")
			|| path.contains("debris")
			|| path.endsWith("_nugget");
	}

	public static boolean isBuildingBlock(ItemStack stack) {
		if (!(stack.getItem() instanceof BlockItem) || isOre(stack) || isLog(stack) || isStone(stack)) {
			return false;
		}
		Block block = ((BlockItem) stack.getItem()).getBlock();
		return block != Blocks.AIR;
	}

	public static boolean isUtility(ItemStack stack) {
		return isPureUtility(stack) || isPearl(stack) || isWaterBucket(stack) || isTotem(stack) || stack.is(ItemTags.ARROWS);
	}

	public static boolean isPureUtility(ItemStack stack) {
		Item item = stack.getItem();
		return item instanceof BucketItem
			|| item instanceof ShieldItem
			|| stack.is(Items.FIREWORK_ROCKET)
			|| stack.is(Items.EXPERIENCE_BOTTLE)
			|| stack.is(Items.ENDER_EYE)
			|| stack.is(Items.FLINT_AND_STEEL)
			|| stack.is(Items.WIND_CHARGE)
			|| stack.is(Items.FIRE_CHARGE)
			|| stack.is(Items.COMPASS)
			|| stack.is(Items.CLOCK)
			|| stack.is(Items.LEAD)
			|| stack.is(Items.NAME_TAG)
			|| stack.is(Items.SADDLE)
			|| stack.is(ItemTags.ARROWS);
	}

	public static boolean same(ItemStack a, ItemStack b) {
		if (a.isEmpty() || b.isEmpty()) {
			return a.isEmpty() && b.isEmpty();
		}
		return ItemStack.isSameItemSameComponents(a, b) && a.getCount() == b.getCount();
	}

	private static int materialTier(ItemStack stack) {
		String path = path(stack);
		if (path.contains("netherite")) {
			return 6;
		}
		if (path.contains("diamond")) {
			return 5;
		}
		if (path.contains("iron")) {
			return 4;
		}
		if (path.contains("gold") || path.contains("golden")) {
			return 3;
		}
		if (path.contains("copper")) {
			return 2;
		}
		if (path.contains("stone") || path.contains("blackstone")) {
			return 1;
		}
		return 0;
	}

	private static String path(ItemStack stack) {
		Identifier id = BuiltInRegistries.ITEM.getKey(stack.getItem());
		return id == null ? "" : id.getPath();
	}

	private static boolean containsAny(String path, String... parts) {
		for (String part : parts) {
			if (path.contains(part)) {
				return true;
			}
		}
		return false;
	}
}
