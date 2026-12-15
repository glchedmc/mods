package dev.glchd.sortstorm.search;

import dev.glchd.sortstorm.SortStormMod;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Stream;
import net.minecraft.client.Minecraft;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.BundleContents;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.ItemEnchantments;

/**
 * Client-only text matching. A query is split on spaces: every word must match somewhere in the item (AND),
 * "quoted phrases" stay together, and a leading "-" excludes a word.
 */
public final class ItemMatcher {
	public enum Result {
		NONE,
		/** The item itself matches. */
		DIRECT,
		/** Only something inside the item (shulker box or bundle) matches. */
		INSIDE
	}

	/** Lower-cased searchable text of one item, split by what it came from. */
	private record Fields(String name, String id, String enchants, String potions, String lore, String tooltip, String components, String inner) {
	}

	private static final Map<Integer, Fields> CACHE = new HashMap<>();
	private static final int MAX_DEPTH = 3;

	private static String lastQuery = null;
	private static int lastSettings = -1;
	private static List<String> include = List.of();
	private static List<String> exclude = List.of();

	private ItemMatcher() {
	}

	public static void clearCache() {
		CACHE.clear();
	}

	/** Re-parses the query when it or the match settings change, and drops the field cache on a settings change. */
	public static void prepare(String query) {
		SearchConfig c = SearchConfig.get();
		int settings = (c.matchName ? 1 : 0) | (c.matchItemId ? 2 : 0) | (c.matchEnchants ? 4 : 0) | (c.matchPotions ? 8 : 0)
			| (c.matchLore ? 16 : 0) | (c.matchTooltip ? 32 : 0) | (c.matchContents ? 64 : 0) | (c.matchComponents ? 128 : 0);
		if (settings != lastSettings) {
			lastSettings = settings;
			CACHE.clear();
			lastQuery = null;
		}
		if (query.equals(lastQuery)) {
			return;
		}
		lastQuery = query;
		List<String> inc = new ArrayList<>();
		List<String> exc = new ArrayList<>();
		StringBuilder cur = new StringBuilder();
		boolean quoted = false;
		boolean neg = false;
		boolean any = false;
		String q = lower(query);
		for (int i = 0; i <= q.length(); i++) {
			char ch = i < q.length() ? q.charAt(i) : ' ';
			if (ch == '"') {
				quoted = !quoted;
				any = true;
				continue;
			}
			boolean sep = !quoted && Character.isWhitespace(ch);
			if (!sep) {
				if (cur.length() == 0 && !any && ch == '-' && !quoted) {
					neg = true;
					any = true;
					continue;
				}
				cur.append(ch);
				any = true;
				continue;
			}
			if (cur.length() > 0) {
				(neg ? exc : inc).add(cur.toString());
			}
			cur.setLength(0);
			neg = false;
			any = false;
		}
		include = inc;
		exclude = exc;
	}

	/** True when the (prepared) query has something to match. */
	public static boolean hasTerms() {
		return !include.isEmpty() || !exclude.isEmpty();
	}

	public static Result match(ItemStack stack) {
		if (stack == null || stack.isEmpty() || !hasTerms()) {
			return Result.NONE;
		}
		Fields f = fields(stack, 0);
		boolean direct = true;
		boolean viaInner = false;
		for (String t : include) {
			if (direct && !containsDirect(f, t)) {
				direct = false;
			}
		}
		if (!direct && !include.isEmpty() && !f.inner.isEmpty()) {
			// every word found either on the item or inside it
			viaInner = true;
			for (String t : include) {
				if (!containsDirect(f, t) && !f.inner.contains(t)) {
					viaInner = false;
					break;
				}
			}
			if (viaInner) {
				boolean innerOnlyHit = false;
				for (String t : include) {
					if (f.inner.contains(t)) {
						innerOnlyHit = true;
					}
				}
				viaInner = innerOnlyHit;
			}
		}
		if (!direct && !viaInner) {
			return Result.NONE;
		}
		// Excluded words rule out the whole item, including what is inside it.
		for (String t : exclude) {
			if (containsDirect(f, t) || f.inner.contains(t)) {
				return Result.NONE;
			}
		}
		if (include.isEmpty()) {
			return Result.DIRECT;
		}
		return direct ? Result.DIRECT : Result.INSIDE;
	}

	private static boolean containsDirect(Fields f, String t) {
		return f.name.contains(t) || f.id.contains(t) || f.enchants.contains(t) || f.potions.contains(t)
			|| f.lore.contains(t) || f.tooltip.contains(t) || f.components.contains(t);
	}

	private static Fields fields(ItemStack stack, int depth) {
		int key = ItemStack.hashItemAndComponents(stack);
		if (depth == 0) {
			Fields hit = CACHE.get(key);
			if (hit != null) {
				return hit;
			}
			if (CACHE.size() > 4096) {
				CACHE.clear();
			}
		}
		Fields f = build(stack, depth);
		if (depth == 0) {
			CACHE.put(key, f);
		}
		return f;
	}

	/**
	 * Text as it is compared: colour and style codes removed (servers write names like "§6§lDiamond §bSword"), accents removed,
	 * lower case, runs of spaces folded to one. Line breaks stay, so words from two lines never join into one phrase.
	 */
	static String lower(String s) {
		if (s == null || s.isEmpty()) {
			return "";
		}
		String t = net.minecraft.ChatFormatting.stripFormatting(s);
		if (t == null) {
			return "";
		}
		boolean plain = true;
		for (int i = 0; i < t.length() && plain; i++) {
			char ch = t.charAt(i);
			plain = ch < 128 && ch != '\t' && ch != '\r' && ch != 0xA0;
		}
		if (!plain) {
			t = java.text.Normalizer.normalize(t, java.text.Normalizer.Form.NFD);
		}
		StringBuilder sb = new StringBuilder(t.length());
		boolean lastSpace = false;
		for (int i = 0; i < t.length(); i++) {
			char ch = t.charAt(i);
			if (Character.getType(ch) == Character.NON_SPACING_MARK) {
				continue;
			}
			if (ch == '\n') {
				sb.append('\n');
				lastSpace = false;
				continue;
			}
			if (ch == ' ' || ch == '\t' || ch == '\r' || ch == 0xA0) {
				if (!lastSpace) {
					sb.append(' ');
				}
				lastSpace = true;
				continue;
			}
			lastSpace = false;
			sb.append(Character.toLowerCase(ch));
		}
		return sb.toString();
	}

	private static Fields build(ItemStack stack, int depth) {
		SearchConfig c = SearchConfig.get();
		String name = "";
		String id = "";
		String ench = "";
		String pot = "";
		String lore = "";
		String tip = "";
		String comps = "";
		StringBuilder inner = new StringBuilder();
		try {
			if (c.matchName) {
				name = lower(stack.getHoverName().getString() + "\n" + stack.getItem().getName(stack).getString());
			}
			if (c.matchItemId) {
				id = lower(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString());
			}
			if (c.matchEnchants) {
				StringBuilder sb = new StringBuilder();
				appendEnchants(sb, stack.get(DataComponents.ENCHANTMENTS));
				appendEnchants(sb, stack.get(DataComponents.STORED_ENCHANTMENTS));
				ench = lower(sb.toString());
			}
			if (c.matchPotions) {
				PotionContents pc = stack.get(DataComponents.POTION_CONTENTS);
				if (pc != null) {
					StringBuilder sb = new StringBuilder();
					for (MobEffectInstance e : pc.getAllEffects()) {
						sb.append(e.getEffect().value().getDisplayName().getString()).append('\n');
						sb.append(PotionContents.getPotionDescription(e.getEffect(), e.getAmplifier()).getString()).append('\n');
					}
					pc.potion().ifPresent(h -> sb.append(h.getRegisteredName().replace('_', ' ')).append('\n'));
					pot = lower(sb.toString());
				}
			}
			if (c.matchLore) {
				ItemLore il = stack.get(DataComponents.LORE);
				if (il != null) {
					StringBuilder sb = new StringBuilder();
					for (Component line : il.lines()) {
						sb.append(line.getString()).append('\n');
					}
					lore = lower(sb.toString());
				}
			}
			if (c.matchTooltip && depth == 0) {
				Minecraft mc = Minecraft.getInstance();
				StringBuilder sb = new StringBuilder();
				for (Component line : stack.getTooltipLines(Item.TooltipContext.of(mc.level), mc.player, TooltipFlag.NORMAL)) {
					sb.append(line.getString()).append('\n');
				}
				tip = lower(sb.toString());
			}
			if (c.matchComponents && depth == 0) {
				StringBuilder sb = new StringBuilder();
				stack.getComponents().forEach(tc -> {
					String v = String.valueOf(tc.value());
					sb.append(BuiltInRegistries.DATA_COMPONENT_TYPE.getKey(tc.type())).append(' ')
						.append(v.length() > 3000 ? v.substring(0, 3000) : v).append('\n');
				});
				comps = lower(sb.toString());
			}
			if (c.matchContents && depth < MAX_DEPTH) {
				ItemContainerContents cc = stack.get(DataComponents.CONTAINER);
				BundleContents bc = stack.get(DataComponents.BUNDLE_CONTENTS);
				Stream<ItemStack> stream = Stream.empty();
				if (cc != null) {
					stream = Stream.concat(stream, cc.nonEmptyItemCopyStream());
				}
				if (bc != null) {
					stream = Stream.concat(stream, bc.itemCopies());
				}
				stream.forEach(s -> {
					if (s.isEmpty()) {
						return;
					}
					Fields n = fields(s, depth + 1);
					inner.append(n.name).append('\n').append(n.id).append('\n').append(n.enchants).append('\n')
						.append(n.potions).append('\n').append(n.lore).append('\n').append(n.inner).append('\n');
				});
			}
		} catch (Throwable t) {
			SortStormMod.LOGGER.debug("Could not read item text: {}", t.toString());
		}
		return new Fields(name, id, ench, pot, lore, tip, comps, inner.toString());
	}

	private static void appendEnchants(StringBuilder sb, ItemEnchantments e) {
		if (e == null || e.isEmpty()) {
			return;
		}
		for (var entry : e.entrySet()) {
			Holder<Enchantment> h = entry.getKey();
			sb.append(Enchantment.getFullname(h, entry.getIntValue()).getString()).append('\n');
			sb.append(Enchantment.getFullname(h, 1).getString()).append('\n');
		}
	}
}
