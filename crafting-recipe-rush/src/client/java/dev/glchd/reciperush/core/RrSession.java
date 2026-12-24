package dev.glchd.reciperush.core;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

/**
 * Pure-Java game session for Crafting Recipe Rush.
 *
 * Modes: 60s Speedrun (craft as many as you can), Endless Streak (3 lives, 15 s per recipe),
 * Hardcore (Endless rules, Hard recipes only) and Online 1v1 Race (shared seed, first to 10 or most in 90 s).
 *
 * The recipe order is generated lazily from the seed: recipe n is derived from (seed, n), so two players with the
 * same seed always see the same recipes in the same order, whatever they skipped.
 */
public final class RrSession {
	public enum Mode {
		SPEEDRUN("60s Speedrun"), ENDLESS("Endless Streak"), HARDCORE("Hardcore"), ONLINE("Online 1v1 Race");
		public final String label;
		Mode(String label) {
			this.label = label;
		}
	}

	public static final long SPEEDRUN_MS = 60_000;
	public static final long ONLINE_MS = 90_000;
	public static final long PER_RECIPE_MS = 15_000;
	public static final int LIVES = 3;
	public static final int RACE_TARGET = 10;
	public static final int PALETTE_MAX = 9;

	public final Mode mode;
	public final long seed;
	/** Difficulty filter: -1 all, else a RecipeBook tier. */
	public final int difficulty;
	public final boolean distractors;

	public final String[] grid = new String[9];
	public int index;
	public RecipeBook.Recipe current;
	public List<String> palette = new ArrayList<>();
	public int selected;

	public int solved;
	public int streak;
	public int bestStreak;
	public int skipped;
	public int missed;
	public int lives = LIVES;
	public boolean over;
	public long startMs;
	public long recipeStartMs;
	public long endMs;
	/** Set for one read after a solve (UI flash). */
	public boolean justSolved;

	public RrSession(Mode mode, long seed, int difficulty, boolean distractors, long now) {
		this.mode = mode;
		this.seed = seed;
		this.difficulty = mode == Mode.HARDCORE ? RecipeBook.HARD : mode == Mode.ONLINE ? -1 : difficulty;
		this.distractors = distractors;
		this.startMs = now;
		Arrays.fill(grid, "");
		loadRecipe(0, now);
	}

	// ------------------------------------------------------------------ recipe sequence
	public List<RecipeBook.Recipe> pool() {
		if (difficulty < 0) {
			return RecipeBook.all();
		}
		return RecipeBook.tier(difficulty);
	}

	/** Deterministic recipe for position n of this seed. */
	public RecipeBook.Recipe recipeAt(int n) {
		List<RecipeBook.Recipe> pool = pool();
		Random r = new Random(mix(seed ^ (0x9E3779B97F4A7C15L * (n + 1))));
		int pick = r.nextInt(pool.size());
		if (n > 0) {
			RecipeBook.Recipe prev = recipeAtNoRepeat(n - 1);
			// avoid immediate repeats
			for (int guard = 0; guard < 8 && pool.size() > 1 && pool.get(pick).id.equals(prev.id); guard++) {
				pick = r.nextInt(pool.size());
			}
		}
		return pool.get(pick);
	}

	private RecipeBook.Recipe recipeAtNoRepeat(int n) {
		// iterative variant used only for the previous recipe to keep recursion shallow
		RecipeBook.Recipe prev = null;
		for (int i = 0; i <= n; i++) {
			List<RecipeBook.Recipe> pool = pool();
			Random r = new Random(mix(seed ^ (0x9E3779B97F4A7C15L * (i + 1))));
			int pick = r.nextInt(pool.size());
			if (prev != null) {
				for (int guard = 0; guard < 8 && pool.size() > 1 && pool.get(pick).id.equals(prev.id); guard++) {
					pick = r.nextInt(pool.size());
				}
			}
			prev = pool.get(pick);
		}
		return prev;
	}

	static long mix(long z) {
		z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
		z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
		return z ^ (z >>> 31);
	}

	private void loadRecipe(int n, long now) {
		index = n;
		current = recipeAt(n);
		palette = buildPalette(current, seed, n, distractors);
		selected = 0;
		Arrays.fill(grid, "");
		recipeStartMs = now;
	}

	/**
	 * Ingredient palette: every distinct ingredient of the recipe (one concrete item per token; for "same colour"
	 * groups one random colour), plus distractors for Medium/Hard recipes, shuffled, at most 9.
	 */
	public static List<String> buildPalette(RecipeBook.Recipe r, long seed, int n, boolean distractors) {
		Random rng = new Random(mix(seed * 31 + n * 7919L + 17));
		Set<String> items = new LinkedHashSet<>();
		for (String tok : RecipeBook.ingredientTokens(r)) {
			if (tok.startsWith("#")) {
				RecipeBook.Group g = RecipeBook.GROUPS.get(tok);
				if (g.same() || tok.equals("#wool")) {
					items.add(g.items().get(rng.nextInt(g.items().size())));
				} else {
					items.add(RecipeBook.displayItem(tok));
				}
			} else {
				items.add(tok);
			}
		}
		List<String> need = new ArrayList<>(items);
		List<String> out = new ArrayList<>(need);
		if (distractors && r.tier > RecipeBook.EASY) {
			List<String> cand = new ArrayList<>();
			for (String it : RecipeBook.ALL_ITEMS) {
				if (!items.contains(it) && !isIngredientOf(r, it)) {
					cand.add(it);
				}
			}
			Collections.sort(cand);
			Collections.shuffle(cand, rng);
			int want = Math.min(PALETTE_MAX - out.size(), r.tier == RecipeBook.HARD ? 3 : 2);
			for (int i = 0; i < want && i < cand.size(); i++) {
				out.add(cand.get(i));
			}
		}
		Collections.shuffle(out, rng);
		return out;
	}

	private static boolean isIngredientOf(RecipeBook.Recipe r, String item) {
		for (String tok : r.tokens()) {
			if (RecipeBook.accepts(tok, item)) {
				return true;
			}
		}
		return false;
	}

	// ------------------------------------------------------------------ grid actions
	public void select(int i) {
		if (i >= 0 && i < palette.size()) {
			selected = i;
		}
	}

	public String selectedItem() {
		return palette.isEmpty() ? "" : palette.get(Math.min(selected, palette.size() - 1));
	}

	/** Places the selected palette item into a slot. Returns true if the grid changed. */
	public boolean place(int slot) {
		if (over || slot < 0 || slot > 8 || palette.isEmpty()) {
			return false;
		}
		String it = selectedItem();
		if (it.equals(grid[slot])) {
			return false;
		}
		grid[slot] = it;
		return true;
	}

	public boolean clearSlot(int slot) {
		if (over || slot < 0 || slot > 8 || grid[slot] == null || grid[slot].isEmpty()) {
			return false;
		}
		grid[slot] = "";
		return true;
	}

	public void clearGrid() {
		Arrays.fill(grid, "");
	}

	public boolean solvedNow() {
		return !over && RecipeBook.matches(current, grid);
	}

	/** Call after every grid change: if the grid crafts the target, scores it and advances. */
	public boolean checkSolved(long now) {
		justSolved = false;
		if (!solvedNow()) {
			return false;
		}
		solved++;
		streak++;
		bestStreak = Math.max(bestStreak, streak);
		justSolved = true;
		if (mode == Mode.ONLINE && solved >= RACE_TARGET) {
			finish(now);
		} else {
			loadRecipe(index + 1, now);
		}
		return true;
	}

	/** Tab: Speedrun / Online just move on; Endless / Hardcore cost a life. */
	public void skip(long now) {
		if (over) {
			return;
		}
		skipped++;
		streak = 0;
		if (mode == Mode.ENDLESS || mode == Mode.HARDCORE) {
			lives--;
			missed++;
			if (lives <= 0) {
				finish(now);
				return;
			}
		}
		loadRecipe(index + 1, now);
	}

	/** Advances timers; returns true when something happened (timeout / game over). */
	public boolean tick(long now) {
		if (over) {
			return false;
		}
		if (mode == Mode.SPEEDRUN && now - startMs >= SPEEDRUN_MS) {
			finish(startMs + SPEEDRUN_MS);
			return true;
		}
		if (mode == Mode.ONLINE && now - startMs >= ONLINE_MS) {
			finish(startMs + ONLINE_MS);
			return true;
		}
		if ((mode == Mode.ENDLESS || mode == Mode.HARDCORE) && now - recipeStartMs >= PER_RECIPE_MS) {
			lives--;
			missed++;
			streak = 0;
			if (lives <= 0) {
				finish(recipeStartMs + PER_RECIPE_MS);
			} else {
				loadRecipe(index + 1, now);
			}
			return true;
		}
		return false;
	}

	public void finish(long now) {
		if (!over) {
			over = true;
			endMs = now;
		}
	}

	public long remainingMs(long now) {
		if (mode == Mode.SPEEDRUN) {
			return Math.max(0, SPEEDRUN_MS - (Math.min(now, over ? endMs : now) - startMs));
		}
		if (mode == Mode.ONLINE) {
			return Math.max(0, ONLINE_MS - (Math.min(now, over ? endMs : now) - startMs));
		}
		return Math.max(0, PER_RECIPE_MS - (now - recipeStartMs));
	}

	/** Milliseconds from the start until I reached the race target (or -1). */
	public long finishElapsed() {
		return over && mode == Mode.ONLINE && solved >= RACE_TARGET ? endMs - startMs : -1;
	}

	public int score() {
		return mode == Mode.ENDLESS || mode == Mode.HARDCORE ? bestStreak : solved;
	}
}
