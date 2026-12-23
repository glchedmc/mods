package dev.glchd.holiday.selftest;

import dev.glchd.holiday.core.Countdown;
import dev.glchd.holiday.core.HolidayConfig;
import dev.glchd.holiday.core.HolidayMath;
import dev.glchd.holiday.core.HolidayMath.Target;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

public final class SelfTest {
	static int pass, fail;

	static void check(String name, boolean ok) {
		if (ok) {
			pass++;
		} else {
			fail++;
			System.out.println("FAIL: " + name);
		}
	}

	static String cd(int y, int mo, int d, int h, int mi) {
		return Countdown.of(LocalDateTime.of(y, mo, d, h, mi)).text();
	}

	public static void main(String[] args) throws Exception {
		// Countdown math
		check("Dec 23 11:00 -> 1d 13h", cd(2026, 12, 23, 11, 0).equals("1d 13h until Christmas"));
		check("Dec 22 11:00 -> 2d 13h", cd(2026, 12, 22, 11, 0).equals("2d 13h until Christmas"));
		check("Jan 2 counts to Christmas", cd(2027, 1, 2, 0, 0).equals("357d 0h until Christmas"));
		check("July counts to Christmas", cd(2026, 7, 1, 0, 0).endsWith("until Christmas"));
		check("Dec 24 18:30 -> 5h 30m", cd(2026, 12, 24, 18, 30).equals("5h 30m until Christmas"));
		check("Dec 24 23:50 -> 10m 00s", cd(2026, 12, 24, 23, 50).equals("10m 00s until Christmas"));
		check("Dec 25 Merry Christmas", cd(2026, 12, 25, 0, 0).equals("Merry Christmas!") && cd(2026, 12, 25, 23, 59).equals("Merry Christmas!"));
		check("Dec 25 kind", Countdown.of(LocalDateTime.of(2026, 12, 25, 12, 0)).kind() == Countdown.Kind.CHRISTMAS);
		check("Dec 26 -> 6d to NY", cd(2026, 12, 26, 0, 0).equals("6d 0h until New Year's"));
		check("Dec 31 20:00 -> 4h 00m", cd(2026, 12, 31, 20, 0).equals("4h 00m until New Year's"));
		check("Dec 30 12:00 -> 1d 12h", cd(2026, 12, 30, 12, 0).equals("1d 12h until New Year's"));
		check("Jan 1 Happy New Year", cd(2027, 1, 1, 0, 0).equals("Happy New Year!") && cd(2027, 1, 1, 23, 0).equals("Happy New Year!"));
		check("leap year Feb", cd(2028, 2, 28, 0, 0).equals("301d 0h until Christmas"));

		// Twinkle
		boolean range = true, varies = false;
		float first = HolidayMath.twinkle(3, 70, -9, 0, 1);
		for (int i = 0; i < 2000; i++) {
			float t = HolidayMath.twinkle(i % 37, 60 + i % 11, -i % 29, i * 0.037, 1.0);
			range &= t >= 0.349f && t <= 1.001f;
			varies |= Math.abs(t - first) > 0.2f;
		}
		check("twinkle in 0.35..1", range);
		check("twinkle varies over time", varies);
		check("twinkle deterministic", HolidayMath.twinkle(5, 6, 7, 12.5, 1) == HolidayMath.twinkle(5, 6, 7, 12.5, 1));
		boolean phaseDiffers = false;
		for (int i = 1; i < 20; i++) {
			phaseDiffers |= Math.abs(HolidayMath.twinkle(0, 64, 0, 1.0, 1) - HolidayMath.twinkle(i, 64, 0, 1.0, 1)) > 0.05f;
		}
		check("bulbs twinkle out of phase", phaseDiffers);

		// Palettes & cycling
		int[] custom = {0x111111, 0x222222, 0x333333, 0x444444};
		check("4 presets", HolidayConfig.PRESETS.length == 4);
		check("classic has 5 colors", HolidayMath.palette(0, custom).length == 5);
		check("frost differs from classic", !Arrays.equals(HolidayMath.palette(0, custom), HolidayMath.palette(1, custom)));
		check("gold differs from frost", !Arrays.equals(HolidayMath.palette(1, custom), HolidayMath.palette(2, custom)));
		check("custom palette", Arrays.equals(HolidayMath.palette(3, custom), custom));
		Set<Integer> seen = new HashSet<>();
		for (int x = 0; x < 40; x++) {
			for (int z = 0; z < 40; z++) {
				int col = HolidayMath.bulbColor(x, 70, z, HolidayMath.palette(0, custom));
				boolean inPal = false;
				for (int p : HolidayMath.palette(0, custom)) {
					inPal |= p == col;
				}
				check_silent(inPal);
				seen.add(col);
			}
		}
		check("bulb colors come from palette", silentOk);
		check("palette cycles across bulbs (all 5 used)", seen.size() == 5);

		// Deterministic bulb placement
		boolean det = true, bounded = true;
		for (Target t : Target.values()) {
			for (int i = 0; i < 300; i++) {
				int x = i * 3 - 400, y = 60 + i % 30, z = 77 - i * 7;
				double[] a = HolidayMath.bulbOffset(x, y, z, t);
				double[] b = HolidayMath.bulbOffset(x, y, z, t);
				det &= Arrays.equals(a, b);
				for (double v : a) {
					bounded &= v >= -0.25 && v <= 1.25;
				}
				det &= HolidayMath.hasBulb(x, y, z, t, 1.0) == HolidayMath.hasBulb(x, y, z, t, 1.0);
			}
		}
		check("bulb placement deterministic", det);
		check("bulbs sit on/near their block", bounded);
		int n1 = 0, n2 = 0;
		for (int x = 0; x < 60; x++) {
			for (int z = 0; z < 60; z++) {
				n1 += HolidayMath.hasBulb(x, 70, z, Target.LEAVES, 0.5) ? 1 : 0;
				n2 += HolidayMath.hasBulb(x, 70, z, Target.LEAVES, 2.0) ? 1 : 0;
			}
		}
		check("density increases bulb count (" + n1 + " < " + n2 + ")", n1 < n2 && n1 > 0);
		int lanterns = 0;
		for (int x = 0; x < 50; x++) {
			lanterns += HolidayMath.hasBulb(x, 70, 0, Target.LANTERN, 1.0) ? 1 : 0;
		}
		check("every lantern gets an ornament", lanterns == 50);
		check("note pitch E5", Math.abs(HolidayMath.notePitch(10) - Math.pow(2, 10 / 12.0)) < 1e-6);

		// Config save/load & clamping
		Path dir = Files.createTempDirectory("holiday-selftest");
		Path f = dir.resolve("holiday_snow_and_lights.json");
		HolidayConfig def = HolidayConfig.load(f);
		check("defaults: enabled, snow, lights, hats on players, mobs off, self on", def.enabled && def.snow && def.lights && def.hats && def.hatsOnPlayers && !def.hatsOnMobs && def.hatOnSelf);
		HolidayConfig c = new HolidayConfig();
		c.snowDensity = 99;
		c.lightsRadius = 2;
		c.lightsDensity = -5;
		c.twinkleSpeed = Double.NaN;
		c.lightPreset = 7;
		c.corner = -1;
		c.hudScale = 9;
		c.hatSize = 0.1;
		c.chimeVolume = 3;
		c.hudAccent = 0xFF112233;
		c.hatsOnMobs = true;
		c.snowOnlyOutdoors = true;
		c.save(f);
		HolidayConfig l = HolidayConfig.load(f);
		check("clamp snow density", l.snowDensity == 3.0);
		check("clamp lights radius", l.lightsRadius == 8);
		check("clamp lights density", l.lightsDensity == 0.25);
		check("NaN twinkle -> default", l.twinkleSpeed == 1.0);
		check("preset wraps", l.lightPreset == 3);
		check("corner wraps", l.corner == 3);
		check("clamp hud scale", l.hudScale == 2.0);
		check("clamp hat size", l.hatSize == 0.5);
		check("clamp chime volume", l.chimeVolume == 1.0);
		check("color stored as RGB", l.hudAccent == 0x112233);
		check("booleans round-trip", l.hatsOnMobs && l.snowOnlyOutdoors && l.hatsOnPlayers);
		Files.writeString(f, "{ not json");
		check("corrupt config -> defaults", HolidayConfig.load(f).snowDensity == 1.0);

		System.out.println("Self-test: " + pass + " passed, " + fail + " failed");
		if (fail > 0) {
			System.exit(1);
		}
	}

	static boolean silentOk = true;

	static void check_silent(boolean ok) {
		silentOk &= ok;
	}
}
