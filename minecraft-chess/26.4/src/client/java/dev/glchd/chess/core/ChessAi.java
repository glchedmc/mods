package dev.glchd.chess.core;

import java.util.Random;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Built-in computer opponent. Easy: one-ply greedy with lots of noise and the odd random move. Medium: depth-2
 * alpha-beta with piece-square tables and a capture search. Hard: iterative deepening to depth 4 (time-capped)
 * with move ordering and quiescence. Works on its own copy of the position, so it can run on a background thread.
 */
public final class ChessAi {
	public enum Level {
		EASY("Easy", 800), MEDIUM("Medium", 1200), HARD("Hard", 1600);

		public final String label;
		public final int rating;

		Level(String label, int rating) {
			this.label = label;
			this.rating = rating;
		}
	}

	private static final int MATE = 100_000;
	private static final int INF = 1_000_000;
	private static final int[] PV = {0, 100, 320, 330, 500, 900, 0};

	// Piece-square tables from White's side, written rank 8 first (index = (7 - rank) * 8 + file).
	private static final int[] PST_P = {
		0, 0, 0, 0, 0, 0, 0, 0,
		50, 50, 50, 50, 50, 50, 50, 50,
		10, 10, 20, 30, 30, 20, 10, 10,
		5, 5, 10, 25, 25, 10, 5, 5,
		0, 0, 0, 20, 20, 0, 0, 0,
		5, -5, -10, 0, 0, -10, -5, 5,
		5, 10, 10, -20, -20, 10, 10, 5,
		0, 0, 0, 0, 0, 0, 0, 0};
	private static final int[] PST_N = {
		-50, -40, -30, -30, -30, -30, -40, -50,
		-40, -20, 0, 0, 0, 0, -20, -40,
		-30, 0, 10, 15, 15, 10, 0, -30,
		-30, 5, 15, 20, 20, 15, 5, -30,
		-30, 0, 15, 20, 20, 15, 0, -30,
		-30, 5, 10, 15, 15, 10, 5, -30,
		-40, -20, 0, 5, 5, 0, -20, -40,
		-50, -40, -30, -30, -30, -30, -40, -50};
	private static final int[] PST_B = {
		-20, -10, -10, -10, -10, -10, -10, -20,
		-10, 0, 0, 0, 0, 0, 0, -10,
		-10, 0, 5, 10, 10, 5, 0, -10,
		-10, 5, 5, 10, 10, 5, 5, -10,
		-10, 0, 10, 10, 10, 10, 0, -10,
		-10, 10, 10, 10, 10, 10, 10, -10,
		-10, 5, 0, 0, 0, 0, 5, -10,
		-20, -10, -10, -10, -10, -10, -10, -20};
	private static final int[] PST_R = {
		0, 0, 0, 0, 0, 0, 0, 0,
		5, 10, 10, 10, 10, 10, 10, 5,
		-5, 0, 0, 0, 0, 0, 0, -5,
		-5, 0, 0, 0, 0, 0, 0, -5,
		-5, 0, 0, 0, 0, 0, 0, -5,
		-5, 0, 0, 0, 0, 0, 0, -5,
		-5, 0, 0, 0, 0, 0, 0, -5,
		0, 0, 0, 5, 5, 0, 0, 0};
	private static final int[] PST_Q = {
		-20, -10, -10, -5, -5, -10, -10, -20,
		-10, 0, 0, 0, 0, 0, 0, -10,
		-10, 0, 5, 5, 5, 5, 0, -10,
		-5, 0, 5, 5, 5, 5, 0, -5,
		0, 0, 5, 5, 5, 5, 0, -5,
		-10, 5, 5, 5, 5, 5, 0, -10,
		-10, 0, 5, 0, 0, 0, 0, -10,
		-20, -10, -10, -5, -5, -10, -10, -20};
	private static final int[] PST_K = {
		-30, -40, -40, -50, -50, -40, -40, -30,
		-30, -40, -40, -50, -50, -40, -40, -30,
		-30, -40, -40, -50, -50, -40, -40, -30,
		-30, -40, -40, -50, -50, -40, -40, -30,
		-20, -30, -30, -40, -40, -30, -30, -20,
		-10, -20, -20, -20, -20, -20, -20, -10,
		20, 20, 0, 0, 0, 0, 20, 20,
		20, 30, 10, 0, 0, 10, 30, 20};
	private static final int[] PST_K_END = {
		-50, -40, -30, -20, -20, -30, -40, -50,
		-30, -20, -10, 0, 0, -10, -20, -30,
		-30, -10, 20, 30, 30, 20, -10, -30,
		-30, -10, 30, 40, 40, 30, -10, -30,
		-30, -10, 30, 40, 40, 30, -10, -30,
		-30, -10, 20, 30, 30, 20, -10, -30,
		-30, -30, 0, 0, 0, 0, -30, -30,
		-50, -30, -30, -30, -30, -30, -30, -50};
	private static final int[][] PST = {null, PST_P, PST_N, PST_B, PST_R, PST_Q, PST_K};

	private final Level level;
	private final Random rnd;
	private final AtomicBoolean cancel = new AtomicBoolean();
	private long deadline;
	private boolean outOfTime;
	public long nodes;

	public ChessAi(Level level, long seed) {
		this.level = level;
		this.rnd = new Random(seed);
	}

	public void cancel() {
		cancel.set(true);
	}

	/** Static evaluation in centipawns from the side to move's point of view. */
	public static int evaluate(ChessEngine e) {
		int score = 0, nonPawn = 0;
		for (int s = 0; s < 64; s++) {
			int pc = e.piece(s);
			if (pc != 0 && Math.abs(pc) != ChessEngine.KING && Math.abs(pc) != ChessEngine.PAWN) {
				nonPawn += PV[Math.abs(pc)];
			}
		}
		boolean endgame = nonPawn <= 1300;
		for (int s = 0; s < 64; s++) {
			int pc = e.piece(s);
			if (pc == 0) {
				continue;
			}
			int t = Math.abs(pc);
			int f = s & 7, r = s >> 3;
			int idx = pc > 0 ? (7 - r) * 8 + f : r * 8 + f;
			int[] table = t == ChessEngine.KING && endgame ? PST_K_END : PST[t];
			int v = PV[t] + table[idx];
			score += pc > 0 ? v : -v;
		}
		return e.sideToMove() == ChessEngine.WHITE ? score : -score;
	}

	/** Picks a move for the side to move, or 0 if there is none. Does not change the given engine. */
	public int choose(ChessEngine position) {
		ChessEngine e = position.copy();
		int[] legal = e.legalMoves();
		if (legal.length == 0) {
			return 0;
		}
		if (legal.length == 1) {
			return legal[0];
		}
		return switch (level) {
			case EASY -> easy(e, legal);
			case MEDIUM -> searchRoot(e, legal, 2, 2, 4_000, 12);
			case HARD -> searchRoot(e, legal, 3, 4, 2_500, 0);
		};
	}

	private int easy(ChessEngine e, int[] legal) {
		if (rnd.nextInt(100) < 22) {
			return legal[rnd.nextInt(legal.length)];
		}
		int best = legal[0], bestScore = -INF;
		for (int m : legal) {
			e.make(m);
			int s = -evaluate(e);
			if (e.legalMoves().length == 0 && e.inCheck()) {
				s = MATE;
			}
			e.unmake();
			s += rnd.nextInt(301) - 150;
			if (s > bestScore) {
				bestScore = s;
				best = m;
			}
		}
		return best;
	}

	private int searchRoot(ChessEngine e, int[] legal, int minDepth, int maxDepth, long budgetMs, int noise) {
		deadline = System.currentTimeMillis() + budgetMs;
		order(e, legal, legal.length, 0);
		int best = legal[0];
		for (int depth = 1; depth <= maxDepth; depth++) {
			outOfTime = false;
			int alpha = -INF, depthBest = 0, bestScore = -INF;
			for (int m : legal) {
				e.make(m);
				// with noise every root move needs an exact score (full window), otherwise fail-hard bounds plus noise would win
				int s = -search(e, depth - 1, -INF, noise > 0 ? INF : -alpha, 1, depth >= minDepth);
				e.unmake();
				if (outOfTime || cancel.get()) {
					break;
				}
				if (noise > 0 && Math.abs(s) < MATE - 1000) {
					s += rnd.nextInt(noise * 2 + 1) - noise;
				}
				if (s > bestScore) {
					bestScore = s;
					depthBest = m;
				}
				alpha = Math.max(alpha, s);
			}
			if (outOfTime || cancel.get()) {
				break;
			}
			best = depthBest;
			// search the best move first next iteration
			for (int i = 0; i < legal.length; i++) {
				if (legal[i] == best) {
					System.arraycopy(legal, 0, legal, 1, i);
					legal[0] = best;
					break;
				}
			}
			if (bestScore >= MATE - 100) {
				break;
			}
		}
		return best;
	}

	private int search(ChessEngine e, int depth, int alpha, int beta, int ply, boolean timed) {
		nodes++;
		if ((nodes & 1023) == 0 && (timed && System.currentTimeMillis() > deadline || cancel.get())) {
			outOfTime = true;
		}
		if (outOfTime) {
			return 0;
		}
		if (e.halfmoveClock() >= 100 || e.repeatedOnce() || e.insufficientMaterial()) {
			return 0;
		}
		if (depth <= 0) {
			return quiesce(e, alpha, beta, 0);
		}
		int[] moves = new int[256];
		int c = e.pseudo(moves, false);
		order(e, moves, c, 0);
		int legal = 0;
		int me = e.sideToMove();
		for (int i = 0; i < c; i++) {
			e.make(moves[i]);
			if (e.inCheck(me)) {
				e.unmake();
				continue;
			}
			legal++;
			int s = -search(e, depth - 1, -beta, -alpha, ply + 1, timed);
			e.unmake();
			if (s >= beta) {
				return beta;
			}
			if (s > alpha) {
				alpha = s;
			}
		}
		if (legal == 0) {
			return e.inCheck() ? -MATE + ply : 0;
		}
		return alpha;
	}

	private int quiesce(ChessEngine e, int alpha, int beta, int qply) {
		nodes++;
		int stand = evaluate(e);
		if (stand >= beta) {
			return beta;
		}
		if (stand > alpha) {
			alpha = stand;
		}
		if (qply >= 6) {
			return alpha;
		}
		int[] moves = new int[128];
		int c = e.pseudo(moves, true);
		order(e, moves, c, 0);
		int me = e.sideToMove();
		for (int i = 0; i < c; i++) {
			e.make(moves[i]);
			if (e.inCheck(me)) {
				e.unmake();
				continue;
			}
			int s = -quiesce(e, -beta, -alpha, qply + 1);
			e.unmake();
			if (s >= beta) {
				return beta;
			}
			if (s > alpha) {
				alpha = s;
			}
		}
		return alpha;
	}

	/** MVV-LVA: promotions, then big captures by small pieces, then quiet moves. */
	private static void order(ChessEngine e, int[] m, int c, int unused) {
		int[] score = new int[c];
		for (int i = 0; i < c; i++) {
			int victim = Math.abs(e.piece(ChessEngine.to(m[i])));
			if (ChessEngine.flag(m[i]) == ChessEngine.FLAG_EP) {
				victim = ChessEngine.PAWN;
			}
			int attacker = Math.abs(e.piece(ChessEngine.from(m[i])));
			int s = 0;
			if (ChessEngine.promo(m[i]) != 0) {
				s += 800 + PV[ChessEngine.promo(m[i])];
			}
			if (victim != 0) {
				s += 1000 + PV[victim] * 10 - PV[attacker] / 10;
			}
			score[i] = s;
		}
		for (int i = 1; i < c; i++) {
			int mv = m[i], sc = score[i], j = i - 1;
			while (j >= 0 && score[j] < sc) {
				m[j + 1] = m[j];
				score[j + 1] = score[j];
				j--;
			}
			m[j + 1] = mv;
			score[j + 1] = sc;
		}
	}
}
