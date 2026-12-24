package dev.glchd.ingamewordle.core;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.Set;

/** Bundled 5-letter English solution words, valid guesses, and Minecraft words. Pure Java. */
public final class WordLists {
	public static final LocalDate DAILY_EPOCH = LocalDate.of(2026, 1, 1);
	private static final String BASE = "/assets/ingamewordle/words/";

	private final List<String> solutions;
	private final List<String> minecraftWords;
	private final Set<String> validGuesses;
	private final Set<String> minecraftSet;

	private WordLists(List<String> solutions, List<String> minecraftWords, Set<String> validGuesses) {
		this.solutions = Collections.unmodifiableList(solutions);
		this.minecraftWords = Collections.unmodifiableList(minecraftWords);
		this.validGuesses = Collections.unmodifiableSet(validGuesses);
		this.minecraftSet = Collections.unmodifiableSet(new HashSet<>(minecraftWords));
	}

	public static WordLists loadFromClasspath() throws IOException {
		List<String> sols = readList(BASE + "solutions.txt");
		List<String> mc = readList(BASE + "minecraft.txt");
		List<String> valid = readList(BASE + "valid_guesses.txt");
		Set<String> validSet = new HashSet<>(valid.size() + sols.size() + mc.size());
		validSet.addAll(valid);
		validSet.addAll(sols);
		validSet.addAll(mc);
		if (sols.isEmpty() || mc.isEmpty() || validSet.isEmpty()) {
			throw new IOException("Word lists are empty");
		}
		return new WordLists(sols, mc, validSet);
	}

	private static List<String> readList(String resourcePath) throws IOException {
		InputStream in = WordLists.class.getResourceAsStream(resourcePath);
		if (in == null) {
			throw new IOException("Missing resource: " + resourcePath);
		}
		List<String> out = new ArrayList<>();
		Set<String> seen = new HashSet<>();
		try (BufferedReader br = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
			String line;
			while ((line = br.readLine()) != null) {
				String w = line.trim().toUpperCase(Locale.ROOT);
				if (isStrictFiveLetters(w) && seen.add(w)) {
					out.add(w);
				}
			}
		}
		return out;
	}

	public static boolean isStrictFiveLetters(String w) {
		if (w == null || w.length() != 5) return false;
		for (int i = 0; i < 5; i++) {
			char c = w.charAt(i);
			if (c < 'A' || c > 'Z') return false;
		}
		return true;
	}

	public List<String> solutions() {
		return solutions;
	}

	public List<String> minecraftWords() {
		return minecraftWords;
	}

	public Set<String> validGuesses() {
		return validGuesses;
	}

	public boolean isValidGuess(String word, WordleMode mode) {
		if (word == null) return false;
		String u = word.toUpperCase(Locale.ROOT);
		if (!isStrictFiveLetters(u)) return false;
		return validGuesses.contains(u) || (mode == WordleMode.MINECRAFT && minecraftSet.contains(u));
	}

	/** 1-based Daily puzzle number from DAILY_EPOCH. */
	public int dailyNumber(LocalDate date) {
		return (int) ChronoUnit.DAYS.between(DAILY_EPOCH, date) + 1;
	}

	/** Deterministic daily word for a given calendar date (non-alphabetical stride permutation). */
	public String dailyWord(LocalDate date) {
		int n = solutions.size();
		long day = ChronoUnit.DAYS.between(DAILY_EPOCH, date);
		// Coprime stride (797 is prime; check gcd with n just in case, fallback to hash if needed)
		int stride = 797;
		while (gcd(stride, n) != 1) {
			stride++;
		}
		int idx = Math.floorMod(day * stride + 313L, n);
		return solutions.get(idx);
	}

	private static int gcd(int a, int b) {
		while (b != 0) {
			int t = a % b;
			a = b;
			b = t;
		}
		return Math.abs(a);
	}

	public String randomWord(WordleMode mode, Random rng, String exclude) {
		List<String> pool = mode == WordleMode.MINECRAFT ? minecraftWords : solutions;
		if (pool.size() == 1) return pool.get(0);
		for (int i = 0; i < 8; i++) {
			String pick = pool.get(rng.nextInt(pool.size()));
			if (!pick.equals(exclude)) return pick;
		}
		return pool.get(rng.nextInt(pool.size()));
	}
}
