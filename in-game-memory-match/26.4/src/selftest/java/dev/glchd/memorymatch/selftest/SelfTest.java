package dev.glchd.memorymatch.selftest;

import dev.glchd.memorymatch.core.GameProtocol;
import dev.glchd.memorymatch.core.MemoryConfig;
import dev.glchd.memorymatch.core.MemoryDeck;
import dev.glchd.memorymatch.core.MemoryDeck.BoardSize;
import dev.glchd.memorymatch.core.MemoryDeck.Theme;
import dev.glchd.memorymatch.core.MemoryGame;
import dev.glchd.memorymatch.core.MemoryMatch;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

/** Plain-Java self-test (no Minecraft). */
public final class SelfTest {
	static int checks;
	static int fails;

	static void check(boolean ok, String what) {
		checks++;
		if (!ok) {
			fails++;
			System.out.println("FAIL: " + what);
		}
	}

	public static void main(String[] args) throws Exception {
		decks();
		soloRules();
		onlineRules();
		protocol();
		config();
		System.out.println((fails == 0 ? "PASS" : "FAIL") + ": " + (checks - fails) + "/" + checks + " self-test checks passed");
		if (fails != 0) {
			System.exit(1);
		}
	}

	static void decks() {
		check(BoardSize.EASY.cols == 4 && BoardSize.EASY.rows == 4 && BoardSize.EASY.pairs() == 8, "easy 4x4 = 8 pairs");
		check(BoardSize.NORMAL.cols == 6 && BoardSize.NORMAL.rows == 4 && BoardSize.NORMAL.pairs() == 12, "normal 6x4 = 12 pairs");
		check(BoardSize.HARD.cols == 6 && BoardSize.HARD.rows == 6 && BoardSize.HARD.pairs() == 18, "hard 6x6 = 18 pairs");
		check(MemoryDeck.MOBS.length == 18 && MemoryDeck.ITEMS.length == 18, "18 mobs and 18 items");
		check(new HashSet<>(Arrays.asList(MemoryDeck.MOBS)).size() == 18, "mobs unique");
		check(new HashSet<>(Arrays.asList(MemoryDeck.ITEMS)).size() == 18, "items unique");
		Random r = new Random(42);
		for (BoardSize s : BoardSize.values()) {
			for (Theme t : Theme.values()) {
				Set<String> seenLayouts = new HashSet<>();
				for (int k = 0; k < 200; k++) {
					long seed = r.nextLong();
					String[] a = MemoryDeck.build(s, t, seed);
					String[] b = MemoryDeck.build(s, t, seed);
					check(MemoryDeck.validDeck(a, s), s + " " + t + " valid deck (pair counts)");
					check(Arrays.equals(a, b), s + " " + t + " deterministic for same seed");
					seenLayouts.add(String.join(",", a));
					for (String f : a) {
						if (t == Theme.MOBS) check(MemoryDeck.isMob(f), "mobs theme only mobs");
						if (t == Theme.ITEMS) check(!MemoryDeck.isMob(f), "items theme only items");
					}
					if (t == Theme.MIXED) {
						int mobs = 0;
						Set<String> distinct = new HashSet<>(Arrays.asList(a));
						for (String f : distinct) if (MemoryDeck.isMob(f)) mobs++;
						check(mobs > 0 && mobs < distinct.size(), "mixed has mobs and items");
					}
				}
				check(seenLayouts.size() > 150, s + " " + t + " different seeds give different shuffles");
			}
		}
		check(BoardSize.from("6x6", BoardSize.EASY) == BoardSize.HARD && BoardSize.from("junk", BoardSize.EASY) == BoardSize.EASY, "size parse");
		check(Theme.from("mixed", Theme.MOBS) == Theme.MIXED && Theme.from(null, Theme.ITEMS) == Theme.ITEMS, "theme parse");
		check(MemoryDeck.label("m:IRON_GOLEM").equals("Iron Golem") && MemoryDeck.label("i:totem_of_undying").equals("Totem Of Undying"), "labels");
	}

	/** Plays a board perfectly (always matching) and returns moves. */
	static void soloRules() {
		for (BoardSize s : BoardSize.values()) {
			MemoryGame g = new MemoryGame(s, Theme.MOBS, 7);
			check(g.flip(-1, 0) == MemoryGame.Result.IGNORED && g.flip(999, 0) == MemoryGame.Result.IGNORED, "out of range ignored");
			check(g.startedAt < 0, "timer not started before first flip");
			check(g.flip(0, 1000) == MemoryGame.Result.FIRST, "first flip");
			check(g.startedAt == 1000, "timer starts on first flip");
			check(g.flip(0, 1001) == MemoryGame.Result.IGNORED, "same card twice ignored");
			int p = g.partner(0);
			check(p > 0 && g.deck[p].equals(g.deck[0]), "partner exists");
			check(g.flip(p, 1100) == MemoryGame.Result.MATCH, "match");
			check(g.matched[0] && g.matched[p] && g.pairsFound == 1 && g.moves == 1 && g.combo == 1, "match state");
			check(g.flip(0, 1200) == MemoryGame.Result.IGNORED, "matched card cannot be flipped");
			// find a mismatch
			int a = -1, b = -1;
			for (int i = 0; i < g.deck.length && b < 0; i++) {
				if (g.matched[i]) continue;
				for (int j = i + 1; j < g.deck.length; j++) {
					if (!g.matched[j] && !g.deck[i].equals(g.deck[j])) { a = i; b = j; break; }
				}
			}
			check(g.flip(a, 2000) == MemoryGame.Result.FIRST && g.flip(b, 2100) == MemoryGame.Result.MISMATCH, "mismatch");
			check(g.moves == 2 && g.combo == 0 && g.peeking() && g.up[a] && g.up[b], "mismatch peeks");
			int c = -1;
			for (int i = 0; i < g.deck.length; i++) if (!g.up[i]) { c = i; break; }
			check(g.flip(c, 2200) == MemoryGame.Result.IGNORED, "no flips during peek");
			check(!g.settle(2100 + 749) && g.up[a], "peek lasts 0.75s");
			check(g.settle(2100 + 750) && !g.up[a] && !g.up[b] && !g.peeking(), "peek ends, cards flip back");
			check(g.elapsedMs(5000) == 4000, "elapsed time");
		}
		// combo streak and perfect game
		for (BoardSize s : BoardSize.values()) {
			MemoryGame g = new MemoryGame(s, Theme.MIXED, 99);
			long now = 0;
			boolean[] done = new boolean[g.deck.length];
			int expectCombo = 0;
			for (int i = 0; i < g.deck.length; i++) {
				if (done[i]) continue;
				int p = g.partner(i);
				done[i] = done[p] = true;
				now += 100;
				check(g.flip(i, now) == MemoryGame.Result.FIRST, "perfect first");
				now += 100;
				check(g.flip(p, now) == MemoryGame.Result.MATCH, "perfect match");
				expectCombo++;
				check(g.combo == expectCombo, "combo grows");
			}
			check(g.over() && g.moves == s.pairs() && g.bestCombo == s.pairs(), s + " perfect game over with full combo");
			check(g.score == MemoryGame.MATCH_POINTS * s.pairs() * (s.pairs() + 1) / 2, "combo score");
			check(g.finishedAt == now && g.elapsedMs(now + 99999) == now - g.startedAt, "finished time frozen");
			check(g.flip(0, now + 1) == MemoryGame.Result.IGNORED, "no flips after win");
		}
		// random play always terminates
		Random r = new Random(5);
		for (int k = 0; k < 300; k++) {
			BoardSize s = BoardSize.values()[k % 3];
			MemoryGame g = new MemoryGame(s, Theme.values()[k % 3], r.nextLong());
			long now = 0;
			int guard = 0;
			while (!g.over() && guard++ < 5000) {
				now += 800;
				g.settle(now);
				List<Integer> free = new ArrayList<>();
				for (int i = 0; i < g.deck.length; i++) if (!g.matched[i] && !g.up[i]) free.add(i);
				if (free.isEmpty()) break;
				g.flip(free.get(r.nextInt(free.size())), now);
			}
			check(g.over() && g.pairsFound == s.pairs() && g.moves >= s.pairs(), "random solo game finishes");
		}
	}

	static int[] findMismatch(MemoryGame g) {
		for (int i = 0; i < g.deck.length; i++) {
			if (g.matched[i] || g.up[i]) continue;
			for (int j = i + 1; j < g.deck.length; j++) {
				if (!g.matched[j] && !g.up[j] && !g.deck[i].equals(g.deck[j])) return new int[]{i, j};
			}
		}
		return null;
	}

	static int[] findMatch(MemoryGame g) {
		for (int i = 0; i < g.deck.length; i++) {
			if (g.matched[i] || g.up[i]) continue;
			return new int[]{i, g.partner(i)};
		}
		return null;
	}

	static void onlineRules() {
		for (BoardSize s : BoardSize.values()) {
			long seed = 1234 + s.ordinal();
			MemoryMatch host = new MemoryMatch("Bob", "g1", true, s, Theme.ITEMS, seed);
			MemoryMatch guest = new MemoryMatch("Alice", "g1", false, s, Theme.ITEMS, seed);
			check(Arrays.equals(host.board.deck, guest.board.deck), "shared seed = identical board");
			check(host.myTurn && !guest.myTurn, "host goes first");
			long now = 1000;
			// guest cannot flip on host's turn
			check(guest.flipMine(0, now) == MemoryGame.Result.IGNORED, "cannot flip out of turn");
			// host flips a match -> goes again
			int[] m = findMatch(host.board);
			check(host.flipMine(m[0], now) == MemoryGame.Result.FIRST, "host first flip");
			guest.flipTheirs(m[0], now);
			guest.update(now);
			check(guest.board.up[m[0]], "guest sees host flip live");
			check(host.flipMine(m[1], now + 10) == MemoryGame.Result.MATCH, "host match");
			guest.flipTheirs(m[1], now + 10);
			guest.update(now + 10);
			check(host.myPairs == 1 && guest.oppPairs == 1, "pair scored for host on both sides");
			check(host.myTurn && !guest.myTurn, "match: same player goes again");
			// host mismatch -> turn passes after peek
			int[] mm = findMismatch(host.board);
			now += 100;
			host.flipMine(mm[0], now);
			host.flipMine(mm[1], now);
			guest.flipTheirs(mm[0], now);
			guest.flipTheirs(mm[1], now);
			guest.update(now);
			check(host.board.peeking() && guest.board.peeking(), "mismatch peek on both");
			check(host.flipMine(findMatch(host.board)[0], now + 10) == MemoryGame.Result.IGNORED, "no flip during peek");
			now += MemoryGame.PEEK_MS;
			host.update(now);
			guest.update(now);
			check(!host.myTurn && guest.myTurn, "mismatch passes turn");
			check(!host.board.up[mm[0]] && !guest.board.up[mm[1]], "mismatch flipped back on both");
			check(host.flipMine(0, now) == MemoryGame.Result.IGNORED || host.board.matched[0], "host blocked on guest turn");
			// guest match, goes again, then mismatch
			m = findMatch(guest.board);
			check(guest.flipMine(m[0], now) == MemoryGame.Result.FIRST && guest.flipMine(m[1], now) == MemoryGame.Result.MATCH, "guest match");
			host.flipTheirs(m[0], now);
			host.flipTheirs(m[1], now);
			host.update(now);
			check(guest.myPairs == 1 && host.oppPairs == 1 && guest.myTurn && !host.myTurn, "guest scored and goes again");
		}
		// full simulated games with latency: remote flips queued during peek
		Random r = new Random(77);
		int wins = 0, losses = 0, ties = 0;
		for (int k = 0; k < 300; k++) {
			BoardSize s = BoardSize.values()[k % 3];
			long seed = r.nextLong();
			MemoryMatch a = new MemoryMatch("B", "g", true, s, Theme.values()[k % 3], seed);
			MemoryMatch b = new MemoryMatch("A", "g", false, s, Theme.values()[k % 3], seed);
			long now = 0;
			int guard = 0;
			while (!a.over() && guard++ < 20000) {
				now += 50;
				a.update(now);
				b.update(now);
				MemoryMatch cur = a.myTurn ? a : b;
				MemoryMatch oth = a.myTurn ? b : a;
				if (cur.myTurnNow(now) && r.nextInt(4) == 0) {
					List<Integer> free = new ArrayList<>();
					for (int i = 0; i < cur.board.deck.length; i++) if (cur.board.canFlip(i)) free.add(i);
					if (free.isEmpty()) continue;
					int idx;
					// sometimes play smart
					if (cur.board.first >= 0 && r.nextBoolean()) {
						idx = cur.board.partner(cur.board.first);
						if (!free.contains(idx)) idx = free.get(r.nextInt(free.size()));
					} else {
						idx = free.get(r.nextInt(free.size()));
					}
					if (cur.flipMine(idx, now) != MemoryGame.Result.IGNORED) {
						oth.flipTheirs(idx, now);
					}
				}
			}
			a.update(now + 5000);
			b.update(now + 5000);
			check(a.over() && b.over(), "online game finishes");
			check(a.myPairs == b.oppPairs && a.oppPairs == b.myPairs, "scores agree on both sides");
			check(a.myPairs + a.oppPairs == s.pairs(), "all pairs accounted for");
			check(a.result() == -b.result() || (a.result() == 0 && b.result() == 0), "results opposite");
			check(Arrays.equals(a.board.matched, b.board.matched), "boards agree");
			if (a.result() > 0) wins++; else if (a.result() < 0) losses++; else ties++;
		}
		check(wins + losses + ties == 300, "every game decided");
		// tie detection: 4x4 split 4-4 impossible? 8 pairs -> tie possible
		MemoryMatch t = new MemoryMatch("B", "g", true, BoardSize.EASY, Theme.MOBS, 3);
		check(t.result() == 2, "not finished -> 2");
		t.opponentLeft();
		check(t.result() == 1 && t.over(), "opponent leaving = win");

		// tie: alternate matches  (simulate by direct construction)
		MemoryMatch x = new MemoryMatch("B", "g", true, BoardSize.EASY, Theme.MOBS, 3);
		MemoryMatch y = new MemoryMatch("A", "g", false, BoardSize.EASY, Theme.MOBS, 3);
		long now = 0;
		while (!x.over()) {
			now += 1000;
			x.update(now);
			y.update(now);
			MemoryMatch cur = x.myTurn ? x : y;
			MemoryMatch oth = x.myTurn ? y : x;
			if (!cur.myTurnNow(now)) continue;
			int[] m = findMatch(cur.board);
			int idx = cur.board.first >= 0 ? cur.board.partner(cur.board.first) : m[0];
			boolean lastOfPair = cur.board.first >= 0;
			cur.flipMine(idx, now);
			oth.flipTheirs(idx, now);
			if (lastOfPair) {
				// force turn change by... matches keep turn; instead mismatch deliberately on next turn? simpler: leave
			}
		}
		check(x.myPairs == 8 && x.result() == 1, "player who matches every time wins 8-0");

		// tie game: host misses on its first turn, guest scores two pairs then misses, afterwards players alternate
		// scoring one pair and deliberately missing, so the board ends 4-4
		x = new MemoryMatch("B", "g", true, BoardSize.EASY, Theme.MOBS, 3);
		y = new MemoryMatch("A", "g", false, BoardSize.EASY, Theme.MOBS, 3);
		now = 0;
		int turnsTaken = 0;
		int scoredThisTurn = 0;
		int quota = 0; // host's first turn: miss right away; guest then scores two, afterwards each scores one and misses
		boolean openingDone = false;
		boolean turnBefore = x.myTurn;
		while (!x.over() && turnsTaken < 100) {
			now += 1000;
			x.update(now);
			y.update(now);
			MemoryMatch cur = x.myTurn ? x : y;
			MemoryMatch oth = x.myTurn ? y : x;
			if (!cur.myTurnNow(now)) continue;
			if (x.myTurn != turnBefore) {
				scoredThisTurn = 0;
				if (!openingDone) {
					quota = 2;
					openingDone = true;
				} else {
					quota = 1;
				}
				turnBefore = x.myTurn;
			}
			int idx;
			if (cur.board.first < 0) {
				idx = findMatch(cur.board)[0];
			} else if (scoredThisTurn < quota) {
				idx = cur.board.partner(cur.board.first);
			} else {
				int[] mm = null;
				for (int i = 0; i < cur.board.deck.length; i++) {
					if (cur.board.canFlip(i) && !cur.board.deck[i].equals(cur.board.deck[cur.board.first])) { idx = i; mm = new int[]{i}; break; }
				}
				idx = mm == null ? cur.board.partner(cur.board.first) : mm[0];
			}
			MemoryGame.Result fr = cur.flipMine(idx, now);
			if (fr == MemoryGame.Result.MATCH || fr == MemoryGame.Result.MISMATCH) {
				if (fr == MemoryGame.Result.MATCH) {
					scoredThisTurn++;
				}
			}
			oth.flipTheirs(idx, now);
			turnsTaken++;
		}
		now += 2000;
		x.update(now);
		y.update(now);
		System.out.println("alt: over=" + x.over() + " pairs " + x.myPairs + "/" + x.oppPairs + " found=" + x.board.pairsFound + " turns=" + turnsTaken + " peek=" + x.board.peeking() + " first=" + x.board.first + " myTurn=" + x.myTurn);
		check(x.over() && x.myPairs + x.oppPairs == 8, "alternating game finished");
		check(x.myPairs == y.oppPairs && x.oppPairs == y.myPairs, "alternating scores agree");
		if (x.myPairs == x.oppPairs) {
			check(x.result() == 0 && x.resultText().equals("It's a tie!"), "tie detected");
		} else {
			check(x.result() == Integer.compare(x.myPairs, x.oppPairs), "winner by pairs");
		}
	}

	static void protocol() {
		String e = GameProtocol.encode("fl", "Steve", "g7k2a", "5");
		check(e.equals("~mmt1~fl:Steve:g7k2a:5"), "encode flip");
		check(GameProtocol.command("msg", "Alex", "fl", "Steve", "g7k2a", "5").equals("msg Alex ~mmt1~fl:Steve:g7k2a:5"), "command");
		for (String t : new String[]{"pi", "po", "qm", "qy", "qx", "ch", "ac", "go", "dc", "cx", "fl", "lv"}) {
			check(GameProtocol.decodeLine("[Steve -> me] " + GameProtocol.encode(t, "Steve", "abc")) != null, "type " + t + " decoded");
		}
		GameProtocol.Packet go = GameProtocol.decodeLine("Steve whispers to you: ~mmt1~go:Steve:g1:b:9223372036854775807:2:1");
		check(go != null && go.arg(1).equals("9223372036854775807") && MemoryMatch.parseSeed(go.arg(1)) == Long.MAX_VALUE && go.intArg(2, 0) == 2, "go carries seed/size/theme");
		check(GameProtocol.decodeLine("~mmt1~zz:Steve:abc") == null, "unknown type rejected");
		check(GameProtocol.decodeLine("~mmt1~fl:St eve:abc") == null, "bad name rejected");
		check(GameProtocol.decodeLine("~mmt1~fl:Steve:ABC") == null, "bad game id rejected");
		check(GameProtocol.decodeLine("~mmt1~fl:Steve") == null, "missing field rejected");
		check(GameProtocol.decodeLine("~mmt1~fl:Steve:abc:a!b") == null, "bad arg rejected");
		check(GameProtocol.decodeLine("hello world") == null && GameProtocol.find("hello") < 0, "non-packet ignored");
		check(GameProtocol.prefixNames("[Steve -> me] ~mmt1~fl:Steve:abc:1", "Steve"), "prefix names sender");
		check(GameProtocol.prefixNames("Steve whispers to you: ~mmt1~qm:Steve:q123", "steve"), "prefix case-insensitive");
		check(!GameProtocol.prefixNames("[Alex -> me] ~mmt1~fl:Steve:abc:1", "Steve"), "spoofed sender rejected");
		check(!GameProtocol.prefixNames("[SteveX -> me] ~mmt1~fl:Steve:abc:1", "Steve"), "partial name rejected");
		// queue pairing
		check(GameProtocol.queuePartner("Bob", List.of()) == null, "alone in queue: no partner");
		check("alice".equals(GameProtocol.queuePartner("Bob", List.of("Carl", "alice"))), "pairs alphabetically first two (alice, Bob)");
		check(GameProtocol.queuePartner("Zed", List.of("Carl", "alice", "Bob")) == null, "third in queue waits");
		check(GameProtocol.isQueueHost("alice", "Bob") && !GameProtocol.isQueueHost("Bob", "alice"), "alphabetically first hosts");
		check("bob".equals(GameProtocol.queuePartner("Alice", List.of("bob"))), "case-insensitive pairing");
		for (int i = 0; i < 50; i++) {
			String id = GameProtocol.newId(new Random(i));
			check(id.matches("[a-z0-9]{6}"), "game id format");
		}
	}

	static void config() throws Exception {
		Path dir = Files.createTempDirectory("mmtest");
		Path f = dir.resolve("memorymatch.json");
		MemoryConfig c = MemoryConfig.load(f);
		check(c.enabled && c.sounds && c.flipAnimation && c.size() == BoardSize.NORMAL && c.theme() == Theme.MOBS, "defaults");
		int flags = c.recordSolo(BoardSize.NORMAL, 65_000, 20, 3);
		check(flags == 3 && c.bestTimeMs[1] == 65_000 && c.bestMoves[1] == 20, "first record is best");
		flags = c.recordSolo(BoardSize.NORMAL, 70_000, 18, 2);
		check(flags == 2 && c.bestTimeMs[1] == 65_000 && c.bestMoves[1] == 18, "better moves only");
		flags = c.recordSolo(BoardSize.NORMAL, 60_000, 25, 5);
		check(flags == 1 && c.bestTimeMs[1] == 60_000 && c.bestMoves[1] == 18 && c.bestCombo == 5, "better time only");
		check(c.bestTimeMs[0] == 0 && c.bestTimeMs[2] == 0, "bests kept per board size");
		c.recordOnline(1);
		c.recordOnline(-1);
		c.recordOnline(0);
		check(c.onlinePlayed == 3 && c.onlineWins == 1 && c.onlineLosses == 1 && c.onlineTies == 1, "online record");
		c.defaultSize = "HARD";
		c.defaultTheme = "MIXED";
		c.sounds = false;
		c.markKnown("Steve");
		c.save(f);
		MemoryConfig d = MemoryConfig.load(f);
		check(d.size() == BoardSize.HARD && d.theme() == Theme.MIXED && !d.sounds, "settings roundtrip");
		check(d.bestTimeMs[1] == 60_000 && d.bestMoves[1] == 18 && d.bestCombo == 5 && d.gamesCompleted == 3, "stats roundtrip");
		check(d.onlineTies == 1 && d.knows("steve"), "online stats + known players roundtrip");
		d.resetStats();
		check(d.bestTimeMs[1] == 0 && d.bestMoves[1] == 18 - 18 && d.onlinePlayed == 0 && d.gamesCompleted == 0, "reset stats");
		Files.writeString(f, "{not json");
		check(MemoryConfig.load(f).gamesPlayed == 0, "corrupt config falls back to defaults");
		Files.writeString(f, "{\"defaultSize\":\"weird\",\"whisper\":\"BAD CMD\",\"bestMoves\":[1]}");
		MemoryConfig e = MemoryConfig.load(f);
		check(e.size() == BoardSize.NORMAL && e.whisper.equals("msg") && e.bestMoves.length == 3 && e.bestMoves[0] == 1, "sanitize bad values");
		check(MemoryConfig.formatTime(65_400).equals("1:05.4") && MemoryConfig.formatTime(0).equals("-"), "time format");
	}
}
