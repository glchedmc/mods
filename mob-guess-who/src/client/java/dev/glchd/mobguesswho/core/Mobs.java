package dev.glchd.mobguesswho.core;

import java.util.ArrayList;
import java.util.List;

/**
 * The 24 Guess Who mobs, their trait answers and the trait questions. Pure Java (no Minecraft classes) so the
 * self-test can run it without launching the game. Trait answers follow vanilla Minecraft behaviour.
 */
public final class Mobs {
	public enum Trait {
		HOSTILE("Hostile", "Is it hostile?", "Behaviour"),
		PASSIVE("Passive", "Is it passive?", "Behaviour"),
		NEUTRAL("Neutral", "Is it neutral?", "Behaviour"),
		OVERWORLD("Overworld", "Does it live in the Overworld?", "Home"),
		NETHER("Nether", "Does it live in the Nether?", "Home"),
		END_DARK("End / Deep Dark", "Is it from the End or the Deep Dark?", "Home"),
		UNDEAD("Undead", "Is it undead?", "Body"),
		FLIES("Flies", "Can it fly?", "Body"),
		LEGS4("4+ Legs", "Does it have 4 or more legs?", "Body"),
		AQUATIC("Aquatic", "Does it live in or swim in water?", "Body"),
		BOSS("Boss / Mini-Boss", "Is it a boss or mini-boss (Ghast, Warden, Ravager)?", "Abilities"),
		TAMEABLE("Tameable", "Can it be tamed?", "Abilities"),
		BURNS("Burns in Sun", "Does it burn in sunlight?", "Abilities"),
		RANGED("Ranged Attack", "Does it have a ranged attack?", "Abilities"),
		DROPS_FOOD("Drops Food", "Does it drop food?", "Abilities"),
		GREEN("Green", "Is it mostly green?", "Colors"),
		DARK("Dark Colors", "Is it mostly dark colored?", "Colors"),
		BRIGHT("Bright Colors", "Is it mostly bright colored?", "Colors");

		public final String label;
		public final String question;
		public final String category;

		Trait(String label, String question, String category) {
			this.label = label;
			this.question = question;
			this.category = category;
		}

		public int bit() {
			return 1 << ordinal();
		}

		public static Trait byId(String id) {
			try {
				int i = Integer.parseInt(id);
				return i >= 0 && i < values().length ? values()[i] : null;
			} catch (NumberFormatException e) {
				return null;
			}
		}
	}

	public enum Mob {
		CREEPER("Creeper", "HOSTILE OVERWORLD LEGS4 GREEN"),
		ZOMBIE("Zombie", "HOSTILE OVERWORLD UNDEAD BURNS DROPS_FOOD DARK"),
		SKELETON("Skeleton", "HOSTILE OVERWORLD UNDEAD BURNS RANGED BRIGHT"),
		SPIDER("Spider", "HOSTILE NEUTRAL OVERWORLD LEGS4 DARK"),
		ENDERMAN("Enderman", "NEUTRAL OVERWORLD NETHER END_DARK DARK"),
		BLAZE("Blaze", "HOSTILE NETHER FLIES RANGED BRIGHT"),
		GHAST("Ghast", "HOSTILE NETHER FLIES RANGED BOSS BRIGHT"),
		PIGLIN("Piglin", "NEUTRAL NETHER RANGED BRIGHT"),
		SLIME("Slime", "HOSTILE OVERWORLD GREEN"),
		WITCH("Witch", "HOSTILE OVERWORLD RANGED DARK"),
		VILLAGER("Villager", "PASSIVE OVERWORLD"),
		IRON_GOLEM("Iron Golem", "NEUTRAL OVERWORLD"),
		SNOW_GOLEM("Snow Golem", "PASSIVE OVERWORLD RANGED BRIGHT"),
		WOLF("Wolf", "NEUTRAL OVERWORLD LEGS4 TAMEABLE"),
		CAT("Cat", "PASSIVE OVERWORLD LEGS4 TAMEABLE"),
		FOX("Fox", "PASSIVE OVERWORLD LEGS4 BRIGHT"),
		AXOLOTL("Axolotl", "PASSIVE OVERWORLD AQUATIC BRIGHT"),
		BEE("Bee", "NEUTRAL OVERWORLD FLIES BRIGHT"),
		ALLAY("Allay", "PASSIVE OVERWORLD FLIES BRIGHT"),
		WARDEN("Warden", "HOSTILE END_DARK BOSS RANGED DARK"),
		RAVAGER("Ravager", "HOSTILE OVERWORLD LEGS4 BOSS DARK"),
		COW("Cow", "PASSIVE OVERWORLD LEGS4 DROPS_FOOD DARK"),
		SHEEP("Sheep", "PASSIVE OVERWORLD LEGS4 DROPS_FOOD BRIGHT"),
		PIG("Pig", "PASSIVE OVERWORLD LEGS4 DROPS_FOOD");

		public final String label;
		public final int traits;

		Mob(String label, String traits) {
			this.label = label;
			int t = 0;
			for (String s : traits.split(" ")) {
				t |= Trait.valueOf(s).bit();
			}
			this.traits = t;
		}

		/** Vanilla entity id path (minecraft:<id>). */
		public String id() {
			return name().toLowerCase(java.util.Locale.ROOT);
		}

		public boolean has(Trait t) {
			return (traits & t.bit()) != 0;
		}

		public static Mob byId(String id) {
			if (id == null) {
				return null;
			}
			for (Mob m : values()) {
				if (m.id().equals(id.toLowerCase(java.util.Locale.ROOT)) || String.valueOf(m.ordinal()).equals(id)) {
					return m;
				}
			}
			return null;
		}
	}

	public static final int COUNT = Mob.values().length;
	public static final int ALL = (1 << COUNT) - 1;

	private Mobs() {
	}

	public static int bit(Mob m) {
		return 1 << m.ordinal();
	}

	public static int count(int mask) {
		return Integer.bitCount(mask);
	}

	/** Applies an answer to a candidate mask: keeps mobs whose trait matches the answer. */
	public static int eliminate(int candidates, Trait t, boolean yes) {
		int r = 0;
		for (Mob m : Mob.values()) {
			if ((candidates & bit(m)) != 0 && m.has(t) == yes) {
				r |= bit(m);
			}
		}
		return r;
	}

	/** How many candidates answer "yes" to the trait. */
	public static int yesCount(int candidates, Trait t) {
		int n = 0;
		for (Mob m : Mob.values()) {
			if ((candidates & bit(m)) != 0 && m.has(t)) {
				n++;
			}
		}
		return n;
	}

	/** True if the question splits the candidates (both a yes and a no exist). */
	public static boolean useful(int candidates, Trait t) {
		int y = yesCount(candidates, t);
		return y > 0 && y < count(candidates);
	}

	public static List<Mob> list(int mask) {
		List<Mob> l = new ArrayList<>();
		for (Mob m : Mob.values()) {
			if ((mask & bit(m)) != 0) {
				l.add(m);
			}
		}
		return l;
	}

	public static Mob first(int mask) {
		for (Mob m : Mob.values()) {
			if ((mask & bit(m)) != 0) {
				return m;
			}
		}
		return null;
	}

	/** Traits that tell the two mobs apart. */
	public static List<Trait> differences(Mob a, Mob b) {
		List<Trait> l = new ArrayList<>();
		for (Trait t : Trait.values()) {
			if (a.has(t) != b.has(t)) {
				l.add(t);
			}
		}
		return l;
	}
}
