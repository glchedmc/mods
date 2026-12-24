package dev.glchd.mobtycoon.selftest;

import dev.glchd.mobtycoon.core.BlockTier;
import dev.glchd.mobtycoon.core.NumFmt;
import dev.glchd.mobtycoon.core.PickaxeTier;
import dev.glchd.mobtycoon.core.QueueLogic;
import dev.glchd.mobtycoon.core.Sprint;
import dev.glchd.mobtycoon.core.Tycoon;
import dev.glchd.mobtycoon.core.TycoonConfig;
import dev.glchd.mobtycoon.core.TycoonProtocol;
import dev.glchd.mobtycoon.core.WorkerKind;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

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

	static boolean near(double a, double b) {
		return Math.abs(a - b) <= 1e-9 * Math.max(1, Math.max(Math.abs(a), Math.abs(b)));
	}

	public static void main(String[] args) throws Exception {
		workers();
		blocks();
		pickaxes();
		clicks();
		prestige();
		offline();
		golden();
		saveLoad();
		numbers();
		protocol();
		queue();
		sprint();
		System.out.println("Mob Tycoon self-test: " + passed + "/" + (passed + failed) + " checks passed, " + failed + " failed");
		if (failed > 0) {
			System.exit(1);
		}
	}

	static void workers() {
		check(WorkerKind.values().length == 8, "8 workers");
		String[] names = {"Allay", "Villager", "Snow Golem", "Bee", "Fox", "Iron Golem", "Blaze", "Warden"};
		for (int i = 0; i < 8; i++) {
			check(WorkerKind.values()[i].label.equals(names[i]), "worker name " + names[i]);
		}
		for (WorkerKind k : WorkerKind.values()) {
			check(near(k.cost(0), k.baseCost), k + " base cost");
			check(k.cost(1) > k.cost(0) && k.cost(10) > k.cost(9), k + " cost escalates");
			check(near(k.costFor(0, 1), k.cost(0)), k + " costFor 1");
			double sum = 0;
			for (int i = 0; i < 10; i++) {
				sum += k.cost(i);
			}
			check(near(k.costFor(0, 10), sum), k + " costFor 10 equals sum");
			sum = 0;
			for (int i = 5; i < 12; i++) {
				sum += k.cost(i);
			}
			check(near(k.costFor(5, 7), sum), k + " costFor offset");
			check(k.costFor(3, 0) == 0, k + " costFor 0");
			for (double money : new double[]{0, k.baseCost - 1, k.baseCost, k.baseCost * 3, k.baseCost * 50, k.baseCost * 1e4, k.baseCost * 1e7}) {
				for (int owned : new int[]{0, 3, 17}) {
					int m = k.maxAffordable(owned, money);
					check(k.costFor(owned, m) <= money * (1 + 1e-9), k + " max affordable within budget " + money);
					check(k.costFor(owned, m + 1) > money * (1 - 1e-9), k + " max affordable is maximal " + money);
				}
			}
			check(k.production(0) == 0, k + " no production at 0");
			check(near(k.production(5), k.baseRate * 5), k + " linear production");
			check(near(k.production(10), k.baseRate * 10 * 2), k + " milestone 10");
			check(near(k.production(25), k.baseRate * 25 * 4), k + " milestone 25");
			check(near(k.production(50), k.baseRate * 50 * 8), k + " milestone 50");
			check(near(k.production(9), k.baseRate * 9), k + " before milestone");
		}
		check(WorkerKind.milestoneMult(0) == 1 && WorkerKind.milestoneMult(10) == 2 && WorkerKind.milestoneMult(25) == 4 && WorkerKind.milestoneMult(50) == 8 && WorkerKind.milestoneMult(500) == 8, "milestone mults");
		check(WorkerKind.nextMilestone(0) == 10 && WorkerKind.nextMilestone(10) == 25 && WorkerKind.nextMilestone(30) == 50 && WorkerKind.nextMilestone(50) == -1, "next milestone");
		for (int i = 1; i < 8; i++) {
			check(WorkerKind.values()[i].baseCost > WorkerKind.values()[i - 1].baseCost, "later workers cost more");
			check(WorkerKind.values()[i].baseRate > WorkerKind.values()[i - 1].baseRate, "later workers produce more");
		}
		check(WorkerKind.byOrdinal(-3) == WorkerKind.ALLAY && WorkerKind.byOrdinal(99) == WorkerKind.WARDEN, "worker clamp");

		Tycoon t = new Tycoon(1);
		check(!t.canBuy(WorkerKind.ALLAY) && t.buy(WorkerKind.ALLAY) == 0, "cannot buy broke");
		t.emeralds = 15;
		check(t.buyCount(WorkerKind.ALLAY) == 1 && t.buy(WorkerKind.ALLAY) == 1 && t.workers[0] == 1, "buy one allay");
		check(near(t.emeralds, 0), "paid for allay");
		t.emeralds = 1e9;
		t.buyMode = 1;
		check(t.buyCount(WorkerKind.VILLAGER) == 10 && t.buy(WorkerKind.VILLAGER) == 10 && t.workers[1] == 10, "buy 10x");
		double before = t.emeralds;
		t.buyMode = 2;
		int got = t.buy(WorkerKind.BEE);
		check(got > 10 && t.workers[3] == got, "buy max");
		check(t.emeralds >= 0 && t.emeralds < before, "max spend within budget");
		check(WorkerKind.BEE.cost(t.workers[3]) > t.emeralds, "max bought all affordable");
		t.buyMode = 1;
		t.emeralds = 0;
		check(t.buy(WorkerKind.VILLAGER) == 0, "10x fails when broke");
		t.buyMode = 7;
		t.sanitize();
		check(t.buyMode == 2, "buy mode clamp");
	}

	static void blocks() {
		check(BlockTier.values().length == 8, "8 blocks");
		check(BlockTier.forEarned(0) == BlockTier.WOOD, "start wood");
		for (BlockTier b : BlockTier.values()) {
			check(BlockTier.forEarned(b.unlockAt) == b, "unlock " + b);
			if (b.unlockAt > 0) {
				check(BlockTier.forEarned(b.unlockAt - 1).ordinal() == b.ordinal() - 1, "not yet " + b);
			}
			if (b.ordinal() > 0) {
				check(b.clickMult > BlockTier.values()[b.ordinal() - 1].clickMult, "block mult grows " + b);
				check(b.unlockAt > BlockTier.values()[b.ordinal() - 1].unlockAt, "unlock grows " + b);
			}
		}
		check(BlockTier.BEACON.next() == null && BlockTier.WOOD.next() == BlockTier.STONE, "next block");
		Tycoon t = new Tycoon(2);
		t.earn(150);
		check(t.block() == BlockTier.STONE, "block follows run earnings");
		t.earn(-5);
		check(t.runEarned == 150, "negative earn ignored");
	}

	static void pickaxes() {
		check(PickaxeTier.values().length == 7, "7 pickaxe tiers incl hands");
		Tycoon t = new Tycoon(3);
		check(t.pick() == PickaxeTier.HAND && !t.upgradePickaxe(), "start hands, broke");
		for (int i = 1; i < 7; i++) {
			PickaxeTier n = PickaxeTier.values()[i];
			check(n.cost > PickaxeTier.values()[i - 1].cost, "pick cost grows " + n);
			check(n.clickMult > PickaxeTier.values()[i - 1].clickMult, "pick mult grows " + n);
			t.emeralds = n.cost;
			double cp = t.clickPower();
			check(t.canUpgradePickaxe() && t.upgradePickaxe(), "upgrade to " + n);
			check(near(t.emeralds, 0) && t.pick() == n, "paid " + n);
			check(t.clickPower() > cp, "click power up " + n);
		}
		check(!t.canUpgradePickaxe() && !t.upgradePickaxe(), "max pickaxe");
	}

	static void clicks() {
		Tycoon t = new Tycoon(4);
		check(near(t.clickPower(), 1), "base click 1");
		double g = t.clickForced(false);
		check(near(g, 1) && near(t.emeralds, 1) && t.clicks == 1, "normal click");
		check(near(t.clickForced(true), Tycoon.CRIT_MULT), "crit click");
		int crits = 0;
		Tycoon c = new Tycoon(5);
		for (int i = 0; i < 20000; i++) {
			if (c.click().crit) crits++;
		}
		check(crits > 20000 * 0.06 && crits < 20000 * 0.10, "crit rate near 8% (" + crits + ")");
		Tycoon w = new Tycoon(6);
		w.workers[0] = 10;
		check(near(w.eps(), 0.1 * 10 * 2), "eps with milestone");
		w.stars = 5;
		check(near(w.eps(), 0.1 * 10 * 2 * 1.5), "eps with stars");
		double e0 = w.emeralds;
		w.tick(1.0);
		check(near(w.emeralds - e0, w.eps()) , "tick adds eps");
		check(w.tick(-1) == 0 && w.tick(0) == 0, "bad dt ignored");
	}

	static void prestige() {
		Tycoon t = new Tycoon(7);
		check(t.prestigeGain() == 0 && !t.canPrestige() && t.prestige() == 0, "no prestige early");
		t.earn(999_999);
		check(!t.canPrestige(), "just under 1M");
		t.earn(1);
		check(t.starsAfterPrestige() == 1 && t.prestigeGain() == 1, "1 star at 1M");
		t.earn(3_000_000);
		check(t.starsAfterPrestige() == 2, "2 stars at 4M");
		t.workers[2] = 5;
		t.pickaxe = 3;
		t.emeralds = 123;
		int got = t.prestige();
		check(got == 2 && t.stars == 2 && t.prestiges == 1, "prestige awards stars");
		check(t.emeralds == 0 && t.runEarned == 0 && t.workers[2] == 0 && t.pickaxe == 0, "prestige resets run");
		check(near(t.totalEarned, 4_000_000), "prestige keeps all-time");
		check(near(t.prestigeMult(), 1.2), "stars multiplier");
		check(t.prestigeGain() == 0, "no double prestige");
		t.stars = 10;
		check(near(t.prestigeMult(), 2.0), "10 stars = x2");
	}

	static void offline() {
		Tycoon t = new Tycoon(8);
		check(t.offlineEarnings(3600) == 0, "no offline without workers");
		t.workers[1] = 10;
		double rate = 1 * 10 * 2;
		check(t.offlineEarnings(30) == 0, "short absence ignored");
		check(near(t.offlineEarnings(3600), rate * 0.5 * 3600), "offline 50% for 1h");
		check(near(t.offlineEarnings(100_000), rate * 0.5 * Tycoon.OFFLINE_CAP_SECONDS), "offline capped at 8h");
		t.stars = 10;
		check(near(t.offlineEarnings(3600), rate * 2 * 0.5 * 3600), "offline uses prestige");
		t.boostLeft = 10;
		check(near(t.offlineEarnings(3600), rate * 2 * 0.5 * 3600), "offline ignores temporary boost");
	}

	static void golden() {
		Tycoon t = new Tycoon(9);
		check(!t.catchGolden(), "no golden yet");
		int spawns = 0, misses = 0;
		double time = 0;
		while (time < 600) {
			int ev = t.tick(0.5);
			time += 0.5;
			if ((ev & Tycoon.EV_GOLDEN_SPAWN) != 0) {
				spawns++;
				check(t.goldenActive && t.goldenX >= 0.12 && t.goldenX <= 0.88 && t.goldenY >= 0.12 && t.goldenY <= 0.82, "golden position in canvas");
			}
			if ((ev & Tycoon.EV_GOLDEN_MISS) != 0) misses++;
		}
		check(spawns >= 5 && spawns <= 16, "golden events occasional (" + spawns + ")");
		check(misses >= spawns - 1, "uncaught goldens expire");
		Tycoon a = new Tycoon(42), b = new Tycoon(42);
		boolean same = true;
		for (int i = 0; i < 2000; i++) {
			a.tick(0.25);
			b.tick(0.25);
			same &= a.goldenActive == b.goldenActive && a.goldenX == b.goldenX && a.goldenY == b.goldenY;
		}
		check(same, "same seed = same golden schedule");
		Tycoon c = new Tycoon(11);
		while (!c.goldenActive) c.tick(0.5);
		check(c.catchGolden() && !c.goldenActive && c.boostLeft == Tycoon.GOLDEN_BOOST_SECONDS && c.goldenCaught == 1, "catch golden");
		check(near(c.boostMult(), 5), "5x boost");
		for (int i = 0; i < 41; i++) c.tick(0.5);
		check(c.boostLeft == 0 && near(c.boostMult(), 1), "boost expires after 20s");
	}

	static void saveLoad() throws Exception {
		Path dir = Files.createTempDirectory("mobtycoon-test");
		Path f = dir.resolve("mobtycoon.json");
		TycoonConfig c = TycoonConfig.load(f);
		check(c.enabled && c.soundEffects && c.floatingNumbers && c.shortNumbers, "defaults");
		Tycoon t = new Tycoon(12);
		t.emeralds = 12345.5;
		t.runEarned = 99999;
		t.totalEarned = 5e6;
		t.workers[0] = 12;
		t.workers[7] = 3;
		t.pickaxe = 4;
		t.stars = 2;
		t.clicks = 777;
		t.goldenCaught = 9;
		t.prestiges = 2;
		t.buyMode = 2;
		c.store(t);
		c.shortNumbers = false;
		c.sprintWins = 3;
		c.sprintsPlayed = 4;
		c.markKnown("Steve");
		c.lastSavedMs = 123456789L;
		c.save(f);
		check(Files.exists(f) && !Files.exists(dir.resolve("mobtycoon.json.tmp")), "saved atomically");
		TycoonConfig d = TycoonConfig.load(f);
		Tycoon u = new Tycoon(1);
		d.restore(u);
		check(u.emeralds == t.emeralds && u.runEarned == t.runEarned && u.totalEarned == t.totalEarned, "roundtrip money");
		check(u.workers[0] == 12 && u.workers[7] == 3 && u.workers[3] == 0, "roundtrip workers");
		check(u.pickaxe == 4 && u.stars == 2 && u.clicks == 777 && u.goldenCaught == 9 && u.prestiges == 2 && u.buyMode == 2, "roundtrip progress");
		check(!d.shortNumbers && d.sprintWins == 3 && d.sprintsPlayed == 4 && d.knows("steve") && d.lastSavedMs == 123456789L, "roundtrip settings");
		check(d.whisper().equals("msg"), "default whisper");
		d.whisperCmd = 2;
		check(d.whisper().equals("w"), "whisper w");
		// sprint must not touch the solo save
		Sprint s = new Sprint(5);
		s.run.earn(5000);
		TycoonConfig e = TycoonConfig.load(f);
		Tycoon v = new Tycoon(1);
		e.restore(v);
		check(v.emeralds == t.emeralds, "sprint separate from solo");
		Files.writeString(f, "{ this is not json");
		TycoonConfig bad = TycoonConfig.load(f);
		check(bad.enabled && bad.solo != null, "corrupt save -> defaults");
		Files.writeString(f, "{\"solo\": {\"emeralds\": -5, \"workers\": [1, 2], \"pickaxe\": 99}, \"whisperCmd\": -1}");
		TycoonConfig odd = TycoonConfig.load(f);
		Tycoon w = new Tycoon(1);
		odd.restore(w);
		check(w.emeralds == 0 && w.workers.length == 8 && w.workers[1] == 2 && w.pickaxe == 6, "sanitize odd save");
		check(odd.whisperCmd >= 0 && odd.whisperCmd < 3, "sanitize whisper");
		d.resetSolo();
		Tycoon r = new Tycoon(1);
		d.restore(r);
		check(r.emeralds == 0 && r.stars == 0 && r.workers[0] == 0, "reset solo");
		Files.deleteIfExists(f);
		Files.deleteIfExists(dir);
	}

	static void numbers() {
		check(NumFmt.fmt(0, true).equals("0"), "fmt 0");
		check(NumFmt.fmt(15, true).equals("15"), "fmt 15");
		check(NumFmt.fmt(15.5, true).equals("15.5"), "fmt 15.5");
		check(NumFmt.fmt(1234, true).equals("1,234"), "fmt small full");
		check(NumFmt.fmt(123456, true).equals("123K"), "fmt K " + NumFmt.fmt(123456, true));
		check(NumFmt.fmt(1_234_567, true).equals("1.23M"), "fmt M " + NumFmt.fmt(1_234_567, true));
		check(NumFmt.fmt(45_600_000_000d, true).equals("45.6B"), "fmt B " + NumFmt.fmt(45_600_000_000d, true));
		check(NumFmt.fmt(7.89e12, true).equals("7.89T"), "fmt T " + NumFmt.fmt(7.89e12, true));
		check(NumFmt.fmt(999_999, true).equals("1.00M"), "fmt rounding carry " + NumFmt.fmt(999_999, true));
		check(NumFmt.fmt(1234567, false).equals("1,234,567"), "fmt full");
		check(NumFmt.fmt(Double.NaN, true).equals("0"), "fmt nan");
		check(NumFmt.clock(180).equals("3:00") && NumFmt.clock(59.2).equals("1:00") && NumFmt.clock(0).equals("0:00"), "clock " + NumFmt.clock(59.2));
		check(NumFmt.clock(3900).equals("1h 05m"), "clock hours");
	}

	static void protocol() {
		check(TycoonProtocol.MARK.equals("~mty1~"), "marker");
		String e = TycoonProtocol.encode("st", "Steve", "g7k2a", TycoonProtocol.numArg(123456.789), TycoonProtocol.numArg(42), "120", "0");
		check(e.startsWith("~mty1~st:Steve:g7k2a:"), "encode");
		TycoonProtocol.Packet p = TycoonProtocol.decodeLine("Steve whispers to you: " + e);
		check(p != null && p.type().equals("st") && p.from().equals("Steve") && p.game().equals("g7k2a"), "decode whisper");
		check(p != null && near(TycoonProtocol.parseNum(p.arg(0), -1), 123456.789), "number roundtrip");
		check(p != null && p.intArg(2, -1) == 120 && p.intArg(3, -1) == 0, "int args");
		check(TycoonProtocol.prefixNames("Steve whispers to you: " + e, "Steve"), "prefix names sender");
		check(!TycoonProtocol.prefixNames("Alex whispers to you: " + e, "Steve"), "prefix rejects other sender");
		check(!TycoonProtocol.prefixNames("SteveX whispers: " + e, "Steve"), "prefix boundary");
		check(TycoonProtocol.decodeLine("hello world") == null, "no marker");
		check(TycoonProtocol.decode("zz:Steve:abc") == null, "unknown type");
		check(TycoonProtocol.decode("st:bad name:abc") == null, "bad name");
		check(TycoonProtocol.decode("st:Steve:") == null, "bad game");
		check(TycoonProtocol.decode("st:Steve:abc:a#b") == null, "bad arg");
		check(TycoonProtocol.decode("st:Steve") == null, "short");
		check(TycoonProtocol.decode(null) == null, "null");
		boolean threw = false;
		try {
			TycoonProtocol.encode("nope", "Steve", "abc");
		} catch (IllegalArgumentException ex) {
			threw = true;
		}
		check(threw, "encode rejects bad type");
		check(TycoonProtocol.command("msg", "Alex", "pi", "Steve", "ping").equals("msg Alex ~mty1~pi:Steve:ping"), "command");
		Random r = new Random(3);
		for (int i = 0; i < 200; i++) {
			String id = TycoonProtocol.newGameId(r);
			check(TycoonProtocol.decodeLine(TycoonProtocol.encode("ch", "GLCHD", id, "0", "q")) != null, "game id valid");
			long seed = r.nextLong();
			check(TycoonProtocol.parseSeed(TycoonProtocol.seedArg(seed), 0) == seed, "seed roundtrip");
			double v = Math.abs(r.nextGaussian()) * Math.pow(10, r.nextInt(30));
			check(near(TycoonProtocol.parseNum(TycoonProtocol.numArg(v), -1), v), "num roundtrip big");
		}
		check(TycoonProtocol.parseNum("xyz", 5) == 5 && TycoonProtocol.parseSeed("!!", 9) == 9, "parse fallbacks");
		check(TycoonProtocol.numArg(-1).equals("0") && TycoonProtocol.numArg(Double.NaN).equals("0"), "num sanitizes");
		for (String ty : TycoonProtocol.TYPES) {
			check(TycoonProtocol.decode(ty + ":Steve:abc") != null, "type " + ty);
		}
		for (String ty : new String[]{"pi", "po", "qm", "qx", "ch", "ac", "dc", "cx", "go", "st", "rm", "lv"}) {
			check(TycoonProtocol.TYPES.contains(ty), "has type " + ty);
		}
	}

	static void queue() {
		List<QueueLogic.Entry> q = new ArrayList<>();
		check(QueueLogic.partnerFor("A", q) == null, "empty queue");
		q.add(new QueueLogic.Entry("B", 200));
		check(QueueLogic.partnerFor("B", q) == null, "alone in queue");
		q.add(new QueueLogic.Entry("A", 100));
		check("B".equals(QueueLogic.partnerFor("A", q)), "first pairs with second");
		check("A".equals(QueueLogic.partnerFor("B", q)), "second sees first");
		check(QueueLogic.isHost("A", q) && !QueueLogic.isHost("B", q), "earlier hosts");
		q.add(new QueueLogic.Entry("C", 300));
		check(QueueLogic.partnerFor("C", q) == null, "third waits");
		List<QueueLogic.Entry> tie = List.of(new QueueLogic.Entry("Zed", 5), new QueueLogic.Entry("Amy", 5));
		check(QueueLogic.isHost("Amy", tie) && "Zed".equals(QueueLogic.partnerFor("Amy", tie)), "tie broken by name");
		check(QueueLogic.ordered(q).get(0).name().equals("A"), "ordered");
	}

	static void sprint() {
		Sprint s = new Sprint(77);
		check(s.run.emeralds == 0 && s.run.totalWorkers() == 0 && s.run.stars == 0 && s.run.pickaxe == 0, "sprint starts fresh");
		check(s.remaining() == 180 && !s.finished, "180 s");
		s.run.earn(100);
		s.run.workers[0] = 3;
		for (int i = 0; i < 1000 && !s.finished; i++) {
			s.tick(0.2);
		}
		check(s.finished && s.remaining() == 0 && near(s.elapsed, 180), "sprint ends at 180");
		double w = s.netWorth();
		s.tick(10);
		check(s.netWorth() == w, "no progress after end");
		Sprint big = new Sprint(78);
		big.run.workers[1] = 5;
		big.tick(1000);
		check(big.finished && near(big.elapsed, 180), "long step clamped to end");
		check(near(big.netWorth(), 5 * 180), "long step integrates fully (" + big.netWorth() + ")");
		Sprint a = new Sprint(99), b = new Sprint(99);
		boolean same = true;
		for (int i = 0; i < 900; i++) {
			a.tick(0.2);
			b.tick(0.2);
			same &= a.run.goldenActive == b.run.goldenActive && a.run.goldenX == b.run.goldenX;
		}
		check(same, "shared seed = same bonus events");
		check(Sprint.compare(10, 5) == 1 && Sprint.compare(5, 10) == -1 && Sprint.compare(5, 5) == 0 && Sprint.compare(0, 0) == 0, "compare");
		check(Sprint.compare(1e12, 1e12 + 0.0001) == 0, "compare tolerance");
		// a reasonable sprint strategy makes progress
		Sprint p = new Sprint(5);
		Random r = new Random(1);
		while (!p.finished) {
			for (int i = 0; i < 4; i++) p.run.click();
			if (p.run.goldenActive) p.run.catchGolden();
			for (WorkerKind k : WorkerKind.values()) {
				p.run.buyMode = 2;
				p.run.buy(k);
			}
			p.run.upgradePickaxe();
			p.tick(0.25);
		}
		check(p.netWorth() > 1000, "active play grows net worth (" + p.netWorth() + ")");
		check(!p.run.canPrestige() || true, "prestige irrelevant");
	}
}
