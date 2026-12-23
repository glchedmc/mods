package dev.glchd.holidaycosmetics.selftest;

import dev.glchd.holidaycosmetics.core.CosmeticMath;
import dev.glchd.holidaycosmetics.core.CosmeticsConfig;
import java.nio.file.Files;
import java.nio.file.Path;

/** Plain-Java self-test: presets, bitmask/active counts, halo/wing animation math, trail density, config save/load/clamping. */
public final class SelfTest {
	static int pass = 0, fail = 0;

	static void check(String name, boolean ok) {
		if (ok) {
			pass++;
		} else {
			fail++;
			System.out.println("FAIL: " + name);
		}
	}

	static boolean near(double a, double b) {
		return Math.abs(a - b) < 1e-9;
	}

	public static void main(String[] args) throws Exception {
		// Presets
		check("santa preset", CosmeticMath.presetMask("santa") == (CosmeticMath.SANTA_HAT | CosmeticMath.CHRISTMAS_SWEATER | CosmeticMath.SCARF));
		check("reindeer preset", CosmeticMath.presetMask("reindeer") == (CosmeticMath.ANTLERS | CosmeticMath.CHRISTMAS_SWEATER | CosmeticMath.SCARF));
		check("angel preset", CosmeticMath.presetMask("angel") == (CosmeticMath.FROST_HALO | CosmeticMath.CANDY_WINGS | CosmeticMath.SNOW_TRAIL));
		check("angel alias", CosmeticMath.presetMask("Winter Angel") == CosmeticMath.presetMask("angel"));
		check("all preset", CosmeticMath.presetMask("all") == CosmeticMath.ALL);
		check("off preset", CosmeticMath.presetMask("off") == 0);
		check("case-insensitive", CosmeticMath.presetMask("SANTA") == CosmeticMath.presetMask("santa"));
		check("unknown preset", CosmeticMath.presetMask("pumpkin") == -1 && CosmeticMath.presetMask(null) == -1);
		check("seven cosmetics", CosmeticMath.COUNT == 7 && CosmeticMath.count(CosmeticMath.ALL) == 7 && CosmeticMath.NAMES.length == 7);

		// Bitmask / active counts
		CosmeticsConfig c = new CosmeticsConfig();
		check("default mask hat + sweater", c.mask() == (CosmeticMath.SANTA_HAT | CosmeticMath.CHRISTMAS_SWEATER) && c.activeCount() == 2);
		for (String p : CosmeticMath.PRESETS) {
			check("apply " + p, c.applyPreset(p) && c.mask() == CosmeticMath.presetMask(p));
		}
		c.applyPreset("all");
		check("all count 7", c.activeCount() == 7 && c.matchingPreset() == 3);
		c.enabled = false;
		check("master off -> 0 active", c.activeCount() == 0 && c.mask() == CosmeticMath.ALL);
		c.applyPreset("santa");
		check("preset turns master back on", c.enabled && c.activeCount() == 3 && c.matchingPreset() == 0);
		c.applyPreset("off");
		check("off keeps master state", c.mask() == 0 && c.activeCount() == 0);
		check("bad preset rejected", !c.applyPreset("nope"));
		c.setMask(CosmeticMath.ANTLERS | CosmeticMath.CHRISTMAS_SWEATER);
		check("setMask round trip", c.antlers && c.christmasSweater && !c.santaHat && !c.scarf && c.activeCount() == 2);
		c.setMask(0xFF);
		check("setMask ignores high bits in count", CosmeticMath.count(c.mask()) == 7);
		check("describe none", CosmeticMath.describe(0).equals("None"));
		check("describe list", CosmeticMath.describe(CosmeticMath.SANTA_HAT | CosmeticMath.CHRISTMAS_SWEATER).equals("Santa Hat, Christmas Sweater"));
		c.setMask(CosmeticMath.CANDY_WINGS);
		check("custom combo no preset match", c.matchingPreset() == -1);

		// Halo rotation
		check("halo starts at 0", near(CosmeticMath.haloAngle(0, 1), 0));
		check("halo 1s = 45 deg", near(CosmeticMath.haloAngle(1, 1), 45));
		check("halo wraps", near(CosmeticMath.haloAngle(8, 1), 0) && near(CosmeticMath.haloAngle(9, 1), 45));
		check("halo speed", near(CosmeticMath.haloAngle(1, 2), 90));
		check("halo range", CosmeticMath.haloAngle(123.4, 1.7) >= 0 && CosmeticMath.haloAngle(123.4, 1.7) < 360 && CosmeticMath.haloAngle(-3, 1) >= 0);
		boolean bobOk = true;
		for (double t = 0; t < 20; t += 0.1) {
			bobOk &= Math.abs(CosmeticMath.haloBob(t)) <= 0.025 + 1e-12;
		}
		check("halo bob bounded", bobOk);

		// Wing flap
		check("flap zero at t=0", near(CosmeticMath.wingFlap(0, 0, false), 0));
		double idleMax = 0, moveMax = 0, airMax = 0;
		for (double t = 0; t < 10; t += 0.01) {
			idleMax = Math.max(idleMax, Math.abs(CosmeticMath.wingFlap(t, 0, false)));
			moveMax = Math.max(moveMax, Math.abs(CosmeticMath.wingFlap(t, 1, false)));
			airMax = Math.max(airMax, Math.abs(CosmeticMath.wingFlap(t, 1, true)));
		}
		check("idle sway ~8 deg", idleMax > 7.5 && idleMax <= 8.0 + 1e-9);
		check("moving flaps wider", moveMax > idleMax + 15);
		check("jumping flaps widest", airMax > moveMax);
		check("activity standing", near(CosmeticMath.activity(0, false, false), 0));
		check("activity sprint", CosmeticMath.activity(0.28, true, false) >= 0.8);
		check("activity fly", CosmeticMath.activity(0.5, false, true) >= 0.9 && CosmeticMath.activity(5, false, false) == 1);
		check("stripes alternate", !CosmeticMath.stripeIsAccent(0) && CosmeticMath.stripeIsAccent(1) && !CosmeticMath.stripeIsAccent(2) && CosmeticMath.stripeIsAccent(-1));

		// Trail
		check("trail none when still", CosmeticMath.trailParticles(1, 0, false, false, 0.5) == 0);
		check("trail when walking", CosmeticMath.trailParticles(1, 0.2, false, false, 0.99) >= 1);
		check("trail denser with density", CosmeticMath.trailParticles(3, 0.28, true, false, 0.99) > CosmeticMath.trailParticles(0.25, 0.28, true, false, 0.99));
		check("trail capped", CosmeticMath.trailParticles(3, 5, true, true, 0.99) <= 8);

		// Config save/load/clamping
		Path dir = Files.createTempDirectory("holiday-cosmetics-test");
		Path f = dir.resolve("config").resolve("holiday_cosmetics.json");
		CosmeticsConfig s = new CosmeticsConfig();
		s.applyPreset("angel");
		s.christmasSweater = true;
		s.sweaterPrimary = 0xAA1122;
		s.sweaterAccent = 0x117733;
		s.sweaterTrim = 0xEEEEEE;
		s.showOnOthers = true;
		s.scale = 1.35;
		s.heightOffset = -0.2;
		s.wingPrimary = 0x123456;
		s.trailDensity = 2.5;
		s.save(f);
		CosmeticsConfig l = CosmeticsConfig.load(f);
		check("save/load mask", l.mask() == s.mask() && l.candyWings && l.frostHalo && l.snowTrail && l.christmasSweater);
		check("save/load sweater colors", l.sweaterPrimary == 0xAA1122 && l.sweaterAccent == 0x117733 && l.sweaterTrim == 0xEEEEEE);
		check("save/load values", l.showOnOthers && near(l.scale, 1.35) && near(l.heightOffset, -0.2) && l.wingPrimary == 0x123456 && near(l.trailDensity, 2.5));
		CosmeticsConfig bad = new CosmeticsConfig();
		bad.scale = 99;
		bad.heightOffset = -7;
		bad.trailDensity = Double.NaN;
		bad.animationSpeed = 0;
		bad.hatPrimary = 0xFFD92632;
		bad.sweaterPrimary = 0xFFC81E2B;
		bad.save(f);
		CosmeticsConfig cl = CosmeticsConfig.load(f);
		check("clamp scale", near(cl.scale, 2.0));
		check("clamp height", near(cl.heightOffset, -0.5));
		check("NaN density -> default", near(cl.trailDensity, 1.0));
		check("clamp anim speed", near(cl.animationSpeed, 0.25));
		check("color strips alpha", cl.hatPrimary == 0xD92632 && cl.sweaterPrimary == 0xC81E2B);
		Files.writeString(f, "{ not json");
		check("corrupt file -> defaults", CosmeticsConfig.load(f).mask() == (CosmeticMath.SANTA_HAT | CosmeticMath.CHRISTMAS_SWEATER));
		check("missing file -> defaults", CosmeticsConfig.load(dir.resolve("missing.json")).enabled);
		Files.deleteIfExists(f);
		Files.deleteIfExists(f.getParent());
		Files.deleteIfExists(dir);

		System.out.println("Holiday Cosmetics self-test: " + pass + " passed, " + fail + " failed");
		if (fail > 0) {
			System.exit(1);
		}
	}
}
