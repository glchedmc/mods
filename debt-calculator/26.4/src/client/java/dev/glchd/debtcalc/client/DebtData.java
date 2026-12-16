package dev.glchd.debtcalc.client;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.fabricmc.loader.api.FabricLoader;

/** Settings, offense list, item worth table and recorded debts. Saved in config/debt-calculator.json. */
public final class DebtData {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static DebtData instance;

	public boolean enabled = true;
	/** Count items inside shulker boxes and bundles. */
	public boolean countContents = true;
	/** Max overshoot (percent of the amount owed) the suggestion may go over before it prefers fewer items. */
	public int maxOvershootPercent = 25;
	/** Worth of one item with no entry in the table. */
	public double defaultWorth = 0;
	public List<Offense> offenses = new ArrayList<>();
	public Map<String, Double> values = new LinkedHashMap<>();
	public List<Debt> debts = new ArrayList<>();

	public static final class Offense {
		public String name;
		public double amount;

		public Offense() {
		}

		public Offense(String name, double amount) {
			this.name = name;
			this.amount = amount;
		}
	}

	public static final class Debt {
		public String player = "";
		public String offense = "";
		public double owed;
		public String payment = "";
		public boolean paid;
		public long time;
	}

	private static Path file() {
		return FabricLoader.getInstance().getConfigDir().resolve("debt-calculator.json");
	}

	public static DebtData get() {
		if (instance == null) {
			load();
		}
		return instance;
	}

	public static void load() {
		DebtData d = null;
		try {
			if (Files.exists(file())) {
				d = GSON.fromJson(Files.readString(file()), DebtData.class);
			}
		} catch (Exception e) {
			DebtCalcClient.LOGGER.warn("Debt Calculator: could not read config", e);
		}
		if (d == null) {
			d = new DebtData();
		}
		if (d.offenses == null) {
			d.offenses = new ArrayList<>();
		}
		if (d.offenses.isEmpty()) {
			d.defaultOffenses();
		}
		if (d.values == null) {
			d.values = new LinkedHashMap<>();
		}
		if (d.values.isEmpty()) {
			d.defaultValues();
		}
		if (d.debts == null) {
			d.debts = new ArrayList<>();
		}
		instance = d;
	}

	public static void save() {
		try {
			Files.createDirectories(file().getParent());
			Files.writeString(file(), GSON.toJson(get()));
		} catch (Exception e) {
			DebtCalcClient.LOGGER.warn("Debt Calculator: could not save config", e);
		}
	}

	public void defaultOffenses() {
		offenses.clear();
		offenses.add(new Offense("Punch", 2));
		offenses.add(new Offense("Hit / attack", 8));
		offenses.add(new Offense("Kill", 32));
		offenses.add(new Offense("Stealing", 48));
		offenses.add(new Offense("Griefing", 64));
		offenses.add(new Offense("X-ray", 128));
	}

	/** Default worth per single item, in diamonds (1 = one diamond). */
	public void defaultValues() {
		values.clear();
		String[][] t = {
			{"netherite_block", "36"}, {"netherite_ingot", "4"}, {"netherite_scrap", "1"}, {"ancient_debris", "1"},
			{"diamond_block", "9"}, {"diamond", "1"}, {"diamond_ore", "1"}, {"deepslate_diamond_ore", "1"},
			{"emerald_block", "4.5"}, {"emerald", "0.5"},
			{"gold_block", "1"}, {"gold_ingot", "0.11"}, {"raw_gold", "0.11"},
			{"iron_block", "0.5"}, {"iron_ingot", "0.055"}, {"raw_iron", "0.055"},
			{"copper_block", "0.1"}, {"coal_block", "0.2"},
			{"elytra", "64"}, {"totem_of_undying", "16"}, {"enchanted_golden_apple", "32"}, {"golden_apple", "2"},
			{"nether_star", "32"}, {"beacon", "32"}, {"dragon_egg", "128"}, {"dragon_head", "32"},
			{"trident", "8"}, {"mace", "16"}, {"heavy_core", "12"}, {"heart_of_the_sea", "4"}, {"conduit", "8"},
			{"shulker_box", "4"}, {"ender_chest", "1"}, {"obsidian", "0.05"}, {"crying_obsidian", "0.1"},
			{"echo_shard", "1"}, {"recovery_compass", "8"}, {"wither_skeleton_skull", "4"}, {"experience_bottle", "0.1"},
			{"ender_pearl", "0.1"}, {"name_tag", "1"}, {"saddle", "1"}, {"spawner", "64"}, {"trial_key", "1"}, {"ominous_trial_key", "2"},
			{"netherite_sword", "8"}, {"netherite_pickaxe", "12"}, {"netherite_axe", "12"}, {"netherite_shovel", "4"}, {"netherite_hoe", "8"},
			{"netherite_helmet", "20"}, {"netherite_chestplate", "32"}, {"netherite_leggings", "28"}, {"netherite_boots", "16"},
			{"diamond_sword", "2"}, {"diamond_pickaxe", "3"}, {"diamond_axe", "3"}, {"diamond_shovel", "1"},
			{"diamond_helmet", "5"}, {"diamond_chestplate", "8"}, {"diamond_leggings", "7"}, {"diamond_boots", "4"},
			{"diamond_horse_armor", "6"}, {"netherite_upgrade_smithing_template", "4"}, {"enchanted_book", "1"},
			{"end_crystal", "0.5"}, {"respawn_anchor", "1"}, {"lodestone", "4"}, {"gilded_blackstone", "0.1"},
		};
		for (String[] e : t) {
			values.put("minecraft:" + e[0], Double.parseDouble(e[1]));
		}
	}

	public double worthOf(String id) {
		Double v = values.get(id.toLowerCase(Locale.ROOT));
		return v != null ? v : defaultWorth;
	}

	public static String fmt(double d) {
		if (d == Math.rint(d)) {
			return Long.toString((long) d);
		}
		String s = String.format(Locale.ROOT, "%.2f", d);
		while (s.endsWith("0")) {
			s = s.substring(0, s.length() - 1);
		}
		return s;
	}
}
