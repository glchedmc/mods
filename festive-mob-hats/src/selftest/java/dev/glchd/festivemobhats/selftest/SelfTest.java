package dev.glchd.festivemobhats.selftest;

import dev.glchd.festivemobhats.core.MobHatsConfig;
import dev.glchd.festivemobhats.core.MobHatsConfig.Category;
import dev.glchd.festivemobhats.core.MobHatsConfig.HatStyle;
import dev.glchd.festivemobhats.core.MobHatsLogic;
import dev.glchd.festivemobhats.core.MobHatsLogic.HeadFit;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/** Plain-Java self-test: config persistence, mob categories, head offset mappings, deterministic UUID hat assignment, range filtering. */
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
		return Math.abs(a - b) < 1e-6;
	}

	static double topAboveFeet(HeadFit f, double entScale) {
		// model y of the top point = pivotY - topY (local up = -model y)
		return entScale * MobHatsLogic.heightAboveFeetPx(f.pivotY - f.topY) / 16.0;
	}

	public static void main(String[] args) throws Exception {
		// ---------------- config persistence
		Path dir = Files.createTempDirectory("fmh-selftest");
		Path file = dir.resolve("sub").resolve("festivemobhats.json");
		MobHatsConfig d = MobHatsConfig.load(file);
		check("missing file -> defaults", d.enabled && d.hatStyle == HatStyle.MIXED && d.villagers && d.golems && d.passiveMobs && d.hostileMobs);
		check("other players off by default", !d.otherPlayers);
		check("default range 48, scale 1", near(d.renderDistance, 48) && near(d.hatScale, 1));

		MobHatsConfig c = new MobHatsConfig();
		c.enabled = false;
		c.hatStyle = HatStyle.ELF;
		c.villagers = false;
		c.golems = false;
		c.passiveMobs = false;
		c.hostileMobs = false;
		c.otherPlayers = true;
		c.redNose = false;
		c.renderDistance = 20;
		c.hatScale = 1.5;
		c.santaColor = 0x123456;
		c.elfColor = 0x654321;
		c.trimColor = 0xABCDEF;
		c.save(file);
		MobHatsConfig l = MobHatsConfig.load(file);
		check("round-trip booleans", !l.enabled && !l.villagers && !l.golems && !l.passiveMobs && !l.hostileMobs && l.otherPlayers && !l.redNose);
		check("round-trip style", l.hatStyle == HatStyle.ELF);
		check("round-trip numbers", near(l.renderDistance, 20) && near(l.hatScale, 1.5));
		check("round-trip colors", l.santaColor == 0x123456 && l.elfColor == 0x654321 && l.trimColor == 0xABCDEF);

		Files.writeString(file, "{\"renderDistance\": 500, \"hatScale\": -3, \"santaColor\": -1, \"hatStyle\": \"ANTLERS\"}");
		MobHatsConfig k = MobHatsConfig.load(file);
		check("range clamped to 64", near(k.renderDistance, 64));
		check("scale clamped to 0.5", near(k.hatScale, 0.5));
		check("color alpha stripped", k.santaColor == 0xFFFFFF);
		check("style loaded", k.hatStyle == HatStyle.ANTLERS);
		check("missing keys keep defaults", k.enabled && k.villagers && !k.otherPlayers);
		Files.writeString(file, "{\"renderDistance\": 1}");
		check("range clamped to 8", near(MobHatsConfig.load(file).renderDistance, 8));
		Files.writeString(file, "{ this is not json");
		check("corrupt file -> defaults", MobHatsConfig.load(file).enabled && MobHatsConfig.load(file).hatStyle == HatStyle.MIXED);
		check("NaN -> default", near(MobHatsLogic.clamp(Double.NaN, 8, 64, 48), 48));

		check("parse santa", HatStyle.parse("santa") == HatStyle.SANTA && HatStyle.parse("Santa_Hat") == HatStyle.SANTA);
		check("parse elf", HatStyle.parse("elf") == HatStyle.ELF);
		check("parse antlers", HatStyle.parse("antlers") == HatStyle.ANTLERS && HatStyle.parse("reindeer") == HatStyle.ANTLERS);
		check("parse unknown -> mixed", HatStyle.parse("pumpkin") == HatStyle.MIXED && HatStyle.parse(null) == HatStyle.MIXED);

		// ---------------- categories
		check("villagers", MobHatsLogic.category("villager") == Category.VILLAGERS && MobHatsLogic.category("wandering_trader") == Category.VILLAGERS);
		check("golems", MobHatsLogic.category("iron_golem") == Category.GOLEMS);
		for (String p : new String[]{"pig", "cow", "sheep", "wolf", "cat", "horse", "fox"}) {
			check("passive " + p, MobHatsLogic.category(p) == Category.PASSIVE);
		}
		for (String h : new String[]{"zombie", "skeleton", "creeper", "piglin", "pillager", "enderman"}) {
			check("hostile " + h, MobHatsLogic.category(h) == Category.HOSTILE);
		}
		check("players", MobHatsLogic.category("player") == Category.PLAYERS);
		check("unknown -> none", MobHatsLogic.category("ender_dragon") == Category.NONE && MobHatsLogic.category(null) == Category.NONE);

		MobHatsConfig s = new MobHatsConfig();
		check("default: mobs hatted", MobHatsLogic.shouldHat(s, "pig", false) && MobHatsLogic.shouldHat(s, "zombie", false) && MobHatsLogic.shouldHat(s, "villager", false));
		check("default: other players not hatted", !MobHatsLogic.shouldHat(s, "player", false));
		check("never on self", !MobHatsLogic.shouldHat(s, "player", true) && !MobHatsLogic.shouldHat(s, "pig", true));
		s.otherPlayers = true;
		check("players toggle on", MobHatsLogic.shouldHat(s, "player", false));
		s.passiveMobs = false;
		check("passive toggle off", !MobHatsLogic.shouldHat(s, "cow", false) && MobHatsLogic.shouldHat(s, "zombie", false));
		s.hostileMobs = false;
		check("hostile toggle off", !MobHatsLogic.shouldHat(s, "creeper", false));
		s.enabled = false;
		check("master off", !MobHatsLogic.shouldHat(s, "villager", false) && !MobHatsLogic.shouldHat(s, "player", false));

		// ---------------- head offset mappings
		HeadFit pl = MobHatsLogic.headFit("player", false, false, false);
		check("player top of head ~1.875 blocks", near(topAboveFeet(pl, pl.modelScale), 0.9375 * 32.016 / 16.0));
		HeadFit pc = MobHatsLogic.headFit("player", false, true, false);
		check("crouching player head lower", topAboveFeet(pc, pc.modelScale) < topAboveFeet(pl, pl.modelScale) - 0.2);
		HeadFit z = MobHatsLogic.headFit("zombie", false, false, false);
		check("zombie top of head ~2.0 blocks", near(topAboveFeet(z, 1), 32.016 / 16.0));
		check("skeleton/pillager/piglin humanoid", MobHatsLogic.headFit("skeleton", false, false, false) == z && MobHatsLogic.headFit("pillager", false, false, false) == z && MobHatsLogic.headFit("piglin", false, false, false) == z);
		HeadFit v = MobHatsLogic.headFit("villager", false, false, false);
		check("villager head taller than zombie", v.topY == 10 && v.topY > z.topY);
		check("wandering trader = villager", MobHatsLogic.headFit("wandering_trader", false, false, false) == v);
		HeadFit g = MobHatsLogic.headFit("iron_golem", false, false, false);
		check("iron golem head top ~2.69 blocks", near(topAboveFeet(g, 1), (24.016 - (-7 - 12)) / 16.0));
		check("iron golem head forward of body", g.topZ > 0 && g.pivotZ < 0);
		HeadFit pig = MobHatsLogic.headFit("pig", false, false, false);
		check("pig head in front", pig.pivotZ < 0 && pig.topZ > 0);
		check("pig head top ~1.0 blocks", near(topAboveFeet(pig, 1), (24.016 - 8) / 16.0));
		HeadFit bp = MobHatsLogic.headFit("pig", true, false, false);
		check("baby pig lower than adult pig", topAboveFeet(bp, 1) < topAboveFeet(pig, 1));
		HeadFit cow = MobHatsLogic.headFit("cow", false, false, false);
		check("cow head top ~1.47 blocks", near(topAboveFeet(cow, 1), (24.016 - (4 - 4.5)) / 16.0));
		HeadFit sheep = MobHatsLogic.headFit("sheep", false, false, false);
		HeadFit shorn = MobHatsLogic.headFit("sheep", false, false, true);
		check("woolly sheep hat sits higher than shorn", sheep.topY > shorn.topY);
		HeadFit wolf = MobHatsLogic.headFit("wolf", false, false, false);
		check("wolf head centred despite offset pivot", near(wolf.pivotX - wolf.topX, 0));
		HeadFit cat = MobHatsLogic.headFit("cat", false, false, false);
		check("cat smaller hat than pig", cat.fitScale() < pig.fitScale());
		HeadFit horse = MobHatsLogic.headFit("horse", false, false, false);
		check("horse has rest pitch", horse.restPitch > 0);
		check("horse head top ~1.89 blocks", near(topAboveFeet(horse, 1), (24.016 - (4 - 10.28)) / 16.0));
		HeadFit fox = MobHatsLogic.headFit("fox", false, false, false);
		check("fox head centred despite offset pivot", near(fox.pivotX - fox.topX, 0));
		HeadFit ender = MobHatsLogic.headFit("enderman", false, false, false);
		check("enderman head top ~2.81 blocks", near(topAboveFeet(ender, 1), (24.016 - (-13 - 8)) / 16.0));
		HeadFit creeper = MobHatsLogic.headFit("creeper", false, false, false);
		check("creeper head top ~1.63 blocks", near(topAboveFeet(creeper, 1), (24.016 - (6 - 8)) / 16.0));
		check("unsupported -> null", MobHatsLogic.headFit("ender_dragon", false, false, false) == null && MobHatsLogic.headFit(null, false, false, false) == null);
		for (String t : new String[]{"villager", "iron_golem", "pig", "cow", "sheep", "wolf", "cat", "horse", "fox", "zombie", "skeleton", "creeper", "piglin", "pillager", "enderman", "player"}) {
			for (boolean baby : new boolean[]{false, true}) {
				HeadFit f = MobHatsLogic.headFit(t, baby, false, false);
				check("fit exists + sane " + t + (baby ? " baby" : ""), f != null && f.topY > 0 && f.fitScale() >= 0.55 && f.fitScale() <= 1.6 && f.faceZ > 0);
			}
		}

		// model -> world transform
		double[] o = new double[3];
		MobHatsLogic.modelToWorld(0, 12, -6, 0, 1, o);
		check("yaw 0: model -z is forward (+z world)", near(o[0], 0) && o[2] > 0 && near(o[2], 6 / 16.0));
		check("model y 12 -> height 0.751", near(o[1], (24.016 - 12) / 16.0));
		MobHatsLogic.modelToWorld(0, 12, -6, 90, 1, o);
		check("yaw 90: forward is -x", o[0] < 0 && near(o[0], -6 / 16.0) && near(o[2], 0));
		MobHatsLogic.modelToWorld(0, 12, -6, 180, 1, o);
		check("yaw 180: forward is -z", near(o[2], -6 / 16.0));
		MobHatsLogic.modelToWorld(0, 0, 0, 37, 2, o);
		check("entity scale doubles height", near(o[1], 2 * 24.016 / 16.0));

		// ---------------- deterministic UUID hat assignment
		int[] counts = new int[3];
		boolean stable = true, fixed = true;
		for (int i = 0; i < 6000; i++) {
			UUID id = new UUID(i * 0x9E3779B97F4A7C15L, ~i * 0xC2B2AE3D27D4EB4FL + i);
			int a = MobHatsLogic.hatFor(HatStyle.MIXED, id);
			int b = MobHatsLogic.hatFor(HatStyle.MIXED, new UUID(id.getMostSignificantBits(), id.getLeastSignificantBits()));
			if (a != b || a < 0 || a > 2) {
				stable = false;
			}
			counts[a]++;
			if (MobHatsLogic.hatFor(HatStyle.SANTA, id) != MobHatsLogic.SANTA || MobHatsLogic.hatFor(HatStyle.ELF, id) != MobHatsLogic.ELF || MobHatsLogic.hatFor(HatStyle.ANTLERS, id) != MobHatsLogic.ANTLERS) {
				fixed = false;
			}
		}
		check("mixed assignment deterministic", stable);
		check("fixed styles ignore UUID", fixed);
		check("mixed uses all three hats roughly evenly", counts[0] > 1600 && counts[1] > 1600 && counts[2] > 1600);
		Set<Integer> v3 = new HashSet<>();
		UUID u = UUID.fromString("f47ac10b-58cc-4372-a567-0e02b2c3d479");
		for (int i = 0; i < 50; i++) {
			v3.add(MobHatsLogic.hatFor(HatStyle.MIXED, u));
		}
		check("same mob never flickers", v3.size() == 1);
		check("null uuid safe", MobHatsLogic.hatFor(HatStyle.MIXED, null) == MobHatsLogic.SANTA && MobHatsLogic.hatFor(null, u) >= 0);

		MobHatsConfig n = new MobHatsConfig();
		check("nose on friendly with antlers", MobHatsLogic.showNose(n, MobHatsLogic.ANTLERS, Category.PASSIVE) && MobHatsLogic.showNose(n, MobHatsLogic.ANTLERS, Category.VILLAGERS));
		check("no nose on hostile", !MobHatsLogic.showNose(n, MobHatsLogic.ANTLERS, Category.HOSTILE));
		check("no nose without antlers", !MobHatsLogic.showNose(n, MobHatsLogic.SANTA, Category.PASSIVE) && !MobHatsLogic.showNose(n, MobHatsLogic.ELF, Category.PASSIVE));
		n.redNose = false;
		check("nose toggle", !MobHatsLogic.showNose(n, MobHatsLogic.ANTLERS, Category.PASSIVE));

		// ---------------- range filtering
		check("inside range", MobHatsLogic.inRange(10 * 10, 48));
		check("exactly at range", MobHatsLogic.inRange(48 * 48, 48));
		check("outside range", !MobHatsLogic.inRange(48.1 * 48.1, 48));
		check("range 8 boundary", MobHatsLogic.inRange(64, 8) && !MobHatsLogic.inRange(64.01, 8));
		check("range setting clamped low", !MobHatsLogic.inRange(9 * 9, 2));
		check("range setting clamped high", MobHatsLogic.inRange(60 * 60, 1000) && !MobHatsLogic.inRange(65 * 65, 1000));
		check("zero distance", MobHatsLogic.inRange(0, 8));

		System.out.println("Self-test: " + pass + " passed, " + fail + " failed");
		if (fail > 0) {
			System.exit(1);
		}
	}
}
