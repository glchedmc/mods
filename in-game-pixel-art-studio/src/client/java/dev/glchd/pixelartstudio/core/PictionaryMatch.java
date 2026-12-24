package dev.glchd.pixelartstudio.core;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.Set;

/**
 * Online Pictionary rules and state (pure Java). 4 rounds on a 16x16 canvas; the host draws first and roles swap each
 * round. Secret prompts are picked from a shared seed so both sides agree without sending the word in a way the
 * guesser would see in chat. The drawing is streamed as compact delta-encoded stroke ops.
 */
public final class PictionaryMatch {
	public static final int ROUNDS = 4;
	public static final int ROUND_SECONDS = 80;
	public static final int SIZE = 16;
	public static final int MAX_GUESS_POINTS = 100;
	public static final int MIN_GUESS_POINTS = 20;
	public static final int DRAWER_BONUS = 40;

	public static final String[] PROMPTS = {
		"Creeper", "Diamond Pickaxe", "Nether Portal", "Enderman", "Beacon", "Axolotl", "Elytra", "Iron Golem",
		"Diamond Sword", "Zombie", "Skeleton", "Spider", "Slime", "Ghast", "Blaze", "Wither",
		"Ender Dragon", "Villager", "Snow Golem", "Pig", "Cow", "Sheep", "Chicken", "Wolf",
		"Cat", "Horse", "Bee", "Turtle", "Dolphin", "Squid", "Panda", "Fox",
		"Llama", "Parrot", "Bat", "Witch", "Pillager", "Ravager", "Warden", "Allay",
		"Camel", "Sniffer", "Frog", "Goat", "Strider", "End Crystal", "Dragon Egg", "Ender Pearl",
		"Eye of Ender", "Golden Apple", "Cake", "Cookie", "Torch", "Chest", "Crafting Table", "Furnace",
		"TNT", "Bed", "Boat", "Minecart", "Compass", "Clock", "Bow", "Arrow",
		"Shield", "Trident", "Totem of Undying", "Saddle", "Bucket", "Oak Tree", "Mushroom", "Cactus",
		"Pumpkin", "Sunflower", "Castle", "Igloo", "Nether Star", "Shulker", "Phantom", "Heart"
	};

	public enum Guess { CORRECT, CLOSE, WRONG }

	public final String opponent;
	public final String gameId;
	public final long seed;
	public final boolean host;
	public int round = 0;               // 0..ROUNDS-1
	public long roundStart;
	public boolean roundOver;
	public boolean roundGuessed;
	public int myScore;
	public int oppScore;
	public boolean oppLeft;
	public boolean recorded;
	public final int[] canvas = new int[SIZE * SIZE];
	public final List<String> guessLog = new ArrayList<>();
	private final Set<Integer> used = new HashSet<>();
	private int appliedSeq = -1;
	public int revision;

	public PictionaryMatch(String opponent, String gameId, long seed, boolean host, long now) {
		this.opponent = opponent;
		this.gameId = gameId;
		this.seed = seed;
		this.host = host;
		java.util.Arrays.fill(canvas, BlockPalette.EMPTY);
		startRound(0, now);
	}

	public static long parseSeed(String s) {
		try {
			return Long.parseLong(s);
		} catch (NumberFormatException e) {
			return s == null ? 0 : s.hashCode();
		}
	}

	private void startRound(int r, long now) {
		round = r;
		roundStart = now;
		roundOver = false;
		roundGuessed = false;
		appliedSeq = -1;
		guessLog.clear();
		java.util.Arrays.fill(canvas, BlockPalette.EMPTY);
		promptFor(r);
		revision++;
	}

	/** Deterministic prompt for a round: shuffled by the seed, never repeated within a match. */
	public String promptFor(int r) {
		List<Integer> order = new ArrayList<>();
		for (int i = 0; i < PROMPTS.length; i++) order.add(i);
		java.util.Collections.shuffle(order, new Random(seed));
		return PROMPTS[order.get(Math.floorMod(r, PROMPTS.length))];
	}

	public String prompt() {
		return promptFor(round);
	}

	/** True when I am the drawer this round (host draws rounds 0 and 2). */
	public boolean iDraw() {
		return (round % 2 == 0) == host;
	}

	public boolean finished() {
		return round >= ROUNDS;
	}

	public long remainingMs(long now) {
		return Math.max(0, ROUND_SECONDS * 1000L - (now - roundStart));
	}

	public int roundNumber() {
		return Math.min(ROUNDS, round + 1);
	}

	/** Points for a correct guess: 100 at the start, down to 20 at the buzzer. */
	public static int guessPoints(long elapsedMs) {
		long total = ROUND_SECONDS * 1000L;
		long e = Math.max(0, Math.min(total, elapsedMs));
		return (int) Math.round(MAX_GUESS_POINTS - (MAX_GUESS_POINTS - MIN_GUESS_POINTS) * (e / (double) total));
	}

	public static String normalize(String s) {
		if (s == null) return "";
		String t = s.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9 ]", " ").replaceAll("\s+", " ").strip();
		if (t.startsWith("a ")) t = t.substring(2);
		if (t.startsWith("an ")) t = t.substring(3);
		if (t.startsWith("the ")) t = t.substring(4);
		return t.replace(" ", "");
	}

	public static int levenshtein(String a, String b) {
		int[] prev = new int[b.length() + 1];
		for (int j = 0; j <= b.length(); j++) prev[j] = j;
		for (int i = 1; i <= a.length(); i++) {
			int[] cur = new int[b.length() + 1];
			cur[0] = i;
			for (int j = 1; j <= b.length(); j++) {
				int cost = a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1;
				cur[j] = Math.min(Math.min(cur[j - 1] + 1, prev[j] + 1), prev[j - 1] + cost);
			}
			prev = cur;
		}
		return prev[b.length()];
	}

	public static Guess checkGuess(String guess, String prompt) {
		String g = normalize(guess), p = normalize(prompt);
		if (g.isEmpty()) return Guess.WRONG;
		if (g.equals(p)) return Guess.CORRECT;
		// plural tolerance
		if (g.equals(p + "s") || (g.endsWith("s") && g.substring(0, g.length() - 1).equals(p))) return Guess.CORRECT;
		int tol = p.length() >= 8 ? 2 : p.length() >= 5 ? 1 : 0;
		if (tol > 0 && levenshtein(g, p) <= tol) return Guess.CLOSE;
		if (p.length() >= 4 && g.length() >= 3 && (p.contains(g) || g.contains(p)) && g.length() * 2 >= p.length()) return Guess.CLOSE;
		return Guess.WRONG;
	}

	/**
	 * Guesser submits a guess. Returns the verdict. On CORRECT the round ends and points are awarded
	 * (guesser gets time-based points, drawer gets a bonus).
	 */
	public Guess submitGuess(String guess, long now) {
		if (roundOver || finished() || iDraw()) return Guess.WRONG;
		Guess v = checkGuess(guess, prompt());
		if (v == Guess.CORRECT) {
			int pts = guessPoints(now - roundStart);
			myScore += pts;
			oppScore += DRAWER_BONUS;
			roundOver = true;
			roundGuessed = true;
			guessLog.add("You guessed it! +" + pts);
		} else {
			guessLog.add(guess.strip() + (v == Guess.CLOSE ? "  (close!)" : ""));
		}
		while (guessLog.size() > 8) guessLog.remove(0);
		revision++;
		return v;
	}

	/** Drawer side: the guesser reported a correct guess with its points. */
	public void opponentGuessed(int pts) {
		if (roundOver || finished() || !iDraw()) return;
		oppScore += Math.max(0, Math.min(MAX_GUESS_POINTS, pts));
		myScore += DRAWER_BONUS;
		roundOver = true;
		roundGuessed = true;
		guessLog.add(opponent + " guessed it!");
		revision++;
	}

	public void opponentGuessLog(String text) {
		if (!iDraw() || roundOver) return;
		guessLog.add(opponent + ": " + text);
		while (guessLog.size() > 8) guessLog.remove(0);
		revision++;
	}

	/** Timer ran out. */
	public boolean tick(long now) {
		if (!roundOver && !finished() && remainingMs(now) <= 0) {
			roundOver = true;
			revision++;
			return true;
		}
		return false;
	}

	/** Moves to the next round (after the reveal). Returns false when the match is over. */
	public boolean nextRound(long now) {
		if (finished()) return false;
		if (round + 1 >= ROUNDS) {
			round = ROUNDS;
			revision++;
			return false;
		}
		startRound(round + 1, now);
		return true;
	}

	/** 1 win, -1 loss, 0 draw. */
	public int result() {
		return Integer.compare(myScore, oppScore);
	}

	// ------------------------------------------------------------------ stroke codec
	/*
	 * Ops (comma separated), each applied to the 16x16 canvas:
	 *   P<c><x><y>        pencil dot (starts a stroke)
	 *   L<c><x><y>        line from the previous point to (x,y)
	 *   E<x><y>           erase dot
	 *   F<x><y>           erase line from previous point
	 *   B<c><x><y>        bucket fill
	 *   C                 clear
	 *   M<n><data>        snapshot chunk n (0..) of the canvas, 64 cells per chunk as palette chars
	 *   U / R             undo / redo marker (followed by snapshot chunks)
	 * c, x, y are single base-36 digits.
	 */
	public static char b36(int v) {
		return Character.forDigit(v, 36);
	}

	public static String dot(int color, int x, int y, boolean erase) {
		return erase ? "E" + b36(x) + b36(y) : "P" + b36(color) + b36(x) + b36(y);
	}

	public static String lineTo(int color, int x, int y, boolean erase) {
		return erase ? "F" + b36(x) + b36(y) : "L" + b36(color) + b36(x) + b36(y);
	}

	public static String bucket(int color, int x, int y) {
		return "B" + b36(color) + b36(x) + b36(y);
	}

	public static final int CHUNK = 64;

	public static List<String> snapshot(int[] canvas) {
		List<String> out = new ArrayList<>();
		String enc = PixelCanvas.encode(canvas);
		for (int n = 0; n * CHUNK < enc.length(); n++) {
			out.add("M" + n + enc.substring(n * CHUNK, Math.min(enc.length(), (n + 1) * CHUNK)));
		}
		return out;
	}

	private static int d36(char c) {
		int v = Character.digit(c, 36);
		return v;
	}

	private int lastX = -1, lastY = -1, lastColor = 0;
	private boolean lastErase;

	/** Applies a comma-separated op string to the canvas. Returns the number of ops applied; bad ops are skipped. */
	public int applyOps(String ops) {
		if (ops == null || ops.isEmpty()) return 0;
		int applied = 0;
		PixelCanvas c = view();
		for (String op : ops.split(",")) {
			if (op.isEmpty()) continue;
			try {
				char k = op.charAt(0);
				switch (k) {
					case 'P', 'L' -> {
						if (op.length() != 4) continue;
						int col = d36(op.charAt(1)), x = d36(op.charAt(2)), y = d36(op.charAt(3));
						if (!BlockPalette.valid(col) || !c.inside(x, y)) continue;
						if (k == 'L' && lastX >= 0) c.line(lastX, lastY, x, y, col, false); else c.plot(x, y, col, false);
						lastX = x; lastY = y; lastColor = col; lastErase = false;
					}
					case 'E', 'F' -> {
						if (op.length() != 3) continue;
						int x = d36(op.charAt(1)), y = d36(op.charAt(2));
						if (!c.inside(x, y)) continue;
						if (k == 'F' && lastX >= 0) c.line(lastX, lastY, x, y, BlockPalette.EMPTY, false); else c.plot(x, y, BlockPalette.EMPTY, false);
						lastX = x; lastY = y; lastErase = true;
					}
					case 'B' -> {
						if (op.length() != 4) continue;
						int col = d36(op.charAt(1)), x = d36(op.charAt(2)), y = d36(op.charAt(3));
						if (!BlockPalette.valid(col) || !c.inside(x, y)) continue;
						c.fill(x, y, col, false);
						lastX = -1;
					}
					case 'C' -> {
						c.clear();
						lastX = -1;
					}
					case 'M' -> {
						if (op.length() < 2) continue;
						int n = d36(op.charAt(1));
						String data = op.substring(2);
						if (n < 0 || n * CHUNK + data.length() > canvas.length) continue;
						int[] part = PixelCanvas.decode(data, 1) == null && data.isEmpty() ? null : decodePart(data);
						if (part == null) continue;
						System.arraycopy(part, 0, canvas, n * CHUNK, part.length);
						c = view();
						lastX = -1;
					}
					case 'U', 'R' -> lastX = -1;
					default -> {
						continue;
					}
				}
				applied++;
			} catch (RuntimeException ignored) {
			}
		}
		System.arraycopy(c.pixels(), 0, canvas, 0, canvas.length);
		revision++;
		return applied;
	}

	private static int[] decodePart(String data) {
		int[] a = new int[data.length()];
		for (int i = 0; i < a.length; i++) {
			char ch = data.charAt(i);
			if (ch == '.') a[i] = BlockPalette.EMPTY;
			else if (ch >= 'a' && ch < 'a' + BlockPalette.SIZE) a[i] = ch - 'a';
			else return null;
		}
		return a;
	}

	private PixelCanvas view() {
		PixelCanvas c = new PixelCanvas(SIZE);
		c.setPixels(canvas);
		return c;
	}

	public int[] applyAndGet(String ops) { applyOps(ops); return canvas; }

	public int appliedSeq() { return appliedSeq; }
	public void setAppliedSeq(int s) { appliedSeq = s; }

	/** Encodes a guess for transport: letters/digits kept, spaces become '_'. */
	public static String encodeGuess(String g) {
		String t = g.strip().replaceAll("[^A-Za-z0-9 ]", "").replace(' ', '_');
		return t.length() > 32 ? t.substring(0, 32) : t;
	}

	public static String decodeGuess(String g) {
		return g == null ? "" : g.replace('_', ' ');
	}
}
