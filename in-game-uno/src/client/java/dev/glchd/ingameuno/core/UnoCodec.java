package dev.glchd.ingameuno.core;

import dev.glchd.ingameuno.core.Card.Color;
import dev.glchd.ingameuno.core.Card.Kind;
import java.util.ArrayList;
import java.util.List;

/**
 * Compact card codes for online Uno: colour letter (R Y G B W) + value (0-9, S skip, V reverse, D draw two,
 * W wild, F wild draw four). Hands are sent as concatenated codes, e.g. "R5YSBDWF".
 */
public final class UnoCodec {
	private UnoCodec() {
	}

	public static String code(Card c) {
		char col = switch (c.color) {
			case RED -> 'R';
			case YELLOW -> 'Y';
			case GREEN -> 'G';
			case BLUE -> 'B';
			case WILD -> 'W';
		};
		String v = switch (c.kind) {
			case NUMBER -> String.valueOf(c.number);
			case SKIP -> "S";
			case REVERSE -> "V";
			case DRAW_TWO -> "D";
			case WILD -> "W";
			case WILD_DRAW_FOUR -> "F";
		};
		return "" + col + v;
	}

	public static Card parse(String s) {
		if (s == null || s.length() != 2) {
			return null;
		}
		Color col = switch (s.charAt(0)) {
			case 'R' -> Color.RED;
			case 'Y' -> Color.YELLOW;
			case 'G' -> Color.GREEN;
			case 'B' -> Color.BLUE;
			case 'W' -> Color.WILD;
			default -> null;
		};
		if (col == null) {
			return null;
		}
		char v = s.charAt(1);
		if (v >= '0' && v <= '9') {
			return col == Color.WILD ? null : new Card(col, Kind.NUMBER, v - '0');
		}
		return switch (v) {
			case 'S' -> col == Color.WILD ? null : Card.action(col, Kind.SKIP);
			case 'V' -> col == Color.WILD ? null : Card.action(col, Kind.REVERSE);
			case 'D' -> col == Color.WILD ? null : Card.action(col, Kind.DRAW_TWO);
			case 'W' -> new Card(Color.WILD, Kind.WILD, -1);
			case 'F' -> new Card(Color.WILD, Kind.WILD_DRAW_FOUR, -1);
			default -> null;
		};
	}

	public static String hand(List<Card> cards) {
		if (cards.isEmpty()) {
			return "-";
		}
		StringBuilder sb = new StringBuilder();
		for (Card c : cards) {
			sb.append(code(c));
		}
		return sb.toString();
	}

	public static List<Card> parseHand(String s) {
		List<Card> out = new ArrayList<>();
		if (s == null) {
			return null;
		}
		if (s.equals("-") || s.isEmpty()) {
			return out;
		}
		if (s.length() % 2 != 0) {
			return null;
		}
		for (int i = 0; i < s.length(); i += 2) {
			Card c = parse(s.substring(i, i + 2));
			if (c == null) {
				return null;
			}
			out.add(c);
		}
		return out;
	}

	public static String colorCode(Color c) {
		return switch (c) {
			case RED -> "R";
			case YELLOW -> "Y";
			case GREEN -> "G";
			case BLUE -> "B";
			case WILD -> "W";
		};
	}

	public static Color parseColor(String s) {
		if (s == null || s.length() != 1) {
			return null;
		}
		return switch (s.charAt(0)) {
			case 'R' -> Color.RED;
			case 'Y' -> Color.YELLOW;
			case 'G' -> Color.GREEN;
			case 'B' -> Color.BLUE;
			default -> null;
		};
	}

	public static String kindCode(Kind k) {
		if (k == null) return "-";
		return switch (k) {
			case NUMBER -> "N";
			case SKIP -> "S";
			case REVERSE -> "V";
			case DRAW_TWO -> "D";
			case WILD -> "W";
			case WILD_DRAW_FOUR -> "F";
		};
	}

	public static Kind parseKind(String s) {
		if (s == null) return null;
		return switch (s) {
			case "N" -> Kind.NUMBER;
			case "S" -> Kind.SKIP;
			case "V" -> Kind.REVERSE;
			case "D" -> Kind.DRAW_TWO;
			case "W" -> Kind.WILD;
			case "F" -> Kind.WILD_DRAW_FOUR;
			default -> null;
		};
	}

	public static char phaseCode(UnoGame.Phase p) {
		return switch (p) {
			case PLAY -> 'P';
			case DRAWN -> 'D';
			case CHOOSE_COLOR -> 'C';
			case OVER -> 'O';
		};
	}

	public static UnoGame.Phase parsePhase(String s) {
		return switch (s) {
			case "D" -> UnoGame.Phase.DRAWN;
			case "C" -> UnoGame.Phase.CHOOSE_COLOR;
			case "O" -> UnoGame.Phase.OVER;
			default -> UnoGame.Phase.PLAY;
		};
	}
}
