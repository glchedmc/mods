package dev.glchd.ingamewordle.core;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Exact Wordle duplicate-letter evaluation, Hard Mode validator, keyboard coloring & emoji sharing. */
public final class WordleEngine {
	private WordleEngine() {}

	/**
	 * Exact Wordle duplicate-letter rules:
	 * 1) Match greens (CORRECT) first and decrement target letter counts.
	 * 2) For remaining positions, mark yellow (PRESENT) only while target count > 0, else ABSENT.
	 */
	public static TileState[] evaluate(String targetRaw, String guessRaw) {
		String target = targetRaw.toUpperCase(Locale.ROOT);
		String guess = guessRaw.toUpperCase(Locale.ROOT);
		if (target.length() != 5 || guess.length() != 5) {
			throw new IllegalArgumentException("Target and guess must be 5 letters");
		}
		TileState[] result = new TileState[5];
		int[] remaining = new int[26];
		for (int i = 0; i < 5; i++) {
			if (guess.charAt(i) == target.charAt(i)) {
				result[i] = TileState.CORRECT;
			} else {
				remaining[target.charAt(i) - 'A']++;
			}
		}
		for (int i = 0; i < 5; i++) {
			if (result[i] == TileState.CORRECT) continue;
			int idx = guess.charAt(i) - 'A';
			if (idx >= 0 && idx < 26 && remaining[idx] > 0) {
				result[i] = TileState.PRESENT;
				remaining[idx]--;
			} else {
				result[i] = TileState.ABSENT;
			}
		}
		return result;
	}

	/**
	 * Hard Mode validation:
	 * - Every revealed green letter at position i must be at position i in guess.
	 * - Every letter's count in guess must be >= the highest (green + yellow) count revealed for that letter in any prior guess.
	 * Returns null if valid, or a human-readable violation reason.
	 */
	public static String validateHardMode(List<String> prevGuesses, List<TileState[]> prevStates, String guessRaw) {
		String guess = guessRaw.toUpperCase(Locale.ROOT);
		char[] requiredPos = new char[5];
		int[] minCount = new int[26];

		for (int r = 0; r < prevGuesses.size(); r++) {
			String pg = prevGuesses.get(r).toUpperCase(Locale.ROOT);
			TileState[] ps = prevStates.get(r);
			int[] rowMin = new int[26];
			for (int i = 0; i < 5; i++) {
				char ch = pg.charAt(i);
				if (ps[i] == TileState.CORRECT) {
					requiredPos[i] = ch;
					rowMin[ch - 'A']++;
				} else if (ps[i] == TileState.PRESENT) {
					rowMin[ch - 'A']++;
				}
			}
			for (int k = 0; k < 26; k++) {
				if (rowMin[k] > minCount[k]) {
					minCount[k] = rowMin[k];
				}
			}
		}

		for (int i = 0; i < 5; i++) {
			if (requiredPos[i] != 0 && guess.charAt(i) != requiredPos[i]) {
				return ordinal(i + 1) + " letter must be " + requiredPos[i];
			}
		}

		int[] guessCount = new int[26];
		for (int i = 0; i < 5; i++) {
			char ch = guess.charAt(i);
			if (ch >= 'A' && ch <= 'Z') {
				guessCount[ch - 'A']++;
			}
		}
		for (int k = 0; k < 26; k++) {
			if (minCount[k] > 0 && guessCount[k] < minCount[k]) {
				char ch = (char) ('A' + k);
				if (minCount[k] == 1) {
					return "Guess must contain " + ch;
				}
				return "Guess must contain at least " + minCount[k] + " " + ch + "'s";
			}
		}
		return null;
	}

	private static String ordinal(int n) {
		return switch (n) {
			case 1 -> "1st";
			case 2 -> "2nd";
			case 3 -> "3rd";
			default -> n + "th";
		};
	}

	public static Map<Character, TileState> keyboardStates(List<String> guesses, List<TileState[]> states) {
		Map<Character, TileState> map = new HashMap<>();
		for (int r = 0; r < guesses.size(); r++) {
			String g = guesses.get(r).toUpperCase(Locale.ROOT);
			TileState[] s = states.get(r);
			for (int i = 0; i < 5; i++) {
				char ch = g.charAt(i);
				map.put(ch, TileState.stronger(map.get(ch), s[i]));
			}
		}
		return map;
	}

	public static String formatShareText(
		WordleMode mode,
		LocalDate date,
		int dailyNumber,
		List<TileState[]> states,
		boolean won,
		boolean hardMode,
		boolean highContrast
	) {
		StringBuilder sb = new StringBuilder();
		sb.append("In-Game Wordle ");
		if (mode == WordleMode.DAILY) {
			sb.append("#").append(dailyNumber);
			if (date != null) {
				sb.append(" (").append(date).append(")");
			}
		} else {
			sb.append("(").append(mode.label).append(")");
		}
		sb.append(" ").append(won ? states.size() : "X").append("/6");
		if (hardMode) {
			sb.append("*");
		}
		String green = highContrast ? "🟧" : "🟩";  // 🟧 or 🟩
		String yellow = highContrast ? "🟦" : "🟨"; // 🟦 or 🟨
		String gray = "⬛";                                          // ⬛
		for (TileState[] row : states) {
			sb.append('\n');
			for (TileState t : row) {
				if (t == TileState.CORRECT) sb.append(green);
				else if (t == TileState.PRESENT) sb.append(yellow);
				else sb.append(gray);
			}
		}
		return sb.toString();
	}
}
