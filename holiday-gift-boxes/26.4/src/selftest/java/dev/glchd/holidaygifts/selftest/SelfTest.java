package dev.glchd.holidaygifts.selftest;

import dev.glchd.holidaygifts.core.GiftConfig;
import dev.glchd.holidaygifts.core.GiftMath;
import dev.glchd.holidaygifts.core.GiftMath.Part;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Plain-Java checks for config, colour presets / rainbow hashing and ribbon/bow geometry. */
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

	static boolean near(double a, double b) {
		return Math.abs(a - b) < 1e-9;
	}

	public static void main(String[] args) throws Exception {
		// ---- config round trip
		Path dir = Files.createTempDirectory("hgb");
		Path f = dir.resolve("holiday_gift_boxes.json");
		GiftConfig d = GiftConfig.load(f);
		check("defaults: enabled", d.enabled);
		check("defaults: preset classic", d.preset == 0);
		check("defaults: sparkles on", d.sparkles);
		d.enabled = false;
		d.preset = 3;
		d.ribbonWidth = 0.2;
		d.opacity = 0.5;
		d.glow = 0.25;
		d.bow = false;
		d.barrels = false;
		d.shulkerBoxes = false;
		d.radius = 48;
		d.sparkleAmount = 30;
		d.save(f);
		GiftConfig l = GiftConfig.load(f);
		check("roundtrip enabled", !l.enabled);
		check("roundtrip preset", l.preset == 3);
		check("roundtrip width", near(l.ribbonWidth, 0.2));
		check("roundtrip opacity", near(l.opacity, 0.5));
		check("roundtrip glow", near(l.glow, 0.25));
		check("roundtrip bow", !l.bow);
		check("roundtrip barrels", !l.barrels);
		check("roundtrip shulkers", !l.shulkerBoxes);
		check("roundtrip radius", l.radius == 48);
		check("roundtrip sparkle amount", l.sparkleAmount == 30);
		check("roundtrip others stay on", l.chests && l.trappedChests && l.enderChests);
		Files.writeString(f, "{\"ribbonWidth\": 9, \"opacity\": -3, \"glow\": 7, \"radius\": 999, \"sparkleAmount\": 0, \"preset\": -1}");
		GiftConfig s = GiftConfig.load(f);
		check("sanitize width", near(s.ribbonWidth, 0.30));
		check("sanitize opacity", near(s.opacity, 0.15));
		check("sanitize glow", near(s.glow, 1.0));
		check("sanitize radius", s.radius == 64);
		check("sanitize sparkles", s.sparkleAmount == 4);
		check("sanitize preset", s.preset == 3);
		Files.writeString(f, "not json {{");
		check("corrupt file -> defaults", GiftConfig.load(f).enabled);
		Files.writeString(f, "{\"ribbonWidth\": \"NaN\"}");
		check("missing fields keep defaults", near(GiftConfig.load(f).ribbonWidth, 0.14));

		// ---- preset names
		check("find classic", GiftConfig.findPreset("classic") == 0);
		check("find Classic Red/Gold", GiftConfig.findPreset("Classic Red/Gold") == 0);
		check("find red", GiftConfig.findPreset("red") == 0);
		check("find pine", GiftConfig.findPreset("PINE") == 1);
		check("find green", GiftConfig.findPreset("green") == 1);
		check("find icy", GiftConfig.findPreset("icy") == 2);
		check("find blue", GiftConfig.findPreset("blue") == 2);
		check("find rainbow", GiftConfig.findPreset("rainbow") == 3);
		check("find unknown", GiftConfig.findPreset("banana") == -1);
		check("find null", GiftConfig.findPreset(null) == -1);

		// ---- colours
		check("classic ribbon red", GiftMath.colors(0, 1, 2, 3)[0] == 0xC8202F);
		check("classic bow gold", GiftMath.colors(0, 1, 2, 3)[1] == 0xF2C14E);
		check("pine ribbon green", GiftMath.colors(1, 5, 6, 7)[0] == 0x1F7A3D);
		check("icy ribbon blue", GiftMath.colors(2, 5, 6, 7)[0] == 0x5FB8F0);
		check("preset wraps", GiftMath.colors(4, 1, 2, 3)[0] == GiftMath.colors(0, 1, 2, 3)[0]);
		boolean stable = true, varies = false;
		Set<Integer> hues = new HashSet<>();
		int first = GiftMath.colors(3, 10, 64, -20)[0];
		for (int i = 0; i < 50; i++) {
			stable &= GiftMath.colors(3, 10, 64, -20)[0] == first;
		}
		for (int x = -32; x < 32; x++) {
			for (int z = -32; z < 32; z++) {
				hues.add(GiftMath.colors(3, x, 64, z)[0]);
			}
		}
		varies = hues.size() > 500;
		check("rainbow deterministic per position", stable);
		check("rainbow varies across containers (" + hues.size() + " colours)", varies);
		boolean differ = GiftMath.colors(3, 0, 0, 0)[0] != GiftMath.colors(3, 0, 1, 0)[0];
		check("rainbow differs by height", differ);
		check("hsv red", GiftMath.hsv(0, 1, 1) == 0xFF0000);
		check("hsv green", GiftMath.hsv(1 / 3.0, 1, 1) == 0x00FF00);
		check("hsv blue", GiftMath.hsv(2 / 3.0, 1, 1) == 0x0000FF);
		check("argb opaque", GiftMath.argb(0x123456, 1.0) == 0xFF123456);
		check("argb half", (GiftMath.argb(0x123456, 0.5) >>> 24) == 128);

		// ---- geometry: single chest
		double e = 0.006;
		List<Part> g = GiftMath.geometry(1 / 16.0, 0, 1 / 16.0, 15 / 16.0, 14 / 16.0, 15 / 16.0, 0.14, true);
		check("chest: 2 ribbons + 7 bow parts", g.size() == 9);
		Part rz = g.get(0), rx = g.get(1);
		check("ribbons tagged", rz.role() == GiftMath.RIBBON && rx.role() == GiftMath.RIBBON);
		check("band Z width", near(rz.box()[3] - rz.box()[0], 0.14));
		check("band X width", near(rx.box()[5] - rx.box()[2], 0.14));
		check("band Z centred", near((rz.box()[0] + rz.box()[3]) / 2, 0.5));
		check("band X centred", near((rx.box()[2] + rx.box()[5]) / 2, 0.5));
		check("band Z spans depth", near(rz.box()[2], 1 / 16.0 - e) && near(rz.box()[5], 15 / 16.0 + e));
		check("band X spans width", near(rx.box()[0], 1 / 16.0 - e) && near(rx.box()[3], 15 / 16.0 + e));
		check("bands reach top", near(rz.box()[4], 14 / 16.0 + e) && near(rx.box()[4], 14 / 16.0 + e));
		check("bands reach bottom", near(rz.box()[1], -e));
		boolean bowAbove = true, bowInside = true;
		for (int i = 2; i < g.size(); i++) {
			Part p = g.get(i);
			bowAbove &= p.role() == GiftMath.BOW && p.box()[1] >= 14 / 16.0 + e - 1e-9;
			for (int k = 0; k < 3; k++) {
				bowInside &= p.box()[k] <= p.box()[k + 3];
			}
		}
		check("bow sits on top of the lid", bowAbove);
		check("bow boxes well-formed", bowInside);
		check("no bow when disabled", GiftMath.geometry(0, 0, 0, 1, 1, 1, 0.14, false).size() == 2);

		// ---- geometry: double chest (2 blocks along X)
		List<Part> dc = GiftMath.geometry(0 + 1 / 16.0, 5, 0 + 1 / 16.0, 2 - 1 / 16.0, 5 + 14 / 16.0, 1 - 1 / 16.0, 0.14, true);
		check("double chest band X centred at 1.0", near((dc.get(0).box()[0] + dc.get(0).box()[3]) / 2, 1.0));
		check("double chest knot centred at 1.0", near((dc.get(2).box()[0] + dc.get(2).box()[3]) / 2, 1.0));

		// ---- width scaling
		List<Part> wide = GiftMath.geometry(0, 0, 0, 1, 1, 1, 0.28, true);
		check("wide ribbon", near(wide.get(0).box()[3] - wide.get(0).box()[0], 0.28));
		check("bow grows with ribbon", (wide.get(2).box()[3] - wide.get(2).box()[0]) > (GiftMath.geometry(0, 0, 0, 1, 1, 1, 0.14, true).get(2).box()[3] - GiftMath.geometry(0, 0, 0, 1, 1, 1, 0.14, true).get(2).box()[0]));
		double[] gb = GiftMath.glowBox(new double[]{0, 0, 0, 1, 1, 1}, 0.1);
		check("glow box expands", near(gb[0], -0.1) && near(gb[5], 1.1));

		System.out.println("Holiday Gift Boxes self-test: " + pass + " passed, " + fail + " failed");
		if (fail > 0) {
			System.exit(1);
		}
	}
}
