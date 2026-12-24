package dev.glchd.oceanbattleship.selftest;

import dev.glchd.oceanbattleship.core.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

public final class SelfTest {
	private static int passed = 0;
	private static int failed = 0;

	private static void check(String name, boolean cond) {
		if (cond) passed++;
		else { failed++; System.err.println("FAIL: " + name); }
	}

	public static void main(String[] args) throws Exception {
		fleetDefinitions();
		placementValidation();
		autoPlacement();
		shotDetection();
		winDetection();
		for (Difficulty d : Difficulty.values()) {
			aiGames(d, false, 300);
			aiGames(d, true, 200);
		}
		salvoMode();
		configPersistence();
		// ---- online protocol (~marker~ hidden /msg transport)
		check("protocol marker ~mbs1~", GameProtocol.MARK.equals("~mbs1~"));
		String enc = GameProtocol.encode("ch", "Alex", "ab12cd", "n");
		check("encode challenge packet", enc.equals(GameProtocol.MARK + "ch:Alex:ab12cd:n"));
		check("whisper command format", GameProtocol.command("msg", "Steve", "qm", "Alex", "ab12cd").equals("msg Steve " + GameProtocol.MARK + "qm:Alex:ab12cd"));
		check("marker found inside whisper line", GameProtocol.find("Steve whispers to you: " + enc) > 0);
		check("plain chat has no marker", GameProtocol.find("hello there") < 0);
		GameProtocol.Packet pc = GameProtocol.decodeLine("Alex whispers to you: " + enc);
		check("decode challenge from whisper line", pc != null && pc.type().equals("ch") && pc.from().equals("Alex") && pc.game().equals("ab12cd") && pc.arg(0).equals("n"));
		check("unknown packet type rejected", GameProtocol.decodeLine("Alex whispers to you: " + GameProtocol.MARK + "zz:Alex:ab12cd") == null);
		check("invalid sender name rejected", GameProtocol.decodeLine(GameProtocol.MARK + "ch:bad name!:ab12cd") == null);
		check("invalid argument rejected", GameProtocol.decodeLine(GameProtocol.MARK + "go:Alex:ab12cd:bad!arg") == null);
		check("truncated packet rejected", GameProtocol.decodeLine(GameProtocol.MARK + "ch:Alex") == null);
		check("server whisper prefix names sender", GameProtocol.prefixNames("Alex whispers to you: " + enc, "Alex"));
		check("spoofed sender prefix rejected", !GameProtocol.prefixNames("Steve whispers to you: " + enc, "Alex"));
		check("partial name prefix rejected", !GameProtocol.prefixNames("Alexandria whispers to you: " + enc, "Alex"));
		check("game packet type rd allowed", GameProtocol.TYPES.contains("rd"));
		check("game packet type sh allowed", GameProtocol.TYPES.contains("sh"));
		check("game packet type rs allowed", GameProtocol.TYPES.contains("rs"));
		check("game id format", GameProtocol.newGameId(new java.util.Random(1)).matches("[a-z0-9]{6}"));
		check("game id deterministic per seed", GameProtocol.newGameId(new java.util.Random(7)).equals(GameProtocol.newGameId(new java.util.Random(7))));
		// ---- matchmaking queue pairing rules
		check("queue: smaller name offers lock", GameProtocol.onQueueHeard(true, false, "Alex", "Steve").equals("lk"));
		check("queue: larger name waits for lock", GameProtocol.onQueueHeard(true, false, "Steve", "Alex").equals("wait"));
		check("queue: ignore own announce", GameProtocol.onQueueHeard(true, false, "steve", "Steve").equals("no"));
		check("queue: not queued means no pairing", GameProtocol.onQueueHeard(false, false, "Alex", "Steve").equals("no"));
		check("queue: already pairing means no second lock", GameProtocol.onQueueHeard(true, true, "Alex", "Steve").equals("no"));
		check("queue: name order is case-insensitive", GameProtocol.smaller("alex", "Steve") && !GameProtocol.smaller("Steve", "Alex"));
		check("queue: queued idle player accepts lock", GameProtocol.acceptLock(true, false));
		check("queue: unqueued player declines lock", !GameProtocol.acceptLock(false, false));
		check("queue: busy pairing player declines lock", !GameProtocol.acceptLock(true, true));
		System.out.println("Ocean Battleship self-test: " + passed + " passed, " + failed + " failed.");
		if (failed > 0) System.exit(1);
	}

	private static void fleetDefinitions() {
		check("5 ship types", ShipType.values().length == 5);
		check("Galleon 5", ShipType.GALLEON.length == 5 && ShipType.GALLEON.label.equals("Galleon"));
		check("Caravel 4", ShipType.CARAVEL.length == 4 && ShipType.CARAVEL.label.equals("Caravel"));
		check("Brigantine 3", ShipType.BRIGANTINE.length == 3 && ShipType.BRIGANTINE.label.equals("Brigantine"));
		check("Sloop 3", ShipType.SLOOP.length == 3 && ShipType.SLOOP.label.equals("Sloop"));
		check("Oak Raft 2", ShipType.OAK_RAFT.length == 2 && ShipType.OAK_RAFT.label.equals("Oak Raft"));
		check("labels A1 / J10", Board.label(0).equals("A1") && Board.label(99).equals("J10") && Board.label(Board.cell(2, 4)).equals("C5"));
	}

	private static void placementValidation() {
		Board b = new Board();
		check("galleon horizontal fits at F1", b.canPlace(ShipType.GALLEON, 5, 0, true));
		check("galleon horizontal out of bounds at G1", !b.canPlace(ShipType.GALLEON, 6, 0, true));
		check("galleon vertical fits at A6", b.canPlace(ShipType.GALLEON, 0, 5, false));
		check("galleon vertical out of bounds at A7", !b.canPlace(ShipType.GALLEON, 0, 6, false));
		check("negative coords rejected", !b.canPlace(ShipType.SLOOP, -1, 0, true) && !b.canPlace(ShipType.SLOOP, 0, -1, false));
		check("oak raft at J10 horizontal invalid", !b.canPlace(ShipType.OAK_RAFT, 9, 9, true));
		check("oak raft at J10 vertical invalid", !b.canPlace(ShipType.OAK_RAFT, 9, 9, false));
		check("oak raft at J9 vertical valid", b.canPlace(ShipType.OAK_RAFT, 9, 8, false));
		check("place galleon A1 horizontal", b.place(ShipType.GALLEON, 0, 0, true));
		check("overlap rejected (caravel C1 vertical)", !b.canPlace(ShipType.CARAVEL, 2, 0, false));
		check("overlap place returns false", !b.place(ShipType.CARAVEL, 2, 0, false) && !b.isPlaced(ShipType.CARAVEL));
		check("adjacent non-overlap allowed (caravel A2)", b.place(ShipType.CARAVEL, 0, 1, true));
		check("moving same ship onto itself allowed", b.place(ShipType.GALLEON, 0, 0, true));
		check("moving ship to overlapping spot rejected, old kept", !b.place(ShipType.GALLEON, 0, 1, true) && b.ship(ShipType.GALLEON).row == 0);
		check("moving ship elsewhere frees old cells", b.place(ShipType.GALLEON, 0, 5, false) && !b.hasShip(Board.cell(0, 0)) && b.hasShip(Board.cell(0, 9)));
		check("not all placed yet", !b.allPlaced() && b.placedCount() == 2);
		check("brigantine", b.place(ShipType.BRIGANTINE, 5, 5, true));
		check("sloop", b.place(ShipType.SLOOP, 5, 6, false));
		check("raft", b.place(ShipType.OAK_RAFT, 8, 8, true));
		check("all placed & valid", b.allPlaced() && b.validatePlacement());
		b.remove(ShipType.OAK_RAFT);
		check("remove frees cells", !b.hasShip(Board.cell(8, 8)) && !b.allPlaced());
		b.clear();
		check("clear empties board", b.placedCount() == 0 && !b.hasShip(Board.cell(0, 5)));
	}

	private static void autoPlacement() {
		Random rng = new Random(42);
		int ok = 0;
		for (int i = 0; i < 5000; i++) {
			Board b = new Board();
			b.autoPlace(rng);
			if (b.allPlaced() && b.validatePlacement()) ok++;
		}
		check("auto-place produced 5000 valid full fleets (got " + ok + ")", ok == 5000);
		BattleshipGame g = new BattleshipGame(Difficulty.EASY, false, rng);
		check("game starts in placement, enemy pre-placed", g.phase() == BattleshipGame.Phase.PLACEMENT && g.enemyBoard().validatePlacement());
		check("cannot start before placing", !g.canStart() && !g.startBattle());
		g.autoPlace();
		check("auto-place button fills player fleet", g.playerBoard().validatePlacement() && g.canStart());
		g.clearPlacement();
		check("clear button empties player fleet", g.playerBoard().placedCount() == 0);
		g.autoPlace();
		check("start battle", g.startBattle() && g.phase() == BattleshipGame.Phase.BATTLE);
		check("cannot place after start", !g.place(ShipType.SLOOP, 0, 0, true));
	}

	private static void shotDetection() {
		Board b = new Board();
		b.place(ShipType.GALLEON, 0, 0, true);     // A1-E1
		b.place(ShipType.OAK_RAFT, 9, 8, false);   // J9-J10
		Board.ShotOutcome m = b.shoot(Board.cell(5, 5));
		check("miss detected", !m.hit && !m.alreadyShot && m.sunk == null && b.shotAt(Board.cell(5, 5)) == Board.MISS);
		Board.ShotOutcome h = b.shoot(Board.cell(0, 0));
		check("hit detected, not sunk", h.hit && h.sunk == null);
		Board.ShotOutcome rep = b.shoot(Board.cell(0, 0));
		check("repeat shot flagged", rep.alreadyShot && b.hitCount() == 1);
		Board.ShotOutcome rep2 = b.shoot(Board.cell(5, 5));
		check("repeat miss flagged", rep2.alreadyShot && b.shotCount() == 2);
		for (int c = 1; c < 4; c++) check("galleon hit " + c, b.shoot(c).sunk == null);
		Board.ShotOutcome s = b.shoot(4);
		check("galleon sunk on 5th hit", s.hit && s.sunk == ShipType.GALLEON && s.sunkCells.length == 5);
		check("sunk cells flagged", b.isSunkCell(2) && !b.isSunkCell(Board.cell(9, 8)));
		check("1 ship remaining", b.shipsRemaining() == 1);
		check("raft hit", b.shoot(Board.cell(9, 8)).sunk == null);
		check("raft sunk", b.shoot(Board.cell(9, 9)).sunk == ShipType.OAK_RAFT);
	}

	private static void winDetection() {
		Random rng = new Random(7);
		BattleshipGame g = new BattleshipGame(Difficulty.EASY, false, rng);
		g.autoPlace();
		g.startBattle();
		Board e = g.enemyBoard();
		List<Integer> shipCells = new ArrayList<>(), water = new ArrayList<>();
		for (int c = 0; c < Board.CELLS; c++) (e.hasShip(c) ? shipCells : water).add(c);
		check("enemy has 17 ship cells", shipCells.size() == 17);
		// fire some misses first
		for (int i = 0; i < 3; i++) {
			g.playerFire(water.get(i));
			g.aiTurn();
		}
		check("not over after misses", g.phase() == BattleshipGame.Phase.BATTLE);
		check("duplicate player shot rejected", g.playerFire(water.get(0)) == null);
		int fired = 0;
		for (int c : shipCells) {
			if (g.phase() != BattleshipGame.Phase.BATTLE) break;
			g.playerFire(c);
			fired++;
			if (fired < 17) check("not won before last segment (" + fired + ")", g.phase() == BattleshipGame.Phase.BATTLE);
			if (g.phase() == BattleshipGame.Phase.BATTLE) g.aiTurn();
		}
		check("win after sinking all 17 segments", g.phase() == BattleshipGame.Phase.OVER && g.playerWon());
		check("player shots counted", g.playerShots() == 20 && g.playerHits() == 17 && g.accuracy() == 85);
		check("no shots after game over", g.playerFire(water.get(10)) == null);
	}

	/** Simulates full games: player uses the Hard strategy, AI uses difficulty d. Checks legality. */
	private static void aiGames(Difficulty d, boolean salvo, int games) {
		Random rng = new Random(1000 + d.ordinal() * 31 + (salvo ? 1 : 0));
		int finished = 0, playerWins = 0, illegal = 0, dup = 0;
		long aiShotTotal = 0, turnsTotal = 0;
		int lossesDetected = 0;
		for (int gi = 0; gi < games; gi++) {
			BattleshipGame g = new BattleshipGame(d, salvo, rng);
			g.autoPlace();
			g.startBattle();
			BattleshipAI playerBrain = new BattleshipAI(Difficulty.HARD, rng);
			boolean[] pFired = new boolean[Board.CELLS];
			boolean[] aFired = new boolean[Board.CELLS];
			int guard = 0;
			while (g.phase() == BattleshipGame.Phase.BATTLE && guard++ < 500) {
				while (g.phase() == BattleshipGame.Phase.BATTLE && g.playerShotsLeft() > 0) {
					int c = playerBrain.chooseShot();
					if (c < 0 || pFired[c]) { dup++; break; }
					pFired[c] = true;
					Board.ShotOutcome o = g.playerFire(c);
					if (o == null) { illegal++; break; }
					playerBrain.observe(o);
				}
				if (g.phase() != BattleshipGame.Phase.BATTLE) break;
				int before = g.playerBoard().shotCount();
				int left = salvo ? Math.max(1, g.playerBoard().shipsRemaining()) : 1;
				List<Board.ShotOutcome> outs = g.aiTurn();
				if (outs.isEmpty()) illegal++;
				if (outs.size() > left) illegal++;
				for (Board.ShotOutcome o : outs) {
					if (o.alreadyShot || aFired[o.cell]) dup++;
					aFired[o.cell] = true;
				}
				if (g.playerBoard().shotCount() - before != outs.size()) illegal++;
			}
			if (g.phase() == BattleshipGame.Phase.OVER) {
				finished++;
				if (g.playerWon()) playerWins++; else lossesDetected++;
				boolean consistent = g.playerWon() ? g.enemyBoard().allSunk() && !g.playerBoard().allSunk() : g.playerBoard().allSunk();
				if (!consistent) illegal++;
			}
			aiShotTotal += g.aiShots();
			turnsTotal += g.turns();
		}
		String tag = d.label + (salvo ? " salvo" : " classic");
		check(tag + ": all " + games + " games finished (got " + finished + ")", finished == games);
		check(tag + ": zero duplicate/illegal AI shots (dup=" + dup + ", illegal=" + illegal + ")", dup == 0 && illegal == 0);
		check(tag + ": outcomes consistent (player wins " + playerWins + ", losses " + lossesDetected + ")", playerWins + lossesDetected == games);
		System.out.printf("  %-16s games=%d playerWins=%d avgAIShots=%.1f avgTurns=%.1f%n", tag, games, playerWins, aiShotTotal / (double) games, turnsTotal / (double) games);
	}

	private static void salvoMode() {
		Random rng = new Random(5);
		BattleshipGame g = new BattleshipGame(Difficulty.EASY, true, rng);
		g.autoPlace();
		g.startBattle();
		check("salvo: 5 shots at start (5 ships)", g.playerShotsLeft() == 5);
		Board e = g.enemyBoard();
		int firedCount = 0;
		for (int c = 0; c < Board.CELLS && g.playerShotsLeft() > 0; c++) {
			if (!e.hasShip(c)) { g.playerFire(c); firedCount++; }
		}
		check("salvo: turn used 5 shots", firedCount == 5 && g.playerTurnOver());
		int unshot = -1;
		for (int c = 0; c < Board.CELLS; c++) if (!e.wasShot(c)) { unshot = c; break; }
		check("salvo: extra shot in same turn rejected", g.playerFire(unshot) == null && !e.wasShot(unshot));
		int before = g.playerBoard().shotCount();
		List<Board.ShotOutcome> ai = g.aiTurn();
		check("salvo: AI fires 5 shots (got " + ai.size() + ")", ai.size() == 5 && g.playerBoard().shotCount() - before == 5);
		check("salvo: player gets 5 shots again", g.playerShotsLeft() == 5);

		// sink one enemy ship -> next turn has 4 shots
		BattleshipGame g2 = new BattleshipGame(Difficulty.MEDIUM, true, rng);
		g2.autoPlace();
		g2.startBattle();
		Board.Ship raft = g2.enemyBoard().ship(ShipType.OAK_RAFT);
		g2.playerFire(raft.cells[0]);
		g2.playerFire(raft.cells[1]);
		check("salvo: raft sunk", raft.isSunk());
		for (int c = 0; c < Board.CELLS && g2.playerShotsLeft() > 0; c++) if (!g2.enemyBoard().hasShip(c)) g2.playerFire(c);
		g2.aiTurn();
		check("salvo: 4 shots after one enemy ship sunk (got " + g2.playerShotsLeft() + ")", g2.playerShotsLeft() == 4);

		BattleshipGame g3 = new BattleshipGame(Difficulty.HARD, false, rng);
		g3.autoPlace();
		g3.startBattle();
		check("classic: 1 shot per turn", g3.playerShotsLeft() == 1);
		for (int c = 0; c < Board.CELLS; c++) if (!g3.enemyBoard().hasShip(c)) { g3.playerFire(c); break; }
		check("classic: AI fires exactly 1", g3.aiTurn().size() == 1);

		BattleshipGame g4 = new BattleshipGame(Difficulty.HARD, false, rng);
		g4.setSalvo(true);
		check("salvo toggle works in placement", g4.salvo());
	}

	private static void configPersistence() throws Exception {
		Path dir = Files.createTempDirectory("oceanbattleship-selftest");
		Path f = dir.resolve("oceanbattleship.json");
		BattleshipConfig c = BattleshipConfig.load(f);
		check("defaults", c.enabled && c.difficultyEnum() == Difficulty.MEDIUM && !c.salvoMode && c.sounds && c.gamesPlayed == 0);
		c.recordResult(true, 45, 20);
		c.recordResult(true, 38, 19);
		c.recordResult(false, 60, 15);
		c.recordResult(true, 50, 17);
		check("played 4", c.gamesPlayed == 4);
		check("wins 3 losses 1", c.wins == 3 && c.losses == 1);
		check("current streak 1", c.currentStreak == 1);
		check("best streak 2", c.bestStreak == 2);
		check("fewest shots 38", c.fewestShotsToWin == 38);
		check("accuracy", Math.abs(c.accuracyPercent() - 100.0 * 71 / 193) < 1e-9);
		c.difficulty = "hard";
		c.salvoMode = true;
		c.sounds = false;
		c.oceanColor = 0x123456;
		c.hitColor = 0xABCDEF;
		c.shipColor = 0x654321;
		c.save(f);
		BattleshipConfig l = BattleshipConfig.load(f);
		check("reload difficulty", l.difficultyEnum() == Difficulty.HARD);
		check("reload toggles", l.salvoMode && !l.sounds);
		check("reload colors", l.oceanColor == 0x123456 && l.hitColor == 0xABCDEF && l.shipColor == 0x654321);
		check("reload stats", l.gamesPlayed == 4 && l.wins == 3 && l.losses == 1 && l.bestStreak == 2 && l.fewestShotsToWin == 38 && l.totalShots == 193 && l.totalHits == 71);
		Files.writeString(f, "{ this is not json");
		BattleshipConfig bad = BattleshipConfig.load(f);
		check("corrupt config falls back to defaults", bad.gamesPlayed == 0 && bad.difficultyEnum() == Difficulty.MEDIUM);
		l.resetStats();
		check("reset stats", l.gamesPlayed == 0 && l.fewestShotsToWin == 0 && l.totalShots == 0);
		Files.deleteIfExists(f);
		Files.deleteIfExists(dir);
	}
}
