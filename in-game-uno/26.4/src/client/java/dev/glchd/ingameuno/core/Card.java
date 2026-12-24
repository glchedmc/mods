package dev.glchd.ingameuno.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/** Immutable Uno card. */
public final class Card {
	public enum Color {
		RED("Red", 0xFFE03C31), YELLOW("Yellow", 0xFFF2C12E), GREEN("Green", 0xFF3FA34D), BLUE("Blue", 0xFF2E6FD8), WILD("Wild", 0xFF1C1C24);

		public final String label;
		public final int argb;

		Color(String label, int argb) {
			this.label = label;
			this.argb = argb;
		}

		public boolean isWild() {
			return this == WILD;
		}

		public static final Color[] PLAY = {RED, YELLOW, GREEN, BLUE};
	}

	public enum Kind { NUMBER, SKIP, REVERSE, DRAW_TWO, WILD, WILD_DRAW_FOUR }

	public final Color color;
	public final Kind kind;
	/** 0..9 for number cards, -1 otherwise. */
	public final int number;

	public Card(Color color, Kind kind, int number) {
		this.color = color;
		this.kind = kind;
		this.number = number;
	}

	public static Card num(Color c, int n) {
		return new Card(c, Kind.NUMBER, n);
	}

	public static Card action(Color c, Kind k) {
		return new Card(c, k, -1);
	}

	public boolean isWild() {
		return kind == Kind.WILD || kind == Kind.WILD_DRAW_FOUR;
	}

	public boolean isDrawCard() {
		return kind == Kind.DRAW_TWO || kind == Kind.WILD_DRAW_FOUR;
	}

	public int drawAmount() {
		return kind == Kind.DRAW_TWO ? 2 : kind == Kind.WILD_DRAW_FOUR ? 4 : 0;
	}

	/** Short symbol used on the card face / corners. */
	public String symbol() {
		return switch (kind) {
			case NUMBER -> String.valueOf(number);
			case SKIP -> "S";
			case REVERSE -> "R";
			case DRAW_TWO -> "+2";
			case WILD -> "W";
			case WILD_DRAW_FOUR -> "+4";
		};
	}

	public String name() {
		if (isWild()) {
			return kind == Kind.WILD ? "Wild" : "Wild +4";
		}
		String k = switch (kind) {
			case NUMBER -> String.valueOf(number);
			case SKIP -> "Skip";
			case REVERSE -> "Reverse";
			default -> "+2";
		};
		return color.label + " " + k;
	}

	/** Official 108-card deck. */
	public static List<Card> fullDeck() {
		List<Card> d = new ArrayList<>();
		for (Color c : Color.PLAY) {
			d.add(num(c, 0));
			for (int n = 1; n <= 9; n++) {
				d.add(num(c, n));
				d.add(num(c, n));
			}
			for (Kind k : new Kind[]{Kind.SKIP, Kind.REVERSE, Kind.DRAW_TWO}) {
				d.add(action(c, k));
				d.add(action(c, k));
			}
		}
		for (int i = 0; i < 4; i++) {
			d.add(new Card(Color.WILD, Kind.WILD, -1));
			d.add(new Card(Color.WILD, Kind.WILD_DRAW_FOUR, -1));
		}
		return d;
	}

	public static List<Card> shuffledDeck(Random rng) {
		List<Card> d = fullDeck();
		Collections.shuffle(d, rng);
		return d;
	}

	@Override
	public boolean equals(Object o) {
		return o instanceof Card c && c.color == color && c.kind == kind && c.number == number;
	}

	@Override
	public int hashCode() {
		return color.ordinal() * 100 + kind.ordinal() * 10 + number;
	}

	@Override
	public String toString() {
		return name();
	}
}
