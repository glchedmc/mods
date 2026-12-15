package dev.glchd.sortstorm;

import dev.glchd.sortstorm.SortStormConfig.EnchantReq;
import dev.glchd.sortstorm.SortStormConfig.GearType;
import dev.glchd.sortstorm.SortStormConfig.Material;
import dev.glchd.sortstorm.SortStormConfig.SlotRule;
import it.unimi.dsi.fastutil.objects.Object2IntMap;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;

/** Matching and scoring of stacks against a per-slot rule. */
public final class SlotRules {
	private SlotRules() {
	}

	public static String itemId(ItemStack stack) {
		Identifier id = BuiltInRegistries.ITEM.getKey(stack.getItem());
		return id == null ? "" : id.toString();
	}

	public static boolean typeMatches(ItemStack s, GearType t) {
		return switch (t) {
			case HELMET -> s.is(ItemTags.HEAD_ARMOR);
			case CHESTPLATE -> s.is(ItemTags.CHEST_ARMOR) && !s.is(Items.ELYTRA);
			case LEGGINGS -> s.is(ItemTags.LEG_ARMOR);
			case BOOTS -> s.is(ItemTags.FOOT_ARMOR);
			case ELYTRA -> s.is(Items.ELYTRA);
			case SWORD -> s.is(ItemTags.SWORDS);
			case AXE -> s.is(ItemTags.AXES);
			case PICKAXE -> s.is(ItemTags.PICKAXES);
			case SHOVEL -> s.is(ItemTags.SHOVELS);
			case HOE -> s.is(ItemTags.HOES);
			case SPEAR -> s.is(ItemTags.SPEARS);
			case BOW -> s.is(Items.BOW);
			case CROSSBOW -> s.is(Items.CROSSBOW);
			case TRIDENT -> s.is(Items.TRIDENT);
			case MACE -> s.is(Items.MACE);
			case SHIELD -> s.is(Items.SHIELD);
			case FISHING_ROD -> s.is(Items.FISHING_ROD);
			case SHEARS -> s.is(Items.SHEARS);
		};
	}

	public static Material materialOf(ItemStack s) {
		String p = itemId(s);
		int c = p.indexOf(':');
		p = c >= 0 ? p.substring(c + 1) : p;
		if (p.startsWith("leather_")) return Material.LEATHER;
		if (p.startsWith("chainmail_")) return Material.CHAINMAIL;
		if (p.startsWith("golden_")) return Material.GOLD;
		if (p.startsWith("iron_")) return Material.IRON;
		if (p.startsWith("copper_")) return Material.COPPER;
		if (p.startsWith("diamond_")) return Material.DIAMOND;
		if (p.startsWith("netherite_")) return Material.NETHERITE;
		if (p.startsWith("turtle_")) return Material.TURTLE;
		if (p.startsWith("wooden_")) return Material.WOOD;
		if (p.startsWith("stone_")) return Material.STONE;
		return Material.ANY;
	}

	/** Rough quality rank of a material (armor and tools share it). */
	public static int tier(ItemStack s) {
		return switch (materialOf(s)) {
			case LEATHER, WOOD -> 1;
			case GOLD -> 2;
			case STONE, COPPER -> 3;
			case CHAINMAIL -> 4;
			case IRON, TURTLE -> 5;
			case DIAMOND -> 6;
			case NETHERITE -> 7;
			default -> 0;
		};
	}

	public static Map<String, Integer> enchants(ItemStack s) {
		Map<String, Integer> out = new HashMap<>();
		for (Object2IntMap.Entry<Holder<Enchantment>> e : s.getEnchantments().entrySet()) {
			e.getKey().unwrapKey().ifPresent(k -> out.put(k.identifier().toString(), e.getIntValue()));
		}
		return out;
	}

	public static int metCount(ItemStack s, SlotRule r) {
		if (r.enchants.isEmpty()) {
			return 0;
		}
		Map<String, Integer> have = enchants(s);
		int met = 0;
		for (EnchantReq q : r.enchants) {
			Integer lv = have.get(q.id);
			if (lv != null && lv >= q.level) {
				met++;
			}
		}
		return met;
	}

	public static boolean meetsAll(ItemStack s, SlotRule r) {
		return metCount(s, r) == r.enchants.size();
	}

	/** Does the stack fit the rule's target (item / type+material / group)? */
	public static boolean matches(ItemStack s, SlotRule r, boolean axeIsWeapon) {
		if (s.isEmpty() || r == null || r.isEmpty()) {
			return false;
		}
		boolean target;
		if (!r.item.isEmpty()) {
			target = r.item.equals(itemId(s));
		} else if (r.type != null) {
			target = typeMatches(s, r.type)
				&& (r.material == Material.ANY || r.material == Material.BEST || materialOf(s) == r.material);
		} else {
			target = ItemCategory.matchesHotbar(s, r.category, axeIsWeapon);
		}
		if (!target) {
			return false;
		}
		return !r.requireEnchants || meetsAll(s, r);
	}

	/** Higher is better. Enchantment requirements first, then material and enchantment count. */
	public static long score(ItemStack s, SlotRule r) {
		long score = 0;
		int met = metCount(s, r);
		if (!r.enchants.isEmpty() && met == r.enchants.size()) {
			score += 100_000_000L;
		}
		score += met * 1_000_000L;
		int enchCount = s.getEnchantments().size();
		int enchLevels = 0;
		for (int v : enchants(s).values()) {
			enchLevels += v;
		}
		if (r.material == Material.ANY && r.type != null) {
			score += enchCount * 10_000L + enchLevels * 1_000L + tier(s) * 100L;
		} else {
			score += tier(s) * 10_000L + enchCount * 1_000L + enchLevels * 100L;
		}
		if (r.category != null && r.item.isEmpty() && r.type == null) {
			score += ItemCategory.score(s, r.category);
		}
		score += Math.min(64, s.getCount());
		if (s.isDamageableItem()) {
			int max = Math.max(1, s.getMaxDamage());
			score += (int) (20.0 * (max - s.getDamageValue()) / max);
		}
		return score;
	}

	/** Armor quality used to avoid swapping good worn armor for worse. */
	public static int armorQuality(ItemStack s) {
		if (s.isEmpty()) {
			return -1;
		}
		return tier(s) * 100 + s.getEnchantments().size() * 10;
	}

	/** A representative icon for a rule (for the editor). */
	public static ItemStack icon(SlotRule r) {
		if (r == null || r.isEmpty()) {
			return ItemStack.EMPTY;
		}
		if (!r.item.isEmpty()) {
			Identifier id = Identifier.tryParse(r.item);
			Item it = id == null ? Items.BARRIER : BuiltInRegistries.ITEM.getValue(id);
			return new ItemStack(it == Items.AIR ? Items.BARRIER : it);
		}
		if (r.type != null) {
			String mat = switch (r.material) {
				case LEATHER -> "leather";
				case CHAINMAIL -> "chainmail";
				case GOLD -> "golden";
				case IRON -> "iron";
				case COPPER -> "copper";
				case DIAMOND -> "diamond";
				case NETHERITE, BEST, ANY -> "netherite";
				case TURTLE -> "turtle";
				case WOOD -> "wooden";
				case STONE -> "stone";
			};
			String base = switch (r.type) {
				case HELMET -> "helmet";
				case CHESTPLATE -> "chestplate";
				case LEGGINGS -> "leggings";
				case BOOTS -> "boots";
				case SWORD -> "sword";
				case AXE -> "axe";
				case PICKAXE -> "pickaxe";
				case SHOVEL -> "shovel";
				case HOE -> "hoe";
				case SPEAR -> "spear";
				default -> null;
			};
			if (base != null) {
				Identifier id = Identifier.withDefaultNamespace(mat + "_" + base);
				Item it = BuiltInRegistries.ITEM.getValue(id);
				if (it == Items.AIR && r.type == SortStormConfig.GearType.HELMET) {
					it = Items.TURTLE_HELMET;
				}
				if (it != Items.AIR) {
					return new ItemStack(it);
				}
				it = BuiltInRegistries.ITEM.getValue(Identifier.withDefaultNamespace("iron_" + base));
				return new ItemStack(it == Items.AIR ? Items.BARRIER : it);
			}
			return new ItemStack(switch (r.type) {
				case ELYTRA -> Items.ELYTRA;
				case BOW -> Items.BOW;
				case CROSSBOW -> Items.CROSSBOW;
				case TRIDENT -> Items.TRIDENT;
				case MACE -> Items.MACE;
				case SHIELD -> Items.SHIELD;
				case FISHING_ROD -> Items.FISHING_ROD;
				default -> Items.SHEARS;
			});
		}
		return new ItemStack(switch (r.category) {
			case SWORD, WEAPONS -> Items.IRON_SWORD;
			case AXE -> Items.IRON_AXE;
			case BOW -> Items.BOW;
			case MACE -> Items.MACE;
			case TRIDENT -> Items.TRIDENT;
			case PICKAXE, TOOLS -> Items.IRON_PICKAXE;
			case SHOVEL -> Items.IRON_SHOVEL;
			case HOE -> Items.IRON_HOE;
			case SHEARS -> Items.SHEARS;
			case ARMOR -> Items.IRON_CHESTPLATE;
			case FOOD -> Items.COOKED_BEEF;
			case GOLDEN_APPLE -> Items.GOLDEN_APPLE;
			case PEARLS -> Items.ENDER_PEARL;
			case POTIONS -> Items.POTION;
			case WATER_BUCKET -> Items.WATER_BUCKET;
			case TOTEM -> Items.TOTEM_OF_UNDYING;
			case LOGS -> Items.OAK_LOG;
			case STONE -> Items.COBBLESTONE;
			case BLOCKS -> Items.BRICKS;
			case ORES -> Items.IRON_INGOT;
			case UTILITY -> Items.FLINT_AND_STEEL;
			default -> Items.CHEST;
		});
	}

	public static String describe(SlotRule r) {
		if (r == null || r.isEmpty()) {
			return "Empty";
		}
		String base;
		if (!r.item.isEmpty()) {
			base = icon(r).getHoverName().getString();
		} else if (r.type != null) {
			base = (r.material == Material.ANY ? "Any " : r.material == Material.BEST ? "Best " : r.material.label + " ") + r.type.label.toLowerCase();
		} else {
			base = r.category.label;
		}
		if (!r.enchants.isEmpty()) {
			base += " + " + r.enchants.size() + " ench";
		}
		return base;
	}
}
