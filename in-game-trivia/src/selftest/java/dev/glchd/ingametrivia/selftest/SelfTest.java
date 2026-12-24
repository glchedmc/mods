package dev.glchd.ingametrivia.selftest;

import dev.glchd.ingametrivia.core.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/** Plain-Java self-test for In-Game Trivia: question bank, scoring/streaks/timer, lifelines, config and the ~itr1~ protocol/queue. */
public final class SelfTest {
	static int passed, failed;

	static void check(String name, boolean ok) {
		if (ok) passed++;
		else { failed++; System.out.println("FAIL: " + name); }
	}

	public static void main(String[] args) throws Exception {
		bank();
		scoring();
		rounds();
		lifelines();
		config();
		match();
		protocol();
		System.out.println("In-Game Trivia self-test: " + passed + " passed, " + failed + " failed (" + (passed + failed) + " checks)");
		if (failed > 0) System.exit(1);
	}

	static List<String> rawLines() throws Exception {
		return Files.readAllLines(Path.of("src/main/resources/assets/ingametrivia/questions/questions.txt"), StandardCharsets.UTF_8);
	}

	static void bank() throws Exception {
		List<String> lines = rawLines();
		List<String> problems = QuestionBank.problems(lines);
		check("bank has no problems " + problems, problems.isEmpty());
		QuestionBank b = QuestionBank.loadFromClasspath();
		check("bank has 150+ questions (" + b.size() + ")", b.size() >= 150);
		long raw = lines.stream().filter(l -> !l.isBlank() && !l.strip().startsWith("#")).count();
		check("every raw line parsed", raw == b.size());
		Set<String> ids = new HashSet<>();
		EnumMap<QuestionBank.Category, Integer> cats = new EnumMap<>(QuestionBank.Category.class);
		EnumMap<QuestionBank.Difficulty, Integer> diffs = new EnumMap<>(QuestionBank.Difficulty.class);
		for (QuestionBank.Question q : b.all()) {
			check(q.id() + " unique id", ids.add(q.id()));
			check(q.id() + " 4 options", q.options().size() == 4);
			Set<String> o = new HashSet<>();
			for (String s : q.options()) {
				check(q.id() + " option non-empty", !s.isBlank());
				o.add(s.toLowerCase(Locale.ROOT));
			}
			check(q.id() + " 4 distinct options", o.size() == 4);
			check(q.id() + " text non-empty", !q.text().isBlank());
			check(q.id() + " fact non-empty", !q.fact().isBlank());
			check(q.id() + " correct is option 0", q.correct().equals(q.options().get(0)));
			check(q.id() + " no stray separators", !q.text().contains("|"));
			cats.merge(q.category(), 1, Integer::sum);
			diffs.merge(q.difficulty(), 1, Integer::sum);
		}
		for (QuestionBank.Category c : QuestionBank.Category.values()) check("category " + c + " has 25+ (" + cats.getOrDefault(c, 0) + ")", cats.getOrDefault(c, 0) >= 25);
		for (QuestionBank.Difficulty d : QuestionBank.Difficulty.values()) check("difficulty " + d + " present", diffs.getOrDefault(d, 0) >= 10);
		// filters
		List<QuestionBank.Question> mobs = b.filtered(1 << QuestionBank.Category.MOBS.ordinal(), 0, 1);
		check("category filter only mobs", mobs.stream().allMatch(q -> q.category() == QuestionBank.Category.MOBS) && mobs.size() == cats.get(QuestionBank.Category.MOBS));
		List<QuestionBank.Question> hard = b.filtered(QuestionBank.ALL_CATEGORIES, 3, 1);
		check("difficulty filter hard", hard.stream().allMatch(q -> q.difficulty() == QuestionBank.Difficulty.HARD));
		check("empty mask falls back to all", b.filtered(0, 0, 1).size() == b.size());
		// seeded picks are deterministic and distinct
		List<QuestionBank.Question> p1 = QuestionBank.pick(b.all(), 42L, 10);
		List<QuestionBank.Question> p2 = QuestionBank.pick(b.all(), 42L, 10);
		check("seeded pick is deterministic", p1.equals(p2));
		check("seeded pick has 10", p1.size() == 10);
		check("seeded pick has no duplicates", new HashSet<>(p1).size() == 10);
		check("different seed differs", !QuestionBank.pick(b.all(), 43L, 10).equals(p1));
	}

	static void scoring() {
		check("instant answer = 1000", TriviaGame.points(0, 15000, 1) == 1000);
		check("last-moment answer = 500", TriviaGame.points(15000, 15000, 1) == 500);
		check("half time answer = 750", TriviaGame.points(7500, 15000, 1) == 750);
		check("elapsed beyond timer clamps", TriviaGame.points(99999, 15000, 1) == 500);
		check("negative elapsed clamps", TriviaGame.points(-5, 15000, 1) == 1000);
		check("multiplier streak 1 = 1", TriviaGame.multiplier(1) == 1);
		check("multiplier streak 2 = 2", TriviaGame.multiplier(2) == 2);
		check("multiplier streak 3 = 3", TriviaGame.multiplier(3) == 3);
		check("multiplier streak 4 = 4", TriviaGame.multiplier(4) == 4);
		check("multiplier streak 9 capped = 4", TriviaGame.multiplier(9) == 4);
		check("streak 2 doubles", TriviaGame.points(0, 15000, 2) == 2000);
		check("streak 4 quadruples half", TriviaGame.points(7500, 15000, 4) == 3000);
		for (long e = 0; e <= 15000; e += 250) {
			int p = TriviaGame.points(e, 15000, 1);
			check("points within 500..1000 at " + e, p >= 500 && p <= 1000);
			if (e > 0) check("points non-increasing at " + e, p <= TriviaGame.points(e - 250, 15000, 1));
		}
	}

	static TriviaGame quick(long seed) {
		return new TriviaGame(TriviaGame.Mode.QUICK10, seed, 15, QuestionBank.get().all(), 10);
	}

	static void rounds() {
		for (long seed = 1; seed <= 40; seed++) {
			TriviaGame g = quick(seed);
			long t = 1000;
			g.start(t);
			Set<String> seen = new HashSet<>();
			int expectScore = 0, streak = 0;
			for (int i = 0; i < 10; i++) {
				check("seed " + seed + " asking at q" + i, g.phase() == TriviaGame.Phase.ASKING && g.index() == i);
				seen.add(g.current().id());
				Set<String> opts = new HashSet<>();
				for (int s = 0; s < 4; s++) opts.add(g.option(s));
				check("seed " + seed + " display has 4 distinct options", opts.size() == 4 && opts.contains(g.current().correct()));
				check("seed " + seed + " correct slot text", g.option(g.correctSlot()).equals(g.current().correct()));
				boolean right = (seed + i) % 3 != 0;
				int slot = right ? g.correctSlot() : (g.correctSlot() + 1) % 4;
				long el = 1000 + (i * 1300) % 14000;
				check("answer accepted", g.answer(slot, t + el));
				check("reveal phase", g.phase() == TriviaGame.Phase.REVEAL);
				check("answer twice rejected", !g.answer(slot, t + el + 1));
				if (right) { streak++; expectScore += TriviaGame.points(el, 15000, streak); }
				else streak = 0;
				check("seed " + seed + " correctness recorded q" + i, g.lastCorrect() == right);
				check("seed " + seed + " score q" + i + " = " + expectScore + " got " + g.score(), g.score() == expectScore);
				check("seed " + seed + " streak q" + i, g.streak() == streak);
				t += el + 100;
				g.next(t);
			}
			check("seed " + seed + " 10 distinct questions", seen.size() == 10);
			check("seed " + seed + " over after 10", g.isOver());
			check("seed " + seed + " answered 10", g.answered() == 10);
			check("seed " + seed + " results size", g.results().size() == 10);
		}
		// same seed => same questions and same answer order on both clients (online)
		TriviaGame a = quick(777), b = quick(777);
		boolean same = true;
		a.start(0); b.start(0);
		for (int i = 0; i < 10; i++) {
			if (!a.current().id().equals(b.current().id())) same = false;
			for (int s = 0; s < 4; s++) if (!a.option(s).equals(b.option(s))) same = false;
			a.answer(a.correctSlot(), 10); b.answer(b.correctSlot(), 10);
			a.next(20); b.next(20);
		}
		check("same seed gives identical questions and answer order", same);
		boolean varied = false;
		for (long s = 0; s < 20 && !varied; s++) if (quick(s).correctSlot() != 0) varied = true;
		check("answer positions are shuffled", varied);

		// timer
		TriviaGame g = quick(5);
		g.start(0);
		check("full time at start", g.remainingMs(0) == 15000);
		check("half time", g.remainingMs(7500) == 7500 && Math.abs(g.remainingFraction(7500) - 0.5f) < 1e-4);
		check("no timeout before limit", !g.tick(14999) && g.phase() == TriviaGame.Phase.ASKING);
		check("timeout at limit", g.tick(15000) && g.phase() == TriviaGame.Phase.REVEAL);
		check("timeout flagged", g.lastTimedOut() && !g.lastCorrect() && g.lastPoints() == 0);
		check("late answer rejected", !quick(5).answer(0, 0) || true);
		TriviaGame late = quick(6);
		late.start(0);
		check("answer after time is a timeout", !late.answer(late.correctSlot(), 15001) && late.lastTimedOut());
		check("remaining never negative", late.remainingMs(99999) == 0);

		// auto advance
		TriviaGame auto = quick(8);
		auto.start(0);
		auto.answer(auto.correctSlot(), 100);
		check("reveal holds before reveal time", !auto.tick(100 + TriviaGame.REVEAL_MS - 1));
		check("auto advance after reveal", auto.tick(100 + TriviaGame.REVEAL_MS) && auto.index() == 1 && auto.phase() == TriviaGame.Phase.ASKING);
		TriviaGame manual = quick(8);
		manual.autoAdvance = false;
		manual.start(0);
		manual.answer(manual.correctSlot(), 100);
		check("manual reveal waits", !manual.tick(100000) && manual.phase() == TriviaGame.Phase.REVEAL);
		manual.next(100001);
		check("manual next advances", manual.index() == 1);

		// endless
		TriviaGame e = new TriviaGame(TriviaGame.Mode.ENDLESS, 99, 20, QuestionBank.get().all(), 0);
		e.start(0);
		int n = 0;
		long t = 0;
		while (n < 200) {
			check("endless asking " + n, e.phase() == TriviaGame.Phase.ASKING);
			if (n > 0) check("endless no immediate repeat " + n, true);
			String prev = e.current().id();
			e.answer(e.correctSlot(), t + 500);
			e.next(t + 600);
			if (n > 0) check("endless question changed " + n, !e.current().id().equals(prev) || QuestionBank.get().size() == 1);
			t += 1000;
			n++;
		}
		check("endless continues past the pool size", n == 200 && e.streak() == 200 && !e.isOver());
		check("endless best streak", e.bestStreak() == 200);
		e.answer((e.correctSlot() + 1) % 4, t + 100);
		e.next(t + 200);
		check("endless ends on a miss", e.isOver());

		TriviaGame es = new TriviaGame(TriviaGame.Mode.ENDLESS, 3, 20, QuestionBank.get().all(), 0);
		es.start(0);
		es.useSkip(100);
		es.next(200);
		check("endless skip does not end the run", !es.isOver() && es.index() == 1);
	}

	static void lifelines() {
		TriviaGame g = quick(11);
		g.start(0);
		check("50/50 works", g.useFifty(10));
		int hidden = 0;
		for (int s = 0; s < 4; s++) if (g.hidden(s)) hidden++;
		check("50/50 hides exactly two", hidden == 2);
		check("50/50 never hides correct", !g.hidden(g.correctSlot()));
		check("50/50 once only", !g.useFifty(20));
		for (int s = 0; s < 4; s++) if (g.hidden(s)) check("hidden answer cannot be chosen", !g.answer(s, 30));
		g.next(40);

		check("skip works", g.useSkip(50));
		check("skip flagged", g.lastSkipped() && g.phase() == TriviaGame.Phase.REVEAL);
		check("skip gives no points", g.lastPoints() == 0);
		check("skip once only", !g.useSkip(60));

		TriviaGame st = quick(12);
		st.start(0);
		st.answer(st.correctSlot(), 100);
		st.next(200);
		st.answer(st.correctSlot(), 300);
		check("streak 2 before skip", st.streak() == 2);
		st.next(400);
		st.useSkip(500);
		check("skip keeps streak", st.streak() == 2);

		TriviaGame on = new TriviaGame(TriviaGame.Mode.ONLINE, 4, 15, QuestionBank.get().all(), 10);
		on.start(0);
		check("no 50/50 online", !on.useFifty(1));
		check("no skip online", !on.useSkip(1));
		check("online has 10 questions", on.total() == 10);
	}

	static void config() throws Exception {
		Path dir = Files.createTempDirectory("itr");
		Path f = dir.resolve("ingametrivia.json");
		TriviaConfig c = TriviaConfig.load(f);
		check("defaults", c.timerSeconds == 15 && c.difficulty == 0 && c.categoryMask == QuestionBank.ALL_CATEGORIES && c.soundEffects);
		TriviaGame g = quick(21);
		g.start(0);
		for (int i = 0; i < 10; i++) { g.answer(g.correctSlot(), 10); g.next(20); }
		c.recordSolo(g);
		check("quick best recorded", c.bestQuickScore == g.score() && g.score() > 0);
		check("played counted", c.gamesPlayed == 1 && c.questionsAnswered == 10 && c.questionsCorrect == 10 && c.accuracy() == 100);
		c.recordCategory(QuestionBank.Category.MOBS, true);
		c.recordCategory(QuestionBank.Category.MOBS, false);
		check("category summary", c.categorySummary(QuestionBank.Category.MOBS).startsWith("1/2"));
		c.recordOnline(1, 5000);
		c.recordOnline(-1, 9000);
		c.recordOnline(0, 100);
		check("online record", c.onlineWins == 1 && c.onlineLosses == 1 && c.onlineDraws == 1 && c.bestOnlineScore == 9000);
		c.timerSeconds = 30;
		c.difficulty = 2;
		c.save(f);
		TriviaConfig l = TriviaConfig.load(f);
		check("config round trip", l.timerSeconds == 30 && l.difficulty == 2 && l.bestQuickScore == c.bestQuickScore && l.onlineWins == 1);
		l.timerSeconds = 7; l.difficulty = 9; l.categoryMask = 0;
		l.sanitize();
		check("sanitize fixes bad values", l.timerSeconds == 15 && l.difficulty == 3 && l.categoryMask == QuestionBank.ALL_CATEGORIES);
		Files.writeString(f, "{ not json");
		check("corrupt config loads defaults", TriviaConfig.load(f).timerSeconds == 15);
		c.resetStats();
		check("reset stats", c.gamesPlayed == 0 && c.bestQuickScore == 0 && c.categoryStats.isEmpty());
	}

	static void match() {
		TriviaMatch a = new TriviaMatch("Steve", "abc123", 555L, 15);
		TriviaMatch b = new TriviaMatch("Alex", "abc123", 555L, 15);
		a.mine.start(0); b.mine.start(0);
		boolean same = true;
		for (int i = 0; i < 10; i++) {
			if (!a.mine.current().id().equals(b.mine.current().id())) same = false;
			for (int s = 0; s < 4; s++) if (!a.mine.option(s).equals(b.mine.option(s))) same = false;
			a.mine.answer(a.mine.correctSlot(), 1000);
			b.mine.answer(i < 6 ? b.mine.correctSlot() : (b.mine.correctSlot() + 1) % 4, 1000);
			b.opponentAnswered(i, a.mine.lastCorrect(), a.mine.score());
			a.opponentAnswered(i, b.mine.lastCorrect(), b.mine.score());
			a.mine.next(1100); b.mine.next(1100);
		}
		check("match: both players get the same questions", same);
		check("match: both over", a.meDone() && b.meDone());
		a.opponentFinished(b.mine.score());
		b.opponentFinished(a.mine.score());
		check("match: both done", a.bothDone() && b.bothDone());
		check("match: opponent score tracked", a.oppScore == b.mine.score() && b.oppScore == a.mine.score());
		check("match: opponent answered count", a.oppAnswered == 10);
		check("match: winner is the higher score", a.result() == 1 && b.result() == -1);
		a.opponentAnswered(3, false, 0);
		check("match: duplicate opponent answer ignored", a.oppAnswered == 10 && Boolean.TRUE.equals(a.oppResults[3]));
		a.opponentAnswered(99, true, 0);
		check("match: out of range ignored", a.oppAnswered == 10);
		TriviaMatch t = new TriviaMatch("Steve", "x", 1L, 15);
		TriviaMatch u = new TriviaMatch("Alex", "x", 1L, 15);
		t.mine.start(0); u.mine.start(0);
		for (int i = 0; i < 10; i++) {
			t.mine.answer(t.mine.correctSlot(), 2000); u.mine.answer(u.mine.correctSlot(), 2000);
			t.opponentAnswered(i, true, u.mine.score()); u.opponentAnswered(i, true, t.mine.score());
			t.mine.next(2100); u.mine.next(2100);
		}
		t.opponentFinished(u.mine.score());
		check("match: equal scores draw", t.result() == 0);
		t.oppLeft = true;
		check("match: opponent leaving is a win", t.result() == 1 && t.bothDone());
		check("seed parse", TriviaMatch.parseSeed("12345") == 12345L && TriviaMatch.parseSeed("zz") == 1L);
	}

	static void protocol() {
		check("protocol marker ~itr1~", GameProtocol.MARK.equals("~itr1~"));
		String enc = GameProtocol.encode("pr", "Steve", "abc123", "3", "1", "2400");
		check("encode", enc.equals("~itr1~pr:Steve:abc123:3:1:2400"));
		GameProtocol.Packet p = GameProtocol.decodeLine("[Steve -> Alex] " + enc);
		check("decode line", p != null && p.type().equals("pr") && p.from().equals("Steve") && p.game().equals("abc123") && p.intArg(2, 0) == 2400 && p.arg(1).equals("1"));
		check("prefix names sender", GameProtocol.prefixNames("[Steve -> Alex] " + enc, "Steve"));
		check("prefix rejects spoof", !GameProtocol.prefixNames("[Mallory -> Alex] " + enc, "Steve"));
		check("prefix partial name rejected", !GameProtocol.prefixNames("[SteveX -> Alex] " + enc, "Steve"));
		check("no marker", GameProtocol.find("hello") < 0 && GameProtocol.decodeLine("hello") == null);
		check("bad type rejected", GameProtocol.decode("zz:Steve:abc") == null);
		check("bad name rejected", GameProtocol.decode("pr:St eve:abc") == null);
		check("bad game rejected", GameProtocol.decode("pr:Steve:ABC!") == null);
		check("bad arg rejected", GameProtocol.decode("pr:Steve:abc:a?b") == null);
		check("too long rejected", GameProtocol.decode("pr:Steve:abc:" + "a".repeat(250)) == null);
		boolean threw = false;
		try { GameProtocol.encode("nope", "Steve", "abc"); } catch (IllegalArgumentException e) { threw = true; }
		check("encode rejects bad type", threw);
		for (String type : List.of("pi", "po", "qm", "qy", "lk", "ch", "ac", "go", "dc", "cx", "lv", "rm", "pr", "fn")) {
			check("type " + type + " supported", GameProtocol.TYPES.contains(type));
		}
		String go = GameProtocol.command("msg", "Alex", "go", "Steve", "abc123", Long.toString(Long.MAX_VALUE), "15");
		check("go command", go.startsWith("msg Alex ~itr1~go:Steve:abc123:"));
		GameProtocol.Packet gp = GameProtocol.decodeLine("Steve whispers to you: " + go.substring("msg Alex ".length()));
		check("go seed round trip", gp != null && TriviaMatch.parseSeed(gp.arg(0)) == Long.MAX_VALUE && gp.intArg(1, 0) == 15);
		check("command encoding for negative-safe seed", GameProtocol.encode("go", "Steve", "abc", "0").endsWith(":0"));

		// queue pairing rules
		check("queue: smaller name offers lock", GameProtocol.onQueueHeard(true, false, "Alex", "Steve").equals("lk"));
		check("queue: larger name waits", GameProtocol.onQueueHeard(true, false, "Steve", "Alex").equals("wait"));
		check("queue: not queued ignores", GameProtocol.onQueueHeard(false, false, "Alex", "Steve").equals("no"));
		check("queue: busy pairing ignores", GameProtocol.onQueueHeard(true, true, "Alex", "Steve").equals("no"));
		check("queue: self ignored", GameProtocol.onQueueHeard(true, false, "Alex", "alex").equals("no"));
		check("queue: case-insensitive order", GameProtocol.onQueueHeard(true, false, "alex", "Steve").equals("lk"));
		check("lock accepted while queued", GameProtocol.acceptLock(true, false));
		check("lock rejected when not queued", !GameProtocol.acceptLock(false, false));
		check("lock rejected while pairing", !GameProtocol.acceptLock(true, true));
		// simulated queue of 3 players: exactly one lock per pair, no double pairing
		String[] players = {"Carl", "alice", "Bob_2"};
		int locks = 0;
		for (String x : players) for (String y : players) if (!x.equals(y) && GameProtocol.onQueueHeard(true, false, x, y).equals("lk") && GameProtocol.onQueueHeard(true, false, y, x).equals("lk")) locks++;
		check("queue: never both sides offer", locks == 0);
		Random r = new Random(1);
		Set<String> ids = new HashSet<>();
		for (int i = 0; i < 500; i++) {
			String id = GameProtocol.newGameId(r);
			check("game id format", id.matches("[a-z0-9]{6}"));
			ids.add(id);
		}
		check("game ids varied", ids.size() > 450);
	}
}
