package dev.glchd.refillrush;

import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.enchantment.ItemEnchantments;

/**
 * Classifies hotbar items and scores inventory replacements.
 * Tools always stay the same type, preferring the same material and
 * enchantments, then the sturdiest remaining option.
 */
public final class RefillItems {
	public enum Kind {
		BLOCK,
		FOOD,
		THROWABLE,
		TOOL,
		POTION,
		OTHER
	}

	private static final TagKey<?>[] CATEGORY_TAGS = {
		ItemTags.PLANKS,
		ItemTags.LOGS,
		ItemTags.WOOL,
		ItemTags.WOOL_CARPETS,
		ItemTags.WOOL_STAIRS,
		ItemTags.WOOL_SLABS,
		ItemTags.WOODEN_BUTTONS,
		ItemTags.WOODEN_DOORS,
		ItemTags.WOODEN_STAIRS,
		ItemTags.WOODEN_SLABS,
		ItemTags.WOODEN_FENCES,
		ItemTags.WOODEN_TRAPDOORS,
		ItemTags.FENCE_GATES,
		ItemTags.SAPLINGS,
		ItemTags.LEAVES,
		ItemTags.SAND,
		ItemTags.DIRT,
		ItemTags.TERRACOTTA,
		ItemTags.GLAZED_TERRACOTTA,
		ItemTags.CONCRETE,
		ItemTags.CONCRETE_STAIRS,
		ItemTags.CONCRETE_SLABS,
		ItemTags.CONCRETE_POWDERS,
		ItemTags.CANDLES,
		ItemTags.BEDS,
		ItemTags.SIGNS,
		ItemTags.HANGING_SIGNS,
		ItemTags.BANNERS,
		ItemTags.BOATS,
		ItemTags.CHEST_BOATS,
		ItemTags.ARROWS,
		ItemTags.STONE_BRICKS,
		ItemTags.COPPER,
		ItemTags.GOLD_ORES,
		ItemTags.IRON_ORES,
		ItemTags.DIAMOND_ORES,
		ItemTags.REDSTONE_ORES,
		ItemTags.LAPIS_ORES,
		ItemTags.COAL_ORES,
		ItemTags.EMERALD_ORES,
		ItemTags.COPPER_ORES
	};

	private static final String[] WOODS = {
		"oak", "spruce", "birch", "jungle", "acacia", "dark_oak", "mangrove", "cherry",
		"pale_oak", "bamboo", "crimson", "warped", "poplar"
	};
	private static final String[] COLORS = {
		"white", "orange", "magenta", "light_blue", "yellow", "lime", "pink", "gray",
		"light_gray", "cyan", "purple", "blue", "brown", "green", "red", "black"
	};
	private static final String[] MATERIALS = {
		"netherite", "diamond", "golden", "gold", "iron", "copper", "stone", "wooden", "wood"
	};

	private RefillItems() {
	}

	public static Kind kind(ItemStack stack) {
		if (stack.isEmpty()) {
			return Kind.OTHER;
		}
		if (isTool(stack)) {
			return Kind.TOOL;
		}
		if (isPotion(stack)) {
			return Kind.POTION;
		}
		if (stack.has(DataComponents.FOOD)) {
			return Kind.FOOD;
		}
		if (isThrowable(stack)) {
			return Kind.THROWABLE;
		}
		if (stack.getItem() instanceof BlockItem) {
			return Kind.BLOCK;
		}
		return Kind.OTHER;
	}

	public static boolean isEnabledKind(Kind kind, RefillRushConfig cfg) {
		return switch (kind) {
			case BLOCK -> cfg.refillBlocks;
			case FOOD -> cfg.refillFood;
			case THROWABLE -> cfg.refillThrowables;
			case TOOL -> cfg.refillTools;
			case POTION -> cfg.refillPotions;
			case OTHER -> cfg.refillOther;
		};
	}

	public static boolean isTool(ItemStack stack) {
		if (stack.isEmpty()) {
			return false;
		}
		return stack.is(ItemTags.PICKAXES)
			|| stack.is(ItemTags.AXES)
			|| stack.is(ItemTags.SHOVELS)
			|| stack.is(ItemTags.HOES)
			|| stack.is(ItemTags.SWORDS)
			|| stack.is(ItemTags.SPEARS)
			|| stack.is(Items.SHEARS)
			|| stack.is(Items.FLINT_AND_STEEL)
			|| stack.is(Items.FISHING_ROD)
			|| stack.is(Items.BOW)
			|| stack.is(Items.CROSSBOW)
			|| stack.is(Items.TRIDENT)
			|| stack.is(Items.MACE);
	}

	public static boolean isPotion(ItemStack stack) {
		return stack.has(DataComponents.POTION_CONTENTS)
			|| stack.is(Items.POTION)
			|| stack.is(Items.SPLASH_POTION)
			|| stack.is(Items.LINGERING_POTION);
	}

	public static boolean isThrowable(ItemStack stack) {
		return stack.is(Items.ENDER_PEARL)
			|| stack.is(Items.SNOWBALL)
			|| stack.is(Items.EGG)
			|| stack.is(Items.BLUE_EGG)
			|| stack.is(Items.WIND_CHARGE)
			|| stack.is(Items.EXPERIENCE_BOTTLE);
	}


	public static boolean isEmptyBucket(ItemStack stack) {
		return !stack.isEmpty() && stack.is(Items.BUCKET);
	}

	public static boolean isWaterBucket(ItemStack stack) {
		return !stack.isEmpty() && stack.is(Items.WATER_BUCKET);
	}

	public static boolean isLavaBucket(ItemStack stack) {
		return !stack.isEmpty() && stack.is(Items.LAVA_BUCKET);
	}

	public static boolean isPowderSnowBucket(ItemStack stack) {
		return !stack.isEmpty() && stack.is(Items.POWDER_SNOW_BUCKET);
	}

	public static boolean isFishOrAxolotlBucket(ItemStack stack) {
		if (stack.isEmpty()) {
			return false;
		}
		return stack.is(Items.COD_BUCKET)
			|| stack.is(Items.SALMON_BUCKET)
			|| stack.is(Items.TROPICAL_FISH_BUCKET)
			|| stack.is(Items.PUFFERFISH_BUCKET)
			|| stack.is(Items.AXOLOTL_BUCKET)
			|| stack.is(Items.TADPOLE_BUCKET);
	}

	public static boolean isFilledBucket(ItemStack stack) {
		return isWaterBucket(stack) || isLavaBucket(stack) || isPowderSnowBucket(stack) || isFishOrAxolotlBucket(stack);
	}

	/** Whether this filled bucket should be restocked, based on the bucket toggles. */
	public static boolean bucketRefillEnabled(ItemStack filled, RefillRushConfig cfg) {
		if (isWaterBucket(filled)) {
			return cfg.refillWaterBuckets;
		}
		if (isLavaBucket(filled)) {
			return cfg.refillLavaBuckets;
		}
		if (isPowderSnowBucket(filled)) {
			return cfg.refillPowderSnowBuckets;
		}
		if (isFishOrAxolotlBucket(filled)) {
			return cfg.refillFishBuckets;
		}
		return false;
	}

	public static int remainingDurability(ItemStack stack) {
		if (!stack.isDamageableItem()) {
			return Integer.MAX_VALUE;
		}
		return stack.getMaxDamage() - stack.getDamageValue();
	}

	public static boolean isSpent(ItemStack stack) {
		return stack.isEmpty() || stack.isBroken();
	}

	/**
	 * Best main-inventory slot (9–35) to refill {@code wanted}, or -1 if none.
	 * {@code destInvSlot} is the hotbar/offhand inventory index that will be filled,
	 * so it is never chosen as the source.
	 */
	public static int findSource(net.minecraft.world.entity.player.Inventory inv, ItemStack wanted, int destInvSlot, RefillRushConfig cfg) {
		if (wanted.isEmpty()) {
			return -1;
		}
		Kind kind = kind(wanted);
		int bestSlot = -1;
		int bestScore = Integer.MIN_VALUE;
		for (int slot = 9; slot < net.minecraft.world.entity.player.Inventory.INVENTORY_SIZE; slot++) {
			if (slot == destInvSlot) {
				continue;
			}
			ItemStack cand = inv.getItem(slot);
			if (cand.isEmpty() || cand.isBroken() || !matches(wanted, cand, kind, cfg)) {
				continue;
			}
			if (kind == Kind.TOOL && cfg.swapBeforeBreak && remainingDurability(cand) <= cfg.swapBeforeDurability) {
				// Skip other nearly-broken tools unless nothing else exists; scored later if needed.
			}
			int score = score(wanted, cand, kind, cfg);
			if (score > bestScore) {
				bestScore = score;
				bestSlot = slot;
			}
		}
		return bestSlot;
	}

	public static boolean matches(ItemStack wanted, ItemStack cand, Kind kind, RefillRushConfig cfg) {
		if (kind == Kind.TOOL) {
			return sameToolType(wanted, cand);
		}
		if (cfg.matchMode == 0) {
			return exactItem(wanted, cand);
		}
		return categoryMatch(wanted, cand, kind);
	}

	private static boolean exactItem(ItemStack wanted, ItemStack cand) {
		if (!cand.is(wanted.getItem())) {
			return false;
		}
		if (isPotion(wanted) || isPotion(cand)) {
			return potionEquals(wanted, cand);
		}
		return true;
	}

	private static boolean categoryMatch(ItemStack wanted, ItemStack cand, Kind kind) {
		if (exactItem(wanted, cand)) {
			return true;
		}
		if (kind == Kind.FOOD) {
			return cand.has(DataComponents.FOOD);
		}
		if (kind == Kind.THROWABLE) {
			return isThrowable(cand);
		}
		if (kind == Kind.POTION) {
			return cand.is(wanted.getItem()) || (isPotion(cand) && wanted.is(cand.getItem()));
		}
		for (TagKey<?> raw : CATEGORY_TAGS) {
			@SuppressWarnings("unchecked")
			TagKey<Item> tag = (TagKey<Item>) raw;
			if (wanted.is(tag) && cand.is(tag)) {
				return true;
			}
		}
		String a = stripVariant(path(wanted));
		String b = stripVariant(path(cand));
		return !a.isEmpty() && a.equals(b);
	}

	public static boolean sameToolType(ItemStack a, ItemStack b) {
		if (a.is(ItemTags.PICKAXES)) {
			return b.is(ItemTags.PICKAXES);
		}
		if (a.is(ItemTags.AXES)) {
			return b.is(ItemTags.AXES);
		}
		if (a.is(ItemTags.SHOVELS)) {
			return b.is(ItemTags.SHOVELS);
		}
		if (a.is(ItemTags.HOES)) {
			return b.is(ItemTags.HOES);
		}
		if (a.is(ItemTags.SWORDS)) {
			return b.is(ItemTags.SWORDS);
		}
		if (a.is(ItemTags.SPEARS)) {
			return b.is(ItemTags.SPEARS);
		}
		return a.is(b.getItem());
	}

	private static int score(ItemStack wanted, ItemStack cand, Kind kind, RefillRushConfig cfg) {
		int score = 0;
		if (cand.is(wanted.getItem())) {
			score += 1000;
		}
		if (kind == Kind.TOOL) {
			String wantMat = material(wanted);
			String candMat = material(cand);
			if (!wantMat.isEmpty() && wantMat.equals(candMat)) {
				score += 400;
			} else {
				score += materialRank(candMat) * 20;
			}
			score += enchantScore(wanted, cand);
			int remain = remainingDurability(cand);
			if (cfg.swapBeforeBreak && remain <= cfg.swapBeforeDurability) {
				score -= 500;
			}
			score += Math.min(remain, 3000);
		} else {
			if (isPotion(wanted) && potionEquals(wanted, cand)) {
				score += 300;
			}
			score += cand.getCount() * 2;
		}
		return score;
	}

	private static int enchantScore(ItemStack wanted, ItemStack cand) {
		ItemEnchantments want = wanted.getEnchantments();
		ItemEnchantments have = cand.getEnchantments();
		if (want.isEmpty() && have.isEmpty()) {
			return 50;
		}
		int score = 0;
		int matched = 0;
		for (var holder : want.keySet()) {
			int w = want.getLevel(holder);
			int h = have.getLevel(holder);
			if (h > 0) {
				matched++;
				score += 25;
				if (h == w) {
					score += 15;
				}
			}
		}
		if (!want.isEmpty() && matched == want.keySet().size() && have.keySet().size() == want.keySet().size()) {
			score += 80;
		}
		return score;
	}

	private static boolean potionEquals(ItemStack a, ItemStack b) {
		if (!a.is(b.getItem())) {
			return false;
		}
		PotionContents pa = a.get(DataComponents.POTION_CONTENTS);
		PotionContents pb = b.get(DataComponents.POTION_CONTENTS);
		if (pa == null && pb == null) {
			return true;
		}
		return pa != null && pa.equals(pb);
	}

	private static String path(ItemStack stack) {
		return BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath();
	}

	private static String material(ItemStack stack) {
		String p = path(stack);
		for (String mat : MATERIALS) {
			if (p.equals(mat) || p.startsWith(mat + "_") || p.contains("_" + mat + "_") || p.endsWith("_" + mat)) {
				if (mat.equals("gold")) {
					return "golden";
				}
				if (mat.equals("wood")) {
					return "wooden";
				}
				return mat;
			}
		}
		return "";
	}

	private static int materialRank(String mat) {
		return switch (mat) {
			case "netherite" -> 7;
			case "diamond" -> 6;
			case "iron" -> 5;
			case "copper" -> 4;
			case "stone" -> 3;
			case "golden" -> 2;
			case "wooden" -> 1;
			default -> 0;
		};
	}

	private static String stripVariant(String path) {
		String p = path;
		for (String wood : WOODS) {
			if (p.startsWith(wood + "_")) {
				p = p.substring(wood.length() + 1);
				break;
			}
		}
		for (String color : COLORS) {
			if (p.startsWith(color + "_")) {
				p = p.substring(color.length() + 1);
				break;
			}
		}
		return p;
	}
}
