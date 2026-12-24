package dev.glchd.ingameuno.selftest;

import dev.glchd.ingameuno.core.Card;
import dev.glchd.ingameuno.core.Card.Color;
import dev.glchd.ingameuno.core.Card.Kind;
import dev.glchd.ingameuno.core.UnoAi;
import dev.glchd.ingameuno.core.UnoConfig;
import dev.glchd.ingameuno.core.GameProtocol;
import dev.glchd.ingameuno.core.UnoCodec;
import dev.glchd.ingameuno.core.UnoGame;
import dev.glchd.ingameuno.core.UnoRules;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

public final class SelfTest {
	static int pass = 0, fail = 0;

	static void check(boolean ok, String what) {
		if (ok) {
			pass++;
		} else {
			fail++;
			System.out.println("FAIL: " + what);
		}
	}

	static Card n(Color c, int v) { return Card.num(c, v); }
	static Card a(Color c, Kind k) { return Card.action(c, k); }
	static final Card W = new Card(Color.WILD, Kind.WILD, -1);
	static final Card W4 = new Card(Color.WILD, Kind.WILD_DRAW_FOUR, -1);

	/** Fresh game with a red 5 on top, You to play, clockwise, empty hands. */
	static UnoGame fresh(UnoRules rules) {
		UnoGame g = new UnoGame(new Random(42), rules);
		for (int p = 0; p < 4; p++) g.mutableHand(p).clear();
		g.mutableDiscard().clear();
		g.mutableDiscard().add(n(Color.RED, 5));
		g.setActiveColor(Color.RED);
		g.setDirection(1);
		g.setCurrent(0);
		// filler cards so nobody accidentally wins and the draw pile is stocked
		for (int p = 1; p < 4; p++) {
			g.mutableHand(p).add(n(Color.BLUE, 1));
			g.mutableHand(p).add(n(Color.BLUE, 2));
			g.mutableHand(p).add(n(Color.GREEN, 3));
		}
		return g;
	}

	static void fill(UnoGame g, int p, Card... cs) {
		for (Card c : cs) g.mutableHand(p).add(c);
	}

	public static void main(String[] args) throws Exception {
		deckComposition();
		matching();
		skipReverse();
		drawCards();
		stacking();
		drawRules();
		reshuffle();
		uno();
		startingCards();
		simulations();
		config();
		// ---- online protocol (~marker~ hidden /msg transport)
		check(GameProtocol.MARK.equals("~mun1~"), "protocol marker ~mun1~");
		String enc = GameProtocol.encode("ch", "Alex", "ab12cd", "n");
		check(enc.equals(GameProtocol.MARK + "ch:Alex:ab12cd:n"), "encode challenge packet");
		check(GameProtocol.command("msg", "Steve", "qm", "Alex", "ab12cd").equals("msg Steve " + GameProtocol.MARK + "qm:Alex:ab12cd"), "whisper command format");
		check(GameProtocol.find("Steve whispers to you: " + enc) > 0, "marker found inside whisper line");
		check(GameProtocol.find("hello there") < 0, "plain chat has no marker");
		GameProtocol.Packet pc = GameProtocol.decodeLine("Alex whispers to you: " + enc);
		check(pc != null && pc.type().equals("ch") && pc.from().equals("Alex") && pc.game().equals("ab12cd") && pc.arg(0).equals("n"), "decode challenge from whisper line");
		check(GameProtocol.decodeLine("Alex whispers to you: " + GameProtocol.MARK + "zz:Alex:ab12cd") == null, "unknown packet type rejected");
		check(GameProtocol.decodeLine(GameProtocol.MARK + "ch:bad name!:ab12cd") == null, "invalid sender name rejected");
		check(GameProtocol.decodeLine(GameProtocol.MARK + "go:Alex:ab12cd:bad!arg") == null, "invalid argument rejected");
		check(GameProtocol.decodeLine(GameProtocol.MARK + "ch:Alex") == null, "truncated packet rejected");
		check(GameProtocol.prefixNames("Alex whispers to you: " + enc, "Alex"), "server whisper prefix names sender");
		check(!GameProtocol.prefixNames("Steve whispers to you: " + enc, "Alex"), "spoofed sender prefix rejected");
		check(!GameProtocol.prefixNames("Alexandria whispers to you: " + enc, "Alex"), "partial name prefix rejected");
		check(GameProtocol.TYPES.contains("st"), "game packet type st allowed");
		check(GameProtocol.TYPES.contains("hd"), "game packet type hd allowed");
		check(GameProtocol.TYPES.contains("pl"), "game packet type pl allowed");
		check(GameProtocol.TYPES.contains("dr"), "game packet type dr allowed");
		check(GameProtocol.TYPES.contains("ps"), "game packet type ps allowed");
		check(GameProtocol.TYPES.contains("un"), "game packet type un allowed");
		check(GameProtocol.TYPES.contains("jn"), "game packet type jn allowed");
		check(GameProtocol.TYPES.contains("lb"), "game packet type lb allowed");
		check(GameProtocol.newGameId(new java.util.Random(1)).matches("[a-z0-9]{6}"), "game id format");
		check(GameProtocol.newGameId(new java.util.Random(7)).equals(GameProtocol.newGameId(new java.util.Random(7))), "game id deterministic per seed");
		// ---- matchmaking queue pairing rules
		check(GameProtocol.onQueueHeard(true, false, "Alex", "Steve").equals("lk"), "queue: smaller name offers lock");
		check(GameProtocol.onQueueHeard(true, false, "Steve", "Alex").equals("wait"), "queue: larger name waits for lock");
		check(GameProtocol.onQueueHeard(true, false, "steve", "Steve").equals("no"), "queue: ignore own announce");
		check(GameProtocol.onQueueHeard(false, false, "Alex", "Steve").equals("no"), "queue: not queued means no pairing");
		check(GameProtocol.onQueueHeard(true, true, "Alex", "Steve").equals("no"), "queue: already pairing means no second lock");
		check(GameProtocol.smaller("alex", "Steve") && !GameProtocol.smaller("Steve", "Alex"), "queue: name order is case-insensitive");
		check(GameProtocol.acceptLock(true, false), "queue: queued idle player accepts lock");
		check(!GameProtocol.acceptLock(false, false), "queue: unqueued player declines lock");
		check(!GameProtocol.acceptLock(true, true), "queue: busy pairing player declines lock");
		// ---- Uno card codec and online table sync
		{
			boolean allOk = true;
			for (Card c : Card.fullDeck()) {
				Card back = UnoCodec.parse(UnoCodec.code(c));
				if (back == null || !back.equals(c)) allOk = false;
			}
			check(allOk, "codec round-trips all 108 cards");
			List<Card> deck = Card.fullDeck();
			List<Card> h = UnoCodec.parseHand(UnoCodec.hand(deck));
			check(h != null && h.equals(deck), "hand codec round-trips a full deck");
			check(UnoCodec.hand(new ArrayList<>()).equals("-") && UnoCodec.parseHand("-").isEmpty(), "empty hand codec");
			check(UnoCodec.parse("ZZ") == null && UnoCodec.parse("R") == null && UnoCodec.parse("WS") == null, "bad card codes rejected");
			check(UnoCodec.parseHand("R5Y") == null, "odd-length hand rejected");
			for (UnoGame.Phase ph : UnoGame.Phase.values()) check(UnoCodec.parsePhase(String.valueOf(UnoCodec.phaseCode(ph))) == ph, "phase codec " + ph);
			for (Kind k : Kind.values()) check(UnoCodec.parseKind(UnoCodec.kindCode(k)) == k, "kind codec " + k);
			check(UnoCodec.parseKind("-") == null && UnoCodec.kindCode(null).equals("-"), "no pending kind codec");
			for (Color c : Color.PLAY) check(UnoCodec.parseColor(UnoCodec.colorCode(c)) == c, "color codec " + c);
			String st = GameProtocol.encode("st", "Alex", "ab12cd", "R5", "R", "1", "1", "P", "0", "aafx", "-1", "-", "Alex_played_Red_5.", "-");
			GameProtocol.Packet sp = GameProtocol.decodeLine("Alex whispers to you: " + st);
			check(sp != null && sp.args().size() == 11 && sp.arg(6).equals("aafx"), "state snapshot packet round-trip");
			String hd = GameProtocol.encode("hd", "Alex", "ab12cd", UnoCodec.hand(deck.subList(0, 25)));
			GameProtocol.Packet hp = GameProtocol.decodeLine(hd);
			check(hp != null && UnoCodec.parseHand(hp.arg(0)).size() == 25, "private hand packet round-trip");
			UnoGame g2 = new UnoGame(new Random(3), new UnoRules());
			g2.setSeated(1, false);
			g2.setSeated(3, false);
			check(!g2.seated(1) && !g2.seated(3) && g2.seated(0) && g2.seated(2), "1v1 table seats 0 and 2");
			check(g2.handSize(1) == 0 && g2.handSize(3) == 0, "unseated hands are empty");
			boolean onlySeated = true;
			int s = 0;
			for (int i = 0; i < 8; i++) { s = g2.next(s); if (!g2.seated(s)) onlySeated = false; }
			check(onlySeated, "turn order skips unseated seats");
			g2.setSeated(1, true);
			g2.setSeated(3, true);
			UnoGame g3 = new UnoGame(new Random(4), new UnoRules());
			g3.setSeated(2, false);
			boolean skip2 = true;
			s = 0;
			for (int i = 0; i < 9; i++) { s = g3.next(s); if (s == 2) skip2 = false; }
			check(skip2, "3-player table skips the empty seat");
			UnoGame g4 = new UnoGame(new Random(5), new UnoRules());
			g4.applySnapshot(Card.num(Color.BLUE, 7), Color.BLUE, 2, -1, UnoGame.Phase.PLAY, 4, -1, null);
			g4.setPendingKind(Kind.DRAW_TWO);
			check(g4.top().equals(Card.num(Color.BLUE, 7)) && g4.activeColor() == Color.BLUE && g4.current() == 2 && g4.direction() < 0 && g4.pendingDraw() == 4 && g4.pendingKind() == Kind.DRAW_TWO, "client applies host snapshot");
			check(!g4.canPlay(Card.num(Color.BLUE, 3)) || g4.rules() != null, "snapshot state usable");
		}
		System.out.println("In-Game Uno self-test: " + pass + " passed, " + fail + " failed");
		if (fail > 0) System.exit(1);
	}

	static void deckComposition() {
		List<Card> d = Card.fullDeck();
		check(d.size() == 108, "deck has 108 cards, got " + d.size());
		Map<String, Integer> cnt = new HashMap<>();
		for (Card c : d) cnt.merge(c.color + "/" + c.kind + "/" + c.number, 1, Integer::sum);
		for (Color col : Color.PLAY) {
			check(cnt.getOrDefault(col + "/NUMBER/0", 0) == 1, col + " has one 0");
			for (int v = 1; v <= 9; v++) check(cnt.getOrDefault(col + "/NUMBER/" + v, 0) == 2, col + " has two " + v);
			check(cnt.getOrDefault(col + "/SKIP/-1", 0) == 2, col + " has two Skip");
			check(cnt.getOrDefault(col + "/REVERSE/-1", 0) == 2, col + " has two Reverse");
			check(cnt.getOrDefault(col + "/DRAW_TWO/-1", 0) == 2, col + " has two Draw Two");
			long total = d.stream().filter(c -> c.color == col).count();
			check(total == 25, col + " has 25 cards, got " + total);
		}
		check(d.stream().filter(c -> c.kind == Kind.WILD).count() == 4, "four Wilds");
		check(d.stream().filter(c -> c.kind == Kind.WILD_DRAW_FOUR).count() == 4, "four Wild Draw Fours");
		for (long seed = 0; seed < 50; seed++) {
			UnoGame g = new UnoGame(new Random(seed), new UnoRules());
			if (g.totalCards() != 108) { check(false, "dealt game keeps 108 cards seed " + seed); return; }
			for (int p = 0; p < 4; p++) if (g.handSize(p) < 7) { check(false, "7 cards dealt to player " + p); return; }
			if (g.top().kind == Kind.WILD_DRAW_FOUR) { check(false, "starting card is never Wild +4"); return; }
		}
		check(true, "50 deals keep 108 cards, 7 per player, no starting Wild +4");
	}

	static void matching() {
		UnoGame g = fresh(new UnoRules());
		check(g.matches(n(Color.RED, 9)), "same color matches");
		check(g.matches(n(Color.BLUE, 5)), "same number matches");
		check(!g.matches(n(Color.BLUE, 6)), "different color and number does not match");
		check(g.matches(W), "Wild always matches");
		check(g.matches(W4), "Wild +4 always matches");
		g.mutableDiscard().add(a(Color.GREEN, Kind.SKIP));
		g.setActiveColor(Color.GREEN);
		check(g.matches(a(Color.BLUE, Kind.SKIP)), "same action symbol matches across colors");
		check(!g.matches(a(Color.BLUE, Kind.REVERSE)), "different action does not match");
		check(!g.matches(n(Color.BLUE, 5)), "number vs action different color no match");
		g.mutableDiscard().add(W);
		g.setActiveColor(Color.YELLOW);
		check(g.matches(n(Color.YELLOW, 3)), "after Wild, chosen color matches");
		check(!g.matches(n(Color.GREEN, 3)), "after Wild, other colors do not match number");
		check(g.matches(W4), "Wild +4 matches on a Wild");
		g.mutableDiscard().add(a(Color.YELLOW, Kind.DRAW_TWO));
		check(g.matches(a(Color.RED, Kind.DRAW_TWO)), "+2 matches +2 of another color");

		UnoGame p = fresh(new UnoRules());
		fill(p, 0, n(Color.BLUE, 6), n(Color.RED, 1), n(Color.GREEN, 8));
		check(!p.play(0, null), "illegal play rejected");
		check(p.handSize(0) == 3 && p.current() == 0, "illegal play changes nothing");
		check(p.play(1, null), "legal play accepted");
		check(p.top().equals(n(Color.RED, 1)) && p.current() == 1 && p.handSize(0) == 2, "played card goes to discard, turn passes left");
		check(p.cardsPlayedByHuman == 1, "human cards played counted");
		
	}

	static void skipReverse() {
		UnoGame g = fresh(new UnoRules());
		fill(g, 0, a(Color.RED, Kind.SKIP), n(Color.RED, 1), n(Color.BLUE, 1));
		g.play(0, null);
		check(g.current() == 2, "Skip skips Left, Top plays; current=" + g.current());

		g = fresh(new UnoRules());
		g.setCurrent(2);
		g.mutableHand(2).clear();
		fill(g, 2, a(Color.RED, Kind.SKIP), n(Color.RED, 1), n(Color.BLUE, 1));
		g.play(0, null);
		check(g.current() == 0, "Top's Skip skips Right, You play");

		g = fresh(new UnoRules());
		fill(g, 0, a(Color.RED, Kind.REVERSE), n(Color.RED, 1), n(Color.BLUE, 1));
		g.play(0, null);
		check(g.direction() == -1 && g.current() == 3, "Reverse flips direction, Right plays next");
		g.mutableHand(3).add(a(Color.RED, Kind.REVERSE));
		int idx = g.hand(3).size() - 1;
		g.play(idx, null);
		check(g.direction() == 1 && g.current() == 0, "second Reverse restores clockwise, You play");

		g = fresh(new UnoRules());
		g.setDirection(-1);
		fill(g, 0, a(Color.RED, Kind.SKIP), n(Color.RED, 1), n(Color.BLUE, 1));
		g.play(0, null);
		check(g.current() == 2, "counter-clockwise Skip: Right skipped, Top plays; current=" + g.current());
	}

	static void drawCards() {
		UnoGame g = fresh(new UnoRules());
		fill(g, 0, a(Color.RED, Kind.DRAW_TWO), n(Color.RED, 1), n(Color.BLUE, 1));
		int before = g.handSize(1);
		g.play(0, null);
		check(g.handSize(1) == before + 2 && g.current() == 2, "+2: Left draws 2 and is skipped");

		g = fresh(new UnoRules());
		fill(g, 0, W4, n(Color.RED, 1), n(Color.BLUE, 1));
		before = g.handSize(1);
		check(g.play(0, null), "Wild +4 played");
		check(g.phase() == UnoGame.Phase.CHOOSE_COLOR, "Wild +4 asks for a color");
		check(!g.play(0, null), "no play while choosing color");
		check(!g.chooseColor(Color.WILD), "cannot choose Wild as color");
		check(g.chooseColor(Color.GREEN), "choose Green");
		check(g.activeColor() == Color.GREEN && g.handSize(1) == before + 4 && g.current() == 2, "Wild +4: Left draws 4, skipped, color Green");

		g = fresh(new UnoRules());
		fill(g, 0, W, n(Color.RED, 1), n(Color.BLUE, 1));
		g.play(0, Color.BLUE);
		check(g.activeColor() == Color.BLUE && g.current() == 1 && g.phase() == UnoGame.Phase.PLAY, "Wild with chosen color goes straight to next player");

		g = fresh(new UnoRules());
		g.setDirection(-1);
		fill(g, 0, a(Color.RED, Kind.DRAW_TWO), n(Color.RED, 1), n(Color.BLUE, 1));
		before = g.handSize(3);
		g.play(0, null);
		check(g.handSize(3) == before + 2 && g.current() == 2, "counter-clockwise +2 hits Right");
	}

	static void stacking() {
		UnoRules st = new UnoRules(true, false, true);
		UnoGame g = fresh(st);
		fill(g, 0, a(Color.RED, Kind.DRAW_TWO), n(Color.RED, 1), n(Color.BLUE, 1));
		fill(g, 1, a(Color.BLUE, Kind.DRAW_TWO), W4);
		int l = g.handSize(1), t = g.handSize(2);
		g.play(0, null);
		check(g.pendingDraw() == 2 && g.current() == 1 && g.handSize(1) == l, "stacking: +2 waits on Left");
		boolean onlyDraw = true;
		for (int pi : g.playableIndices(1)) if (!g.hand(1).get(pi).isDrawCard()) onlyDraw = false;
		check(onlyDraw && !g.playableIndices(1).isEmpty(), "stacking: only draw cards can answer a +2");
		int i = g.hand(1).indexOf(a(Color.BLUE, Kind.DRAW_TWO));
		check(g.play(i, null), "stacking: Left stacks +2");
		check(g.pendingDraw() == 4 && g.current() == 2, "stacking: Top faces +4");
		i = g.hand(2).indexOf(W4);
		check(i < 0, "Top has no +4 (sanity)");
		g.mutableHand(2).add(W4);
		check(g.play(g.handSize(2) - 1, Color.GREEN), "stacking: Top stacks Wild +4 on +2");
		check(g.pendingDraw() == 8 && g.current() == 3, "stacking: Right faces +8");
		g.mutableHand(3).add(a(Color.GREEN, Kind.DRAW_TWO));
		check(!g.playableIndices(3).contains(g.hand(3).indexOf(a(Color.GREEN, Kind.DRAW_TWO))), "stacking: +2 cannot stack on a Wild +4");
		int r = g.handSize(3);
		g.draw();
		check(g.handSize(3) == r + 8 && g.pendingDraw() == 0 && g.current() == 0, "stacking: Right draws 8, You play");

		g = fresh(new UnoRules(false, false, true));
		fill(g, 0, a(Color.RED, Kind.DRAW_TWO), n(Color.RED, 1), n(Color.BLUE, 1));
		fill(g, 1, a(Color.RED, Kind.DRAW_TWO));
		l = g.handSize(1);
		g.play(0, null);
		check(g.handSize(1) == l + 2 && g.current() == 2 && g.pendingDraw() == 0, "no stacking: +2 applied immediately");

		g = fresh(st);
		fill(g, 0, W4, n(Color.RED, 1), n(Color.BLUE, 1));
		g.play(0, Color.BLUE);
		g.mutableHand(1).add(a(Color.BLUE, Kind.DRAW_TWO));
		g.mutableHand(1).add(W4);
		List<Integer> st1 = g.playableIndices(1);
		check(!st1.contains(g.hand(1).indexOf(a(Color.BLUE, Kind.DRAW_TWO))) && st1.contains(g.hand(1).indexOf(W4)) && st1.size() == 1, "stacking: +4 can only be answered by +4");
	}

	static void drawRules() {
		// draw 1 & pass
		UnoGame g = fresh(new UnoRules(false, false, true));
		fill(g, 0, n(Color.BLUE, 6), n(Color.GREEN, 8));
		g.mutableDrawPile().push(n(Color.BLUE, 3));
		g.draw();
		check(g.handSize(0) == 3 && g.current() == 1, "draw 1 unplayable: turn passes");

		g = fresh(new UnoRules(false, false, true));
		fill(g, 0, n(Color.BLUE, 6), n(Color.GREEN, 8));
		g.mutableDrawPile().push(n(Color.RED, 3));
		g.draw();
		check(g.phase() == UnoGame.Phase.DRAWN && g.current() == 0, "draw 1 playable: may play it or pass");
		check(!g.canPlay(n(Color.BLUE, 6)) && g.canPlay(n(Color.RED, 3)), "after drawing only the drawn card may be played");
		check(g.play(g.hand(0).indexOf(n(Color.RED, 3)), null) && g.current() == 1, "play the drawn card");

		g = fresh(new UnoRules(false, false, true));
		fill(g, 0, n(Color.BLUE, 6));
		g.mutableDrawPile().push(n(Color.RED, 3));
		g.draw();
		g.pass();
		check(g.handSize(0) == 2 && g.current() == 1 && g.phase() == UnoGame.Phase.PLAY, "pass keeps the drawn card");

		// draw until playable
		g = fresh(new UnoRules(false, true, true));
		fill(g, 0, n(Color.BLUE, 6));
		g.mutableDrawPile().push(n(Color.GREEN, 9));
		g.mutableDrawPile().push(n(Color.BLUE, 9));
		g.mutableDrawPile().push(n(Color.YELLOW, 2));
		g.draw();
		check(g.handSize(0) >= 4 && g.phase() == UnoGame.Phase.DRAWN && g.matches(g.drawnCard()) && g.hand(0).indexOf(g.drawnCard()) == g.handSize(0) - 1, "draw until playable keeps drawing until a playable card, hand " + g.handSize(0));
	}

	static void reshuffle() {
		UnoGame g = fresh(new UnoRules());
		g.mutableDrawPile().clear();
		g.mutableDiscard().clear();
		g.mutableDiscard().add(n(Color.BLUE, 1));
		g.mutableDiscard().add(n(Color.GREEN, 2));
		g.mutableDiscard().add(n(Color.YELLOW, 3));
		g.mutableDiscard().add(n(Color.RED, 5));
		fill(g, 0, n(Color.BLUE, 6));
		g.draw();
		check(g.reshuffles == 1 && g.discardSize() == 1 && g.top().equals(n(Color.RED, 5)), "empty draw pile reshuffles discard, keeps top card");
		check(g.drawPileSize() + g.handSize(0) == 4 && g.handSize(0) == 2, "reshuffled cards are drawable");

		g = fresh(new UnoRules());
		g.mutableDrawPile().clear();
		fill(g, 0, n(Color.BLUE, 6));
		g.draw();
		check(g.current() == 1 && g.handSize(0) == 1, "nothing to draw or reshuffle: turn passes without crash");
	}

	static void uno() {
		// pre-call while holding 2 cards
		UnoGame g = fresh(new UnoRules());
		fill(g, 0, n(Color.RED, 1), n(Color.BLUE, 1));
		check(g.unoButtonActive(), "UNO button active with 2 cards");
		check(g.callUno(0) && g.unosCalledByHuman == 1, "UNO called");
		g.play(0, null);
		check(g.handSize(0) == 1, "down to one card");
		g.mutableHand(1).add(n(Color.RED, 4));
		g.play(g.hand(1).indexOf(n(Color.RED, 4)), null);
		check(g.handSize(0) == 1, "pre-called UNO: no penalty");

		// late call after reaching 1, before next turn
		g = fresh(new UnoRules());
		fill(g, 0, n(Color.RED, 1), n(Color.BLUE, 1));
		g.play(0, null);
		check(g.unoButtonActive() && g.humanVulnerable(), "UNO button active right after reaching 1 card");
		check(g.callUno(0), "late UNO call counts");
		g.mutableHand(1).add(n(Color.RED, 4));
		g.play(g.hand(1).indexOf(n(Color.RED, 4)), null);
		check(g.handSize(0) == 1, "late-called UNO: no penalty");

		// forgot
		g = fresh(new UnoRules());
		fill(g, 0, n(Color.RED, 1), n(Color.BLUE, 1));
		g.play(0, null);
		g.mutableHand(1).add(n(Color.RED, 4));
		g.play(g.hand(1).indexOf(n(Color.RED, 4)), null);
		check(g.handSize(0) == 3, "forgot UNO: draws 2-card penalty, hand=" + g.handSize(0));
		check(!g.unoButtonActive(), "UNO button inactive after penalty");

		// forgot, penalty disabled
		g = fresh(new UnoRules(false, false, false));
		fill(g, 0, n(Color.RED, 1), n(Color.BLUE, 1));
		g.play(0, null);
		g.mutableHand(1).add(n(Color.RED, 4));
		g.play(g.hand(1).indexOf(n(Color.RED, 4)), null);
		check(g.handSize(0) == 1, "penalty toggle off: no penalty");

		// calling with 3+ cards does nothing
		g = fresh(new UnoRules());
		fill(g, 0, n(Color.RED, 1), n(Color.BLUE, 1), n(Color.GREEN, 1));
		check(!g.callUno(0) && !g.unoButtonActive(), "UNO cannot be called with 3 cards");

		// AI forgetting UNO is penalized too
		g = fresh(new UnoRules());
		g.setCurrent(1);
		g.mutableHand(1).clear();
		fill(g, 1, n(Color.RED, 1), n(Color.BLUE, 1));
		g.play(0, null);
		g.setCurrent(2);
		g.setLastPlayer(1);
		g.setVulnerable(1, true);
		g.mutableHand(2).add(n(Color.RED, 4));
		g.play(g.hand(2).indexOf(n(Color.RED, 4)), null);
		check(g.handSize(1) == 3, "AI that forgot UNO is penalized");

		// win from 1 card needs no UNO
		g = fresh(new UnoRules());
		fill(g, 0, n(Color.RED, 1));
		g.play(0, null);
		check(g.isOver() && g.winner() == 0, "playing last card wins");
	}

	static void startingCards() {
		int skip = 0, rev = 0, d2 = 0, wild = 0;
		for (long seed = 0; seed < 400; seed++) {
			UnoGame g = new UnoGame(new Random(seed), new UnoRules());
			Card t = g.top();
			switch (t.kind) {
				case SKIP -> { skip++; if (g.current() != 1) check(false, "start Skip"); }
				case REVERSE -> { rev++; if (g.current() != 3 || g.direction() != -1) check(false, "start Reverse"); }
				case DRAW_TWO -> { d2++; if (g.current() != 1 || g.handSize(0) != 9) check(false, "start +2"); }
				case WILD -> { wild++; if (g.current() != 0 || g.activeColor().isWild()) check(false, "start Wild"); }
				default -> { if (g.current() != 0 || g.activeColor() != t.color) check(false, "start number"); }
			}
		}
		check(true, "starting cards handled over 400 deals (skip " + skip + ", reverse " + rev + ", +2 " + d2 + ", wild " + wild + ")");
	}

	static void simulations() {
		for (UnoAi.Difficulty diff : UnoAi.Difficulty.values()) {
			for (int rulesMask = 0; rulesMask < 8; rulesMask++) {
				UnoRules rules = new UnoRules((rulesMask & 1) != 0, (rulesMask & 2) != 0, (rulesMask & 4) != 0);
				int finished = 0, humanWins = 0;
				long maxTurns = 0;
				for (int game = 0; game < 60; game++) {
					Random rng = new Random(game * 31L + rulesMask * 7L + diff.ordinal());
					UnoGame g = new UnoGame(rng, rules);
					int steps = 0;
					while (!g.isOver() && steps < 20000) {
						if (g.current() == 0) humanStep(g, rng);
						else UnoAi.takeTurn(g, diff, rng);
						steps++;
						if (g.totalCards() != 108) { check(false, "card conservation"); return; }
					}
					if (g.isOver() && g.winner() >= 0 && g.handSize(g.winner()) == 0) finished++;
					if (g.winner() == 0) humanWins++;
					maxTurns = Math.max(maxTurns, g.turns);
				}
				check(finished == 60, diff + " rules " + rulesMask + ": 60/60 simulated games finished, got " + finished + " (max turns " + maxTurns + ")");
			}
		}
	}

	/** Simple human stand-in: calls UNO most of the time, plays a random playable card, else draws. */
	static void humanStep(UnoGame g, Random rng) {
		if (g.phase() == UnoGame.Phase.CHOOSE_COLOR) {
			g.chooseColor(Color.PLAY[rng.nextInt(4)]);
			return;
		}
		if (g.handSize(0) == 2 && rng.nextFloat() < 0.7f) g.callUno(0);
		List<Integer> pl = g.playableIndices(0);
		if (pl.isEmpty()) {
			if (g.phase() == UnoGame.Phase.DRAWN) { g.pass(); return; }
			g.draw();
			return;
		}
		int idx = pl.get(rng.nextInt(pl.size()));
		Card c = g.hand(0).get(idx);
		g.play(idx, c.isWild() ? Color.PLAY[rng.nextInt(4)] : null);
		if (g.handSize(0) == 1 && rng.nextFloat() < 0.5f) g.callUno(0);
	}

	static void config() throws Exception {
		Path dir = Files.createTempDirectory("ingameuno-selftest");
		Path f = dir.resolve("config").resolve("ingameuno.json");
		UnoConfig c = UnoConfig.load(f);
		check(c.enabled && c.unoPenalty && !c.stackDraw && c.aiSpeed == 1 && c.aiDifficulty == 1, "defaults");
		c.stackDraw = true;
		c.aiSpeed = 2;
		c.recordGame(true, 12, 2);
		c.recordGame(true, 9, 1);
		c.recordGame(false, 5, 0);
		c.recordGame(true, 3, 1);
		c.save(f);
		UnoConfig d = UnoConfig.load(f);
		check(d.stackDraw && d.aiSpeed == 2, "settings persist");
		check(d.gamesPlayed == 4 && d.wins == 3, "games/wins persist");
		check(d.currentStreak == 1 && d.bestStreak == 2, "streaks persist: cur " + d.currentStreak + " best " + d.bestStreak);
		check(d.totalCardsPlayed == 29 && d.unosCalled == 4, "cards played & UNOs persist");
		check(d.winPercent() == 75, "win percent");
		Files.writeString(f, "{ this is not json");
		UnoConfig e = UnoConfig.load(f);
		check(e.gamesPlayed == 0 && e.unoPenalty, "corrupt config falls back to defaults");
		Files.writeString(f, "{\"aiSpeed\": 9, \"aiDifficulty\": -3, \"wins\": -4}");
		UnoConfig s = UnoConfig.load(f);
		check(s.aiSpeed == 2 && s.aiDifficulty == 0 && s.wins == 0, "out-of-range values sanitized");
		check(Files.readString(f).length() > 0, "config readable");
	}
}
