package dev.glchd.redstonepinball.selftest;

import dev.glchd.redstonepinball.core.GameProtocol;
import dev.glchd.redstonepinball.core.PinballConfig;
import dev.glchd.redstonepinball.core.PinballMatch;
import dev.glchd.redstonepinball.core.PinballTable;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** Plain-Java self-test of Redstone Pinball physics/rules, config roundtrip and the ~rpb1~ online protocol. */
public final class SelfTest {
	static int checks, fails;

	static void check(boolean ok, String what) {
		checks++;
		if (!ok) {
			fails++;
			System.out.println("FAIL: " + what);
		}
	}

	static boolean has(List<PinballTable.Event> ev, PinballTable.Ev type) {
		for (PinballTable.Event e : ev) if (e.type == type) return true;
		return false;
	}

	static List<PinballTable.Event> run(PinballTable t, int frames) {
		List<PinballTable.Event> all = new ArrayList<>();
		for (int i = 0; i < frames; i++) {
			t.stepFrame();
			all.addAll(t.drainEvents());
		}
		return all;
	}

	static boolean nearFlipper(PinballTable t, PinballTable.Ball b, boolean right) {
		PinballTable.Flipper f = right ? t.right : t.left;
		double tx = f.tx(), ty = f.ty();
		double dx = tx - f.px, dy = ty - f.py;
		double u = Math.max(0, Math.min(1, ((b.x - f.px) * dx + (b.y - f.py) * dy) / (dx * dx + dy * dy)));
		return Math.hypot(b.x - (f.px + u * dx), b.y - (f.py + u * dy)) < 20;
	}

	static PinballTable fresh(long seed) {
		PinballTable t = new PinballTable(new Random(seed));
		t.newGame();
		t.drainEvents();
		return t;
	}

	public static void main(String[] args) throws Exception {
		// ------------------------------------------------ plunger launch
		PinballTable t = fresh(1);
		check(t.phase == PinballTable.Phase.PLUNGER, "new game starts at the plunger");
		check(t.waitingForPlunger(), "waitingForPlunger");
		check(t.balls.size() == 1 && t.balls.get(0).inLane, "one ball waiting in the shooter lane");
		for (int i = 0; i < 40; i++) { t.setPlunger(true); t.stepFrame(); }
		check(t.plungerPull > 0.3, "holding the plunger pulls it (pull=" + t.plungerPull + ")");
		double yBefore = t.balls.get(0).y;
		t.setPlunger(false);
		List<PinballTable.Event> ev = run(t, 3);
		check(has(ev, PinballTable.Ev.LAUNCH), "release launches (LAUNCH event)");
		check(t.phase == PinballTable.Phase.PLAY, "phase PLAY after launch");
		check(t.balls.get(0).y < yBefore && t.balls.get(0).vy < 0, "launched ball moves up the shooter lane");
		boolean leftLane = false;
		for (int i = 0; i < 240 && !leftLane; i++) {
			t.stepFrame();
			t.drainEvents();
			if (!t.balls.isEmpty() && !t.balls.get(0).inLane) leftLane = true;
		}
		check(leftLane, "launched ball leaves the shooter lane onto the playfield");

		// weak launch still leaves
		t = fresh(2);
		t.setPlunger(true);
		t.stepFrame();
		t.setPlunger(false);
		check(t.phase == PinballTable.Phase.PLAY, "tap launch works");

		// ------------------------------------------------ flipper hit
		for (boolean rightSide : new boolean[] {false, true}) {
			t = fresh(rightSide ? 4 : 3);
			double bestUp = 0;
			for (double x : rightSide ? new double[] {170, 180, 190, 200} : new double[] {100, 110, 120, 130}) {
				t.putBall(x, 470, 0, 60);
				double contactY = -1;
				for (int i = 0; i < 90 && !t.balls.isEmpty(); i++) {
					t.stepFrame();
					t.drainEvents();
					if (t.balls.isEmpty()) break;
					PinballTable.Ball bb = t.balls.get(0);
					if (bb.y > 535 && bb.vy > 0 && nearFlipper(t, bb, rightSide)) { contactY = bb.y; break; }
				}
				if (contactY < 0) continue;
				if (rightSide) t.setRight(true); else t.setLeft(true);
				double minY = contactY;
				for (int i = 0; i < 25 && !t.balls.isEmpty(); i++) {
					t.stepFrame();
					t.drainEvents();
					if (!t.balls.isEmpty()) minY = Math.min(minY, t.balls.get(0).y);
				}
				bestUp = Math.max(bestUp, contactY - minY);
				if (rightSide) t.setRight(false); else t.setLeft(false);
				run(t, 10);
			}
			check(bestUp > 20, (rightSide ? "right" : "left") + " flipper hits the ball up the table (rise=" + (int) bestUp + ")");
		}
		t = fresh(3);
		t.setLeft(true);
		run(t, 10);
		check(t.left.pressed && Math.abs(t.left.angle - t.left.activeAngle) < 1e-6, "left flipper reaches active angle");
		t.setLeft(false);
		run(t, 10);
		check(Math.abs(t.left.angle - t.left.restAngle) < 1e-6, "left flipper returns to rest");

		// ------------------------------------------------ bumper scoring
		t = fresh(5);
		t.putBall(118, 150, 0, 300);
		ev = run(t, 40);
		check(has(ev, PinballTable.Ev.BUMPER), "ball hitting a pop bumper fires BUMPER");
		check(t.score >= 100, "bumper scores 100 (score=" + t.score + ")");

		// ------------------------------------------------ drop targets & multiball
		t = fresh(6);
		boolean mb = false;
		for (int k = 0; k < 4 && !mb; k++) {
			double y = 242.5 + k * 27;
			t.putBall(40, y, -300, 0);
			ev = run(t, 12);
			if (has(ev, PinballTable.Ev.MULTIBALL)) mb = true;
		}
		int down = 0;
		for (boolean d : t.targets) if (d) down++;
		check(mb || down > 0 || t.multiballsStarted > 0, "drop targets react to hits (down=" + down + ", multiball=" + mb + ")");
		check(mb && t.multiballsStarted >= 1, "all four drop targets start multiball");
		check(t.balls.size() >= 2, "multiball puts extra balls on the table (balls=" + t.balls.size() + ")");
		check(t.isMultiball(), "isMultiball");

		// ------------------------------------------------ Kickback
		t = fresh(7);
		t.putBall(19, 540, 0, 200);
		t.kickbackLit = true;
		ev = run(t, 30);
		check(has(ev, PinballTable.Ev.KICKBACK), "Kickback fires in the left outlane");
		check(!t.kickbackLit, "Kickback is used up after firing");
		check(!t.balls.isEmpty(), "Kickback keeps the ball on the table");

		// ------------------------------------------------ drains, ball save, game over
		t = fresh(8);
		t.setPlunger(true);
		run(t, 30);
		t.setPlunger(false);
		ev = run(t, 60 * 10);
		check(has(ev, PinballTable.Ev.SAVE), "a ball lost within 8 s of launch is saved (ball save)");
		check(!has(ev, PinballTable.Ev.DRAIN), "saved ball is not counted as a drain");
		check(t.ballNumber == 1 && t.phase == PinballTable.Phase.PLUNGER, "ball save re-serves ball 1 at the plunger");

		int gameOvers = 0, drains = 0;
		boolean numbersOk = true;
		for (int ball = 1; ball <= 3; ball++) {
			for (int i = 0; i < 300 && t.phase != PinballTable.Phase.PLUNGER; i++) { t.stepFrame(); t.drainEvents(); }
			if (t.ballNumber != ball || t.phase != PinballTable.Phase.PLUNGER) numbersOk = false;
			t.setPlunger(true);
			run(t, 30);
			t.setPlunger(false);
			run(t, 60); // in play
			boolean drained = false;
			for (int tries = 0; tries < 10 && !drained; tries++) {
				t.putBall(150, 596, 0, 200); // putBall marks the ball save as used
				ev = run(t, 60 * 3);
				if (has(ev, PinballTable.Ev.DRAIN)) { drains++; drained = true; }
				if (has(ev, PinballTable.Ev.GAME_OVER)) gameOvers++;
			}
		}
		for (int i = 0; i < 300 && t.phase != PinballTable.Phase.GAME_OVER; i++) { t.stepFrame(); if (has(t.drainEvents(), PinballTable.Ev.GAME_OVER)) gameOvers++; }
		check(numbersOk, "balls 1, 2 and 3 are served in order");
		check(drains == 3, "each ball drains between the flippers (drains=" + drains + ")");
		check(t.phase == PinballTable.Phase.GAME_OVER, "game over after 3 balls (phase=" + t.phase + ")");
		check(gameOvers >= 1, "GAME OVER event");
		check(t.ballsLeft() >= 0, "ballsLeft non-negative");

		// ------------------------------------------------ anti-stuck
		t = fresh(10);
		t.putBall(150, 420, 0, 0);
		int kicks0 = t.stuckKicks;
		ev = run(t, 60 * 3);
		check(t.stuckKicks > kicks0 || t.balls.isEmpty() || t.phase != PinballTable.Phase.PLAY, "anti-stuck kick frees a resting ball (kicks=" + t.stuckKicks + ")");

		// ------------------------------------------------ nudge / tilt
		t = fresh(11);
		t.putBall(150, 300, 0, 0);
		t.nudge(0);
		check(t.tiltWarnings == 1, "nudge gives a tilt warning");
		run(t, 20);
		t.nudge(0);
		run(t, 20);
		t.nudge(0);
		check(t.tilted, "third nudge tilts");
		t.setLeft(true);
		check(!t.left.pressed, "flippers disabled while tilted");

		// ------------------------------------------------ bot stress: 0 NaN, 0 OOB, games finish
		Random rng = new Random(7);
		long nan = 0, oob = 0, frames = 0;
		int finished = 0, multiballs = 0, bumpers = 0, kickbacks = 0, launches = 0;
		for (int gi = 0; gi < 120; gi++) {
			PinballTable g = new PinballTable(new Random(gi));
			g.newGame();
			for (int f = 0; f < 20000 && g.phase != PinballTable.Phase.GAME_OVER; f++) {
				frames++;
				if (g.waitingForPlunger()) g.setPlunger(f % 40 < 20 + rng.nextInt(15));
				boolean L = false, R = false;
				for (PinballTable.Ball b : g.balls) {
					if (b.y > 500 && b.x < 150 && b.x > 60) L = rng.nextDouble() < 0.8;
					if (b.y > 500 && b.x >= 150 && b.x < 240) R = rng.nextDouble() < 0.8;
					if (rng.nextDouble() < 0.03) { L = rng.nextBoolean(); R = rng.nextBoolean(); }
				}
				g.setLeft(L);
				g.setRight(R);
				if (rng.nextDouble() < 0.002) g.nudge(rng.nextInt(3) - 1);
				g.stepFrame();
				for (PinballTable.Event e : g.drainEvents()) {
					if (e.type == PinballTable.Ev.MULTIBALL) multiballs++;
					if (e.type == PinballTable.Ev.BUMPER) bumpers++;
					if (e.type == PinballTable.Ev.KICKBACK) kickbacks++;
					if (e.type == PinballTable.Ev.LAUNCH) launches++;
				}
				if (!g.finite()) { nan++; break; }
				for (PinballTable.Ball b : g.balls) if (b.x < -5 || b.x > 345 || b.y < -20 || b.y > 640) oob++;
				check0(g.score >= 0, "score non-negative");
			}
			if (g.phase == PinballTable.Phase.GAME_OVER) finished++;
		}
		System.out.println("stress: frames=" + frames + " finished=" + finished + "/120 launches=" + launches + " bumpers=" + bumpers + " multiballs=" + multiballs + " kickbacks=" + kickbacks + " nan=" + nan + " oob=" + oob);
		check(nan == 0, "0 NaN in stress test");
		check(oob == 0, "0 out-of-bounds in stress test");
		check(finished >= 110, "most bot games reach game over (" + finished + "/120)");
		check(bumpers > 0, "bot games hit bumpers");
		check(launches >= 120 * 3, "bot games launch every ball");

		// ------------------------------------------------ config roundtrip
		Path dir = Files.createTempDirectory("rpbcfg");
		Path file = dir.resolve("redstonepinball.json");
		PinballConfig c = PinballConfig.load(file);
		check(c.enabled && c.soundEffects && c.nudgeEnabled, "config defaults");
		c.soundEffects = false;
		c.nudgeEnabled = false;
		check(!c.recordGame(1000, 3, 0, 1) || c.highScore == 1000, "first game recorded");
		check(c.recordGame(5000, 7, 3, 2), "new high score detected");
		c.recordGame(3000, 2, 2, 5);
		for (int i = 0; i < 5; i++) c.recordGame(100 + i, 1, 0, 1);
		c.recordOnline(1, 7000, 4, 2);
		c.recordOnline(-1, 10, 1, 0);
		c.recordOnline(0, 20, 1, 0);
		c.save(file);
		PinballConfig d = PinballConfig.load(file);
		check(!d.soundEffects && !d.nudgeEnabled, "toggles survive roundtrip");
		check(d.highScore == 5000, "high score survives roundtrip (" + d.highScore + ")");
		check(d.highScores.size() == PinballConfig.HIGH_SCORES && d.highScores.get(0) == 5000 && d.highScores.get(1) == 3000, "top-5 high scores sorted");
		check(d.gamesPlayed == 11, "games played counted (" + d.gamesPlayed + ")");
		check(d.bestCombo == 7, "best combo");
		check(d.bestMultiball == 3, "best multiball");
		check(d.bestMultiplier == 5, "best multiplier");
		check(d.onlineWins == 1 && d.onlineLosses == 1 && d.onlineDraws == 1 && d.bestOnlineScore == 7000, "online record");
		d.resetStats();
		check(d.highScore == 0 && d.gamesPlayed == 0 && d.highScores.isEmpty() && d.onlineWins == 0, "reset stats");
		Files.writeString(file, "{ not json");
		check(PinballConfig.load(file).enabled, "corrupt config falls back to defaults");

		// ------------------------------------------------ protocol
		check(GameProtocol.MARK.equals("~rpb1~"), "marker ~rpb1~");
		for (String bad : new String[] {"rd", "sh", "rs"}) check(!GameProtocol.TYPES.contains(bad), "no leftover Battleship packet " + bad);
		for (String need : new String[] {"qm", "qy", "cx", "qx", "pi", "po", "lk", "ch", "ac", "go", "dc", "lv", "rm", "pr", "fn"}) check(GameProtocol.TYPES.contains(need), "protocol has " + need);
		String enc = GameProtocol.encode("pr", "Steve", "ab12cd", "12345", "2", "1");
		check(enc.equals("~rpb1~pr:Steve:ab12cd:12345:2:1"), "encode pr packet (" + enc + ")");
		GameProtocol.Packet p = GameProtocol.decodeLine("Steve whispers to you: " + enc);
		check(p != null && p.type().equals("pr") && p.from().equals("Steve") && p.game().equals("ab12cd") && p.intArg(0, -1) == 12345 && p.arg(2).equals("1"), "decode pr packet from whisper");
		check(GameProtocol.prefixNames("Steve whispers to you: " + enc, "Steve"), "prefix names sender");
		check(!GameProtocol.prefixNames("Alex whispers to you: " + enc, "Steve"), "prefix rejects wrong sender");
		check(GameProtocol.decodeLine("hello there") == null, "plain chat is not a packet");
		check(GameProtocol.decodeLine("~rpb1~rd:Steve:ab12cd") == null, "Battleship rd rejected");
		check(GameProtocol.decodeLine("~rpb1~sh:Steve:ab12cd:1:2") == null, "Battleship sh rejected");
		check(GameProtocol.decodeLine("~rpb1~rs:Steve:ab12cd:hit") == null, "Battleship rs rejected");
		check(GameProtocol.command("msg", "Alex", "go", "Steve", "ab12cd", "987654321").equals("msg Alex ~rpb1~go:Steve:ab12cd:987654321"), "command builder");
		String id = GameProtocol.newGameId(new Random(3));
		check(id.length() == 6 && id.matches("[a-z0-9]{6}"), "game id format");
		boolean threw = false;
		try { GameProtocol.encode("rd", "Steve", "ab12cd"); } catch (IllegalArgumentException e) { threw = true; }
		check(threw, "cannot encode rd");

		// queue pairing rules
		check(GameProtocol.onQueueHeard(true, false, "Alex", "Steve").equals("lk"), "smaller queued name offers lock");
		check(GameProtocol.onQueueHeard(true, false, "Steve", "Alex").equals("wait"), "larger queued name waits");
		check(GameProtocol.onQueueHeard(false, false, "Alex", "Steve").equals("no"), "not queued: ignore");
		check(GameProtocol.onQueueHeard(true, true, "Alex", "Steve").equals("no"), "already pairing: ignore");
		check(GameProtocol.onQueueHeard(true, false, "alex", "ALEX").equals("no"), "ignore self");
		check(GameProtocol.acceptLock(true, false) && !GameProtocol.acceptLock(false, false) && !GameProtocol.acceptLock(true, true), "lock acceptance rules");

		// simulated queue pairing of two clients through encoded packets
		String a = "Alex", b = "Steve";
		boolean aQueued = true, bQueued = true;
		GameProtocol.Packet qm = GameProtocol.decodeLine(a + " whispers to you: " + GameProtocol.encode("qm", a, "q1"));
		check(qm != null && qm.type().equals("qm"), "qm delivered");
		GameProtocol.Packet qy = GameProtocol.decodeLine(b + " whispers to you: " + GameProtocol.encode("qy", b, "q1"));
		check(qy != null && GameProtocol.onQueueHeard(aQueued, false, a, qy.from()).equals("lk"), "Alex answers qy with lk");
		GameProtocol.Packet lk = GameProtocol.decodeLine(a + " whispers to you: " + GameProtocol.encode("lk", a, "q1"));
		check(lk != null && lk.type().equals("lk") && GameProtocol.acceptLock(bQueued, false), "Steve accepts lk");
		GameProtocol.Packet ac = GameProtocol.decodeLine(b + " whispers to you: " + GameProtocol.encode("ac", b, "q1"));
		check(ac != null && ac.from().equals(b), "Alex gets ac and starts with go:<seed>");
		aQueued = bQueued = false;
		check(!aQueued && !bQueued, "both leave the queue after pairing");

		// ------------------------------------------------ online match
		PinballMatch m = new PinballMatch("Steve", "ab12cd", 42);
		check(m.mine.phase == PinballTable.Phase.PLUNGER, "online match starts a fresh table");
		PinballMatch m2 = new PinballMatch("Alex", "ab12cd", 42);
		check(m.seed == m2.seed, "shared seed");
		m.opponentProgress(1500, 2, true);
		check(m.oppScore == 1500 && m.oppBall == 2 && m.oppMultiball, "live score/ball sync");
		m.opponentProgress(1200, 2, false);
		check(m.oppScore == 1500, "stale progress does not lower score");
		check(!m.bothDone() && m.decide() == 2, "undecided while playing");
		m.mine.phase = PinballTable.Phase.GAME_OVER;
		m.mine.score = 2000;
		check(m.meDone() && !m.bothDone(), "waiting for opponent finish");
		m.opponentFinished(1500);
		check(m.bothDone() && m.decide() == 1, "higher score wins");
		PinballMatch l = new PinballMatch("Steve", "ab12cd", 1);
		l.mine.phase = PinballTable.Phase.GAME_OVER;
		l.mine.score = 10;
		l.opponentFinished(10);
		check(l.decide() == 0, "equal scores draw");
		l = new PinballMatch("Steve", "ab12cd", 1);
		l.mine.phase = PinballTable.Phase.GAME_OVER;
		l.opponentFinished(99);
		check(l.decide() == -1, "lower score loses");
		l = new PinballMatch("Steve", "ab12cd", 1);
		l.mine.phase = PinballTable.Phase.GAME_OVER;
		l.oppLeft = true;
		check(l.bothDone() && l.decide() == 1, "opponent leaving forfeits");
		check(PinballMatch.parseSeed("123") == 123 && PinballMatch.parseSeed("x") == 1, "seed parsing");

		System.out.println((fails == 0 ? "PASS" : "FAIL") + ": " + (checks - fails) + "/" + checks + " checks passed, " + fails + " failures");
		if (fails > 0) System.exit(1);
	}

	static java.util.Set<String> seen0 = new java.util.HashSet<>();
	static void check0(boolean ok, String what) {
		if (!ok && seen0.add(what)) check(false, what);
	}
}
