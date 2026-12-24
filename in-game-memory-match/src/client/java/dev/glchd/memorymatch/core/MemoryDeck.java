package dev.glchd.memorymatch.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/**
 * Card faces and deterministic deck building. A face id is "m:<MOB>" for a 3D mob or "i:<item>" for a vanilla item.
 * Both online players build the deck from the same seed, board size and theme, so they see the exact same shuffle.
 */
public final class MemoryDeck {
	public enum BoardSize {
		EASY("Easy", 4, 4), NORMAL("Normal", 6, 4), HARD("Hard", 6, 6);

		public final String label;
		public final int cols;
		public final int rows;

		BoardSize(String label, int cols, int rows) {
			this.label = label;
			this.cols = cols;
			this.rows = rows;
		}

		public int cards() {
			return cols * rows;
		}

		public int pairs() {
			return cols * rows / 2;
		}

		public String dims() {
			return cols + "x" + rows;
		}

		public BoardSize next() {
			return values()[(ordinal() + 1) % values().length];
		}

		public static BoardSize from(String s, BoardSize def) {
			if (s != null) {
				for (BoardSize b : values()) {
					if (b.name().equalsIgnoreCase(s) || b.dims().equalsIgnoreCase(s)) {
						return b;
					}
				}
			}
			return def;
		}
	}

	public enum Theme {
		MOBS("3D Mobs"), ITEMS("Items"), MIXED("Mixed");

		public final String label;

		Theme(String label) {
			this.label = label;
		}

		public Theme next() {
			return values()[(ordinal() + 1) % values().length];
		}

		public static Theme from(String s, Theme def) {
			if (s != null) {
				for (Theme t : values()) {
					if (t.name().equalsIgnoreCase(s)) {
						return t;
					}
				}
			}
			return def;
		}
	}

	/** 18 iconic vanilla mobs (rendered as real 3D models). */
	public static final String[] MOBS = {
		"CREEPER", "ZOMBIE", "SKELETON", "SPIDER", "ENDERMAN", "BLAZE", "GHAST", "PIGLIN", "SLIME",
		"WITCH", "VILLAGER", "IRON_GOLEM", "WOLF", "CAT", "FOX", "AXOLOTL", "BEE", "WARDEN"
	};

	/** 18 iconic vanilla items (rendered as real item icons). */
	public static final String[] ITEMS = {
		"diamond", "nether_star", "golden_apple", "elytra", "trident", "enchanted_book", "totem_of_undying", "ender_pearl",
		"emerald", "netherite_ingot", "diamond_sword", "bow", "cake", "beacon", "dragon_egg", "heart_of_the_sea", "spyglass", "tnt"
	};

	private MemoryDeck() {
	}

	public static boolean isMob(String face) {
		return face != null && face.startsWith("m:");
	}

	public static String key(String face) {
		return face == null || face.length() < 2 ? "" : face.substring(2);
	}

	public static String label(String face) {
		String k = key(face);
		if (k.isEmpty()) {
			return "?";
		}
		StringBuilder sb = new StringBuilder();
		for (String part : k.toLowerCase(java.util.Locale.ROOT).split("_")) {
			if (part.isEmpty()) {
				continue;
			}
			if (sb.length() > 0) {
				sb.append(' ');
			}
			sb.append(Character.toUpperCase(part.charAt(0))).append(part.substring(1));
		}
		return sb.toString();
	}

	/** All faces available for a theme. Mixed uses 9 mobs + 9 items (picked by the seed). */
	public static List<String> pool(Theme theme, long seed) {
		List<String> out = new ArrayList<>();
		switch (theme) {
			case MOBS -> {
				for (String m : MOBS) {
					out.add("m:" + m);
				}
			}
			case ITEMS -> {
				for (String i : ITEMS) {
					out.add("i:" + i);
				}
			}
			default -> {
				List<String> mobs = new ArrayList<>();
				for (String m : MOBS) {
					mobs.add("m:" + m);
				}
				List<String> items = new ArrayList<>();
				for (String i : ITEMS) {
					items.add("i:" + i);
				}
				Collections.shuffle(mobs, new Random(seed * 31 + 7));
				Collections.shuffle(items, new Random(seed * 17 + 3));
				for (int k = 0; k < 9; k++) {
					out.add(mobs.get(k));
					out.add(items.get(k));
				}
			}
		}
		return out;
	}

	/** Builds the shuffled deck: pairs()*2 cards, each chosen face exactly twice. Deterministic for (size, theme, seed). */
	public static String[] build(BoardSize size, Theme theme, long seed) {
		List<String> pool = pool(theme, seed);
		Collections.shuffle(pool, new Random(seed ^ 0x5DEECE66DL));
		List<String> deck = new ArrayList<>();
		for (int k = 0; k < size.pairs(); k++) {
			deck.add(pool.get(k));
			deck.add(pool.get(k));
		}
		Collections.shuffle(deck, new Random(seed));
		return deck.toArray(new String[0]);
	}

	/** How many distinct faces and how many of each, for validation. */
	public static boolean validDeck(String[] deck, BoardSize size) {
		if (deck == null || deck.length != size.cards()) {
			return false;
		}
		java.util.Map<String, Integer> c = new java.util.HashMap<>();
		for (String f : deck) {
			c.merge(f, 1, Integer::sum);
		}
		if (c.size() != size.pairs()) {
			return false;
		}
		for (int v : c.values()) {
			if (v != 2) {
				return false;
			}
		}
		return true;
	}
}
