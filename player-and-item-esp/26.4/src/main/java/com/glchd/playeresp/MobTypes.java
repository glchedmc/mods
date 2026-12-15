package com.glchd.playeresp;

import com.glchd.playeresp.PlayerEspClient.Target;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.SpawnEggItem;

/**
 * Every living mob type in the game's entity registry, with its group (hostile / neutral / passive) and an icon.
 *
 * <p>A type counts as a mob when it has a spawn egg or a spawn category other than MISC, which covers every hostile,
 * passive, neutral, water and boss mob (including golems, the Wither and the Ender Dragon) and skips players, items,
 * projectiles, boats and other non-living entities. Groups use the original 1.0 Player ESP name lists first, then the
 * game's own spawn category.
 */
public final class MobTypes {
	/**
	 * One mob type. The display name and icon are looked up on first use, not at startup: the config (which needs the
	 * id list) loads before the game's language and item data are ready.
	 */
	public static final class Entry {
		private final EntityType<?> type;
		private final String id;
		private final String path;
		private final Target group;
		private final java.util.Optional<? extends net.minecraft.core.Holder<net.minecraft.world.item.Item>> egg;
		private ItemStack icon;
		private String name;
		private String nameLang;
		private String search;

		Entry(EntityType<?> type, String id, String path, Target group, java.util.Optional<? extends net.minecraft.core.Holder<net.minecraft.world.item.Item>> egg) {
			this.type = type;
			this.id = id;
			this.path = path;
			this.group = group;
			this.egg = egg;
		}

		public EntityType<?> type() {
			return type;
		}

		public String id() {
			return id;
		}

		public Target group() {
			return group;
		}

		/** Translated name ("Zombie"), refreshed if the language changes. */
		public String name() {
			String lang = net.minecraft.client.Minecraft.getInstance().options.languageCode;
			if (name == null || !lang.equals(nameLang)) {
				name = type.getDescription().getString();
				nameLang = lang;
				search = (name + " " + path).toLowerCase(Locale.ROOT);
			}
			return name;
		}

		/** Lower-case name plus id path, for the search box. */
		public String search() {
			name();
			return search;
		}

		public ItemStack icon() {
			if (icon == null) {
				icon = egg.isPresent() ? new ItemStack(egg.get()) : new ItemStack(Items.ZOMBIE_HEAD);
			}
			return icon;
		}
	}

	private static List<Entry> all;
	private static Map<EntityType<?>, Entry> byType;

	private MobTypes() {
	}

	public static synchronized List<Entry> all() {
		if (all == null) {
			List<Entry> list = new ArrayList<>();
			Map<EntityType<?>, Entry> map = new IdentityHashMap<>();
			for (EntityType<?> type : BuiltInRegistries.ENTITY_TYPE) {
				var egg = SpawnEggItem.byId(type);
				if (egg.isEmpty() && type.getCategory() == MobCategory.MISC) continue;
				String id = BuiltInRegistries.ENTITY_TYPE.getKey(type).toString();
				String path = id.substring(id.indexOf(':') + 1);
				Entry e = new Entry(type, id, path, groupOf(type, path), egg);
				list.add(e);
				map.put(type, e);
			}
			list.sort((a, b) -> a.id.compareTo(b.id)); // the menu re-sorts by translated name
			all = Collections.unmodifiableList(list);
			byType = map;
		}
		return all;
	}

	public static Entry get(EntityType<?> type) {
		all();
		return byType.get(type);
	}

	/** Same order as the original mod: known hostile names, then known neutral names, then the spawn category. */
	private static Target groupOf(EntityType<?> type, String path) {
		// tame / rideable look-alikes the original name lists would have called hostile
		if (path.equals("happy_ghast") || path.endsWith("_horse")) return Target.PASSIVE;
		if (isKnownHostile(path)) return Target.HOSTILE;
		if (isNeutral(path)) return Target.NEUTRAL;
		if (type.getCategory() == MobCategory.MONSTER) return Target.HOSTILE;
		return Target.PASSIVE;
	}

	static boolean isKnownHostile(String name) {
		return name.contains("zombie") || name.contains("skeleton") || name.contains("creeper") || name.contains("spider")
			|| name.contains("blaze") || name.contains("ghast") || name.contains("witch") || name.contains("pillager")
			|| name.contains("vindicator") || name.contains("evoker") || name.contains("ravager") || name.contains("warden")
			|| name.contains("breeze") || name.contains("bogged") || name.contains("creaking");
	}

	static boolean isNeutral(String name) {
		return name.contains("enderman") || name.contains("wolf") || name.contains("bee") || name.contains("piglin")
			|| name.contains("polar_bear") || name.contains("llama") || name.contains("iron_golem") || name.contains("pufferfish")
			|| name.contains("dolphin") || name.contains("panda") || name.contains("goat");
	}
}
