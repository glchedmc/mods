package dev.glchd.winteraurora.selftest;

import dev.glchd.winteraurora.core.AuroraConfig;
import dev.glchd.winteraurora.core.AuroraMath;
import java.nio.file.Files;
import java.nio.file.Path;

/** Plain-Java self-test: config serialization, palettes, night fade, ribbon wave/geometry and vertex alpha. */
public final class SelfTest {
	static int checks;
	static int fails;

	static void check(boolean ok, String what) {
		checks++;
		if (!ok) {
			fails++;
			System.out.println("FAIL: " + what);
		}
	}

	static boolean near(double a, double b, double eps) {
		return Math.abs(a - b) <= eps;
	}

	public static void main(String[] args) throws Exception {
		Path dir = Files.createTempDirectory("aurora-selftest");
		Path f = dir.resolve("winter_sky_and_aurora.json");

		// Config defaults + round trip
		AuroraConfig d = AuroraConfig.load(f);
		check(d.enabled && d.aurora && !d.alwaysOn && d.breath, "defaults");
		d.enabled = false;
		d.alwaysOn = true;
		d.palette = 2;
		d.intensity = 1.35;
		d.speed = 0.5;
		d.ribbons = 5;
		d.customPrimary = 0x123456;
		d.customAccent = 0xABCDEF;
		d.breathColdOnly = true;
		d.save(f);
		String json = Files.readString(f);
		check(json.contains("\"palette\": 2") && json.contains("\"alwaysOn\": true"), "json contents");
		AuroraConfig l = AuroraConfig.load(f);
		check(!l.enabled && l.alwaysOn && l.palette == 2 && near(l.intensity, 1.35, 1e-9) && near(l.speed, 0.5, 1e-9) && l.ribbons == 5, "round trip values");
		check(l.customPrimary == 0x123456 && l.customAccent == 0xABCDEF && l.breathColdOnly, "round trip colors");

		// Corrupt / out-of-range config
		Files.writeString(f, "{ not json");
		check(AuroraConfig.load(f).enabled, "corrupt file -> defaults");
		Files.writeString(f, "{\"intensity\": 99, \"speed\": -4, \"ribbons\": 40, \"palette\": -1, \"customPrimary\": -1, \"breathAmount\": 0}");
		AuroraConfig s = AuroraConfig.load(f);
		check(s.intensity == 2.0 && s.speed == 0.1 && s.ribbons == 6 && s.palette == 3 && s.customPrimary == 0xFFFFFF && s.breathAmount == 0.25, "sanitize clamps");

		// Palette names
		check(AuroraConfig.paletteIndex("emerald") == 0 && AuroraConfig.paletteIndex("holiday") == 1 && AuroraConfig.paletteIndex("arctic") == 2 && AuroraConfig.paletteIndex("custom") == 3, "palette ids");
		check(AuroraConfig.paletteIndex("Violet") == 2 && AuroraConfig.paletteIndex("nope") == -1, "palette aliases");

		// Night fade
		check(AuroraMath.nightVisibility(6000, false) == 0f, "noon hidden");
		check(AuroraMath.nightVisibility(6000, true) == 1f, "always-on at noon");
		check(AuroraMath.nightVisibility(18000, false) == 1f, "midnight visible");
		check(AuroraMath.nightVisibility(12000, false) == 0f, "sunset start hidden");
		float prev = -1;
		boolean mono = true;
		for (long t = 12000; t <= 13800; t += 50) {
			float v = AuroraMath.nightVisibility(t, false);
			mono &= v >= prev - 1e-6;
			prev = v;
		}
		check(mono && near(AuroraMath.nightVisibility(12900, false), 0.5, 1e-3), "dusk fade in is smooth and monotonic");
		prev = 2;
		mono = true;
		for (long t = 22200; t <= 24000; t += 50) {
			float v = AuroraMath.nightVisibility(t, false);
			mono &= v <= prev + 1e-6;
			prev = v;
		}
		check(mono && AuroraMath.nightVisibility(24000, false) == 0f, "dawn fade out is smooth and monotonic");
		check(near(AuroraMath.nightVisibility(-6000, false), 1f, 1e-6), "negative time wraps");
		check(near(AuroraMath.nightVisibility(24000L * 7 + 18000, false), 1f, 1e-6), "multi-day time wraps");

		// Palettes
		int[] ef = AuroraMath.palette(0, 0, 0, 0);
		check(ef[0] == 0x2BFF8F, "emerald preset");
		int[] cu = AuroraMath.palette(3, 0x111111, 0x222222, 0x333333);
		check(cu[0] == 0x111111 && cu[1] == 0x222222 && cu[2] == 0x333333, "custom palette");
		check(AuroraMath.heightColor(cu, 0f) == 0x111111 && AuroraMath.heightColor(cu, 1f) == 0x333333 && AuroraMath.heightColor(cu, 0.5f) == 0x222222, "height colour endpoints");
		check(AuroraMath.mix(0x000000, 0xFFFFFF, 0.5f) == 0x808080, "mix midpoint");

		// Waves and geometry
		double maxJump = 0;
		double maxAbs = 0;
		boolean finite = true;
		for (int r = 0; r < 6; r++) {
			for (double t = 0; t < 600; t += 0.37) {
				double prevW = AuroraMath.wave(r, -150, t, 1.0);
				for (double sPos = -150; sPos <= 150; sPos += 0.5) {
					double w = AuroraMath.wave(r, sPos, t, 1.0);
					finite &= Double.isFinite(w);
					maxAbs = Math.max(maxAbs, Math.abs(w));
					maxJump = Math.max(maxJump, Math.abs(w - prevW));
					prevW = w;
				}
			}
		}
		check(finite, "wave finite");
		check(maxAbs <= 11.2 + 1e-9, "wave bounded (" + maxAbs + ")");
		check(maxJump < 0.5, "wave continuous along ribbon (max step " + maxJump + ")");
		double tJump = 0;
		for (double t = 0; t < 100; t += 1.0 / 60) {
			tJump = Math.max(tJump, Math.abs(AuroraMath.wave(1, 20, t + 1.0 / 60, 3.0) - AuroraMath.wave(1, 20, t, 3.0)));
		}
		check(tJump < 0.35, "wave smooth over time (max frame step " + tJump + ")");
		check(AuroraMath.wave(0, 10, 5, 1) != AuroraMath.wave(1, 10, 5, 1), "ribbons have different phases");
		double minBase = 1e9, maxTop = -1e9;
		for (int r = 0; r < 6; r++) {
			for (double sPos = -150; sPos <= 150; sPos += 1) {
				double b = AuroraMath.baseHeight(r, sPos, 3, 1);
				minBase = Math.min(minBase, b);
				maxTop = Math.max(maxTop, b + AuroraMath.curtainHeight(r, sPos, 3, 1));
			}
		}
		check(minBase > 15 && maxTop < 100, "curtain stays in the sky (base>15, top<100): " + minBase + ".." + maxTop);

		// Alpha profile
		check(AuroraMath.endFade(0) == 0f && AuroraMath.endFade(1) == 0f && AuroraMath.endFade(0.5) == 1f, "end fade");
		check(AuroraMath.heightProfile(0f) == 0f && AuroraMath.heightProfile(1f) == 0f && AuroraMath.heightProfile(0.15f) > 0.5f, "height profile soft edges");
		int aMid = AuroraMath.vertexAlpha(0, 0, 0.5, 0.15f, 10, 1, 1f, 1.0);
		check(aMid > 60 && aMid <= 255, "visible alpha mid-curtain: " + aMid);
		check(AuroraMath.vertexAlpha(0, 0, 0.5, 0.15f, 10, 1, 0f, 1.0) == 0, "zero visibility -> invisible");
		check(AuroraMath.vertexAlpha(0, 0, 0.5, 0.15f, 10, 1, 1f, 2.0) >= aMid, "intensity raises alpha");
		boolean bounded = true;
		for (double t = 0; t < 300; t += 0.9) {
			for (int b = 0; b <= AuroraMath.BANDS; b++) {
				int a = AuroraMath.vertexAlpha(2, 33, 0.4, b / (float) AuroraMath.BANDS, t, 3.0, 1f, 2.0);
				bounded &= a >= 0 && a <= 255;
			}
		}
		check(bounded, "alpha always 0..255");
		check(AuroraMath.SEGMENTS * AuroraMath.BANDS * 6 * 4 < 10000, "vertex budget reasonable");

		System.out.println((fails == 0 ? "PASS" : "FAILED") + ": " + (checks - fails) + "/" + checks + " checks passed");
		if (fails > 0) {
			System.exit(1);
		}
	}
}
