package dev.glchd.reciperush.core;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Pure-Java recipe data and vanilla-accurate crafting matcher for Crafting Recipe Rush.
 *
 * Matching follows real crafting table rules:
 *  - shaped recipes match anywhere in the 3x3 grid (sub-grid shifting, e.g. a 2x2 recipe in any corner),
 *    and also when mirrored horizontally;
 *  - shapeless recipes match any arrangement of exactly the same ingredients;
 *  - ingredient groups accept every vanilla variant (any planks, any wool of one colour for beds, coal or charcoal...).
 * Grids are String[9] of bare item ids ("oak_planks") or "" / null for empty slots.
 */
public final class RecipeBook {
	public static final int EASY = 0, MEDIUM = 1, HARD = 2;
	public static final String[] TIER_NAMES = {"Easy", "Medium", "Hard"};

	/** A group of interchangeable items. same = every slot of this group in one recipe must use the identical item. */
	public record Group(String name, List<String> items, boolean same) {
	}

	public static final class Recipe {
		public final String id;
		public final String name;
		public final String result;
		public final int resultCount;
		public final int tier;
		public final boolean shaped;
		/** Shaped: rows of tokens. Shapeless: one token per required ingredient. */
		public final String[] rows;
		/** If non-null, extra interchangeable result items are ignored; kept for info only. */
		public final String note;

		Recipe(String id, String name, String result, int resultCount, int tier, boolean shaped, String[] rows, String note) {
			this.id = id;
			this.name = name;
			this.result = result;
			this.resultCount = resultCount;
			this.tier = tier;
			this.shaped = shaped;
			this.rows = rows;
			this.note = note;
		}

		public int width() {
			int w = 0;
			for (String r : rows) {
				w = Math.max(w, r.length());
			}
			return shaped ? w : 0;
		}

		public int height() {
			return shaped ? rows.length : 0;
		}

		/** Tokens of the pattern (shaped) or ingredient list (shapeless). */
		public List<String> tokens() {
			List<String> t = new ArrayList<>();
			if (shaped) {
				for (String r : rows) {
					for (int i = 0; i < r.length(); i++) {
						if (r.charAt(i) != ' ') {
							// map the single-letter pattern key ("K") to its real token ("stick" / "#planks")
							t.add(token(r.charAt(i)));
						}
					}
				}
			} else {
				t.addAll(Arrays.asList(rows));
			}
			return t;
		}
	}

	public static final Map<String, Group> GROUPS = new LinkedHashMap<>();
	/** Single-letter/word keys used in patterns -> token. */
	private static final Map<String, String> KEYS = new LinkedHashMap<>();
	private static final List<Recipe> RECIPES = new ArrayList<>();
	public static final Set<String> ALL_ITEMS = new LinkedHashSet<>();

	private RecipeBook() {
	}

	public static List<Recipe> all() {
		return RECIPES;
	}

	public static List<Recipe> tier(int tier) {
		List<Recipe> l = new ArrayList<>();
		for (Recipe r : RECIPES) {
			if (r.tier == tier) {
				l.add(r);
			}
		}
		return l;
	}

	public static Recipe byId(String id) {
		for (Recipe r : RECIPES) {
			if (r.id.equals(id)) {
				return r;
			}
		}
		return null;
	}

	// ------------------------------------------------------------------------------------------ groups & keys
	private static void group(String key, String name, boolean same, String... items) {
		GROUPS.put(key, new Group(name, List.of(items), same));
		ALL_ITEMS.addAll(List.of(items));
	}

	private static void key(String k, String token) {
		KEYS.put(k, token);
		if (!token.startsWith("#")) {
			ALL_ITEMS.add(token);
		}
	}

	static {
		String[] woods = {"oak", "spruce", "birch", "jungle", "acacia", "dark_oak", "mangrove", "cherry", "pale_oak", "poplar", "bamboo", "crimson", "warped"};
		List<String> planks = new ArrayList<>();
		List<String> slabs = new ArrayList<>();
		List<String> logs = new ArrayList<>();
		for (String w : woods) {
			planks.add(w + "_planks");
			slabs.add(w + "_slab");
			if (w.equals("bamboo")) {
				continue;
			} else if (w.equals("crimson") || w.equals("warped")) {
				logs.add(w + "_stem");
				logs.add("stripped_" + w + "_stem");
				logs.add(w + "_hyphae");
				logs.add("stripped_" + w + "_hyphae");
			} else {
				logs.add(w + "_log");
				logs.add("stripped_" + w + "_log");
				logs.add(w + "_wood");
				logs.add("stripped_" + w + "_wood");
			}
		}
		group("#planks", "Any Planks", false, planks.toArray(new String[0]));
		group("#wood_slab", "Any Wooden Slab", false, slabs.toArray(new String[0]));
		group("#logs", "Any Log", false, logs.toArray(new String[0]));
		String[] colors = {"white", "orange", "magenta", "light_blue", "yellow", "lime", "pink", "gray", "light_gray", "cyan", "purple", "blue", "brown", "green", "red", "black"};
		List<String> wool = new ArrayList<>();
		List<String> carpet = new ArrayList<>();
		for (String c : colors) {
			wool.add(c + "_wool");
			carpet.add(c + "_carpet");
		}
		group("#wool", "Any Wool", false, wool.toArray(new String[0]));
		group("#wool_same", "Wool (same colour)", true, wool.toArray(new String[0]));
		group("#carpet", "Any Carpet", false, carpet.toArray(new String[0]));
		group("#coal", "Coal or Charcoal", false, "coal", "charcoal");
		group("#furnace_stone", "Cobblestone, Cobbled Deepslate or Blackstone", false, "cobblestone", "cobbled_deepslate", "blackstone");
		group("#soul", "Soul Sand or Soul Soil", false, "soul_sand", "soul_soil");
		group("#stone_tool", "Cobblestone, Cobbled Deepslate or Blackstone", false, "cobblestone", "cobbled_deepslate", "blackstone");
		group("#stone_slab", "Stone Slab", false, "stone_slab");
		group("#oak_logs", "Any Oak Log or Wood", false, "oak_log", "stripped_oak_log", "oak_wood", "stripped_oak_wood");
		group("#bamboo_blocks", "Bamboo Block", false, "bamboo_block", "stripped_bamboo_block");
		group("#sand", "Sand or Red Sand", false, "sand", "red_sand");
		group("#eggs", "Any Egg", false, "egg", "blue_egg", "brown_egg");

		key("P", "#planks");
		key("L", "#logs");
		key("W", "#wool_same");
		key("w", "#wool");
		key("K", "stick");
		key("C", "cobblestone");
		key("F", "#furnace_stone");
		key("c", "#coal");
		key("I", "iron_ingot");
		key("i", "iron_block");
		key("G", "gold_ingot");
		key("g", "gold_block");
		key("D", "diamond");
		key("R", "redstone");
		key("T", "redstone_torch");
		key("Q", "quartz");
		key("O", "obsidian");
		key("S", "stone");
		key("B", "book");
		key("H", "chest");
		key("Z", "blaze_rod");
		key("E", "bow");
		key("N", "string");
		key("A", "paper");
		key("U", "sugar_cane");
		key("V", "leather");
		key("Y", "feather");
		key("X", "flint");
		key("M", "milk_bucket");
		key("J", "sugar");
		key("e", "#eggs");
		key("h", "wheat");
		key("s", "#wood_slab");
		key("b", "#soul");
		key("f", "furnace");
		key("q", "smooth_stone");
		key("n", "nether_star");
		key("y", "glass");
		key("x", "ghast_tear");
		key("o", "ender_eye");
		key("r", "crying_obsidian");
		key("l", "glowstone");
		key("u", "nautilus_shell");
		key("t", "heart_of_the_sea");
		key("p", "stone_slab");
		key("k", "bookshelf");
		key("a", "apple");
		key("m", "gunpowder");
		key("d", "#sand");
		key("z", "bamboo");
		key("v", "slime_ball");
		key("j", "copper_ingot");
		key("1", "tripwire_hook");
		key("2", "stone_pressure_plate");
		key("3", "amethyst_shard");
		key("4", "brick");
		key("5", "clay_ball");
		key("6", "iron_nugget");
		key("7", "white_carpet");
		key("@", "hay_block");
		key("^", "oak_planks");
		key("%", "torch");
		key("8", "ender_pearl");
		key("9", "honeycomb");
		key("0", "ladder");
		key("&", "piston");
		// explicit tokens written as [item] / [#group]
	}

	private static String token(char ch) {
		String t = KEYS.get(String.valueOf(ch));
		if (t == null) {
			throw new IllegalStateException("unknown pattern key " + ch);
		}
		return t;
	}

	private static void shaped(int tier, String id, String name, String result, int count, String... rows) {
		RECIPES.add(new Recipe(id, name, result, count, tier, true, rows, null));
		ALL_ITEMS.add(result);
	}

	private static void shapeless(int tier, String id, String name, String result, int count, String... keys) {
		RECIPES.add(new Recipe(id, name, result, count, tier, false, keys, null));
		ALL_ITEMS.add(result);
	}

	// ------------------------------------------------------------------------------------------ recipes
	static {
		// ===== EASY =====
		shapeless(EASY, "oak_planks", "Oak Planks", "oak_planks", 4, "#oak_logs");
		shapeless(EASY, "bamboo_planks", "Bamboo Planks", "bamboo_planks", 2, "#bamboo_blocks");
		shaped(EASY, "stick", "Stick", "stick", 4, "P", "P");
		shaped(EASY, "crafting_table", "Crafting Table", "crafting_table", 1, "PP", "PP");
		shaped(EASY, "chest", "Chest", "chest", 1, "PPP", "P P", "PPP");
		shaped(EASY, "furnace", "Furnace", "furnace", 1, "FFF", "F F", "FFF");
		shaped(EASY, "torch", "Torch", "torch", 4, "c", "K");
		shaped(EASY, "ladder", "Ladder", "ladder", 3, "K K", "KKK", "K K");
		shaped(EASY, "bowl", "Bowl", "bowl", 4, "P P", " P ");
		shaped(EASY, "wooden_pickaxe", "Wooden Pickaxe", "wooden_pickaxe", 1, "PPP", " K ", " K ");
		shaped(EASY, "wooden_axe", "Wooden Axe", "wooden_axe", 1, "PP", "PK", " K");
		shaped(EASY, "wooden_shovel", "Wooden Shovel", "wooden_shovel", 1, "P", "K", "K");
		shaped(EASY, "wooden_hoe", "Wooden Hoe", "wooden_hoe", 1, "PP", " K", " K");
		shaped(EASY, "wooden_sword", "Wooden Sword", "wooden_sword", 1, "P", "P", "K");
		shaped(EASY, "stone_pickaxe", "Stone Pickaxe", "stone_pickaxe", 1, "FFF", " K ", " K ");
		shaped(EASY, "stone_axe", "Stone Axe", "stone_axe", 1, "FF", "FK", " K");
		shaped(EASY, "stone_sword", "Stone Sword", "stone_sword", 1, "F", "F", "K");
		shaped(EASY, "iron_pickaxe", "Iron Pickaxe", "iron_pickaxe", 1, "III", " K ", " K ");
		shaped(EASY, "iron_sword", "Iron Sword", "iron_sword", 1, "I", "I", "K");
		shaped(EASY, "diamond_pickaxe", "Diamond Pickaxe", "diamond_pickaxe", 1, "DDD", " K ", " K ");
		shaped(EASY, "diamond_sword", "Diamond Sword", "diamond_sword", 1, "D", "D", "K");
		shaped(EASY, "bucket", "Bucket", "bucket", 1, "I I", " I ");
		shaped(EASY, "shears", "Shears", "shears", 1, " I", "I ");
		shaped(EASY, "iron_helmet", "Iron Helmet", "iron_helmet", 1, "III", "I I");
		shaped(EASY, "iron_chestplate", "Iron Chestplate", "iron_chestplate", 1, "I I", "III", "III");
		shaped(EASY, "iron_leggings", "Iron Leggings", "iron_leggings", 1, "III", "I I", "I I");
		shaped(EASY, "iron_boots", "Iron Boots", "iron_boots", 1, "I I", "I I");
		shaped(EASY, "diamond_chestplate", "Diamond Chestplate", "diamond_chestplate", 1, "D D", "DDD", "DDD");
		shaped(EASY, "leather_helmet", "Leather Cap", "leather_helmet", 1, "VVV", "V V");
		shaped(EASY, "leather_boots", "Leather Boots", "leather_boots", 1, "V V", "V V");
		shaped(EASY, "bed", "Bed", "white_bed", 1, "WWW", "PPP");
		shaped(EASY, "oak_door", "Oak Door", "oak_door", 3, "^^", "^^", "^^");
		shaped(EASY, "oak_trapdoor", "Oak Trapdoor", "oak_trapdoor", 2, "^^^", "^^^");
		shaped(EASY, "oak_fence", "Oak Fence", "oak_fence", 3, "^K^", "^K^");
		shaped(EASY, "oak_fence_gate", "Oak Fence Gate", "oak_fence_gate", 1, "K^K", "K^K");
		shaped(EASY, "oak_stairs", "Oak Stairs", "oak_stairs", 4, "^  ", "^^ ", "^^^");
		shaped(EASY, "oak_slab", "Oak Slab", "oak_slab", 6, "^^^");
		shaped(EASY, "oak_pressure_plate", "Oak Pressure Plate", "oak_pressure_plate", 1, "^^");
		shapeless(EASY, "oak_button", "Oak Button", "oak_button", 1, "oak_planks");
		shaped(EASY, "oak_sign", "Oak Sign", "oak_sign", 3, "^^^", "^^^", " K ");
		shaped(EASY, "oak_boat", "Oak Boat", "oak_boat", 1, "^ ^", "^^^");

		// ===== MEDIUM =====
		shaped(MEDIUM, "piston", "Piston", "piston", 1, "PPP", "CIC", "CRC");
		shaped(MEDIUM, "sticky_piston", "Sticky Piston", "sticky_piston", 1, "v", "&");
		shaped(MEDIUM, "dispenser", "Dispenser", "dispenser", 1, "CCC", "CEC", "CRC");
		shaped(MEDIUM, "dropper", "Dropper", "dropper", 1, "CCC", "C C", "CRC");
		shaped(MEDIUM, "observer", "Observer", "observer", 1, "CCC", "RRQ", "CCC");
		shaped(MEDIUM, "hopper", "Hopper", "hopper", 1, "I I", "IHI", " I ");
		shaped(MEDIUM, "brewing_stand", "Brewing Stand", "brewing_stand", 1, " Z ", "FFF");
		shaped(MEDIUM, "enchanting_table", "Enchanting Table", "enchanting_table", 1, " B ", "DOD", "OOO");
		shaped(MEDIUM, "bookshelf", "Bookshelf", "bookshelf", 1, "PPP", "BBB", "PPP");
		shaped(MEDIUM, "anvil", "Anvil", "anvil", 1, "iii", " I ", "III");
		shaped(MEDIUM, "compass", "Compass", "compass", 1, " I ", "IRI", " I ");
		shaped(MEDIUM, "clock", "Clock", "clock", 1, " G ", "GRG", " G ");
		shaped(MEDIUM, "shield", "Shield", "shield", 1, "PIP", "PPP", " P ");
		shaped(MEDIUM, "crossbow", "Crossbow", "crossbow", 1, "KIK", "N1N", " K ");
		shaped(MEDIUM, "bow", "Bow", "bow", 1, " NK", "N K", " NK");
		shaped(MEDIUM, "arrow", "Arrow", "arrow", 4, "X", "K", "Y");
		shaped(MEDIUM, "fishing_rod", "Fishing Rod", "fishing_rod", 1, "  K", " KN", "K N");
		shaped(MEDIUM, "jukebox", "Jukebox", "jukebox", 1, "PPP", "PDP", "PPP");
		shaped(MEDIUM, "note_block", "Note Block", "note_block", 1, "PPP", "PRP", "PPP");
		shaped(MEDIUM, "cake", "Cake", "cake", 1, "MMM", "JeJ", "hhh");
		shaped(MEDIUM, "rail", "Rail", "rail", 16, "I I", "IKI", "I I");
		shaped(MEDIUM, "powered_rail", "Powered Rail", "powered_rail", 6, "G G", "GKG", "GRG");
		shaped(MEDIUM, "detector_rail", "Detector Rail", "detector_rail", 6, "I I", "I2I", "IRI");
		shaped(MEDIUM, "activator_rail", "Activator Rail", "activator_rail", 6, "IKI", "ITI", "IKI");
		shaped(MEDIUM, "paper", "Paper", "paper", 3, "UUU");
		shapeless(MEDIUM, "book", "Book", "book", 1, "paper", "paper", "paper", "leather");
		shaped(MEDIUM, "item_frame", "Item Frame", "item_frame", 1, "KKK", "KVK", "KKK");
		shaped(MEDIUM, "painting", "Painting", "painting", 1, "KKK", "KwK", "KKK");
		shaped(MEDIUM, "minecart", "Minecart", "minecart", 1, "I I", "III");
		shaped(MEDIUM, "barrel", "Barrel", "barrel", 1, "PsP", "P P", "PsP");
		shaped(MEDIUM, "loom", "Loom", "loom", 1, "NN", "PP");
		shaped(MEDIUM, "campfire", "Campfire", "campfire", 1, " K ", "KcK", "LLL");
		shaped(MEDIUM, "lantern", "Lantern", "lantern", 1, "666", "6%6", "666");
		shaped(MEDIUM, "iron_door", "Iron Door", "iron_door", 3, "II", "II", "II");
		shaped(MEDIUM, "iron_trapdoor", "Iron Trapdoor", "iron_trapdoor", 1, "II", "II");
		shapeless(MEDIUM, "flint_and_steel", "Flint and Steel", "flint_and_steel", 1, "iron_ingot", "flint");
		shaped(MEDIUM, "cauldron", "Cauldron", "cauldron", 1, "I I", "I I", "III");
		shaped(MEDIUM, "stone_bricks", "Stone Bricks", "stone_bricks", 4, "SS", "SS");

		// ===== HARD =====
		shaped(HARD, "beacon", "Beacon", "beacon", 1, "yyy", "yny", "OOO");
		shaped(HARD, "end_crystal", "End Crystal", "end_crystal", 1, "yyy", "yoy", "yxy");
		shaped(HARD, "respawn_anchor", "Respawn Anchor", "respawn_anchor", 1, "rrr", "lll", "rrr");
		shaped(HARD, "conduit", "Conduit", "conduit", 1, "uuu", "utu", "uuu");
		shaped(HARD, "daylight_detector", "Daylight Detector", "daylight_detector", 1, "yyy", "QQQ", "sss");
		shaped(HARD, "comparator", "Redstone Comparator", "comparator", 1, " T ", "TQT", "SSS");
		shaped(HARD, "repeater", "Redstone Repeater", "repeater", 1, "TRT", "SSS");
		shaped(HARD, "redstone_torch", "Redstone Torch", "redstone_torch", 1, "R", "K");
		shaped(HARD, "lectern", "Lectern", "lectern", 1, "sss", " k ", " s ");
		shaped(HARD, "cartography_table", "Cartography Table", "cartography_table", 1, "AA", "PP", "PP");
		shaped(HARD, "smithing_table", "Smithing Table", "smithing_table", 1, "II", "PP", "PP");
		shaped(HARD, "grindstone", "Grindstone", "grindstone", 1, "KpK", "P P");
		shaped(HARD, "stonecutter", "Stonecutter", "stonecutter", 1, " I ", "SSS");
		shaped(HARD, "blast_furnace", "Blast Furnace", "blast_furnace", 1, "III", "IfI", "qqq");
		shaped(HARD, "smoker", "Smoker", "smoker", 1, " L ", "LfL", " L ");
		shaped(HARD, "scaffolding", "Scaffolding", "scaffolding", 6, "zNz", "z z", "z z");
		shaped(HARD, "tnt", "TNT", "tnt", 1, "mdm", "dmd", "mdm");
		shapeless(HARD, "firework_rocket", "Firework Rocket", "firework_rocket", 3, "paper", "gunpowder");
		shaped(HARD, "golden_apple", "Golden Apple", "golden_apple", 1, "GGG", "GaG", "GGG");
		shaped(HARD, "fletching_table", "Fletching Table", "fletching_table", 1, "XX", "PP", "PP");
		shaped(HARD, "ender_chest", "Ender Chest", "ender_chest", 1, "OOO", "OoO", "OOO");
		shaped(HARD, "lightning_rod", "Lightning Rod", "lightning_rod", 1, "j", "j", "j");
		shaped(HARD, "spyglass", "Spyglass", "spyglass", 1, "3", "j", "j");
		shaped(HARD, "target", "Target", "target", 1, " R ", "R@R", " R ");
		shaped(HARD, "tripwire_hook", "Tripwire Hook", "tripwire_hook", 2, "I", "K", "P");
		shaped(HARD, "beehive", "Beehive", "beehive", 1, "PPP", "999", "PPP");
	}

	// ------------------------------------------------------------------------------------------ ingredients
	/** True if the item id satisfies the token (specific item or group). */
	public static boolean accepts(String token, String item) {
		if (item == null || item.isEmpty()) {
			return false;
		}
		if (token.startsWith("#")) {
			Group g = GROUPS.get(token);
			return g != null && g.items().contains(item);
		}
		return token.equals(item);
	}

	/** The display item for a token (first variant of a group, oak planks / white wool for looks). */
	public static String displayItem(String token) {
		if (token.startsWith("#")) {
			Group g = GROUPS.get(token);
			if (token.equals("#wool_same")) {
				return "white_wool";
			}
			return g.items().get(0);
		}
		return token;
	}

	public static String tokenName(String token) {
		if (token.startsWith("#")) {
			return GROUPS.get(token).name();
		}
		return pretty(token);
	}

	public static String pretty(String id) {
		StringBuilder sb = new StringBuilder();
		for (String p : id.split("_")) {
			if (!p.isEmpty()) {
				if (sb.length() > 0) {
					sb.append(' ');
				}
				sb.append(Character.toUpperCase(p.charAt(0))).append(p.substring(1));
			}
		}
		return sb.toString();
	}

	/** Distinct ingredient tokens of a recipe, in first-seen order. */
	public static List<String> ingredientTokens(Recipe r) {
		List<String> l = new ArrayList<>();
		for (String t : r.tokens()) {
			if (!l.contains(t)) {
				l.add(t);
			}
		}
		return l;
	}

	/** The canonical 3x3 grid (pattern in the top-left corner) using display items. */
	public static String[] canonical(Recipe r) {
		String[] g = new String[9];
		Arrays.fill(g, "");
		if (r.shaped) {
			for (int y = 0; y < r.rows.length; y++) {
				String row = r.rows[y];
				for (int x = 0; x < row.length(); x++) {
					if (row.charAt(x) != ' ') {
						g[y * 3 + x] = displayItem(token(row.charAt(x)));
					}
				}
			}
		} else {
			for (int i = 0; i < r.rows.length; i++) {
				g[i] = displayItem(r.rows[i]);
			}
		}
		return g;
	}

	/** Pattern tokens laid out in a 3x3 grid at top-left ("" for empty). */
	public static String[] patternTokens(Recipe r) {
		String[] g = new String[9];
		Arrays.fill(g, "");
		if (r.shaped) {
			for (int y = 0; y < r.rows.length; y++) {
				for (int x = 0; x < r.rows[y].length(); x++) {
					if (r.rows[y].charAt(x) != ' ') {
						g[y * 3 + x] = token(r.rows[y].charAt(x));
					}
				}
			}
		} else {
			for (int i = 0; i < r.rows.length; i++) {
				g[i] = r.rows[i];
			}
		}
		return g;
	}

	private static String norm(String s) {
		return s == null ? "" : s;
	}

	// ------------------------------------------------------------------------------------------ matching
	/** Does the grid craft this recipe (vanilla rules)? */
	public static boolean matches(Recipe r, String[] grid) {
		return r.shaped ? matchesShaped(r, grid, false) || matchesShaped(r, grid, true) : matchesShapeless(r, grid);
	}

	public static boolean matchesShaped(Recipe r, String[] grid, boolean mirror) {
		if (!r.shaped) {
			return false;
		}
		int w = r.width(), h = r.height();
		for (int oy = 0; oy + h <= 3; oy++) {
			for (int ox = 0; ox + w <= 3; ox++) {
				if (matchesAt(r, grid, mirror, ox, oy, w, h)) {
					return true;
				}
			}
		}
		return false;
	}

	private static boolean matchesAt(Recipe r, String[] grid, boolean mirror, int ox, int oy, int w, int h) {
		Map<String, String> sameSeen = new LinkedHashMap<>();
		for (int y = 0; y < 3; y++) {
			for (int x = 0; x < 3; x++) {
				String cell = norm(grid[y * 3 + x]);
				int px = x - ox, py = y - oy;
				String tok = "";
				if (px >= 0 && px < w && py >= 0 && py < h) {
					String row = r.rows[py];
					int idx = mirror ? row.length() - 1 - px : px;
					if (idx >= 0 && idx < row.length() && row.charAt(idx) != ' ') {
						tok = token(row.charAt(idx));
					}
				}
				if (tok.isEmpty()) {
					if (!cell.isEmpty()) {
						return false;
					}
					continue;
				}
				if (!accepts(tok, cell)) {
					return false;
				}
				if (tok.startsWith("#") && GROUPS.get(tok).same()) {
					String prev = sameSeen.putIfAbsent(tok, cell);
					if (prev != null && !prev.equals(cell)) {
						return false;
					}
				}
			}
		}
		return true;
	}

	public static boolean matchesShapeless(Recipe r, String[] grid) {
		if (r.shaped) {
			return false;
		}
		List<String> items = new ArrayList<>();
		for (String s : grid) {
			if (!norm(s).isEmpty()) {
				items.add(s);
			}
		}
		if (items.size() != r.rows.length) {
			return false;
		}
		boolean[] used = new boolean[items.size()];
		return assign(r.rows, 0, items, used);
	}

	private static boolean assign(String[] need, int i, List<String> items, boolean[] used) {
		if (i == need.length) {
			return true;
		}
		for (int j = 0; j < items.size(); j++) {
			if (!used[j] && accepts(need[i], items.get(j))) {
				used[j] = true;
				if (assign(need, i + 1, items, used)) {
					return true;
				}
				used[j] = false;
			}
		}
		return false;
	}

	/** Every recipe the grid crafts (normally 0 or 1). */
	public static List<Recipe> matching(String[] grid) {
		List<Recipe> l = new ArrayList<>();
		for (Recipe r : RECIPES) {
			if (matches(r, grid)) {
				l.add(r);
			}
		}
		return l;
	}

	public static boolean isEmpty(String[] grid) {
		for (String s : grid) {
			if (!norm(s).isEmpty()) {
				return false;
			}
		}
		return true;
	}
}
