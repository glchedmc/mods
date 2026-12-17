package dev.glchd.chess.core;

import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;

/**
 * A complete, dependency-free chess rules engine (FIDE rules): legal move generation with pins and king safety,
 * castling with path/attack checks, en passant, promotion, check, checkmate, stalemate, the 50-move rule,
 * threefold repetition and insufficient material. Squares are 0 = a1 .. 63 = h8. Pieces are +type for White
 * and -type for Black. Moves are packed ints (see {@link #move}).
 */
public final class ChessEngine {
	public static final int EMPTY = 0, PAWN = 1, KNIGHT = 2, BISHOP = 3, ROOK = 4, QUEEN = 5, KING = 6;
	public static final int WHITE = 0, BLACK = 1;
	public static final int FLAG_NONE = 0, FLAG_EP = 1, FLAG_CASTLE = 2, FLAG_DOUBLE = 3;
	public static final String START_FEN = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1";
	public static final int[] VALUE = {0, 1, 3, 3, 5, 9, 0};

	public enum Status {
		ONGOING("In progress"), CHECKMATE("Checkmate"), STALEMATE("Stalemate"), FIFTY_MOVE("50-move rule"),
		THREEFOLD("Threefold repetition"), INSUFFICIENT("Insufficient material");

		public final String label;

		Status(String label) {
			this.label = label;
		}

		public boolean isDraw() {
			return this != ONGOING && this != CHECKMATE;
		}
	}

	private static final long[][] Z_PIECE = new long[13][64];
	private static final long[] Z_CASTLE = new long[16];
	private static final long[] Z_EP = new long[8];
	private static final long Z_SIDE;
	private static final int[][] KNIGHT_TO = new int[64][];
	private static final int[][] KING_TO = new int[64][];
	private static final int[][] DIAG = {{1, 1}, {1, -1}, {-1, 1}, {-1, -1}};
	private static final int[][] ORTHO = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};

	static {
		SplittableRandom r = new SplittableRandom(0x6C4D_C0FFEEL);
		for (long[] a : Z_PIECE) {
			for (int i = 0; i < 64; i++) {
				a[i] = r.nextLong();
			}
		}
		for (int i = 0; i < 16; i++) {
			Z_CASTLE[i] = r.nextLong();
		}
		for (int i = 0; i < 8; i++) {
			Z_EP[i] = r.nextLong();
		}
		Z_SIDE = r.nextLong();
		int[][] kn = {{1, 2}, {2, 1}, {2, -1}, {1, -2}, {-1, -2}, {-2, -1}, {-2, 1}, {-1, 2}};
		int[][] kg = {{1, 0}, {1, 1}, {0, 1}, {-1, 1}, {-1, 0}, {-1, -1}, {0, -1}, {1, -1}};
		for (int s = 0; s < 64; s++) {
			KNIGHT_TO[s] = jumps(s, kn);
			KING_TO[s] = jumps(s, kg);
		}
	}

	private static int[] jumps(int s, int[][] d) {
		int f = s & 7, rk = s >> 3;
		List<Integer> l = new ArrayList<>();
		for (int[] x : d) {
			int nf = f + x[0], nr = rk + x[1];
			if (nf >= 0 && nf < 8 && nr >= 0 && nr < 8) {
				l.add(nr * 8 + nf);
			}
		}
		return l.stream().mapToInt(Integer::intValue).toArray();
	}

	// ============================================================================================ state
	private final int[] b = new int[64];
	private int side;
	private int castle;
	private int ep = -1;
	private int halfmove;
	private int fullmove = 1;
	private long pieceHash;
	private final int[] kingSq = new int[2];

	// undo stack
	private int n;
	private int[] uMove = new int[256], uCap = new int[256], uCastle = new int[256], uEp = new int[256], uHalf = new int[256];
	private long[] uHash = new long[256];
	/** keys[i] = position key after i plies (keys[0] = start position). */
	private long[] keys = new long[257];

	public ChessEngine() {
		load(START_FEN);
	}

	public ChessEngine(String fen) {
		load(fen);
	}

	public ChessEngine copy() {
		ChessEngine e = new ChessEngine();
		System.arraycopy(b, 0, e.b, 0, 64);
		e.side = side;
		e.castle = castle;
		e.ep = ep;
		e.halfmove = halfmove;
		e.fullmove = fullmove;
		e.pieceHash = pieceHash;
		e.kingSq[0] = kingSq[0];
		e.kingSq[1] = kingSq[1];
		e.n = n;
		e.uMove = uMove.clone();
		e.uCap = uCap.clone();
		e.uCastle = uCastle.clone();
		e.uEp = uEp.clone();
		e.uHalf = uHalf.clone();
		e.uHash = uHash.clone();
		e.keys = keys.clone();
		return e;
	}

	// ============================================================================================ move packing
	public static int move(int from, int to, int promo, int flag) {
		return from | to << 6 | promo << 12 | flag << 15;
	}

	public static int from(int m) {
		return m & 63;
	}

	public static int to(int m) {
		return m >> 6 & 63;
	}

	public static int promo(int m) {
		return m >> 12 & 7;
	}

	public static int flag(int m) {
		return m >> 15 & 3;
	}

	public static int file(int sq) {
		return sq & 7;
	}

	public static int rank(int sq) {
		return sq >> 3;
	}

	public static String sqName(int sq) {
		return "" + (char) ('a' + file(sq)) + (char) ('1' + rank(sq));
	}

	public static int parseSq(String s) {
		if (s.length() != 2) {
			return -1;
		}
		int f = s.charAt(0) - 'a', r = s.charAt(1) - '1';
		return f < 0 || f > 7 || r < 0 || r > 7 ? -1 : r * 8 + f;
	}

	public static int colorOf(int piece) {
		return piece > 0 ? WHITE : BLACK;
	}

	private static int zi(int piece) {
		return piece > 0 ? piece : 6 - piece;
	}

	// ============================================================================================ accessors
	public int piece(int sq) {
		return b[sq];
	}

	public int sideToMove() {
		return side;
	}

	public int castling() {
		return castle;
	}

	public int epSquare() {
		return ep;
	}

	public int halfmoveClock() {
		return halfmove;
	}

	public int fullmoveNumber() {
		return fullmove;
	}

	public int plies() {
		return n;
	}

	public int kingSquare(int color) {
		return kingSq[color];
	}

	public int moveAt(int ply) {
		return uMove[ply];
	}

	public int lastMove() {
		return n > 0 ? uMove[n - 1] : 0;
	}

	public long key() {
		long k = pieceHash ^ Z_CASTLE[castle];
		if (ep >= 0 && epCapturable()) {
			k ^= Z_EP[file(ep)];
		}
		if (side == BLACK) {
			k ^= Z_SIDE;
		}
		return k;
	}

	/** En passant only changes the position (for repetition) when a pawn could actually capture. */
	private boolean epCapturable() {
		int pawn = side == WHITE ? PAWN : -PAWN;
		int from = side == WHITE ? ep - 8 : ep + 8;
		int f = file(ep);
		return f > 0 && b[from - 1] == pawn || f < 7 && b[from + 1] == pawn;
	}

	// ============================================================================================ FEN
	public void load(String fen) {
		String[] p = fen.trim().split("\\s+");
		java.util.Arrays.fill(b, 0);
		int r = 7, f = 0;
		for (char c : p[0].toCharArray()) {
			if (c == '/') {
				r--;
				f = 0;
			} else if (c >= '1' && c <= '8') {
				f += c - '0';
			} else {
				int t = "pnbrqk".indexOf(Character.toLowerCase(c)) + 1;
				if (t <= 0 || r < 0 || f > 7) {
					throw new IllegalArgumentException("bad FEN: " + fen);
				}
				b[r * 8 + f] = Character.isUpperCase(c) ? t : -t;
				f++;
			}
		}
		side = p.length > 1 && p[1].equals("b") ? BLACK : WHITE;
		castle = 0;
		if (p.length > 2) {
			for (char c : p[2].toCharArray()) {
				castle |= switch (c) {
					case 'K' -> 1;
					case 'Q' -> 2;
					case 'k' -> 4;
					case 'q' -> 8;
					default -> 0;
				};
			}
		}
		ep = p.length > 3 && !p[3].equals("-") ? parseSq(p[3]) : -1;
		halfmove = p.length > 4 ? Integer.parseInt(p[4]) : 0;
		fullmove = p.length > 5 ? Integer.parseInt(p[5]) : 1;
		pieceHash = 0;
		kingSq[0] = kingSq[1] = -1;
		for (int s = 0; s < 64; s++) {
			if (b[s] != 0) {
				pieceHash ^= Z_PIECE[zi(b[s])][s];
				if (Math.abs(b[s]) == KING) {
					kingSq[colorOf(b[s])] = s;
				}
			}
		}
		if (kingSq[0] < 0 || kingSq[1] < 0) {
			throw new IllegalArgumentException("FEN needs both kings: " + fen);
		}
		n = 0;
		keys[0] = key();
	}

	public String fen() {
		StringBuilder sb = new StringBuilder();
		for (int r = 7; r >= 0; r--) {
			int empty = 0;
			for (int f = 0; f < 8; f++) {
				int pc = b[r * 8 + f];
				if (pc == 0) {
					empty++;
					continue;
				}
				if (empty > 0) {
					sb.append(empty);
					empty = 0;
				}
				char c = " pnbrqk".charAt(Math.abs(pc));
				sb.append(pc > 0 ? Character.toUpperCase(c) : c);
			}
			if (empty > 0) {
				sb.append(empty);
			}
			if (r > 0) {
				sb.append('/');
			}
		}
		sb.append(side == WHITE ? " w " : " b ");
		String c = ((castle & 1) != 0 ? "K" : "") + ((castle & 2) != 0 ? "Q" : "") + ((castle & 4) != 0 ? "k" : "") + ((castle & 8) != 0 ? "q" : "");
		sb.append(c.isEmpty() ? "-" : c).append(' ').append(ep >= 0 ? sqName(ep) : "-").append(' ').append(halfmove).append(' ').append(fullmove);
		return sb.toString();
	}

	// ============================================================================================ attacks
	public boolean isAttacked(int sq, int by) {
		int f = file(sq);
		if (by == WHITE) {
			if (f < 7 && sq - 7 >= 0 && b[sq - 7] == PAWN) {
				return true;
			}
			if (f > 0 && sq - 9 >= 0 && b[sq - 9] == PAWN) {
				return true;
			}
		} else {
			if (f > 0 && sq + 7 < 64 && b[sq + 7] == -PAWN) {
				return true;
			}
			if (f < 7 && sq + 9 < 64 && b[sq + 9] == -PAWN) {
				return true;
			}
		}
		int sgn = by == WHITE ? 1 : -1;
		for (int t : KNIGHT_TO[sq]) {
			if (b[t] == sgn * KNIGHT) {
				return true;
			}
		}
		for (int t : KING_TO[sq]) {
			if (b[t] == sgn * KING) {
				return true;
			}
		}
		if (ray(sq, DIAG, sgn * BISHOP, sgn * QUEEN) || ray(sq, ORTHO, sgn * ROOK, sgn * QUEEN)) {
			return true;
		}
		return false;
	}

	private boolean ray(int sq, int[][] dirs, int p1, int p2) {
		int f0 = file(sq), r0 = rank(sq);
		for (int[] d : dirs) {
			int f = f0 + d[0], r = r0 + d[1];
			while (f >= 0 && f < 8 && r >= 0 && r < 8) {
				int pc = b[r * 8 + f];
				if (pc != 0) {
					if (pc == p1 || pc == p2) {
						return true;
					}
					break;
				}
				f += d[0];
				r += d[1];
			}
		}
		return false;
	}

	public boolean inCheck() {
		return isAttacked(kingSq[side], side ^ 1);
	}

	public boolean inCheck(int color) {
		return isAttacked(kingSq[color], color ^ 1);
	}

	// ============================================================================================ move generation
	/** Pseudo-legal moves (may leave own king in check). capturesOnly also keeps promotions. Returns the count. */
	public int pseudo(int[] out, boolean capturesOnly) {
		int c = 0;
		int sgn = side == WHITE ? 1 : -1;
		for (int s = 0; s < 64; s++) {
			int pc = b[s] * sgn;
			if (pc <= 0) {
				continue;
			}
			int f = file(s), r = rank(s);
			switch (pc) {
				case PAWN -> {
					int dir = side == WHITE ? 8 : -8;
					int last = side == WHITE ? 7 : 0;
					int start = side == WHITE ? 1 : 6;
					int one = s + dir;
					if (one >= 0 && one < 64 && b[one] == 0) {
						if (rank(one) == last) {
							c = promos(out, c, s, one);
						} else if (!capturesOnly) {
							out[c++] = move(s, one, 0, FLAG_NONE);
							int two = one + dir;
							if (r == start && b[two] == 0) {
								out[c++] = move(s, two, 0, FLAG_DOUBLE);
							}
						}
					}
					for (int df = -1; df <= 1; df += 2) {
						int tf = f + df;
						if (tf < 0 || tf > 7 || one < 0 || one >= 64) {
							continue;
						}
						int t = one + df;
						if (b[t] * sgn < 0) {
							if (rank(t) == last) {
								c = promos(out, c, s, t);
							} else {
								out[c++] = move(s, t, 0, FLAG_NONE);
							}
						} else if (t == ep && b[t] == 0) {
							out[c++] = move(s, t, 0, FLAG_EP);
						}
					}
				}
				case KNIGHT -> c = jumpsTo(out, c, s, KNIGHT_TO[s], sgn, capturesOnly);
				case KING -> {
					c = jumpsTo(out, c, s, KING_TO[s], sgn, capturesOnly);
					if (!capturesOnly) {
						c = castles(out, c);
					}
				}
				case BISHOP -> c = slide(out, c, s, DIAG, sgn, capturesOnly);
				case ROOK -> c = slide(out, c, s, ORTHO, sgn, capturesOnly);
				case QUEEN -> {
					c = slide(out, c, s, DIAG, sgn, capturesOnly);
					c = slide(out, c, s, ORTHO, sgn, capturesOnly);
				}
				default -> {
				}
			}
		}
		return c;
	}

	private static int promos(int[] out, int c, int s, int t) {
		out[c++] = move(s, t, QUEEN, FLAG_NONE);
		out[c++] = move(s, t, ROOK, FLAG_NONE);
		out[c++] = move(s, t, BISHOP, FLAG_NONE);
		out[c++] = move(s, t, KNIGHT, FLAG_NONE);
		return c;
	}

	private int jumpsTo(int[] out, int c, int s, int[] tos, int sgn, boolean capOnly) {
		for (int t : tos) {
			int pc = b[t] * sgn;
			if (pc < 0 || pc == 0 && !capOnly) {
				out[c++] = move(s, t, 0, FLAG_NONE);
			}
		}
		return c;
	}

	private int slide(int[] out, int c, int s, int[][] dirs, int sgn, boolean capOnly) {
		int f0 = file(s), r0 = rank(s);
		for (int[] d : dirs) {
			int f = f0 + d[0], r = r0 + d[1];
			while (f >= 0 && f < 8 && r >= 0 && r < 8) {
				int t = r * 8 + f;
				int pc = b[t] * sgn;
				if (pc == 0) {
					if (!capOnly) {
						out[c++] = move(s, t, 0, FLAG_NONE);
					}
				} else {
					if (pc < 0) {
						out[c++] = move(s, t, 0, FLAG_NONE);
					}
					break;
				}
				f += d[0];
				r += d[1];
			}
		}
		return c;
	}

	private int castles(int[] out, int c) {
		int base = side == WHITE ? 0 : 56;
		int k = side == WHITE ? KING : -KING;
		int rook = side == WHITE ? ROOK : -ROOK;
		int ks = side == WHITE ? 1 : 4, qs = side == WHITE ? 2 : 8;
		int them = side ^ 1;
		if (b[base + 4] != k) {
			return c;
		}
		if ((castle & ks) != 0 && b[base + 7] == rook && b[base + 5] == 0 && b[base + 6] == 0
			&& !isAttacked(base + 4, them) && !isAttacked(base + 5, them) && !isAttacked(base + 6, them)) {
			out[c++] = move(base + 4, base + 6, 0, FLAG_CASTLE);
		}
		if ((castle & qs) != 0 && b[base] == rook && b[base + 1] == 0 && b[base + 2] == 0 && b[base + 3] == 0
			&& !isAttacked(base + 4, them) && !isAttacked(base + 3, them) && !isAttacked(base + 2, them)) {
			out[c++] = move(base + 4, base + 2, 0, FLAG_CASTLE);
		}
		return c;
	}

	/** All legal moves for the side to move. */
	public int[] legalMoves() {
		int[] buf = new int[256];
		int c = pseudo(buf, false);
		int k = 0;
		for (int i = 0; i < c; i++) {
			int m = buf[i];
			make(m);
			boolean ok = !inCheck(side ^ 1);
			unmake();
			if (ok) {
				buf[k++] = m;
			}
		}
		return java.util.Arrays.copyOf(buf, k);
	}

	public List<Integer> legalFrom(int sq) {
		List<Integer> l = new ArrayList<>();
		for (int m : legalMoves()) {
			if (from(m) == sq) {
				l.add(m);
			}
		}
		return l;
	}

	public boolean isLegal(int m) {
		for (int x : legalMoves()) {
			if (x == m) {
				return true;
			}
		}
		return false;
	}

	// ============================================================================================ make / unmake
	private void put(int s, int pc) {
		if (b[s] != 0) {
			pieceHash ^= Z_PIECE[zi(b[s])][s];
		}
		b[s] = pc;
		if (pc != 0) {
			pieceHash ^= Z_PIECE[zi(pc)][s];
		}
	}

	private void grow() {
		int cap = uMove.length * 2;
		uMove = java.util.Arrays.copyOf(uMove, cap);
		uCap = java.util.Arrays.copyOf(uCap, cap);
		uCastle = java.util.Arrays.copyOf(uCastle, cap);
		uEp = java.util.Arrays.copyOf(uEp, cap);
		uHalf = java.util.Arrays.copyOf(uHalf, cap);
		uHash = java.util.Arrays.copyOf(uHash, cap);
		keys = java.util.Arrays.copyOf(keys, cap + 1);
	}

	/** Plays a (pseudo-)legal move. Call {@link #unmake()} to take it back. */
	public void make(int m) {
		if (n >= uMove.length) {
			grow();
		}
		int fr = from(m), to = to(m), fl = flag(m), pr = promo(m);
		int pc = b[fr];
		int cap = b[to];
		uMove[n] = m;
		uCastle[n] = castle;
		uEp[n] = ep;
		uHalf[n] = halfmove;
		uHash[n] = pieceHash;
		if (fl == FLAG_EP) {
			int cs = side == WHITE ? to - 8 : to + 8;
			cap = b[cs];
			put(cs, 0);
		}
		uCap[n] = cap;
		put(fr, 0);
		put(to, pr != 0 ? (side == WHITE ? pr : -pr) : pc);
		if (Math.abs(pc) == KING) {
			kingSq[side] = to;
			castle &= side == WHITE ? ~3 : ~12;
			if (fl == FLAG_CASTLE) {
				if (to > fr) {
					put(fr + 1, b[fr + 3]);
					put(fr + 3, 0);
				} else {
					put(fr - 1, b[fr - 4]);
					put(fr - 4, 0);
				}
			}
		}
		castle &= rightsMask(fr) & rightsMask(to);
		ep = fl == FLAG_DOUBLE ? (fr + to) / 2 : -1;
		halfmove = Math.abs(pc) == PAWN || cap != 0 ? 0 : halfmove + 1;
		if (side == BLACK) {
			fullmove++;
		}
		side ^= 1;
		n++;
		keys[n] = key();
	}

	private static int rightsMask(int sq) {
		return switch (sq) {
			case 0 -> ~2;
			case 7 -> ~1;
			case 56 -> ~8;
			case 63 -> ~4;
			default -> ~0;
		};
	}

	public void unmake() {
		if (n == 0) {
			return;
		}
		n--;
		int m = uMove[n];
		side ^= 1;
		if (side == BLACK) {
			fullmove--;
		}
		int fr = from(m), to = to(m), fl = flag(m), pr = promo(m);
		int pc = b[to];
		if (pr != 0) {
			pc = side == WHITE ? PAWN : -PAWN;
		}
		b[fr] = pc;
		b[to] = 0;
		int cap = uCap[n];
		if (fl == FLAG_EP) {
			b[side == WHITE ? to - 8 : to + 8] = cap;
		} else {
			b[to] = cap;
		}
		if (Math.abs(pc) == KING) {
			kingSq[side] = fr;
			if (fl == FLAG_CASTLE) {
				if (to > fr) {
					b[fr + 3] = b[fr + 1];
					b[fr + 1] = 0;
				} else {
					b[fr - 4] = b[fr - 1];
					b[fr - 1] = 0;
				}
			}
		}
		castle = uCastle[n];
		ep = uEp[n];
		halfmove = uHalf[n];
		pieceHash = uHash[n];
	}

	public int capturedAt(int ply) {
		return uCap[ply];
	}

	// ============================================================================================ game state
	public int repetitions() {
		long k = keys[n];
		int c = 0;
		for (int i = n; i >= 0 && i >= n - halfmove; i -= 2) {
			if (keys[i] == k) {
				c++;
			}
		}
		return c;
	}

	/** True if the current position already occurred since the last irreversible move (used by the AI). */
	public boolean repeatedOnce() {
		long k = keys[n];
		for (int i = n - 2; i >= 0 && i >= n - halfmove; i -= 2) {
			if (keys[i] == k) {
				return true;
			}
		}
		return false;
	}

	public boolean insufficientMaterial() {
		int minors = 0, knights = 0;
		int bishopColors = 0;
		for (int s = 0; s < 64; s++) {
			int t = Math.abs(b[s]);
			if (t == PAWN || t == ROOK || t == QUEEN) {
				return false;
			}
			if (t == KNIGHT) {
				minors++;
				knights++;
			} else if (t == BISHOP) {
				minors++;
				bishopColors |= 1 << ((file(s) + rank(s)) & 1);
			}
		}
		if (minors <= 1) {
			return true;
		}
		// only bishops, all on the same square colour
		return knights == 0 && bishopColors != 3;
	}

	public Status status() {
		if (legalMoves().length == 0) {
			return inCheck() ? Status.CHECKMATE : Status.STALEMATE;
		}
		if (insufficientMaterial()) {
			return Status.INSUFFICIENT;
		}
		if (repetitions() >= 3) {
			return Status.THREEFOLD;
		}
		if (halfmove >= 100) {
			return Status.FIFTY_MOVE;
		}
		return Status.ONGOING;
	}

	/** Material balance in pawns, White minus Black. */
	public int materialBalance() {
		int s = 0;
		for (int pc : b) {
			s += pc > 0 ? VALUE[pc] : -VALUE[-pc];
		}
		return s;
	}

	/** Pieces captured BY the given colour, in capture order (as signed pieces of the other colour). */
	public List<Integer> capturedBy(int color) {
		List<Integer> l = new ArrayList<>();
		for (int i = 0; i < n; i++) {
			int moverColor = colorOf(-uCap[i]);
			if (uCap[i] != 0 && moverColor == color) {
				l.add(uCap[i]);
			}
		}
		return l;
	}

	// ============================================================================================ notation
	public static String uci(int m) {
		String s = sqName(from(m)) + sqName(to(m));
		return promo(m) != 0 ? s + "..nbrq".charAt(promo(m)) : s;
	}

	/** Finds the legal move written in UCI (e2e4, e7e8q), or 0. */
	public int parseUci(String u) {
		if (u == null || u.length() < 4 || u.length() > 5) {
			return 0;
		}
		for (int m : legalMoves()) {
			if (uci(m).equals(u)) {
				return m;
			}
		}
		return 0;
	}

	/** Standard Algebraic Notation for a legal move in the current position (e.g. Nbd7, exd6, O-O, e8=Q#). */
	public String san(int m) {
		int[] legal = legalMoves();
		int fr = from(m), to = to(m);
		int pc = Math.abs(b[fr]);
		StringBuilder s = new StringBuilder();
		if (flag(m) == FLAG_CASTLE) {
			s.append(to > fr ? "O-O" : "O-O-O");
		} else {
			boolean capture = b[to] != 0 || flag(m) == FLAG_EP;
			if (pc == PAWN) {
				if (capture) {
					s.append((char) ('a' + file(fr)));
				}
			} else {
				s.append(" PNBRQK".charAt(pc));
				boolean any = false, sameFile = false, sameRank = false;
				for (int o : legal) {
					if (o != m && to(o) == to && from(o) != fr && Math.abs(b[from(o)]) == pc) {
						any = true;
						sameFile |= file(from(o)) == file(fr);
						sameRank |= rank(from(o)) == rank(fr);
					}
				}
				if (any) {
					if (!sameFile) {
						s.append((char) ('a' + file(fr)));
					} else if (!sameRank) {
						s.append((char) ('1' + rank(fr)));
					} else {
						s.append(sqName(fr));
					}
				}
			}
			if (capture) {
				s.append('x');
			}
			s.append(sqName(to));
			if (promo(m) != 0) {
				s.append('=').append(" PNBRQK".charAt(promo(m)));
			}
		}
		make(m);
		if (inCheck()) {
			s.append(legalMoves().length == 0 ? '#' : '+');
		}
		unmake();
		return s.toString();
	}

	/** Finds the legal move with this SAN (tolerates missing +/#), or 0. */
	public int parseSan(String san) {
		String want = san.replace("+", "").replace("#", "").replace("0-0-0", "O-O-O").replace("0-0", "O-O");
		for (int m : legalMoves()) {
			if (san(m).replace("+", "").replace("#", "").equals(want)) {
				return m;
			}
		}
		return 0;
	}
}
