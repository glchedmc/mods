package dev.glchd.sortstorm;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.loader.api.FabricLoader;

public final class SortStormConfig {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static SortStormConfig INSTANCE = new SortStormConfig();
	public static final int CURRENT_VERSION = 5;

	public int configVersion = 0;
	public boolean enabled = true;
	public SortMode sortMode = SortMode.CATEGORY;
	public boolean includePlayerInventory = true;
	public boolean sortHotbar = false;
	public int clickDelay = 0;
	/** Clicks sent per tick (server-safe batching). */
	public int clicksPerTick = 6;
	public boolean showSortButton = true;
	public boolean showOrganizeButton = true;
	public ButtonPosition buttonPosition = ButtonPosition.RIGHT;
	public int accentColor = 0x6CB6FF;

	/** Settings of the built-in inventory and chest search (merged in from the old standalone mod in 1.3.0). */
	public dev.glchd.sortstorm.search.SearchConfig search = new dev.glchd.sortstorm.search.SearchConfig();
	/** True once the old standalone search config has been looked for and imported (done once, on first run of 1.3.0+). */
	public boolean searchImported = false;

	public PresetId preset = PresetId.NORMAL;
	public boolean includeArmorOffhand = false;
	public List<String> disabledCategories = new ArrayList<>();
	public PresetLayout pvp = PresetLayout.pvp();
	public PresetLayout building = PresetLayout.building();
	public PresetLayout normal = PresetLayout.normal();
	public PresetLayout custom = PresetLayout.custom();

	public enum SortMode {
		CATEGORY,
		NAME,
		COUNT,
		ITEM_ID
	}

	public enum ButtonPosition {
		RIGHT,
		TITLE
	}

	public enum PresetId {
		PVP("PvP"),
		BUILDING("Building"),
		NORMAL("Normal"),
		CUSTOM("Custom");

		public final String label;

		PresetId(String label) {
			this.label = label;
		}

		public PresetId next() {
			PresetId[] all = values();
			return all[(ordinal() + 1) % all.length];
		}
	}

	public static final int SLOT_COUNT = 41;

	/** Gear types a slot rule can ask for (with a material). */
	public enum GearType {
		HELMET("Helmet"), CHESTPLATE("Chestplate"), LEGGINGS("Leggings"), BOOTS("Boots"), ELYTRA("Elytra"),
		SWORD("Sword"), AXE("Axe"), PICKAXE("Pickaxe"), SHOVEL("Shovel"), HOE("Hoe"), SPEAR("Spear"),
		BOW("Bow"), CROSSBOW("Crossbow"), TRIDENT("Trident"), MACE("Mace"), SHIELD("Shield"), FISHING_ROD("Fishing rod"), SHEARS("Shears");

		public final String label;

		GearType(String label) {
			this.label = label;
		}
	}

	public enum Material {
		ANY("Any"), BEST("Best"), LEATHER("Leather"), CHAINMAIL("Chain"), GOLD("Gold"), IRON("Iron"), COPPER("Copper"),
		DIAMOND("Diamond"), NETHERITE("Netherite"), TURTLE("Turtle"), WOOD("Wood"), STONE("Stone");

		public final String label;

		Material(String label) {
			this.label = label;
		}
	}

	public static class EnchantReq {
		public String id = "";
		public int level = 1;

		public EnchantReq() {
		}

		public EnchantReq(String id, int level) {
			this.id = id;
			this.level = level;
		}
	}

	/** What one inventory slot should hold: a specific item, a gear type + material, or a group, plus wanted enchantments. */
	public static class SlotRule {
		public String item = "";
		public ItemCategory category;
		public GearType type;
		public Material material = Material.ANY;
		public List<EnchantReq> enchants = new ArrayList<>();
		/** Only accept items that have every listed enchantment. Off = just prefer them. */
		public boolean requireEnchants = false;
		/** Armor: swap even if what you wear is better. */
		public boolean replaceBetter = false;

		public static SlotRule ofCategory(ItemCategory c) {
			SlotRule r = new SlotRule();
			r.category = c;
			return r;
		}

		public boolean isEmpty() {
			return (item == null || item.isEmpty()) && (category == null || category == ItemCategory.NONE) && type == null;
		}

		public void clearTarget() {
			item = "";
			category = null;
			type = null;
		}

		void sanitize() {
			if (item == null) {
				item = "";
			}
			if (category == ItemCategory.NONE) {
				category = null;
			}
			if (material == null) {
				material = Material.ANY;
			}
			if (enchants == null) {
				enchants = new ArrayList<>();
			}
			enchants.removeIf(e -> e == null || e.id == null || e.id.isEmpty());
			for (EnchantReq e : enchants) {
				e.level = Math.max(1, Math.min(10, e.level));
			}
		}
	}

	public static class PresetLayout {
		public String name = "Normal";
		public ItemCategory[] hotbar = new ItemCategory[9];
		public ItemCategory[] zones = ItemCategory.ZONES.clone();
		public boolean fillFromBottom = false;
		/** Per-slot rules indexed by player inventory slot: 0-8 hotbar, 9-35 main, 36-39 boots/legs/chest/helmet, 40 offhand. */
		public SlotRule[] slots;

		public PresetLayout() {
		}

		public SlotRule rule(int invSlot) {
			if (slots == null || invSlot < 0 || invSlot >= slots.length) {
				return null;
			}
			SlotRule r = slots[invSlot];
			return r == null || r.isEmpty() ? null : r;
		}

		public SlotRule ruleForEdit(int invSlot) {
			if (slots[invSlot] == null) {
				slots[invSlot] = new SlotRule();
			}
			return slots[invSlot];
		}

		void buildSlotsFromHotbar() {
			slots = new SlotRule[SLOT_COUNT];
			for (int i = 0; i < 9 && hotbar != null && i < hotbar.length; i++) {
				if (hotbar[i] != null && hotbar[i] != ItemCategory.NONE) {
					slots[i] = SlotRule.ofCategory(hotbar[i]);
				}
			}
		}

		public static PresetLayout pvp() {
			PresetLayout p = new PresetLayout();
			p.name = "PvP";
			p.hotbar = new ItemCategory[] {
				ItemCategory.SWORD,
				ItemCategory.AXE,
				ItemCategory.BOW,
				ItemCategory.PEARLS,
				ItemCategory.GOLDEN_APPLE,
				ItemCategory.POTIONS,
				ItemCategory.WATER_BUCKET,
				ItemCategory.TOTEM,
				ItemCategory.NONE
			};
			p.buildSlotsFromHotbar();
			p.slots[40] = SlotRule.ofCategory(ItemCategory.TOTEM);
			p.zones = new ItemCategory[] {
				ItemCategory.WEAPONS,
				ItemCategory.TOOLS,
				ItemCategory.FOOD,
				ItemCategory.POTIONS,
				ItemCategory.UTILITY,
				ItemCategory.ORES,
				ItemCategory.ARMOR,
				ItemCategory.LOGS,
				ItemCategory.STONE,
				ItemCategory.BLOCKS,
				ItemCategory.MISC
			};
			p.fillFromBottom = false;
			return p;
		}

		public static PresetLayout building() {
			PresetLayout p = new PresetLayout();
			p.name = "Building";
			p.hotbar = new ItemCategory[] {
				ItemCategory.BLOCKS,
				ItemCategory.BLOCKS,
				ItemCategory.BLOCKS,
				ItemCategory.BLOCKS,
				ItemCategory.LOGS,
				ItemCategory.STONE,
				ItemCategory.PICKAXE,
				ItemCategory.AXE,
				ItemCategory.SHOVEL
			};
			p.zones = new ItemCategory[] {
				ItemCategory.TOOLS,
				ItemCategory.LOGS,
				ItemCategory.STONE,
				ItemCategory.BLOCKS,
				ItemCategory.ORES,
				ItemCategory.UTILITY,
				ItemCategory.FOOD,
				ItemCategory.WEAPONS,
				ItemCategory.POTIONS,
				ItemCategory.ARMOR,
				ItemCategory.MISC
			};
			p.fillFromBottom = true;
			return p;
		}

		public static PresetLayout normal() {
			PresetLayout p = new PresetLayout();
			p.name = "Normal";
			p.hotbar = new ItemCategory[] {
				ItemCategory.PICKAXE,
				ItemCategory.AXE,
				ItemCategory.SHOVEL,
				ItemCategory.FOOD,
				ItemCategory.BLOCKS,
				ItemCategory.NONE,
				ItemCategory.NONE,
				ItemCategory.NONE,
				ItemCategory.NONE
			};
			p.zones = ItemCategory.ZONES.clone();
			p.fillFromBottom = false;
			return p;
		}

		public static PresetLayout custom() {
			PresetLayout p = normal();
			p.name = "Custom";
			return p;
		}

		public static PresetLayout defaultsFor(PresetId id) {
			return switch (id) {
				case PVP -> pvp();
				case BUILDING -> building();
				case NORMAL -> normal();
				case CUSTOM -> custom();
			};
		}

		public void sanitize(PresetId id) {
			if (hotbar == null || hotbar.length != 9) {
				hotbar = defaultsFor(id).hotbar;
			}
			for (int i = 0; i < 9; i++) {
				if (hotbar[i] == null) {
					hotbar[i] = ItemCategory.NONE;
				}
			}
			if (zones == null || zones.length == 0) {
				zones = defaultsFor(id).zones;
			}
			for (int i = 0; i < zones.length; i++) {
				if (zones[i] == null) {
					zones[i] = ItemCategory.MISC;
				}
			}
			if (name == null || name.isBlank()) {
				name = id.label;
			}
			if (slots == null) {
				// Configs from 1.1.x only had hotbar categories.
				buildSlotsFromHotbar();
			} else if (slots.length != SLOT_COUNT) {
				SlotRule[] grown = new SlotRule[SLOT_COUNT];
				System.arraycopy(slots, 0, grown, 0, Math.min(slots.length, SLOT_COUNT));
				slots = grown;
			}
			for (int i = 0; i < SLOT_COUNT; i++) {
				if (slots[i] != null) {
					slots[i].sanitize();
					if (slots[i].isEmpty()) {
						slots[i] = null;
					}
				}
			}
			for (int i = 0; i < 9; i++) {
				SlotRule r = slots[i];
				hotbar[i] = r != null && r.category != null && r.item.isEmpty() && r.type == null ? r.category : ItemCategory.NONE;
			}
		}
	}

	public static SortStormConfig get() {
		return INSTANCE;
	}

	public PresetLayout layout() {
		return layout(preset);
	}

	public PresetLayout layout(PresetId id) {
		if (id == null) {
			id = PresetId.NORMAL;
		}
		return switch (id) {
			case PVP -> pvp;
			case BUILDING -> building;
			case NORMAL -> normal;
			case CUSTOM -> custom;
		};
	}

	public boolean axeIsWeapon() {
		return preset == PresetId.PVP;
	}

	public boolean categoryEnabled(ItemCategory category) {
		if (category == null || category == ItemCategory.NONE) {
			return true;
		}
		if (disabledCategories == null) {
			return true;
		}
		return !disabledCategories.contains(category.name());
	}

	public void setCategoryEnabled(ItemCategory category, boolean on) {
		if (disabledCategories == null) {
			disabledCategories = new ArrayList<>();
		}
		String key = category.name();
		if (on) {
			disabledCategories.remove(key);
		} else if (!disabledCategories.contains(key)) {
			disabledCategories.add(key);
		}
	}

	public void resetPreset(PresetId id) {
		PresetLayout fresh = PresetLayout.defaultsFor(id);
		switch (id) {
			case PVP -> pvp = fresh;
			case BUILDING -> building = fresh;
			case NORMAL -> normal = fresh;
			case CUSTOM -> custom = fresh;
		}
	}

	private static Path file() {
		return FabricLoader.getInstance().getConfigDir().resolve("sort-storm.json");
	}

	public static void load() {
		Path f = file();
		if (Files.exists(f)) {
			try {
				SortStormConfig c = GSON.fromJson(Files.readString(f), SortStormConfig.class);
				if (c != null) {
					INSTANCE = c;
				}
			} catch (Exception e) {
				SortStormMod.LOGGER.warn("Could not read {}, using defaults: {}", f, e.toString());
			}
		}
		if (!INSTANCE.searchImported) {
			INSTANCE.searchImported = true;
			Path old = dev.glchd.sortstorm.search.SearchConfig.legacyFile();
			dev.glchd.sortstorm.search.SearchConfig legacy = old == null ? null : dev.glchd.sortstorm.search.SearchConfig.readLegacy(old);
			if (legacy != null) {
				// The old mod's own on/off is not copied: the sorter switches the old mod off in memory (and the old mod can save that),
				// so a copied "off" would turn the built-in search off for good.
				legacy.enabled = true;
				INSTANCE.search = legacy;
				SortStormMod.LOGGER.info("Imported the old Inventory and Chest Search settings from {}", old.getFileName());
			}
		}
		if (INSTANCE.configVersion < 5 && !INSTANCE.search.enabled
			&& (dev.glchd.sortstorm.search.LegacyGuard.oldModInstalled() || dev.glchd.sortstorm.search.SearchConfig.legacyFile() != null)) {
			// 1.3.0/1.3.1 could import "search off" from the old mod's file. Turn it back on once; it stays whatever you pick afterwards.
			INSTANCE.search.enabled = true;
			SortStormMod.LOGGER.info("Search was switched off by the old Inventory and Chest Search settings; turned it back on.");
		}
		INSTANCE.sanitize();
		save();
	}

	public void sanitize() {
		if (search == null) {
			search = new dev.glchd.sortstorm.search.SearchConfig();
		}
		search.sanitize();
		if (sortMode == null) {
			sortMode = SortMode.CATEGORY;
		}
		if (buttonPosition == null) {
			buttonPosition = ButtonPosition.RIGHT;
		}
		if (preset == null) {
			preset = PresetId.NORMAL;
		}
		if (disabledCategories == null) {
			disabledCategories = new ArrayList<>();
		}
		if (pvp == null) {
			pvp = PresetLayout.pvp();
		}
		if (building == null) {
			building = PresetLayout.building();
		}
		if (normal == null) {
			normal = PresetLayout.normal();
		}
		if (custom == null) {
			custom = PresetLayout.custom();
		}
		pvp.sanitize(PresetId.PVP);
		building.sanitize(PresetId.BUILDING);
		normal.sanitize(PresetId.NORMAL);
		custom.sanitize(PresetId.CUSTOM);
		if (configVersion < 3 && clickDelay == 1) {
			// 1.2.0 batches clicks per tick, so the old one-tick wait between single clicks is no longer needed.
			clickDelay = 0;
		}
		clickDelay = Math.max(0, Math.min(5, clickDelay));
		if (clicksPerTick <= 0) {
			clicksPerTick = 6;
		}
		clicksPerTick = Math.max(1, Math.min(20, clicksPerTick));
		accentColor &= 0xFFFFFF;
		if (configVersion < CURRENT_VERSION) {
			// New fields keep their Java initializers when missing from older JSON.
			configVersion = CURRENT_VERSION;
		}
	}

	public static void save() {
		INSTANCE.sanitize();
		try {
			Files.createDirectories(file().getParent());
			Files.writeString(file(), GSON.toJson(INSTANCE));
		} catch (Exception e) {
			SortStormMod.LOGGER.warn("Could not save config: {}", e.toString());
		}
	}
}
