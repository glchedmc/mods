package dev.glchd.oceanbattleship.core;

/**
 * Online 1v1 Battleship (pure Java). Each player owns their fleet board privately; the defender is authoritative for
 * hit/miss/sunk answers. Shots are answered with rs:<hit|miss|sunk>:<shipId>:<x>:<y>[:<sunk cells>].
 */
public final class OnlineMatch {
	public enum Phase { PLACEMENT, WAITING, BATTLE, OVER }

	public final String opponent;
	public final String gameId;
	public final boolean host;
	public final Board mine = new Board();
	/** Shots I fired at the opponent: 0 unknown, 1 miss, 2 hit, 3 sunk. */
	public final int[] enemy = new int[Board.CELLS];
	public final boolean[] enemySunkShip = new boolean[ShipType.values().length];
	public Phase phase = Phase.PLACEMENT;
	public boolean myReady;
	public boolean theirReady;
	public boolean myTurn;
	public boolean iWon;
	public boolean opponentLeft;
	public boolean pendingShot;
	public int pendingCell = -1;
	public String message = "";
	public boolean rematchAskedByMe;
	public boolean rematchAskedByThem;

	public OnlineMatch(String opponent, String gameId, boolean host) {
		this.opponent = opponent;
		this.gameId = gameId;
		this.host = host;
	}

	public void ready() {
		if (phase == Phase.PLACEMENT && mine.allPlaced()) {
			myReady = true;
			phase = Phase.WAITING;
			message = "Ready! Waiting for " + opponent + "...";
			maybeStart();
		}
	}

	public void opponentReady() {
		theirReady = true;
		maybeStart();
	}

	private void maybeStart() {
		if (myReady && theirReady && (phase == Phase.WAITING || phase == Phase.PLACEMENT)) {
			phase = Phase.BATTLE;
			myTurn = host;
			message = myTurn ? "Both ready - your shot!" : "Both ready - " + opponent + " shoots first.";
		}
	}

	public boolean canFire(int cell) {
		return phase == Phase.BATTLE && myTurn && !pendingShot && cell >= 0 && cell < Board.CELLS && enemy[cell] == 0;
	}

	public void fired(int cell) {
		pendingShot = true;
		pendingCell = cell;
		message = "Fired at " + Board.label(cell) + "...";
	}

	/** My shot was answered by the defender. Returns true if accepted. */
	public boolean answer(String result, int shipId, int x, int y) {
		if (phase != Phase.BATTLE || !pendingShot) {
			return false;
		}
		int cell = Board.cell(x, y);
		if (cell != pendingCell) {
			return false;
		}
		pendingShot = false;
		pendingCell = -1;
		switch (result) {
			case "miss" -> {
				enemy[cell] = 1;
				myTurn = false;
				message = Board.label(cell) + ": miss. " + opponent + "'s turn.";
			}
			case "hit" -> {
				enemy[cell] = 2;
				myTurn = false;
				message = Board.label(cell) + ": hit! " + opponent + "'s turn.";
			}
			case "sunk" -> {
				enemy[cell] = 2;
				myTurn = false;
				if (shipId >= 0 && shipId < enemySunkShip.length) {
					enemySunkShip[shipId] = true;
					ShipType t = ShipType.values()[shipId];
					message = "You sank " + opponent + "'s " + t.label + "!";
				}
			}
			default -> {
				return false;
			}
		}
		if (allEnemySunk()) {
			phase = Phase.OVER;
			iWon = true;
			message = "Victory! You sank " + opponent + "'s whole fleet.";
		}
		return true;
	}

	public void markSunkCells(int[] cells) {
		if (cells == null) {
			return;
		}
		for (int c : cells) {
			if (c >= 0 && c < Board.CELLS) {
				enemy[c] = 3;
			}
		}
	}

	public boolean allEnemySunk() {
		for (boolean b : enemySunkShip) {
			if (!b) {
				return false;
			}
		}
		return true;
	}

	/** Result of an incoming shot from the opponent, encoded for the rs packet. */
	public record Defense(String result, int shipId, int[] sunkCells, boolean lost) {
	}

	public Defense defend(int x, int y) {
		if (phase != Phase.BATTLE || myTurn || !Board.inBounds(x, y)) {
			return null;
		}
		int cell = Board.cell(x, y);
		if (mine.wasShot(cell)) {
			return null;
		}
		Board.ShotOutcome o = mine.shoot(cell);
		if (o.sunk != null) {
			boolean lost = mine.allSunk();
			if (lost) {
				phase = Phase.OVER;
				iWon = false;
				message = "Defeat - " + opponent + " sank your fleet.";
			} else {
				myTurn = true;
				message = opponent + " sank your " + o.sunk.label + "! Your shot.";
			}
			return new Defense("sunk", o.sunk.ordinal(), o.sunkCells, lost);
		}
		myTurn = true;
		if (o.hit) {
			message = opponent + " hit your ship at " + Board.label(cell) + ". Your shot.";
			return new Defense("hit", -1, null, false);
		}
		message = opponent + " missed at " + Board.label(cell) + ". Your shot.";
		return new Defense("miss", -1, null, false);
	}

	public void opponentLeft() {
		opponentLeft = true;
		if (phase != Phase.OVER) {
			phase = Phase.OVER;
			iWon = true;
		}
		message = opponent + " left the match.";
	}

	public static String cellsArg(int[] cells) {
		if (cells == null || cells.length == 0) {
			return "-";
		}
		StringBuilder sb = new StringBuilder();
		for (int c : cells) {
			if (sb.length() > 0) {
				sb.append('.');
			}
			sb.append(c);
		}
		return sb.toString();
	}

	public static int[] parseCells(String s) {
		if (s == null || s.isEmpty() || s.equals("-")) {
			return new int[0];
		}
		String[] p = s.split("\\.");
		int[] out = new int[p.length];
		for (int i = 0; i < p.length; i++) {
			try {
				out[i] = Integer.parseInt(p[i]);
			} catch (NumberFormatException e) {
				return new int[0];
			}
		}
		return out;
	}
}
