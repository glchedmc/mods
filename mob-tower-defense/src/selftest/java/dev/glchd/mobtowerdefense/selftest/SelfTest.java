package dev.glchd.mobtowerdefense.selftest;

import dev.glchd.mobtowerdefense.core.EnemyKind;
import dev.glchd.mobtowerdefense.core.MtdConfig;
import dev.glchd.mobtowerdefense.core.MtdProtocol;
import dev.glchd.mobtowerdefense.core.QueueLogic;
import dev.glchd.mobtowerdefense.core.RushKind;
import dev.glchd.mobtowerdefense.core.TdGame;
import dev.glchd.mobtowerdefense.core.TdMap;
import dev.glchd.mobtowerdefense.core.TowerKind;
import dev.glchd.mobtowerdefense.core.Waves;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Plain-Java self-test for Mob Tower Defense (no Minecraft). */
public final class SelfTest {
	static int passed, failed;

	static void check(boolean ok, String what) {
		if (ok) {
			passed++;
		} else {
			failed++;
			System.out.println("FAIL: " + what);
		}
	}

	static void run(TdGame g, float seconds) {
		for (float t = 0; t < seconds; t += 0.05f) {
			g.update(0.05f);
		}
	}

	public static void main(String[] args) throws Exception {
		maps();
		movement();
		towers();
		waves();
		rush();
		protocol();
		queue();
		simulation();
		config();
		System.out.println("Mob Tower Defense self-test: " + passed + " passed, " + failed + " failed");
		if (failed > 0) {
			System.exit(1);
		}
	}

	static void maps() {
		check(TdMap.values().length == 3, "3 maps");
		Set<String> shapes = new HashSet<>();
		for (TdMap m : TdMap.values()) {
			check(m.length > 10, m.label + " has a long path");
			List<int[]> tiles = m.pathTilesInOrder();
			boolean adjacent = true;
			for (int i = 1; i < tiles.size(); i++) {
				int d = Math.abs(tiles.get(i)[0] - tiles.get(i - 1)[0]) + Math.abs(tiles.get(i)[1] - tiles.get(i - 1)[1]);
				adjacent &= d == 1;
			}
			check(adjacent, m.label + " path tiles are connected");
			check(tiles.get(0)[0] == 0 && tiles.get(tiles.size() - 1)[0] == TdMap.COLS - 1, m.label + " path goes left edge to right edge");
			for (int[] t : tiles) {
				check(m.isPath(t[0], t[1]) && !m.canBuild(t[0], t[1]), m.label + " path tile not buildable");
			}
			int buildable = 0;
			for (int x = 0; x < TdMap.COLS; x++) for (int y = 0; y < TdMap.ROWS; y++) if (m.canBuild(x, y)) buildable++;
			check(buildable > 40, m.label + " has room for towers");
			check(!m.canBuild(-1, 0) && !m.canBuild(TdMap.COLS, 0), "out of bounds not buildable");
			StringBuilder sb = new StringBuilder();
			for (int[] c : m.corners) sb.append(c[0]).append(',').append(c[1]).append(';');
			shapes.add(sb.toString());
			float[] s = m.posAt(0), e = m.posAt(m.length);
			check(Math.abs(s[0] - 0.5f) < 1e-3 && Math.abs(e[0] - (TdMap.COLS - 0.5f)) < 1e-3, m.label + " endpoints");
			// continuity of posAt
			float[] prev = m.posAt(0);
			boolean cont = true;
			for (float d = 0.1f; d <= m.length; d += 0.1f) {
				float[] p = m.posAt(d);
				cont &= Math.abs(p[0] - prev[0]) + Math.abs(p[1] - prev[1]) < 0.11f;
				prev = p;
			}
			check(cont, m.label + " position along path is continuous");
		}
		check(shapes.size() == 3, "maps have distinct paths");
	}

	static void movement() {
		TdGame g = new TdGame(TdMap.PLAINS_VILLAGE, false, false, 1);
		TdGame.Enemy z = g.spawnForTest(EnemyKind.ZOMBIE, 0, 1);
		run(g, 1f);
		check(Math.abs(z.dist - EnemyKind.ZOMBIE.speed) < 0.08f, "zombie moves at its speed (" + z.dist + ")");
		TdGame.Enemy sp = g.spawnForTest(EnemyKind.SPIDER, 0, 1);
		float z0 = z.dist;
		run(g, 1f);
		check(sp.dist > (z.dist - z0) * 1.5f, "spider is faster than zombie");
		// corner: zombie should follow the polyline
		TdMap m = TdMap.PLAINS_VILLAGE;
		float corner = m.cum[1];
		z.dist = corner - 0.05f;
		float[] before = m.posAt(z.dist);
		z.dist = corner + 0.5f;
		float[] after = m.posAt(z.dist);
		check(Math.abs(before[1] - (m.corners[0][1] + 0.5f)) < 1e-3 && after[1] > before[1] + 0.3f && Math.abs(after[0] - before[0]) < 0.1f, "enemy turns the corner");
		check(g.pathProgressPercent(z) > 0, "progress percent");
	}

	static int[] freeTileNear(TdMap m, float px, float py, TdGame g) {
		for (int r = 1; r < 4; r++) {
			for (int x = 0; x < TdMap.COLS; x++) {
				for (int y = 0; y < TdMap.ROWS; y++) {
					float dx = x + 0.5f - px, dy = y + 0.5f - py;
					if (g.canBuild(x, y) && Math.sqrt(dx * dx + dy * dy) <= r + 0.5f) {
						return new int[]{x, y};
					}
				}
			}
		}
		return null;
	}

	static TdGame.Tower place(TdGame g, TowerKind k, float dist) {
		float[] p = g.map.posAt(dist);
		int[] t = freeTileNear(g.map, p[0], p[1], g);
		g.emeralds += 1000;
		boolean ok = g.build(k, t[0], t[1]);
		check(ok, "build " + k.label);
		return g.towerAt(t[0], t[1]);
	}

	static void towers() {
		check(TowerKind.values().length == 5, "5 towers");
		// building costs and rules
		TdGame g = new TdGame(TdMap.NETHER_FORTRESS, false, false, 2);
		int start = g.emeralds;
		int pathX = -1, pathY = -1, bx = -1, by = -1;
		for (int x = 0; x < TdMap.COLS; x++) for (int y = 0; y < TdMap.ROWS; y++) {
			if (g.map.isPath(x, y) && pathX < 0) { pathX = x; pathY = y; }
			if (g.map.canBuild(x, y) && bx < 0) { bx = x; by = y; }
		}
		check(!g.build(TowerKind.SNOW_GOLEM, pathX, pathY), "cannot build on path");
		check(g.build(TowerKind.SNOW_GOLEM, bx, by), "build on grass");
		check(g.emeralds == start - TowerKind.SNOW_GOLEM.cost, "build costs emeralds");
		check(!g.build(TowerKind.BLAZE, bx, by), "cannot build on occupied tile");
		TdGame.Tower snow = g.towerAt(bx, by);
		int up = snow.kind.upgradeCost(1);
		check(g.upgrade(snow) && snow.level == 2 && g.emeralds == start - TowerKind.SNOW_GOLEM.cost - up, "upgrade to Lv.2");
		check(g.upgrade(snow) && snow.level == 3, "upgrade to Lv.3");
		check(!g.upgrade(snow) && snow.level == 3, "no upgrade past Lv.3");
		check(snow.damage() > TowerKind.SNOW_GOLEM.damage * 2 && snow.range() > TowerKind.SNOW_GOLEM.range, "upgrades raise damage and range");
		int before = g.emeralds;
		int sell = g.sellValue(snow);
		check(g.sell(snow) && g.emeralds == before + sell && sell < snow.invested && g.towerAt(bx, by) == null, "sell refunds part of investment");
		g.emeralds = 0;
		check(!g.build(TowerKind.EVOKER, bx, by), "cannot build without emeralds");

		// snow golem slow
		g = new TdGame(TdMap.PLAINS_VILLAGE, false, false, 3);
		TdGame.Tower sg = place(g, TowerKind.SNOW_GOLEM, 3f);
		TdGame.Enemy z = g.spawnForTest(EnemyKind.HUSK, 3f, 1f);
		z.hp = z.maxHp = 10000;
		run(g, 0.3f);
		check(z.slowed() && z.slowFactor < 1f, "snow golem slows enemies");
		float d0 = z.dist;
		run(g, 0.5f);
		check(z.dist - d0 < EnemyKind.HUSK.speed * 0.5f * 0.8f, "slowed enemy moves slower");
		check(sg.kind == TowerKind.SNOW_GOLEM, "snow tower placed");

		// skeleton single target
		g = new TdGame(TdMap.PLAINS_VILLAGE, false, false, 3);
		place(g, TowerKind.SKELETON_ARCHER, 4f);
		TdGame.Enemy a = g.spawnForTest(EnemyKind.ZOMBIE, 4f, 1f);
		TdGame.Enemy b = g.spawnForTest(EnemyKind.ZOMBIE, 3.8f, 1f);
		a.hp = a.maxHp = 10000;
		b.hp = b.maxHp = 10000;
		run(g, 0.1f);
		check(a.hp < a.maxHp && b.hp == b.maxHp, "skeleton hits only the leading target");

		// iron golem AoE + knockback
		g = new TdGame(TdMap.PLAINS_VILLAGE, false, false, 3);
		place(g, TowerKind.IRON_GOLEM, 5f);
		TdGame.Enemy c1 = g.spawnForTest(EnemyKind.ZOMBIE, 5f, 1f);
		TdGame.Enemy c2 = g.spawnForTest(EnemyKind.ZOMBIE, 5.3f, 1f);
		c1.hp = c1.maxHp = 10000;
		c2.hp = c2.maxHp = 10000;
		float cd = c2.dist;
		g.update(0.05f);
		check(c1.hp < c1.maxHp && c2.hp < c2.maxHp, "iron golem slam damages nearby enemies (AoE)");
		check(c2.dist < cd + 0.1f && (c2.dist <= cd), "iron golem knockback pushes enemies back");

		// blaze burn
		g = new TdGame(TdMap.PLAINS_VILLAGE, false, false, 3);
		TdGame.Tower bl = place(g, TowerKind.BLAZE, 6f);
		TdGame.Enemy bz = g.spawnForTest(EnemyKind.PILLAGER, 6f, 1f);
		bz.hp = bz.maxHp = 10000;
		run(g, 0.1f);
		check(bz.burning(), "blaze sets enemies on fire");
		float hpAfterHit = bz.hp;
		g.towers.remove(bl);
		run(g, 1f);
		check(bz.hp < hpAfterHit - 3f, "burn deals damage over time");
		run(g, 3f);
		check(!bz.burning(), "burn wears off");

		// evoker high damage
		g = new TdGame(TdMap.PLAINS_VILLAGE, false, false, 3);
		place(g, TowerKind.EVOKER, 6f);
		TdGame.Enemy ez = g.spawnForTest(EnemyKind.ZOMBIE, 6f, 1f);
		int kills = g.kills;
		run(g, 0.2f);
		check(g.kills > kills || ez.hp < ez.maxHp - 40, "evoker fang burst deals high damage");

		// rewards
		g = new TdGame(TdMap.PLAINS_VILLAGE, false, false, 3);
		TdGame.Enemy kz = g.spawnForTest(EnemyKind.ZOMBIE, 2f, 1f);
		int em = g.emeralds;
		g.damage(kz, 9999, true);
		check(g.emeralds == em + EnemyKind.ZOMBIE.reward && g.kills == 1, "kills reward emeralds");

		// witch regen
		g = new TdGame(TdMap.DEEP_DARK, false, false, 3);
		TdGame.Enemy w = g.spawnForTest(EnemyKind.WITCH, 1f, 1f);
		w.hp = w.maxHp / 2;
		float wh = w.hp;
		run(g, 2f);
		check(w.hp > wh + 5, "witch regenerates");

		// leak costs lives
		g = new TdGame(TdMap.DEEP_DARK, false, false, 3);
		g.spawnForTest(EnemyKind.CREEPER, g.map.length - 0.1f, 1f);
		run(g, 0.5f);
		check(g.lives == TdGame.START_LIVES - EnemyKind.CREEPER.leak && g.leaks == 1, "creeper leak costs " + EnemyKind.CREEPER.leak + " lives");
	}

	static void waves() {
		check(EnemyKind.values().length == 9, "9 enemy types");
		Set<EnemyKind> seen = new HashSet<>();
		int prevTotal = 0;
		for (int w = 1; w <= 15; w++) {
			List<Waves.Spawn> s = Waves.spawns(w, 5);
			check(!s.isEmpty() && s.size() == Waves.count(w), "wave " + w + " has spawns");
			boolean ordered = true;
			for (int i = 1; i < s.size(); i++) ordered &= s.get(i).time() >= s.get(i - 1).time();
			check(ordered, "wave " + w + " spawn times ordered");
			for (Waves.Spawn sp : s) seen.add(sp.kind());
			check(Waves.hpScale(w) >= 1f && Waves.hpScale(w) >= Waves.hpScale(w - 1 == 0 ? 1 : w - 1), "wave " + w + " hp scale");
			prevTotal += s.size();
		}
		check(seen.size() == 9, "all 9 enemy types appear in the 15 waves");
		check(prevTotal > 100, "15 waves contain many enemies");
		boolean warden = Waves.preview(15).contains(EnemyKind.WARDEN);
		check(warden, "wave 15 has the Warden boss");
		check(Waves.preview(10).contains(EnemyKind.RAVAGER), "wave 10 has a Ravager");
		check(Waves.hpScale(16) > Waves.hpScale(15) && Waves.hpScale(30) > Waves.hpScale(20), "endless waves scale up");
		check(Waves.count(25) > Waves.count(16), "endless waves grow");
		check(Waves.spawns(20, 9).equals(Waves.spawns(20, 9)), "same seed gives same endless wave");
	}

	static void rush() {
		TdGame g = new TdGame(TdMap.PLAINS_VILLAGE, false, true, 7);
		check(g.versus && g.endless, "versus is endless");
		int em = g.emeralds;
		check(!g.payRush(RushKind.RAVAGER) || g.emeralds == em - RushKind.RAVAGER.cost, "rush payment");
		g.emeralds = 10;
		check(!g.payRush(RushKind.SPIDER_SWARM), "cannot send rush without emeralds");
		g.receiveRush(RushKind.SPIDER_SWARM);
		check(g.incomingRushCount() == 5, "spider swarm queues 5 spiders");
		run(g, 2.5f);
		long spiders = g.enemies.stream().filter(e -> e.rush && e.kind == EnemyKind.SPIDER).count();
		check(spiders >= 4, "rush spiders spawn onto the path (" + spiders + ")");
		check(g.enemies.stream().filter(e -> e.rush).allMatch(e -> e.dist < g.map.length), "rush mobs on path");
		g.receiveRush(RushKind.RAVAGER);
		run(g, 1f);
		check(g.enemies.stream().anyMatch(e -> e.rush && e.kind == EnemyKind.RAVAGER), "rush ravager spawns");
		TdGame solo = new TdGame(TdMap.PLAINS_VILLAGE, false, false, 7);
		check(!solo.payRush(RushKind.CREEPER), "rush only in versus");
	}

	static void protocol() {
		String enc = MtdProtocol.encode("st", "Steve", "g7k2", "5", "18", "1200", "0");
		check(enc.equals("~mtd1~st:Steve:g7k2:5:18:1200:0"), "encode status");
		check(MtdProtocol.command("msg", "Alex", "qm", "Steve", "queue", "1", "1700000").equals("msg Alex ~mtd1~qm:Steve:queue:1:1700000"), "whisper command");
		MtdProtocol.Packet p = MtdProtocol.decodeLine("[Steve -> me] " + enc);
		check(p != null && p.type().equals("st") && p.from().equals("Steve") && p.intArg(1, -1) == 18 && p.intArg(2, -1) == 1200, "decode line with server prefix");
		check(MtdProtocol.prefixNames("[Steve -> me] " + enc, "Steve"), "prefix names sender");
		check(!MtdProtocol.prefixNames("[Alex -> me] " + enc, "Steve"), "spoofed prefix rejected");
		check(!MtdProtocol.prefixNames("SteveX whispers: " + enc, "Steve"), "partial name rejected");
		check(MtdProtocol.decodeLine("hello world") == null, "normal chat ignored");
		check(MtdProtocol.decode("zz:Steve:g") == null, "unknown type rejected");
		check(MtdProtocol.decode("st:Bad Name:g:1") == null, "bad name rejected");
		check(MtdProtocol.decode("st:Steve:g:a!b") == null, "bad arg rejected");
		for (String t : MtdProtocol.TYPES) {
			MtdProtocol.Packet q = MtdProtocol.decode(MtdProtocol.encode(t, "GLCHD", "abc123").substring(MtdProtocol.MARK.length()));
			check(q != null && q.type().equals(t), "roundtrip " + t);
		}
		for (long seed : new long[]{0L, 1L, -1L, Long.MIN_VALUE, Long.MAX_VALUE, 123456789012345L}) {
			check(MtdProtocol.parseSeed(MtdProtocol.seedArg(seed), 7) == seed, "seed roundtrip " + seed);
		}
		Set<String> ids = new HashSet<>();
		java.util.Random r = new java.util.Random(1);
		for (int i = 0; i < 200; i++) ids.add(MtdProtocol.newGameId(r));
		check(ids.size() > 190, "game ids vary");
	}

	static void queue() {
		List<QueueLogic.Entry> q = new ArrayList<>();
		q.add(new QueueLogic.Entry("Bob", 2000));
		check(QueueLogic.partnerFor("Bob", q) == null, "alone in queue: no partner");
		q.add(new QueueLogic.Entry("Alice", 3000));
		check("Alice".equals(QueueLogic.partnerFor("Bob", q)) && "Bob".equals(QueueLogic.partnerFor("Alice", q)), "first two queued pair");
		check(QueueLogic.isHost("Bob", q) && !QueueLogic.isHost("Alice", q), "earlier player hosts");
		q.add(new QueueLogic.Entry("Carl", 4000));
		check(QueueLogic.partnerFor("Carl", q) == null, "third queued waits");
		// tie on time -> name order
		List<QueueLogic.Entry> tie = List.of(new QueueLogic.Entry("Zed", 5), new QueueLogic.Entry("Amy", 5), new QueueLogic.Entry("Max", 9));
		check(QueueLogic.isHost("Amy", tie) && "Amy".equals(QueueLogic.partnerFor("Zed", tie)), "ties broken by name");
		check(QueueLogic.partnerFor("Max", tie) == null, "later player not paired");
		// handshake simulation: host sends ch(q) -> guest ac -> host go(map, seed)
		String game = "q1w2e3";
		String ch = MtdProtocol.encode("ch", "Bob", game, "2", "q");
		MtdProtocol.Packet pc = MtdProtocol.decodeLine("Bob whispers to you: " + ch);
		check(pc != null && pc.arg(1).equals("q") && pc.intArg(0, -1) == 2, "queue challenge carries map + queue flag");
		String go = MtdProtocol.encode("go", "Bob", game, "2", MtdProtocol.seedArg(-42L));
		MtdProtocol.Packet pg = MtdProtocol.decodeLine("[Bob -> Alice] " + go);
		check(pg != null && MtdProtocol.parseSeed(pg.arg(1), 0) == -42L, "start confirmation carries shared seed");
		TdGame ga = new TdGame(TdMap.byOrdinal(2), false, true, -42L);
		TdGame gb = new TdGame(TdMap.byOrdinal(2), false, true, -42L);
		ga.autoWave = gb.autoWave = true;
		run(ga, 60);
		run(gb, 60);
		check(ga.wave == gb.wave && ga.enemies.size() == gb.enemies.size(), "same map + seed = synchronized waves");
	}

	/** Simple defensive AI for the headless simulation: builds and upgrades towers next to the path. */
	static void bot(TdGame g) {
		TowerKind[] order = {TowerKind.SNOW_GOLEM, TowerKind.SKELETON_ARCHER, TowerKind.BLAZE, TowerKind.IRON_GOLEM, TowerKind.EVOKER, TowerKind.SKELETON_ARCHER};
		for (TowerKind k : order) {
			if (g.emeralds < k.cost) continue;
			int[] best = null;
			float bestD = Float.MAX_VALUE;
			for (int x = 0; x < TdMap.COLS; x++) for (int y = 0; y < TdMap.ROWS; y++) {
				if (!g.canBuild(x, y)) continue;
				float cover = 0;
				for (float d = 0; d < g.map.length; d += 0.5f) {
					float[] p = g.map.posAt(d);
					float dx = p[0] - x - 0.5f, dy = p[1] - y - 0.5f;
					if (dx * dx + dy * dy <= k.range * k.range) cover++;
				}
				float score = -cover + (x + y) * 0.001f;
				if (cover > 0 && score < bestD) { bestD = score; best = new int[]{x, y}; }
			}
			if (best != null) g.build(k, best[0], best[1]);
		}
		for (TdGame.Tower t : g.towers) {
			if (t.level < 3 && g.emeralds > t.kind.upgradeCost(t.level) + 60) g.upgrade(t);
		}
	}

	static void simulation() {
		for (TdMap m : TdMap.values()) {
			TdGame g = new TdGame(m, false, false, 11);
			g.speed = 2;
			float t = 0;
			while (!g.over() && t < 60 * 40) {
				if (g.phase == TdGame.Phase.PREP) g.startWave();
				bot(g);
				g.update(0.1f);
				t += 0.1f;
			}
			check(g.over(), m.label + " simulation finishes");
			check(g.kills > 0 && g.towers.size() > 0, m.label + " simulation built towers and killed enemies");
			System.out.println("  sim " + m.label + ": " + g.phase + " wave " + g.wave + " kills " + g.kills + " lives " + g.lives + " score " + g.score + " t=" + (int) t + "s");
			check(g.phase == TdGame.Phase.WON, m.label + " bot defense wins 15 waves");
		}
		// no towers: lose
		TdGame g = new TdGame(TdMap.PLAINS_VILLAGE, false, false, 1);
		g.autoWave = true;
		g.speed = 2;
		float t = 0;
		while (!g.over() && t < 60 * 30) { g.update(0.1f); t += 0.1f; }
		check(g.phase == TdGame.Phase.LOST && g.lives == 0, "undefended base is lost");
		// endless goes past 15
		TdGame e = new TdGame(TdMap.DEEP_DARK, true, false, 4);
		e.autoWave = true;
		e.speed = 2;
		t = 0;
		while (!e.over() && t < 60 * 90) {
			bot(e);
			e.lives = Math.max(e.lives, 10);
			e.update(0.1f);
			t += 0.1f;
		}
		check(e.wave > 15, "endless continues past wave 15 (reached " + e.wave + ")");
		// pause freezes
		TdGame p = new TdGame(TdMap.PLAINS_VILLAGE, false, false, 1);
		p.startWave();
		run(p, 2f);
		p.togglePause();
		float time = p.time;
		run(p, 2f);
		check(p.time == time, "pause freezes the game");
		p.togglePause();
		p.toggleSpeed();
		check(p.speed == 2, "speed toggles to 2x");
	}

	static void config() throws Exception {
		Path dir = Files.createTempDirectory("mtdcfg");
		Path f = dir.resolve("mobtowerdefense.json");
		MtdConfig c = MtdConfig.load(f);
		check(c.enabled && c.gamesPlayed == 0, "defaults");
		c.recordSolo(TdMap.NETHER_FORTRESS, true, 15, 4321, 120, false);
		c.recordSolo(TdMap.NETHER_FORTRESS, false, 7, 1000, 30, false);
		c.recordSolo(TdMap.DEEP_DARK, false, 22, 9000, 300, true);
		c.recordVersus(true, 50);
		c.markKnown("Steve");
		c.whisperCmd = 2;
		c.save(f);
		MtdConfig d = MtdConfig.load(f);
		check(d.gamesPlayed == 3 && d.victories == 1, "stats persist");
		check(d.get(d.bestScore, TdMap.NETHER_FORTRESS) == 4321 && d.get(d.bestWave, TdMap.NETHER_FORTRESS) == 15 && d.get(d.mapWins, TdMap.NETHER_FORTRESS) == 1, "per-map high scores persist");
		check(d.bestWaveEndless == 22 && d.versusWins == 1 && d.versusPlayed == 1 && d.totalKills == 500, "endless/versus stats persist");
		check(d.knows("steve") && d.whisper().equals("w"), "known players + whisper persist");
		Files.writeString(f, "{ not json");
		check(MtdConfig.load(f).gamesPlayed == 0, "corrupt config falls back to defaults");
	}
}
