package dev.glchd.oceanbattleship.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * A 10x10 fleet board: ship placement (bounds, overlap) and incoming shots (miss / hit / sunk).
 * Columns are 0..9 (A..J), rows 0..9 (1..10). Index = row * 10 + col.
 */
public final class Board {
	public static final int SIZE = 10;
	public static final int CELLS = SIZE * SIZE;

	public static final int UNKNOWN = 0;
	public static final int MISS = 1;
	public static final int HIT = 2;

	/** One placed ship. */
	public static final class Ship {
		public final ShipType type;
		public final int col;
		public final int row;
		public final boolean horizontal;
		public final int[] cells;
		int hits;

		Ship(ShipType type, int col, int row, boolean horizontal) {
			this.type = type;
			this.col = col;
			this.row = row;
			this.horizontal = horizontal;
			this.cells = cellsFor(type, col, row, horizontal);
		}

		public boolean isSunk() {
			return hits >= type.length;
		}

		public int hits() {
			return hits;
		}
	}

	/** Outcome of a shot. */
	public static final class ShotOutcome {
		public final int cell;
		public final boolean alreadyShot;
		public final boolean hit;
		public final ShipType sunk; // non-null if this shot sank a ship
		public final int[] sunkCells;

		ShotOutcome(int cell, boolean alreadyShot, boolean hit, ShipType sunk, int[] sunkCells) {
			this.cell = cell;
			this.alreadyShot = alreadyShot;
			this.hit = hit;
			this.sunk = sunk;
			this.sunkCells = sunkCells;
		}
	}

	private final int[] shipAt = new int[CELLS]; // ship index or -1
	private final int[] shots = new int[CELLS];
	private final Ship[] ships = new Ship[ShipType.values().length];

	public Board() {
		clear();
	}

	public static int col(int cell) { return cell % SIZE; }
	public static int row(int cell) { return cell / SIZE; }
	public static int cell(int col, int row) { return row * SIZE + col; }
	public static boolean inBounds(int col, int row) { return col >= 0 && col < SIZE && row >= 0 && row < SIZE; }

	public static String label(int cell) {
		return "" + (char) ('A' + col(cell)) + (row(cell) + 1);
	}

	public static int[] cellsFor(ShipType type, int col, int row, boolean horizontal) {
		int[] out = new int[type.length];
		for (int i = 0; i < type.length; i++) {
			int c = horizontal ? col + i : col;
			int r = horizontal ? row : row + i;
			out[i] = inBounds(c, r) ? cell(c, r) : -1;
		}
		return out;
	}

	/** True if the ship fits on the board and does not overlap another ship. */
	public boolean canPlace(ShipType type, int col, int row, boolean horizontal) {
		if (type == null || !inBounds(col, row)) {
			return false;
		}
		int endC = horizontal ? col + type.length - 1 : col;
		int endR = horizontal ? row : row + type.length - 1;
		if (!inBounds(endC, endR)) {
			return false;
		}
		for (int i = 0; i < type.length; i++) {
			int c = horizontal ? col + i : col;
			int r = horizontal ? row : row + i;
			int occ = shipAt[cell(c, r)];
			if (occ >= 0 && ships[occ] != null && ships[occ].type != type) {
				return false;
			}
		}
		return true;
	}

	/** Places (or moves) a ship. Returns false and changes nothing if the placement is invalid. */
	public boolean place(ShipType type, int col, int row, boolean horizontal) {
		if (!canPlace(type, col, row, horizontal)) {
			return false;
		}
		remove(type);
		Ship s = new Ship(type, col, row, horizontal);
		ships[type.ordinal()] = s;
		for (int c : s.cells) {
			shipAt[c] = type.ordinal();
		}
		return true;
	}

	public void remove(ShipType type) {
		Ship s = ships[type.ordinal()];
		if (s == null) {
			return;
		}
		for (int c : s.cells) {
			if (shipAt[c] == type.ordinal()) {
				shipAt[c] = -1;
			}
		}
		ships[type.ordinal()] = null;
	}

	public void clear() {
		for (int i = 0; i < CELLS; i++) {
			shipAt[i] = -1;
			shots[i] = UNKNOWN;
		}
		for (int i = 0; i < ships.length; i++) {
			ships[i] = null;
		}
	}

	public Ship ship(ShipType type) {
		return ships[type.ordinal()];
	}

	public boolean isPlaced(ShipType type) {
		return ships[type.ordinal()] != null;
	}

	public int placedCount() {
		int n = 0;
		for (Ship s : ships) {
			if (s != null) n++;
		}
		return n;
	}

	public boolean allPlaced() {
		return placedCount() == ships.length;
	}

	public List<Ship> ships() {
		List<Ship> out = new ArrayList<>();
		for (Ship s : ships) {
			if (s != null) out.add(s);
		}
		return out;
	}

	/** Places every ship at random legal positions (replaces any existing placement). */
	public void autoPlace(Random rng) {
		clear();
		ShipType[] order = ShipType.values();
		for (int attempt = 0; attempt < 1000; attempt++) {
			clear();
			boolean ok = true;
			for (ShipType t : order) {
				boolean placed = false;
				for (int tries = 0; tries < 300 && !placed; tries++) {
					boolean h = rng.nextBoolean();
					int c = rng.nextInt(SIZE);
					int r = rng.nextInt(SIZE);
					placed = place(t, c, r, h);
				}
				if (!placed) {
					ok = false;
					break;
				}
			}
			if (ok) {
				return;
			}
		}
		throw new IllegalStateException("auto-placement failed");
	}

	/** True if placement is internally consistent: all 5 ships placed, correct lengths, in bounds, no overlaps. */
	public boolean validatePlacement() {
		int[] count = new int[CELLS];
		for (ShipType t : ShipType.values()) {
			Ship s = ships[t.ordinal()];
			if (s == null || s.cells.length != t.length) {
				return false;
			}
			for (int c : s.cells) {
				if (c < 0 || c >= CELLS) return false;
				count[c]++;
			}
			// straight line check
			int c0 = col(s.cells[0]), r0 = row(s.cells[0]);
			for (int i = 1; i < s.cells.length; i++) {
				int c = col(s.cells[i]), r = row(s.cells[i]);
				if (s.horizontal ? (r != r0 || c != c0 + i) : (c != c0 || r != r0 + i)) return false;
			}
		}
		int total = 0;
		for (int c : count) {
			if (c > 1) return false;
			total += c;
		}
		return total == ShipType.TOTAL_SEGMENTS;
	}

	public int shipIndexAt(int cell) {
		return shipAt[cell];
	}

	public boolean hasShip(int cell) {
		return shipAt[cell] >= 0;
	}

	public int shotAt(int cell) {
		return shots[cell];
	}

	public boolean wasShot(int cell) {
		return shots[cell] != UNKNOWN;
	}

	/** Fires at a cell. A repeat shot is reported and changes nothing. */
	public ShotOutcome shoot(int cell) {
		if (cell < 0 || cell >= CELLS || shots[cell] != UNKNOWN) {
			return new ShotOutcome(cell, true, false, null, null);
		}
		int si = shipAt[cell];
		if (si < 0) {
			shots[cell] = MISS;
			return new ShotOutcome(cell, false, false, null, null);
		}
		shots[cell] = HIT;
		Ship s = ships[si];
		s.hits++;
		if (s.isSunk()) {
			return new ShotOutcome(cell, false, true, s.type, s.cells.clone());
		}
		return new ShotOutcome(cell, false, true, null, null);
	}

	public boolean isSunkCell(int cell) {
		int si = shipAt[cell];
		return si >= 0 && ships[si] != null && ships[si].isSunk();
	}

	public int shipsRemaining() {
		int n = 0;
		for (Ship s : ships) {
			if (s != null && !s.isSunk()) n++;
		}
		return n;
	}

	public int shipsSunk() {
		int n = 0;
		for (Ship s : ships) {
			if (s != null && s.isSunk()) n++;
		}
		return n;
	}

	/** All ships placed and sunk. */
	public boolean allSunk() {
		if (!allPlaced()) return false;
		for (Ship s : ships) {
			if (!s.isSunk()) return false;
		}
		return true;
	}

	public int shotCount() {
		int n = 0;
		for (int s : shots) if (s != UNKNOWN) n++;
		return n;
	}

	public int hitCount() {
		int n = 0;
		for (int s : shots) if (s == HIT) n++;
		return n;
	}

	/** Copy of the shot grid as seen by the opponent. */
	public int[] shotGrid() {
		return shots.clone();
	}
}
