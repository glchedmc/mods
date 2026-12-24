package dev.glchd.oceanbattleship.core;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;

/**
 * Battleship opponent. It only ever sees the shot results on the target board (never the hidden ships),
 * except that a sunk ship is announced together with its cells, as in classic Battleship.
 *
 * <ul>
 *   <li>EASY: random unshot squares.</li>
 *   <li>MEDIUM: hunt-and-target. Random hunting; after a hit it targets the four neighbours, and once two hits
 *       line up it follows the ship's axis.</li>
 *   <li>HARD: parity (checkerboard) hunting with a probability-density map, plus axis-locked targeting that
 *       finishes wounded ships cleanly.</li>
 * </ul>
 */
public final class BattleshipAI {
	private final Difficulty difficulty;
	private final Random rng;
	private final int[] view = new int[Board.CELLS]; // UNKNOWN / MISS / HIT / SUNK
	private static final int SUNK = 3;
	private final boolean[] sunkShip = new boolean[ShipType.values().length];

	public BattleshipAI(Difficulty difficulty, Random rng) {
		this.difficulty = difficulty == null ? Difficulty.MEDIUM : difficulty;
		this.rng = rng;
	}

	public Difficulty difficulty() {
		return difficulty;
	}

	/** Records the result of our own shot. */
	public void observe(Board.ShotOutcome o) {
		if (o.alreadyShot) {
			return;
		}
		view[o.cell] = o.hit ? Board.HIT : Board.MISS;
		if (o.sunk != null) {
			sunkShip[o.sunk.ordinal()] = true;
			for (int c : o.sunkCells) {
				view[c] = SUNK;
			}
		}
	}

	public int viewAt(int cell) {
		return view[cell];
	}

	private List<Integer> remainingLengths() {
		List<Integer> out = new ArrayList<>();
		for (ShipType t : ShipType.values()) {
			if (!sunkShip[t.ordinal()]) {
				out.add(t.length);
			}
		}
		return out;
	}

	private boolean open(int c) {
		return view[c] == Board.UNKNOWN;
	}

	/** Chooses the next cell to fire at; always an unshot cell while any remain. */
	public int chooseShot() {
		List<Integer> candidates = new ArrayList<>();
		switch (difficulty) {
			case EASY -> {
				for (int c = 0; c < Board.CELLS; c++) if (open(c)) candidates.add(c);
			}
			case MEDIUM -> {
				candidates.addAll(mediumTargets());
				if (candidates.isEmpty()) {
					for (int c = 0; c < Board.CELLS; c++) if (open(c)) candidates.add(c);
				}
			}
			case HARD -> {
				return hardShot();
			}
		}
		if (candidates.isEmpty()) {
			return -1;
		}
		return candidates.get(rng.nextInt(candidates.size()));
	}

	/** Groups of orthogonally connected unsunk hits. */
	private List<List<Integer>> woundedGroups() {
		boolean[] seen = new boolean[Board.CELLS];
		List<List<Integer>> groups = new ArrayList<>();
		for (int c = 0; c < Board.CELLS; c++) {
			if (view[c] != Board.HIT || seen[c]) continue;
			List<Integer> g = new ArrayList<>();
			java.util.ArrayDeque<Integer> q = new java.util.ArrayDeque<>();
			q.add(c);
			seen[c] = true;
			while (!q.isEmpty()) {
				int x = q.poll();
				g.add(x);
				for (int n : neighbours(x)) {
					if (view[n] == Board.HIT && !seen[n]) {
						seen[n] = true;
						q.add(n);
					}
				}
			}
			groups.add(g);
		}
		return groups;
	}

	static int[] neighbours(int c) {
		int col = Board.col(c), row = Board.row(c);
		int[] tmp = new int[4];
		int n = 0;
		if (row > 0) tmp[n++] = c - Board.SIZE;
		if (row < Board.SIZE - 1) tmp[n++] = c + Board.SIZE;
		if (col > 0) tmp[n++] = c - 1;
		if (col < Board.SIZE - 1) tmp[n++] = c + 1;
		return Arrays.copyOf(tmp, n);
	}

	private List<Integer> mediumTargets() {
		List<Integer> out = new ArrayList<>();
		for (List<Integer> g : woundedGroups()) {
			if (g.size() >= 2) {
				// axis aligned? all same row or same column
				boolean sameRow = true, sameCol = true;
				for (int x : g) {
					sameRow &= Board.row(x) == Board.row(g.get(0));
					sameCol &= Board.col(x) == Board.col(g.get(0));
				}
				if (sameRow || sameCol) {
					int min = g.stream().mapToInt(Integer::intValue).min().getAsInt();
					int max = g.stream().mapToInt(Integer::intValue).max().getAsInt();
					int step = sameRow ? 1 : Board.SIZE;
					int before = min - step, after = max + step;
					if (before >= 0 && (step == Board.SIZE || Board.row(before) == Board.row(min)) && open(before)) out.add(before);
					if (after < Board.CELLS && (step == Board.SIZE || Board.row(after) == Board.row(max)) && open(after)) out.add(after);
					if (!out.isEmpty()) continue;
				}
			}
			for (int x : g) {
				for (int n : neighbours(x)) {
					if (open(n) && !out.contains(n)) out.add(n);
				}
			}
		}
		return out;
	}

	private int hardShot() {
		List<List<Integer>> groups = woundedGroups();
		double[] density = density(!groups.isEmpty());
		if (!groups.isEmpty()) {
			// Axis-locked finish: if a wounded group is a line, prefer its open ends.
			List<Integer> ends = new ArrayList<>();
			for (List<Integer> g : groups) {
				if (g.size() < 2) continue;
				boolean sameRow = true, sameCol = true;
				for (int x : g) {
					sameRow &= Board.row(x) == Board.row(g.get(0));
					sameCol &= Board.col(x) == Board.col(g.get(0));
				}
				if (!(sameRow || sameCol)) continue;
				int min = g.stream().mapToInt(Integer::intValue).min().getAsInt();
				int max = g.stream().mapToInt(Integer::intValue).max().getAsInt();
				int step = sameRow ? 1 : Board.SIZE;
				int before = min - step, after = max + step;
				if (before >= 0 && (step == Board.SIZE || Board.row(before) == Board.row(min)) && open(before)) ends.add(before);
				if (after < Board.CELLS && (step == Board.SIZE || Board.row(after) == Board.row(max)) && open(after)) ends.add(after);
			}
			if (!ends.isEmpty()) {
				return best(ends, density);
			}
			// otherwise best open neighbour of any wounded hit
			List<Integer> nb = new ArrayList<>();
			for (List<Integer> g : groups) {
				for (int x : g) {
					for (int n : neighbours(x)) {
						if (open(n) && !nb.contains(n)) nb.add(n);
					}
				}
			}
			if (!nb.isEmpty()) {
				return best(nb, density);
			}
		}
		// Hunt: parity checkerboard. Step = smallest remaining ship (always >= 2 here, so parity 2).
		int minLen = remainingLengths().stream().mapToInt(Integer::intValue).min().orElse(2);
		int parity = Math.max(2, minLen);
		List<Integer> hunt = new ArrayList<>();
		for (int c = 0; c < Board.CELLS; c++) {
			if (open(c) && (Board.col(c) + Board.row(c)) % parity == 0) hunt.add(c);
		}
		if (hunt.isEmpty()) {
			for (int c = 0; c < Board.CELLS; c++) if (open(c)) hunt.add(c);
		}
		if (hunt.isEmpty()) return -1;
		return best(hunt, density);
	}

	private int best(List<Integer> cells, double[] density) {
		double max = Double.NEGATIVE_INFINITY;
		for (int c : cells) max = Math.max(max, density[c]);
		List<Integer> ties = new ArrayList<>();
		for (int c : cells) if (density[c] >= max - 1e-9) ties.add(c);
		return ties.get(rng.nextInt(ties.size()));
	}

	/**
	 * Probability density: counts every placement of every remaining ship consistent with the observations.
	 * Placements may not cover misses or sunk cells. In target mode, placements covering unsunk hits get a big weight.
	 */
	private double[] density(boolean targetMode) {
		double[] d = new double[Board.CELLS];
		for (int len : remainingLengths()) {
			for (int h = 0; h < 2; h++) {
				boolean horiz = h == 0;
				for (int row = 0; row < Board.SIZE; row++) {
					for (int col = 0; col < Board.SIZE; col++) {
						int endC = horiz ? col + len - 1 : col;
						int endR = horiz ? row : row + len - 1;
						if (endC >= Board.SIZE || endR >= Board.SIZE) continue;
						boolean ok = true;
						int hitsCovered = 0;
						int[] cells = new int[len];
						for (int i = 0; i < len; i++) {
							int c = Board.cell(horiz ? col + i : col, horiz ? row : row + i);
							cells[i] = c;
							if (view[c] == Board.MISS || view[c] == SUNK) { ok = false; break; }
							if (view[c] == Board.HIT) hitsCovered++;
						}
						if (!ok) continue;
						double w = 1.0;
						if (targetMode) {
							w = hitsCovered > 0 ? 1000.0 * hitsCovered * hitsCovered : 1.0;
						}
						for (int c : cells) {
							if (open(c)) d[c] += w;
						}
					}
				}
			}
		}
		return d;
	}
}
