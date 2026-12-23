package dev.glchd.snowballstats.selftest;

import dev.glchd.snowballstats.core.SnowConfig;
import dev.glchd.snowballstats.core.SnowballStats;
import dev.glchd.snowballstats.core.SnowballStats.Result;
import java.nio.file.Files;
import java.nio.file.Path;

public final class SelfTest {
	static int checks, fails;

	static void check(String name, boolean ok) {
		checks++;
		System.out.println((ok ? "PASS " : "FAIL ") + name);
		if (!ok) {
			fails++;
		}
	}

	static void ticks(SnowballStats s, int n) {
		for (int i = 0; i < n; i++) {
			s.tick();
		}
	}

	public static void main(String[] args) throws Exception {
		SnowballStats s = new SnowballStats();
		check("starts empty", s.thrown == 0 && s.hits == 0 && s.accuracyText().equals("--"));

		check("throw counted once", s.onThrow(1) && !s.onThrow(1) && s.thrown == 1);
		check("hit on entity", s.onHit(1) == Result.HIT && s.hits == 1 && s.streak == 1 && s.bestStreak == 1);
		check("duplicate hit ignored", s.onHit(1) == Result.ALREADY_RESOLVED && s.hits == 1 && s.thrown == 1);
		s.onGone(1, false);
		ticks(s, 10);
		check("gone after hit is not a miss", s.misses == 0 && s.streak == 1);

		s.onThrow(2);
		check("second hit", s.onHit(2) == Result.HIT && s.streak == 2 && s.bestStreak == 2);

		s.onThrow(3);
		check("block hit is a miss", s.onMiss(3) == Result.MISS && s.misses == 1 && s.streak == 0 && s.bestStreak == 2);

		s.onThrow(4);
		s.onHit(4);
		s.onThrow(5);
		s.onHit(5);
		s.onThrow(6);
		s.onHit(6);
		check("streak grows, best follows", s.streak == 3 && s.bestStreak == 3);

		// snowball disappears without a hit report -> miss after grace
		s.onThrow(7);
		s.onGone(7, false);
		ticks(s, SnowballStats.MISS_GRACE_TICKS);
		check("disappeared snowball not yet a miss during grace", s.misses == 1);
		s.tick();
		check("disappeared snowball becomes a miss", s.misses == 2 && s.streak == 0 && s.bestStreak == 3);

		// late hit report during grace still counts as hit
		s.onThrow(8);
		s.onGone(8, false);
		s.tick();
		check("late hit during grace", s.onHit(8) == Result.HIT && s.hits == 6 && s.streak == 1);
		ticks(s, 10);
		check("late hit not turned into miss", s.misses == 2);

		// unloaded snowball: unknown outcome
		s.onThrow(9);
		s.onGone(9, true);
		ticks(s, 10);
		check("unloaded snowball is neither hit nor miss", s.misses == 2 && s.hits == 6 && s.thrown == 9);

		// hit reported for a snowball never seen as thrown
		check("unseen snowball hit counts throw + hit", s.onHit(50) == Result.HIT && s.thrown == 10 && s.hits == 7);

		// in flight
		s.onThrow(60);
		check("in flight", s.inFlight() == 1);
		check("accuracy = hits / resolved", Math.abs(s.accuracy() - 700.0 / 9.0) < 1e-9);
		check("accuracy text", s.accuracyText().equals("77.8%"));
		check("resolved", s.resolved() == 9);

		// id reuse after memory expires
		ticks(s, 200);
		check("id reuse after expiry counts new throw", s.onThrow(1) && s.thrown == 12);

		// persistence
		Path dir = Files.createTempDirectory("snowballstats");
		Path f = dir.resolve("snowball_fight_stats.json");
		SnowConfig c = new SnowConfig();
		c.storeStats(s);
		c.corner = 3;
		c.accent = 4;
		c.hitSound = false;
		c.hudEnabled = false;
		c.save(f);
		SnowConfig l = SnowConfig.load(f);
		SnowballStats s2 = new SnowballStats();
		l.applyStats(s2);
		check("stats persist", s2.thrown == s.thrown && s2.hits == s.hits && s2.misses == s.misses && s2.streak == s.streak && s2.bestStreak == s.bestStreak);
		check("settings persist", l.corner == 3 && l.accent == 4 && !l.hitSound && !l.hudEnabled && l.hitParticles);
		check("accent lookup", l.accentRgb() == SnowConfig.ACCENTS[4]);
		Files.writeString(f, "{ not json");
		SnowConfig bad = SnowConfig.load(f);
		check("corrupt file falls back to defaults", bad.thrown == 0 && bad.corner == 1 && bad.enabled);
		SnowConfig missing = SnowConfig.load(dir.resolve("nope.json"));
		check("missing file gives defaults", missing.hudEnabled && missing.hitParticles && missing.countMobHits);
		Files.writeString(f, "{\"corner\": 9, \"accent\": -1, \"hits\": -5}");
		SnowConfig odd = SnowConfig.load(f);
		check("out-of-range values sanitized", odd.corner >= 0 && odd.corner < 4 && odd.accent >= 0 && odd.accent < SnowConfig.ACCENTS.length && odd.hits == 0);

		s.reset();
		check("reset clears everything", s.thrown == 0 && s.hits == 0 && s.misses == 0 && s.streak == 0 && s.bestStreak == 0 && s.inFlight() == 0);
		check("after reset a new throw works", s.onThrow(60) && s.thrown == 1);

		SnowballStats r = new SnowballStats();
		r.onThrow(1);
		r.clearFlights();
		ticks(r, 10);
		check("world change drops in-flight snowballs without a miss", r.misses == 0 && r.thrown == 1);

		System.out.println((checks - fails) + "/" + checks + " checks passed");
		if (fails > 0) {
			System.exit(1);
		}
	}
}
