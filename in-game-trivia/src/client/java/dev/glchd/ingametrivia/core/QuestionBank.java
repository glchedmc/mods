package dev.glchd.ingametrivia.core;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** The verified question bank, loaded from assets/ingametrivia/questions/questions.txt (plain Java, unit-tested). */
public final class QuestionBank {
	public enum Category {
		MOBS("Mobs", 0xFFE0524D),
		CRAFTING("Crafting & Items", 0xFF4FA3E3),
		BIOMES("Biomes & Structures", 0xFF5DBB63),
		REDSTONE("Redstone & Mechanics", 0xFFE3403A),
		NETHER_END("Nether & End", 0xFFA465E0);

		public final String label;
		public final int color;
		Category(String label, int color) { this.label = label; this.color = color; }

		public static Category parse(String s) {
			for (Category c : values()) if (c.name().equalsIgnoreCase(s)) return c;
			return null;
		}
	}

	public enum Difficulty {
		EASY("Easy"), MEDIUM("Medium"), HARD("Hard");
		public final String label;
		Difficulty(String label) { this.label = label; }
		public static Difficulty parse(String s) {
			for (Difficulty d : values()) if (d.name().equalsIgnoreCase(s)) return d;
			return null;
		}
	}

	/** One multiple-choice question; options[0] is always the correct answer in the bank (the game shuffles them). */
	public record Question(String id, Category category, Difficulty difficulty, String text, List<String> options, String fact) {
		public String correct() { return options.get(0); }
	}

	public static final String RESOURCE = "/assets/ingametrivia/questions/questions.txt";
	private static QuestionBank cached;

	private final List<Question> all;

	public QuestionBank(List<Question> all) {
		this.all = List.copyOf(all);
	}

	public List<Question> all() { return all; }
	public int size() { return all.size(); }

	public static synchronized QuestionBank get() {
		if (cached == null) {
			try {
				cached = loadFromClasspath();
			} catch (Exception e) {
				throw new RuntimeException("Could not load trivia questions", e);
			}
		}
		return cached;
	}

	public static QuestionBank loadFromClasspath() throws Exception {
		try (InputStream in = QuestionBank.class.getResourceAsStream(RESOURCE)) {
			if (in == null) throw new IllegalStateException("missing " + RESOURCE);
			return parse(new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8)).lines().toList());
		}
	}

	/** Parses bank lines; malformed lines are skipped here and reported by {@link #problems}. */
	public static QuestionBank parse(List<String> lines) {
		List<Question> out = new ArrayList<>();
		int n = 0;
		for (String raw : lines) {
			String line = raw.strip();
			if (line.isEmpty() || line.startsWith("#")) continue;
			String[] p = line.split("\\|", -1);
			if (p.length != 8) continue;
			Category c = Category.parse(p[0].strip());
			Difficulty d = Difficulty.parse(p[1].strip());
			if (c == null || d == null) continue;
			n++;
			List<String> opts = List.of(p[3].strip(), p[4].strip(), p[5].strip(), p[6].strip());
			out.add(new Question(String.format("q%03d", n), c, d, p[2].strip(), opts, p[7].strip()));
		}
		return new QuestionBank(out);
	}

	/** Every problem found in the raw lines and parsed questions (empty list = bank is valid). */
	public static List<String> problems(List<String> lines) {
		List<String> bad = new ArrayList<>();
		int lineNo = 0;
		java.util.Set<String> texts = new java.util.HashSet<>();
		for (String raw : lines) {
			lineNo++;
			String line = raw.strip();
			if (line.isEmpty() || line.startsWith("#")) continue;
			String[] p = line.split("\\|", -1);
			if (p.length != 8) { bad.add("line " + lineNo + ": expected 8 fields, got " + p.length); continue; }
			if (Category.parse(p[0].strip()) == null) bad.add("line " + lineNo + ": bad category " + p[0]);
			if (Difficulty.parse(p[1].strip()) == null) bad.add("line " + lineNo + ": bad difficulty " + p[1]);
			for (int i = 2; i < 8; i++) if (p[i].strip().isEmpty()) bad.add("line " + lineNo + ": empty field " + i);
			java.util.Set<String> opts = new java.util.HashSet<>();
			for (int i = 3; i < 7; i++) if (!opts.add(p[i].strip().toLowerCase(java.util.Locale.ROOT))) bad.add("line " + lineNo + ": duplicate option " + p[i]);
			if (!texts.add(p[2].strip().toLowerCase(java.util.Locale.ROOT))) bad.add("line " + lineNo + ": duplicate question");
		}
		QuestionBank b = parse(lines);
		java.util.Set<String> ids = new java.util.HashSet<>();
		for (Question q : b.all) if (!ids.add(q.id())) bad.add("duplicate id " + q.id());
		return bad;
	}

	/**
	 * Questions allowed by the settings: categoryMask bit c enables category c; difficulty 0 = mixed, 1..3 = Easy..Hard.
	 * If a difficulty filter leaves fewer than {@code min} questions, the filter is relaxed to mixed.
	 */
	public List<Question> filtered(int categoryMask, int difficulty, int min) {
		List<Question> out = new ArrayList<>();
		for (Question q : all) {
			if ((categoryMask & (1 << q.category().ordinal())) == 0) continue;
			if (difficulty > 0 && q.difficulty().ordinal() != difficulty - 1) continue;
			out.add(q);
		}
		if (out.size() < min && difficulty > 0) return filtered(categoryMask, 0, min);
		if (out.isEmpty()) return new ArrayList<>(all);
		return out;
	}

	public static final int ALL_CATEGORIES = (1 << Category.values().length) - 1;

	/** Deterministic pick of {@code count} question indexes into {@code pool} order from a seed (same on every client). */
	public static List<Question> pick(List<Question> pool, long seed, int count) {
		List<Question> copy = new ArrayList<>(pool);
		Collections.shuffle(copy, new java.util.Random(seed));
		if (count <= 0 || count >= copy.size()) return copy;
		return new ArrayList<>(copy.subList(0, count));
	}
}
