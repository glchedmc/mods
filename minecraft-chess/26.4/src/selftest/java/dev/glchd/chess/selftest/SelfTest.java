package dev.glchd.chess.selftest;

import dev.glchd.chess.core.ChessAi;
import dev.glchd.chess.core.ChessClock;
import dev.glchd.chess.core.ChessEngine;
import dev.glchd.chess.core.ChessProtocol;
import dev.glchd.chess.core.ChessStats;
import dev.glchd.chess.core.Elo;
import dev.glchd.chess.core.TimeControl;

/** Plain-Java checks of the rules engine, AI, Elo, stats, clock and whisper protocol. No Minecraft needed. */
public final class SelfTest {
	private static int pass, fail;

	private static void check(String name, boolean ok) {
		if (ok) {
			pass++;
		} else {
			fail++;
			System.out.println("FAIL: " + name);
		}
	}

	private static void eq(String name, Object want, Object got) {
		boolean ok = want == null ? got == null : want.equals(got);
		if (!ok) {
			System.out.println("FAIL: " + name + " want=" + want + " got=" + got);
			fail++;
		} else {
			pass++;
		}
	}

	static long perft(ChessEngine e, int d) {
		if (d == 0) {
			return 1;
		}
		int[] ms = e.legalMoves();
		if (d == 1) {
			return ms.length;
		}
		long n = 0;
		for (int m : ms) {
			e.make(m);
			n += perft(e, d - 1);
			e.unmake();
		}
		return n;
	}

	static ChessEngine play(String fen, String... sans) {
		ChessEngine e = fen == null ? new ChessEngine() : new ChessEngine(fen);
		for (String s : sans) {
			int m = e.parseSan(s);
			if (m == 0) {
				throw new IllegalStateException("illegal " + s + " in " + e.fen());
			}
			e.make(m);
		}
		return e;
	}

	public static void main(String[] a) {
		long t0 = System.currentTimeMillis();
		// ---------------------------------------------------------------- perft (move generation incl. pins, castling, ep, promotion)
		eq("perft start d1", 20L, perft(new ChessEngine(), 1));
		eq("perft start d2", 400L, perft(new ChessEngine(), 2));
		eq("perft start d3", 8902L, perft(new ChessEngine(), 3));
		eq("perft start d4", 197281L, perft(new ChessEngine(), 4));
		String kiwi = "r3k2r/p1ppqpb1/bn2pnp1/3PN3/1p2P3/2N2Q1p/PPPBBPPP/R3K2R w KQkq - 0 1";
		eq("perft kiwipete d1", 48L, perft(new ChessEngine(kiwi), 1));
		eq("perft kiwipete d2", 2039L, perft(new ChessEngine(kiwi), 2));
		eq("perft kiwipete d3", 97862L, perft(new ChessEngine(kiwi), 3));
		String p3 = "8/2p5/3p4/KP5r/1R3p1k/8/4P1P1/8 w - - 0 1";
		eq("perft pos3 d4", 43238L, perft(new ChessEngine(p3), 4));
		String p4 = "r3k2r/Pppp1ppp/1b3nbN/nP6/BBP1P3/q4N2/Pp1P2PP/R2Q1RK1 w kq - 0 1";
		eq("perft pos4 d3", 9467L, perft(new ChessEngine(p4), 3));
		String p5 = "rnbq1k1r/pp1Pbppp/2p5/8/2B5/8/PPP1NnPP/RNBQK2R w KQ - 1 8";
		eq("perft pos5 d3", 62379L, perft(new ChessEngine(p5), 3));

		// ---------------------------------------------------------------- make/unmake round trip
		ChessEngine rt = new ChessEngine(kiwi);
		String before = rt.fen();
		long key = rt.key();
		for (int m : rt.legalMoves()) {
			rt.make(m);
			rt.unmake();
		}
		eq("unmake restores fen", before, rt.fen());
		eq("unmake restores key", key, rt.key());

		// ---------------------------------------------------------------- pins and king safety
		ChessEngine pin = new ChessEngine("4k3/8/8/8/4r3/8/4N3/4K3 w - - 0 1");
		check("pinned knight cannot move", pin.legalFrom(ChessEngine.parseSq("e2")).isEmpty());
		ChessEngine kingWalk = new ChessEngine("4k3/8/8/8/8/8/3r4/4K3 w - - 0 1");
		check("king may capture undefended rook", kingWalk.parseUci("e1d2") != 0);
		check("king cannot step into rook file", kingWalk.parseUci("e1e2") == 0);
		ChessEngine checkEvade = new ChessEngine("4k3/8/8/8/8/8/8/r3K2R w K - 0 1");
		check("in check", checkEvade.inCheck());
		check("cannot castle out of check", checkEvade.parseUci("e1g1") == 0);

		// ---------------------------------------------------------------- castling
		ChessEngine cs = new ChessEngine("r3k2r/8/8/8/8/8/8/R3K2R w KQkq - 0 1");
		check("white O-O legal", cs.parseSan("O-O") != 0);
		check("white O-O-O legal", cs.parseSan("O-O-O") != 0);
		ChessEngine csThru = new ChessEngine("r3k2r/8/8/8/8/8/5r2/R3K2R w KQkq - 0 1");
		check("cannot castle through attacked f1", csThru.parseUci("e1g1") == 0);
		ChessEngine csQ = new ChessEngine("r3k2r/8/8/8/8/8/8/R3K2R w KQkq - 0 1");
		csQ.load("r3k2r/8/8/8/8/8/1r6/R3K2R w KQkq - 0 1");
		check("O-O-O allowed when only b1 attacked", csQ.parseUci("e1c1") != 0);
		ChessEngine csBlock = new ChessEngine("r3k2r/8/8/8/8/8/8/RN2K2R w KQkq - 0 1");
		check("cannot castle through piece on b1", csBlock.parseUci("e1c1") == 0);
		ChessEngine done = play(null, "e4", "e5", "Nf3", "Nc6", "Bc4", "Bc5", "O-O");
		eq("rook moved on O-O", ChessEngine.ROOK, done.piece(ChessEngine.parseSq("f1")));
		eq("king on g1", ChessEngine.KING, done.piece(ChessEngine.parseSq("g1")));
		eq("white rights cleared after O-O", 12, done.castling());
		ChessEngine rookMove = play(null, "h4", "a5", "Rh3");
		eq("rook move clears that side only", 1 << 1 | 4 | 8, rookMove.castling());

		// ---------------------------------------------------------------- en passant
		ChessEngine ep = play(null, "e4", "a6", "e5", "d5");
		int epMove = ep.parseUci("e5d6");
		check("en passant available", epMove != 0 && ChessEngine.flag(epMove) == ChessEngine.FLAG_EP);
		eq("en passant SAN", "exd6", ep.san(epMove));
		ep.make(epMove);
		eq("captured pawn removed", 0, ep.piece(ChessEngine.parseSq("d5")));
		ChessEngine epLate = play(null, "e4", "a6", "e5", "d5", "Nf3", "Nf6");
		check("en passant expires", epLate.parseUci("e5d6") == 0);
		ChessEngine epPin = new ChessEngine("8/8/8/KPp4r/8/8/8/7k w - c6 0 1");
		check("en passant illegal when it exposes king", epPin.parseUci("b5c6") == 0);

		// ---------------------------------------------------------------- promotion
		ChessEngine pr = new ChessEngine("8/P7/8/8/8/8/8/k6K w - - 0 1");
		eq("4 promotion choices", 4, pr.legalFrom(ChessEngine.parseSq("a7")).size());
		int q = pr.parseUci("a7a8q");
		eq("promotion SAN with check", "a8=Q+", pr.san(q));
		pr.make(q);
		eq("queen placed", ChessEngine.QUEEN, pr.piece(ChessEngine.parseSq("a8")));
		pr.unmake();
		eq("pawn back after unmake", ChessEngine.PAWN, pr.piece(ChessEngine.parseSq("a7")));
		check("underpromotion to knight", pr.parseUci("a7a8n") != 0);

		// ---------------------------------------------------------------- SAN disambiguation
		ChessEngine dis = new ChessEngine("4k3/8/8/8/8/8/8/R4RK1 w - - 0 1");
		eq("rook file disambiguation", "Rad1", dis.san(dis.parseUci("a1d1")));
		ChessEngine dis2 = new ChessEngine("4k3/8/8/8/R7/8/8/R3K3 w - - 0 1");
		eq("rook rank disambiguation", "R1a2", dis2.san(dis2.parseUci("a1a2")));
		eq("castle SAN", "O-O", new ChessEngine("4k3/8/8/8/8/8/8/4K2R w K - 0 1").san(ChessEngine.move(4, 6, 0, ChessEngine.FLAG_CASTLE)));

		// ---------------------------------------------------------------- endings
		ChessEngine fool = play(null, "f3", "e5", "g4", "Qh4#");
		eq("fool's mate", ChessEngine.Status.CHECKMATE, fool.status());
		ChessEngine scholar = play(null, "e4", "e5", "Bc4", "Nc6", "Qh5", "Nf6");
		eq("scholar's mate SAN has #", "Qxf7#", scholar.san(scholar.parseUci("h5f7")));
		ChessEngine stale = new ChessEngine("7k/5Q2/6K1/8/8/8/8/8 b - - 0 1");
		eq("stalemate", ChessEngine.Status.STALEMATE, stale.status());
		ChessEngine fifty = new ChessEngine("4k3/8/8/8/8/8/8/R3K3 w - - 99 80");
		eq("not yet 50-move", ChessEngine.Status.ONGOING, fifty.status());
		fifty.make(fifty.parseUci("a1a2"));
		eq("50-move rule", ChessEngine.Status.FIFTY_MOVE, fifty.status());
		ChessEngine rep = play(null, "Nf3", "Nf6", "Ng1", "Ng8", "Nf3", "Nf6", "Ng1");
		eq("two-fold is not a draw", ChessEngine.Status.ONGOING, rep.status());
		rep.make(rep.parseSan("Ng8"));
		eq("threefold repetition", ChessEngine.Status.THREEFOLD, rep.status());
		eq("K v K", ChessEngine.Status.INSUFFICIENT, new ChessEngine("8/8/8/4k3/8/8/8/4K3 w - - 0 1").status());
		eq("K+B v K", ChessEngine.Status.INSUFFICIENT, new ChessEngine("8/8/8/4k3/8/8/8/2B1K3 w - - 0 1").status());
		eq("K+N v K", ChessEngine.Status.INSUFFICIENT, new ChessEngine("8/8/8/4k3/8/8/8/1N2K3 w - - 0 1").status());
		eq("K+B v K+B same colour", ChessEngine.Status.INSUFFICIENT, new ChessEngine("8/8/8/4k3/8/4b3/8/2B1K3 w - - 0 1").status());
		eq("K+B v K+B opposite colour is playable", ChessEngine.Status.ONGOING, new ChessEngine("8/8/8/4k3/8/5b2/8/2B1K3 w - - 0 1").status());
		eq("K+N+N is playable", ChessEngine.Status.ONGOING, new ChessEngine("8/8/8/4k3/8/8/8/1NN1K3 w - - 0 1").status());
		eq("K+P is playable", ChessEngine.Status.ONGOING, new ChessEngine("8/8/8/4k3/8/8/4P3/4K3 w - - 0 1").status());
		eq("fen round trip", kiwi, new ChessEngine(kiwi).fen());

		// ---------------------------------------------------------------- material and captures
		ChessEngine mat = play(null, "e4", "d5", "exd5", "Qxd5");
		eq("material even after trade", 0, mat.materialBalance());
		eq("white captured 1", 1, mat.capturedBy(ChessEngine.WHITE).size());
		eq("black captured 1", 1, mat.capturedBy(ChessEngine.BLACK).size());
		eq("uci of promotion", "a7a8q", ChessEngine.uci(ChessEngine.move(48, 56, ChessEngine.QUEEN, 0)));

		// ---------------------------------------------------------------- AI
		String mateIn1 = "6k1/5ppp/8/8/8/8/5PPP/3R2K1 w - - 0 1";
		for (ChessAi.Level lv : new ChessAi.Level[]{ChessAi.Level.MEDIUM, ChessAi.Level.HARD}) {
			ChessEngine e = new ChessEngine(mateIn1);
			int m = new ChessAi(lv, 1).choose(e);
			eq(lv + " finds back-rank mate", "d1d8", ChessEngine.uci(m));
			eq(lv + " leaves position untouched", mateIn1, e.fen());
		}
		String hanging = "4k3/8/8/3q4/8/8/8/3RK3 w - - 0 1";
		eq("MEDIUM takes hanging queen", "d1d5", ChessEngine.uci(new ChessAi(ChessAi.Level.MEDIUM, 2).choose(new ChessEngine(hanging))));
		eq("HARD takes hanging queen", "d1d5", ChessEngine.uci(new ChessAi(ChessAi.Level.HARD, 3).choose(new ChessEngine(hanging))));
		String defended = "4k3/2p5/3q4/8/8/8/8/3QK3 w - - 0 1";
		check("HARD does not trade queen for defended queen... or does it evenly", new ChessAi(ChessAi.Level.HARD, 4).choose(new ChessEngine(defended)) != 0);
		ChessEngine aiGame = new ChessEngine();
		ChessAi white = new ChessAi(ChessAi.Level.MEDIUM, 5), black = new ChessAi(ChessAi.Level.EASY, 6);
		boolean allLegal = true;
		int plies = 0;
		while (aiGame.status() == ChessEngine.Status.ONGOING && plies < 160) {
			int m = (aiGame.sideToMove() == 0 ? white : black).choose(aiGame);
			if (!aiGame.isLegal(m)) {
				allLegal = false;
				break;
			}
			aiGame.make(m);
			plies++;
		}
		check("AI self-play stays legal (" + plies + " plies, " + aiGame.status() + ")", allLegal);
		long th = System.currentTimeMillis();
		int hm = new ChessAi(ChessAi.Level.HARD, 7).choose(new ChessEngine(kiwi));
		long hardMs = System.currentTimeMillis() - th;
		check("HARD answers kiwipete legally within 4s (" + hardMs + " ms)", new ChessEngine(kiwi).isLegal(hm) && hardMs < 4000);
		int easyMove = new ChessAi(ChessAi.Level.EASY, 8).choose(new ChessEngine());
		check("EASY gives a legal opening move", new ChessEngine().isLegal(easyMove));
		check("no move when mated", new ChessAi(ChessAi.Level.HARD, 9).choose(fool) == 0);

		// ---------------------------------------------------------------- Elo and stats
		eq("equal ratings expected 0.5", 0.5, Elo.expected(1200, 1200));
		eq("win vs equal +16", 16, Elo.delta(1200, 1200, 1));
		eq("loss vs equal -16", -16, Elo.delta(1200, 1200, 0));
		eq("draw vs equal 0", 0, Elo.delta(1200, 1200, 0.5));
		eq("win vs 1600 +29", 29, Elo.delta(1200, 1600, 1));
		eq("draw vs 1600 +13", 13, Elo.delta(1200, 1600, 0.5));
		eq("loss vs 800 -29", -29, Elo.delta(1200, 800, 0));
		ChessStats s = new ChessStats();
		s.record("Steve", "Online", 1, "Checkmate", 30, "Blitz 3+2", 1200, true, 1L, "w");
		s.record("Steve", "Online", 1, "Resign", 20, "Blitz 3+2", 1216, true, 2L, "b");
		s.record("Alex", "Online", 0.5, "Stalemate", 50, "Untimed", 1300, true, 3L, "w");
		s.record("Alex", "Online", 0, "Timeout", 40, "Bullet 1+0", 1300, true, 4L, "b");
		s.record("Local", "Local", 1, "Checkmate", 10, "Untimed", 1200, false, 5L, "w");
		eq("W/L/D", "2/1/1", s.wins + "/" + s.losses + "/" + s.draws);
		eq("h2h Steve", "2-0-0", s.against("steve").line());
		eq("h2h Alex", "0-1-1", s.against("ALEX").line());
		eq("best streak", 2, s.bestStreak);
		eq("current streak", -1, s.streak);
		eq("history size incl. unrated", 5, s.history.size());
		eq("newest first", "Local", s.history.get(0).opponent);
		eq("rating = sum of deltas", 1200 + s.history.stream().mapToInt(m -> m.eloDelta).sum(), s.rating);
		eq("win rate", 50.0, s.winRate());

		// ---------------------------------------------------------------- clock
		ChessClock c = new ChessClock(TimeControl.BLITZ_3_2);
		c.start(0, 0);
		eq("white clock runs", 170_000L, c.left(0, 10_000));
		c.press(0, 10_000);
		eq("increment added", 172_000L, c.left(0, 10_000));
		eq("black clock runs", 175_000L, c.left(1, 15_000));
		eq("no flag yet", -1, c.flagged(15_000));
		eq("black flags", 1, c.flagged(10_000 + 180_001));
		eq("clock format", "2:52", TimeControl.format(172_000));
		eq("clock tenths", "0:09.5", TimeControl.format(9_500));
		eq("time control by id", TimeControl.RAPID_10_0, TimeControl.byId("r10"));

		// ---------------------------------------------------------------- whisper protocol
		String enc = ChessProtocol.encode("mv", "GLCHD", "g7k2a", "5", "e2e4", "178000");
		eq("encode", "~mcc1~mv:GLCHD:g7k2a:5:e2e4:178000", enc);
		ChessProtocol.Packet p = ChessProtocol.decodeLine("[Steve -> me] " + enc);
		check("decode line", p != null && p.type().equals("mv") && p.from().equals("GLCHD") && p.game().equals("g7k2a") && p.arg(1).equals("e2e4") && p.longArg(2, 0) == 178000L && p.intArg(0, -1) == 5);
		eq("command", "msg Steve ~mcc1~ch:GLCHD:abc123:z3:r:1250", ChessProtocol.command("msg", "Steve", "ch", "GLCHD", "abc123", "z3", "r", "1250"));
		check("reject unknown type", ChessProtocol.decode("zz:GLCHD:abc") == null);
		check("reject bad name", ChessProtocol.decode("mv:bad name!:abc:1") == null);
		check("reject bad game id", ChessProtocol.decode("mv:GLCHD:ABC/..:1") == null);
		check("reject short", ChessProtocol.decode("mv:GLCHD") == null);
		check("non-protocol line ignored", ChessProtocol.decodeLine("<Steve> hello") == null);
		check("server suffix ignored", ChessProtocol.decodeLine("Steve whispers: ~mcc1~rs:Steve:abc (click to reply)") != null);
		check("sender check passes", ChessProtocol.prefixNames("[Steve -> me] ~mcc1~rs:Steve:abc", "Steve"));
		check("sender check catches spoof", !ChessProtocol.prefixNames("[Alex -> me] ~mcc1~rs:Steve:abc", "Steve"));
		boolean threw = false;
		try {
			ChessProtocol.encode("mv", "GLCHD", "abc", "has space");
		} catch (IllegalArgumentException e) {
			threw = true;
		}
		check("encode rejects unsafe args", threw);
		String gid = ChessProtocol.newGameId(new java.util.Random(1));
		check("game ids are valid", ChessProtocol.decode("pi:GLCHD:" + gid) != null);

		System.out.println("RESULT: " + pass + " passed, " + fail + " failed (" + (System.currentTimeMillis() - t0) + " ms)");
		if (fail > 0) {
			System.exit(1);
		}
	}
}
