package dev.glchd.oceanbattleship.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * One match of Ocean Battleship: placement phase, then alternating turns (classic or salvo), until one fleet is sunk.
 * Pure Java (no Minecraft classes) so it can be self-tested.
 */
public final class BattleshipGame {
	public enum Phase { PLACEMENT, BATTLE, OVER }

	private final Board player = new Board();
	private final Board enemy = new Board();
	private final Random rng;
	private Difficulty difficulty;
	private boolean salvo;
	private BattleshipAI ai;
	private Phase phase = Phase.PLACEMENT;
	private boolean playerWon;
	private int playerShotsLeft;
	private int aiShotsLeft;
	private int playerShots;
	private int playerHits;
	private int aiShots;
	private int turns;
	private boolean resultRecorded;
	private final List<String> log = new ArrayList<>();

	public BattleshipGame(Difficulty difficulty, boolean salvo, Random rng) {
		this.difficulty = difficulty == null ? Difficulty.MEDIUM : difficulty;
		this.salvo = salvo;
		this.rng = rng;
		this.ai = new BattleshipAI(this.difficulty, rng);
		enemy.autoPlace(rng);
		log.add("Place your fleet, Captain!");
	}

	public Board playerBoard() { return player; }
	public Board enemyBoard() { return enemy; }
	public Phase phase() { return phase; }
	public Difficulty difficulty() { return difficulty; }
	public boolean salvo() { return salvo; }
	public boolean playerWon() { return playerWon; }
	public int playerShotsLeft() { return playerShotsLeft; }
	public int playerShots() { return playerShots; }
	public int playerHits() { return playerHits; }
	public int turns() { return turns; }
	public boolean resultRecorded() { return resultRecorded; }
	public void markResultRecorded() { resultRecorded = true; }
	public List<String> log() { return log; }

	private void addLog(String s) {
		log.add(s);
		while (log.size() > 40) log.remove(0);
	}

	/** Difficulty can be changed on the game screen at any time; takes effect on the AI's next shot. */
	public void setDifficulty(Difficulty d) {
		if (d == null || d == difficulty) return;
		difficulty = d;
		BattleshipAI next = new BattleshipAI(d, rng);
		// carry over the AI's knowledge of earlier shots
		ai = next;
		replayKnowledge(next);
	}

	private final List<Board.ShotOutcome> aiHistory = new ArrayList<>();

	private void replayKnowledge(BattleshipAI target) {
		for (Board.ShotOutcome o : aiHistory) target.observe(o);
	}

	public void setSalvo(boolean s) {
		if (phase == Phase.PLACEMENT) {
			salvo = s;
		}
	}

	// ---------- placement ----------

	public boolean place(ShipType t, int col, int row, boolean horizontal) {
		return phase == Phase.PLACEMENT && player.place(t, col, row, horizontal);
	}

	public void autoPlace() {
		if (phase != Phase.PLACEMENT) return;
		player.autoPlace(rng);
	}

	public void clearPlacement() {
		if (phase != Phase.PLACEMENT) return;
		player.clear();
	}

	public boolean canStart() {
		return phase == Phase.PLACEMENT && player.allPlaced() && player.validatePlacement();
	}

	/** Begins the battle. Returns false if not all ships are placed. */
	public boolean startBattle() {
		if (!canStart()) return false;
		phase = Phase.BATTLE;
		playerShotsLeft = shotsForTurn(enemy);
		addLog("Battle started! " + (salvo ? "Salvo mode: " + playerShotsLeft + " shots this turn." : "Fire at will!"));
		return true;
	}

	private int shotsForTurn(Board target) {
		if (!salvo) return 1;
		return Math.max(1, target.shipsRemaining());
	}

	// ---------- battle ----------

	/** Player fires at the enemy waters. Returns null if the shot is not allowed right now. */
	public Board.ShotOutcome playerFire(int cell) {
		if (phase != Phase.BATTLE || playerShotsLeft <= 0 || cell < 0 || cell >= Board.CELLS || enemy.wasShot(cell)) {
			return null;
		}
		Board.ShotOutcome o = enemy.shoot(cell);
		playerShots++;
		if (o.hit) playerHits++;
		playerShotsLeft--;
		if (o.sunk != null) {
			addLog("You sank the enemy " + o.sunk.label + " at " + Board.label(cell) + "!");
		} else {
			addLog((o.hit ? "Hit" : "Miss") + " at " + Board.label(cell) + ".");
		}
		if (enemy.allSunk()) {
			phase = Phase.OVER;
			playerWon = true;
			addLog("Victory! You sank the whole enemy fleet in " + playerShots + " shots.");
		}
		return o;
	}

	public boolean playerTurnOver() {
		return phase == Phase.BATTLE && playerShotsLeft <= 0;
	}

	/** AI fires its whole turn (1 shot, or its salvo). Returns the outcomes in order. */
	public List<Board.ShotOutcome> aiTurn() {
		List<Board.ShotOutcome> out = new ArrayList<>();
		if (!playerTurnOver()) return out;
		aiShotsLeft = shotsForTurn(player);
		while (aiShotsLeft > 0 && phase == Phase.BATTLE) {
			int cell = ai.chooseShot();
			if (cell < 0) break;
			Board.ShotOutcome o = player.shoot(cell);
			aiShots++;
			aiShotsLeft--;
			ai.observe(o);
			aiHistory.add(o);
			out.add(o);
			if (o.sunk != null) {
				addLog("Enemy sank your " + o.sunk.label + " at " + Board.label(cell) + "!");
			} else {
				addLog("Enemy " + (o.hit ? "hit" : "missed") + " at " + Board.label(cell) + ".");
			}
			if (player.allSunk()) {
				phase = Phase.OVER;
				playerWon = false;
				addLog("Defeat... the enemy sank your fleet.");
			}
		}
		turns++;
		if (phase == Phase.BATTLE) {
			playerShotsLeft = shotsForTurn(enemy);
		}
		return out;
	}

	public int aiShots() { return aiShots; }

	/** Player accuracy percentage (0..100). */
	public int accuracy() {
		return playerShots == 0 ? 0 : (int) Math.round(100.0 * playerHits / playerShots);
	}
}
