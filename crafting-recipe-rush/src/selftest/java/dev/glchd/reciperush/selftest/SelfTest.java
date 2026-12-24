package dev.glchd.reciperush.selftest;

import dev.glchd.reciperush.core.GameProtocol;
import dev.glchd.reciperush.core.RecipeBook;
import dev.glchd.reciperush.core.RrConfig;
import dev.glchd.reciperush.core.RrRace;
import dev.glchd.reciperush.core.RrSession;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public final class SelfTest {
	private static int passed, failed, recipeChecks;

	private static void check(String name, boolean cond) {
		if (cond) passed++;
		else {
			failed++;
			System.out.println("FAIL: " + name);
		}
	}

	private static void rc(String name, boolean cond) {
		recipeChecks++;
		check(name, cond);
	}

	private static String[] shift(String[] g, int dx, int dy) {
		String[] o = new String[9];
		Arrays.fill(o, "");
		for (int y = 0; y < 3; y++) {
			for (int x = 0; x < 3; x++) {
				int sx = x - dx, sy = y - dy;
				if (sx >= 0 && sx < 3 && sy >= 0 && sy < 3) o[y * 3 + x] = g[sy * 3 + sx];
			}
		}
		return o;
	}

	private static String[] mirror(String[] g) {
		String[] o = new String[9];
		for (int y = 0; y < 3; y++) for (int x = 0; x < 3; x++) o[y * 3 + x] = g[y * 3 + (2 - x)];
		return o;
	}

	private static int[] bounds(String[] g) {
		int minX = 3, minY = 3, maxX = -1, maxY = -1;
		for (int i = 0; i < 9; i++) {
			if (g[i] != null && !g[i].isEmpty()) {
				minX = Math.min(minX, i % 3); maxX = Math.max(maxX, i % 3);
				minY = Math.min(minY, i / 3); maxY = Math.max(maxY, i / 3);
			}
		}
		return new int[] {minX, minY, maxX, maxY};
	}

	private static String[] solve(RrSession s) {
		String[] c = RecipeBook.canonical(s.current);
		// use palette variants where possible
		return c;
	}

	public static void main(String[] args) throws Exception {
		// ---------------- recipe book
		List<RecipeBook.Recipe> all = RecipeBook.all();
		check("105 recipes", all.size() == 105);
		check("41 Easy", RecipeBook.tier(0).size() == 41);
		check("38 Medium", RecipeBook.tier(1).size() == 38);
		check("26 Hard", RecipeBook.tier(2).size() == 26);
		Set<String> ids = new HashSet<>();
		for (RecipeBook.Recipe r : all) ids.add(r.id);
		check("unique recipe ids", ids.size() == all.size());
		check("263 verified item ids", RecipeBook.ALL_ITEMS.size() == 263);

		for (RecipeBook.Recipe r : all) {
			String[] c = RecipeBook.canonical(r);
			rc(r.id + " canonical", RecipeBook.matches(r, c));
			if (r.shaped) {
				int[] b = bounds(c);
				int maxDx = 3 - (b[2] - b[0] + 1) - b[0];
				int maxDy = 3 - (b[3] - b[1] + 1) - b[1];
				for (int dy = 0; dy <= Math.max(0, maxDy); dy++) {
					for (int dx = 0; dx <= Math.max(0, maxDx); dx++) {
						rc(r.id + " shifted " + dx + "," + dy, RecipeBook.matches(r, shift(c, dx, dy)));
					}
				}
				String[] m = mirror(c);
				rc(r.id + " mirrored", RecipeBook.matches(r, m));
				int[] bm = bounds(m);
				int mdx = 2 - bm[2], mdy = 3 - (bm[3] - bm[1] + 1) - bm[1];
				if (mdx > 0 || mdy > 0) {
					rc(r.id + " mirrored+shifted", RecipeBook.matches(r, shift(m, Math.max(0, mdx), Math.max(0, mdy))));
				}
			} else {
				// shapeless: reversed order
				String[] rev = new String[9];
				Arrays.fill(rev, "");
				int n = 0;
				for (String s : c) if (s != null && !s.isEmpty()) n++;
				for (int i = 0; i < n; i++) rev[8 - i] = c[i];
				rc(r.id + " shapeless rearranged", RecipeBook.matches(r, rev));
			}
			// negatives
			String[] empty = new String[9];
			Arrays.fill(empty, "");
			rc(r.id + " empty grid no match", !RecipeBook.matches(r, empty));
			String[] extra = c.clone();
			boolean placed = false;
			for (int i = 8; i >= 0 && !placed; i--) {
				if (extra[i] == null || extra[i].isEmpty()) {
					extra[i] = "bedrock";
					placed = true;
				}
			}
			if (placed) rc(r.id + " extra item no match", !RecipeBook.matches(r, extra));
			String[] missing = c.clone();
			for (int i = 0; i < 9; i++) {
				if (missing[i] != null && !missing[i].isEmpty()) { missing[i] = ""; break; }
			}
			rc(r.id + " missing item no match", !RecipeBook.matches(r, missing));
			String[] wrong = c.clone();
			for (int i = 0; i < 9; i++) {
				if (wrong[i] != null && !wrong[i].isEmpty()) { wrong[i] = "bedrock"; break; }
			}
			rc(r.id + " wrong item no match", !RecipeBook.matches(r, wrong));
		}
		// every canonical grid crafts its own recipe (or an equivalent one)
		for (RecipeBook.Recipe r : all) {
			List<RecipeBook.Recipe> m = RecipeBook.matching(RecipeBook.canonical(r));
			rc(r.id + " matching() finds it", m.contains(r));
		}

		// material variants: any planks for a crafting table, mixed planks allowed
		RecipeBook.Recipe ct = RecipeBook.byId("crafting_table");
		rc("crafting table with spruce planks", RecipeBook.matches(ct, new String[] {"spruce_planks", "birch_planks", "", "cherry_planks", "oak_planks", "", "", "", ""}));
		RecipeBook.Recipe stick = RecipeBook.byId("stick");
		rc("sticks shifted to right column", RecipeBook.matches(stick, new String[] {"", "", "oak_planks", "", "", "oak_planks", "", "", ""}));
		RecipeBook.Recipe stairs = RecipeBook.byId("oak_stairs");
		rc("oak stairs mirrored", RecipeBook.matches(stairs, new String[] {"", "", "oak_planks", "", "oak_planks", "oak_planks", "oak_planks", "oak_planks", "oak_planks"}));

		// ---------------- sessions
		long t0 = 1_000_000;
		RrSession sp = new RrSession(RrSession.Mode.SPEEDRUN, 42, -1, true, t0);
		check("speedrun starts with 60s", sp.remainingMs(t0) == 60_000);
		check("speedrun palette has ingredients", !sp.palette.isEmpty() && sp.palette.size() <= 9);
		for (int k = 0; k < 5; k++) {
			String[] c = RecipeBook.canonical(sp.current);
			sp.clearGrid();
			System.arraycopy(c, 0, sp.grid, 0, 9);
			check("speedrun solve " + k, sp.checkSolved(t0 + 1000));
		}
		check("speedrun score 5", sp.solved == 5 && sp.streak == 5);
		sp.skip(t0 + 2000);
		check("speedrun skip no life loss", sp.lives == 3 && sp.skipped == 1 && sp.streak == 0);
		check("wrong grid not solved", !sp.checkSolved(t0 + 2000));
		sp.tick(t0 + 59_999);
		check("speedrun not over before 60s", !sp.over);
		sp.tick(t0 + 60_000);
		check("speedrun over at 60s", sp.over && sp.remainingMs(t0 + 70_000) == 0);

		RrSession en = new RrSession(RrSession.Mode.ENDLESS, 7, -1, true, t0);
		check("endless 15s per recipe", en.remainingMs(t0) == 15_000 && en.lives == 3);
		en.tick(t0 + 15_000);
		check("endless timeout loses a life", en.lives == 2 && en.missed == 1 && en.index == 1);
		en.skip(t0 + 16_000);
		check("endless skip loses a life", en.lives == 1);
		en.tick(t0 + 40_000);
		check("endless game over at 0 lives", en.over && en.lives == 0);
		RrSession en2 = new RrSession(RrSession.Mode.ENDLESS, 9, 0, true, t0);
		for (int k = 0; k < 4; k++) {
			check("easy filter", en2.current.tier == 0);
			System.arraycopy(RecipeBook.canonical(en2.current), 0, en2.grid, 0, 9);
			en2.checkSolved(t0 + 100);
		}
		check("endless streak 4", en2.bestStreak == 4 && !en2.over);

		RrSession hc = new RrSession(RrSession.Mode.HARDCORE, 3, 0, true, t0);
		boolean allHard = true;
		for (int k = 0; k < 30; k++) {
			allHard &= hc.current.tier == RecipeBook.HARD;
			hc.skip(t0);
			hc.lives = 3;
			hc.over = false;
		}
		check("hardcore only hard recipes", allHard);

		// palette contains every needed ingredient (using a variant that the recipe accepts)
		boolean palOk = true;
		for (long seed = 1; seed < 40; seed++) {
			RrSession s = new RrSession(RrSession.Mode.ONLINE, seed, -1, true, t0);
			for (int k = 0; k < 25; k++) {
				for (String tok : RecipeBook.ingredientTokens(s.current)) {
					boolean found = false;
					for (String it : s.palette) found |= RecipeBook.accepts(tok, it);
					if (!found) { palOk = false; System.out.println("palette missing " + tok + " for " + s.current.id); }
				}
				if (s.palette.size() > 9) palOk = false;
				System.arraycopy(RecipeBook.canonical(s.current), 0, s.grid, 0, 9);
				if (!s.current.shaped) {
					// canonical uses display items; fine
				}
				s.checkSolved(t0);
			}
		}
		check("palette always contains the ingredients", palOk);

		// shared seed => same sequence and palettes
		RrSession a = new RrSession(RrSession.Mode.ONLINE, 123456789L, -1, true, t0);
		RrSession b = new RrSession(RrSession.Mode.ONLINE, 123456789L, -1, true, t0 + 5000);
		boolean same = true;
		for (int k = 0; k < 40; k++) {
			same &= a.current.id.equals(b.current.id) && a.palette.equals(b.palette);
			a.skip(t0); b.skip(t0);
		}
		check("shared seed gives identical recipe order and palettes", same);
		RrSession d = new RrSession(RrSession.Mode.ONLINE, 987654321L, -1, true, t0);
		boolean diff = false;
		RrSession a2 = new RrSession(RrSession.Mode.ONLINE, 123456789L, -1, true, t0);
		for (int k = 0; k < 10; k++) { diff |= !a2.current.id.equals(d.current.id); a2.skip(t0); d.skip(t0); }
		check("different seeds differ", diff);

		// online race rules
		RrRace race = new RrRace("Steve", "abc123", 55, true, t0);
		race.mine.solved = 10;
		race.mine.finish(t0 + 50_000);
		check("race undecided until opponent done", race.winner() == RrRace.UNDECIDED);
		race.opponentFinished(10, 55_000);
		check("race: faster to 10 wins", race.winner() == RrRace.ME);
		race.opponentFinished(10, 45_000);
		check("race: slower to 10 loses", race.winner() == RrRace.OPPONENT);
		RrRace r2 = new RrRace("Steve", "abc123", 55, true, t0);
		r2.mine.tick(t0 + 90_000);
		check("race ends at 90s", r2.mine.over);
		r2.mine.solved = 7;
		r2.opponentFinished(5, 90_000);
		check("race: most crafted in 90s wins", r2.winner() == RrRace.ME);
		r2.opponentFinished(7, 90_000);
		check("race: equal counts draw", r2.winner() == RrRace.DRAW);
		r2.opponentLeft = true; r2.opponentDone = false;
		check("race: opponent leaving forfeits", r2.winner() == RrRace.ME);
		RrRace r3 = new RrRace("Steve", "g1", 55, true, t0);
		for (int k = 0; k < 10; k++) {
			System.arraycopy(RecipeBook.canonical(r3.mine.current), 0, r3.mine.grid, 0, 9);
			r3.mine.checkSolved(t0 + 1000L * (k + 1));
		}
		check("race first to 10 ends", r3.mine.over && r3.mine.solved == 10 && r3.mine.finishElapsed() == 10_000);
		check("seed fallback deterministic", RrRace.seedFrom("abc", "bad") == RrRace.seedFrom("abc", ""));
		check("seed parses", RrRace.seedFrom("abc", "12345") == 12345L);

		// ---------------- config roundtrip
		Path tmp = Files.createTempFile("reciperush", ".json");
		RrConfig c = new RrConfig();
		c.difficulty = 2; c.soundEffects = false; c.showHints = true; c.bestSpeedrun = 17; c.bestEndlessStreak = 23; c.bestHardcoreStreak = 4; c.onlineWins = 3;
		c.save(tmp);
		RrConfig l = RrConfig.load(tmp);
		check("config roundtrip", l.difficulty == 2 && !l.soundEffects && l.showHints && l.bestSpeedrun == 17 && l.bestEndlessStreak == 23 && l.bestHardcoreStreak == 4 && l.onlineWins == 3);
		Files.writeString(tmp, "{ not json");
		check("corrupt config falls back to defaults", RrConfig.load(tmp).difficulty == -1);
		Files.deleteIfExists(tmp);
		RrConfig bad = new RrConfig(); bad.difficulty = 9; bad.bestSpeedrun = -4; bad.sanitize();
		check("config sanitize", bad.difficulty == -1 && bad.bestSpeedrun == 0);

		// ---------------- protocol
		check("marker is ~crr1~", GameProtocol.MARK.equals("~crr1~"));
		for (String t : new String[] {"pi", "po", "qm", "qx", "ch", "ac", "go", "dc", "rm", "pr", "fn", "lv"}) {
			check("type " + t + " supported", GameProtocol.TYPES.contains(t));
		}
		String enc = GameProtocol.encode("go", "Alex", "ab12cd", "123456789");
		check("encode", enc.equals("~crr1~ab12cd".replace("ab12cd", "go:Alex:ab12cd:123456789")));
		GameProtocol.Packet p = GameProtocol.decodeLine("Alex whispers to you: " + enc);
		check("decode go with seed", p != null && p.type().equals("go") && p.from().equals("Alex") && p.arg(0).equals("123456789"));
		check("prefix names sender", GameProtocol.prefixNames("Alex whispers to you: " + enc, "Alex"));
		check("prefix rejects wrong sender", !GameProtocol.prefixNames("Steve whispers to you: " + enc, "Alex"));
		check("reject foreign marker", GameProtocol.decodeLine("Alex whispers: ~mwd1~qm:Alex:ab12cd") == null);
		check("reject bad type", GameProtocol.decodeLine("~crr1~zz:Alex:ab12cd") == null);
		check("reject bad name", GameProtocol.decodeLine("~crr1~qm:Al ex:ab12cd") == null);
		GameProtocol.Packet pr = GameProtocol.decodeLine("[Alex -> me] ~crr1~pr:Alex:ab12cd:4");
		check("decode progress", pr != null && pr.intArg(0, -1) == 4);
		GameProtocol.Packet fn = GameProtocol.decodeLine("~crr1~fn:Alex:ab12cd:10:54321");
		check("decode finish", fn != null && fn.intArg(0, 0) == 10 && fn.intArg(1, 0) == 54321);
		check("whisper command format", GameProtocol.command("msg", "Steve", "qm", "Alex", "ab12cd").equals("msg Steve ~crr1~qm:Alex:ab12cd"));
		check("challenge encode", GameProtocol.decodeLine("~crr1~" + GameProtocol.encode("ch", "Alex", "zz9", "r").substring(6)).arg(0).equals("r"));

		// queue pairing
		check("queue: smaller name offers lock", GameProtocol.onQueueHeard(true, false, "Alex", "Steve").equals("lk"));
		check("queue: larger name waits for lock", GameProtocol.onQueueHeard(true, false, "Steve", "Alex").equals("wait"));
		check("queue: ignore own announce", GameProtocol.onQueueHeard(true, false, "steve", "Steve").equals("no"));
		check("queue: not queued means no pairing", GameProtocol.onQueueHeard(false, false, "Alex", "Steve").equals("no"));
		check("queue: already pairing means no second lock", GameProtocol.onQueueHeard(true, true, "Alex", "Steve").equals("no"));
		check("queue: name order is case-insensitive", GameProtocol.smaller("alex", "Steve") && !GameProtocol.smaller("Steve", "Alex"));
		check("queue: queued idle player accepts lock", GameProtocol.acceptLock(true, false));
		check("queue: unqueued player declines lock", !GameProtocol.acceptLock(false, false));
		check("queue: busy pairing player declines lock", !GameProtocol.acceptLock(true, true));
		String qid = GameProtocol.newGameId(new java.util.Random(1));
		check("queue id format", qid.matches("[a-z0-9]{6}"));

		System.out.println("Crafting Recipe Rush SelfTest: " + passed + "/" + (passed + failed) + " passed (" + recipeChecks + " recipe checks, " + all.size() + " recipes).");
		if (failed > 0) System.exit(1);
	}
}
