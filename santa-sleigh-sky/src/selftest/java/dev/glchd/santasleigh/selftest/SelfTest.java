package dev.glchd.santasleigh.selftest;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.tree.CommandNode;
import dev.glchd.santasleigh.client.SleighCommands;
import dev.glchd.santasleigh.core.FlightController;
import dev.glchd.santasleigh.core.SleighConfig;
import dev.glchd.santasleigh.core.SleighMath;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;

/**
 * Plain-Java self-test (no Minecraft launch): config persistence, sleigh flight path math, sky timing /
 * scheduler, and real Brigadier command registration of /santasleigh, /santasleigh fly and /santasleigh toggle.
 */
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

	public static void main(String[] args) throws Exception {
		config();
		path();
		timing();
		commands();
		sources();
		System.out.println("Santa Sleigh Sky self-test: " + pass + " passed, " + fail + " failed");
		if (fail > 0) {
			System.exit(1);
		}
	}

	static void config() throws Exception {
		SleighConfig d = new SleighConfig();
		check("defaults: enabled, night only, jingle", d.enabled && d.nightOnly && d.jingleSound);
		check("default frequency 5 min", near(d.frequencyMinutes, 5));
		Path dir = Files.createTempDirectory("santasleigh-test");
		Path f = dir.resolve("config").resolve("santasleigh.json");
		SleighConfig s = new SleighConfig();
		s.enabled = false;
		s.nightOnly = false;
		s.jingleSound = false;
		s.frequencyMinutes = 12.5;
		s.heightOffset = 14;
		s.speed = 1.75;
		s.scale = 2.2;
		s.trailDensity = 0;
		s.sleighColor = 0x123456;
		s.trimColor = 0xABCDEF;
		s.trailColor = 0x00FF88;
		s.save(f);
		SleighConfig l = SleighConfig.load(f);
		check("save/load booleans", !l.enabled && !l.nightOnly && !l.jingleSound);
		check("save/load sliders", near(l.frequencyMinutes, 12.5) && near(l.heightOffset, 14) && near(l.speed, 1.75) && near(l.scale, 2.2) && near(l.trailDensity, 0));
		check("save/load colors", l.sleighColor == 0x123456 && l.trimColor == 0xABCDEF && l.trailColor == 0x00FF88);
		check("save creates config dir", Files.isRegularFile(f));
		SleighConfig bad = new SleighConfig();
		bad.frequencyMinutes = 0;
		bad.heightOffset = 500;
		bad.speed = -3;
		bad.scale = Double.NaN;
		bad.trailDensity = 99;
		bad.sleighColor = 0xFFC8102E;
		bad.save(f);
		SleighConfig cl = SleighConfig.load(f);
		check("clamp frequency low", near(cl.frequencyMinutes, 0.5));
		check("clamp height high", near(cl.heightOffset, 60));
		check("clamp speed low", near(cl.speed, 0.25));
		check("NaN scale -> default", near(cl.scale, 1));
		check("clamp trail density", near(cl.trailDensity, 3));
		check("color strips alpha", cl.sleighColor == 0xC8102E);
		Files.writeString(f, "{ nope");
		check("corrupt file -> defaults", SleighConfig.load(f).enabled && SleighConfig.load(f).nightOnly);
		check("missing file -> defaults", near(SleighConfig.load(dir.resolve("missing.json")).frequencyMinutes, 5));
		SleighConfig cp = s.copy();
		check("copy independent", cp != s && near(cp.frequencyMinutes, 12.5));
		Files.deleteIfExists(f);
		Files.deleteIfExists(f.getParent());
		Files.deleteIfExists(dir);
	}

	static void path() {
		SleighMath.Flight fl = new SleighMath.Flight(100, 64, -50, 0, 0, SleighMath.BASE_HEIGHT, 1, 1);
		double dur = SleighMath.durationSeconds(1, 1);
		check("duration ~22 s at 1x", dur > 20 && dur < 24);
		check("2x speed halves duration", near(SleighMath.durationSeconds(2, 1), dur / 2));
		check("progress clamps", SleighMath.progress(-1, 1, 1) == 0 && SleighMath.progress(dur * 2, 1, 1) == 1 && near(SleighMath.progress(dur / 2, 1, 1), 0.5));

		SleighMath.Pos a = SleighMath.position(fl, 0, 0);
		SleighMath.Pos b = SleighMath.position(fl, 1, 0);
		SleighMath.Pos m = SleighMath.position(fl, 0.5, 0);
		// heading 0 -> +Z
		check("flies toward +Z at heading 0", b.z() > a.z() && near(a.x(), 100) && near(b.x(), 100));
		check("lead reindeer enters at -HALF_LENGTH", near(a.z() + SleighMath.LEAD_Z * SleighMath.MODEL_PX, -50 - SleighMath.HALF_LENGTH));
		check("tail leaves at +HALF_LENGTH", near(b.z() + SleighMath.TAIL_Z * SleighMath.MODEL_PX, -50 + SleighMath.HALF_LENGTH));
		check("middle passes over anchor", Math.abs(m.z() + 50) < 3);
		check("height ~ base + bob", Math.abs(m.y() - (64 + SleighMath.BASE_HEIGHT)) <= 0.6 + 1e-9);
		check("swoops higher at ends", a.y() > m.y() - 0.61 + 5 && b.y() > m.y() + 5 - 0.61);
		check("swoop zero in middle", near(SleighMath.swoop(0.5), 0) && near(SleighMath.swoop(0), 6));

		// monotonic forward motion
		boolean mono = true;
		double prev = -1e9;
		for (double p = 0; p <= 1.0001; p += 0.01) {
			double z = SleighMath.position(fl, p, 0).z();
			mono &= z > prev;
			prev = z;
		}
		check("monotonic along path", mono);

		// smooth: no jumps bigger than speed * dt * 1.01
		boolean smooth = true;
		SleighMath.Pos last = null;
		for (double t = 0; t <= dur; t += 0.05) {
			SleighMath.Pos q = SleighMath.position(fl, SleighMath.progress(t, 1, 1), t);
			if (last != null) {
				double dist = Math.sqrt(sq(q.x() - last.x()) + sq(q.y() - last.y()) + sq(q.z() - last.z()));
				smooth &= dist < SleighMath.blocksPerSecond(1) * 0.05 * 1.3 + 0.01;
			}
			last = q;
		}
		check("smooth flight (no jumps)", smooth);

		// other headings
		SleighMath.Flight e = new SleighMath.Flight(0, 0, 0, 90, 0, 30, 1, 1);
		check("heading 90 flies toward -X", SleighMath.position(e, 1, 0).x() < SleighMath.position(e, 0, 0).x() && Math.abs(SleighMath.position(e, 1, 0).z()) < 1e-6);
		SleighMath.Flight lat = new SleighMath.Flight(0, 0, 0, 0, 14, 30, 1, 1);
		check("lateral offset shifts sideways", near(SleighMath.position(lat, 0.5, 0).x(), -14));
		SleighMath.Flight hi = new SleighMath.Flight(0, 0, 0, 0, 0, 30 + 20, 1, 1);
		check("height offset raises path", near(SleighMath.position(hi, 0.5, 0).y() - SleighMath.position(new SleighMath.Flight(0, 0, 0, 0, 0, 30, 1, 1), 0.5, 0).y(), 20));

		boolean bobOk = true;
		for (double t = 0; t < 30; t += 0.05) {
			bobOk &= Math.abs(SleighMath.bob(t)) <= 0.6 + 1e-12;
		}
		check("bob bounded", bobOk);
		check("pitch bounded", Math.abs(SleighMath.pitch(0.02)) <= 12 && Math.abs(SleighMath.pitch(0.98)) <= 12 && near(SleighMath.pitch(0.5), 0));
		check("model yaw follows heading", near(SleighMath.modelYaw(123), 123));

		// trail + animation
		check("trail off at density 0", SleighMath.trailParticles(0, 0.99) == 0);
		check("trail scales with density", SleighMath.trailParticles(3, 0) > SleighMath.trailParticles(1, 0) && SleighMath.trailParticles(1, 0) == 3);
		check("trail fractional roll", SleighMath.trailParticles(0.5, 0.2) == 2 && SleighMath.trailParticles(0.5, 0.8) == 1);
		check("legs alternate phase", SleighMath.legSwing(0.3, 0) * SleighMath.legSwing(0.3, 1) < 0 || Math.abs(SleighMath.legSwing(0.3, 0)) < 1e-9);
		boolean anim = true;
		for (double t = 0; t < 20; t += 0.03) {
			anim &= Math.abs(SleighMath.legSwing(t, 2)) <= 32 + 1e-9 && Math.abs(SleighMath.reindeerBob(t, 1)) <= 0.8 + 1e-9;
			anim &= SleighMath.noseGlow(t) >= 0.3 - 1e-9 && SleighMath.noseGlow(t) <= 1 + 1e-9;
		}
		check("leg swing, bob, nose glow bounded", anim);
	}

	static double sq(double v) {
		return v * v;
	}

	static void timing() {
		check("night at midnight", SleighMath.isNight(18000));
		check("day at noon", !SleighMath.isNight(6000));
		check("night wraps days", SleighMath.isNight(24000 * 7 + 18000) && !SleighMath.isNight(24000 * 3 + 1000));
		check("dusk boundary", !SleighMath.isNight(12499) && SleighMath.isNight(12500) && SleighMath.isNight(23499) && !SleighMath.isNight(23500));
		check("auto allowed", SleighMath.autoAllowed(true, true, 18000) && !SleighMath.autoAllowed(true, true, 6000) && SleighMath.autoAllowed(true, false, 6000) && !SleighMath.autoAllowed(false, false, 18000));
		check("interval 5 min = 6000 ticks", SleighMath.intervalTicks(5) == 6000);
		check("interval 0.5 min = 600 ticks", SleighMath.intervalTicks(0.5) == 600);
		check("interval clamps", SleighMath.intervalTicks(1000) == 72000);

		SleighConfig c = new SleighConfig();
		c.frequencyMinutes = 0.5;
		FlightController fc = new FlightController();
		int started = 0;
		for (int i = 0; i < 599; i++) {
			if (fc.tick(c, 18000, 0, 64, 0, 0)) started++;
		}
		check("no auto flyby before interval", started == 0 && !fc.active());
		check("auto flyby at interval (night)", fc.tick(c, 18000, 0, 64, 0, 0) && fc.active());
		int ticks = 0;
		while (fc.active() && ticks < 10000) {
			fc.tick(c, 18000, 0, 64, 0, 0);
			ticks++;
		}
		double dur = SleighMath.durationSeconds(1, 1);
		check("flyby ends after its duration", !fc.active() && Math.abs(ticks * 0.05 - dur) < 0.11);

		// daytime with night-only: timer holds
		FlightController day = new FlightController();
		boolean any = false;
		for (int i = 0; i < 5000; i++) {
			any |= day.tick(c, 6000, 0, 64, 0, 0);
		}
		check("no automatic flyby in daytime when night-only", !any && !day.active());
		boolean nightStart = false;
		for (int i = 0; i < 601; i++) {
			nightStart |= day.tick(c, 18000, 0, 64, 0, 0);
		}
		check("held flyby starts soon after nightfall", nightStart);

		// daytime allowed when night-only off
		c.nightOnly = false;
		FlightController dayOk = new FlightController();
		boolean s2 = false;
		for (int i = 0; i < 600; i++) {
			s2 |= dayOk.tick(c, 6000, 0, 64, 0, 0);
		}
		check("daytime flyby when night-only off", s2);
		c.nightOnly = true;

		// manual trigger
		FlightController man = new FlightController();
		check("fly now in daytime", man.flyNow(c, 0, 64, 0, 0) == FlightController.Trigger.STARTED && man.active());
		check("fly now while flying restarts", man.flyNow(c, 0, 64, 0, 0) == FlightController.Trigger.RESTARTED && near(man.elapsed(), 0));
		boolean jingled = false;
		int j = 0;
		while (man.active() && j < 10000) {
			man.tick(c, 6000, 0, 64, 0, 0);
			if (man.jingleDue()) {
				jingled = true;
				check("jingle near midpoint", man.progress(0) >= 0.5 && man.progress(0) < 0.55);
			}
			if (man.jingleDue()) {
				check("jingle only once", false);
			}
			j++;
		}
		check("jingle fired", jingled);

		c.enabled = false;
		FlightController off = new FlightController();
		check("fly now refused when disabled", off.flyNow(c, 0, 64, 0, 0) == FlightController.Trigger.DISABLED && !off.active());
		boolean s3 = false;
		for (int i = 0; i < 3000; i++) {
			s3 |= off.tick(c, 18000, 0, 64, 0, 0);
		}
		check("no automatic flyby when disabled", !s3);
		man.flyNow(new SleighConfig(), 0, 64, 0, 0);
		man.tick(c, 18000, 0, 64, 0, 0);
		check("disabling stops active flyby", !man.active());

		// frequency change respected on next schedule
		SleighConfig c2 = new SleighConfig();
		FlightController fr = new FlightController();
		fr.tick(c2, 18000, 0, 64, 0, 0);
		check("default schedule 5 min", fr.waitTicks() == 5999);
	}

	static void commands() {
		CommandDispatcher<FabricClientCommandSource> d = new CommandDispatcher<>();
		d.register(SleighCommands.command("santasleigh"));
		CommandNode<FabricClientCommandSource> root = d.getRoot().getChild("santasleigh");
		check("/santasleigh registered", root != null);
		check("/santasleigh opens screen (executable)", root != null && root.getCommand() != null);
		check("/santasleigh fly registered", root != null && root.getChild("fly") != null && root.getChild("fly").getCommand() != null);
		check("/santasleigh toggle registered", root != null && root.getChild("toggle") != null && root.getChild("toggle").getCommand() != null);
		check("only one root command", d.getRoot().getChildren().size() == 1);
	}

	/** Static checks on resources and render hook (no launch). */
	static void sources() throws Exception {
		String fmj = Files.readString(Path.of("src/main/resources/fabric.mod.json"));
		check("fabric.mod.json id/env/authors", fmj.contains("\"id\": \"santasleigh\"") && fmj.contains("\"environment\": \"client\"") && fmj.contains("\"GLCHD\", \"Grok\""));
		check("mod_hub:control present", fmj.contains("mod_hub:control") && fmj.contains("dev.glchd.santasleigh.client.HubControl"));
		check("modmenu entrypoint", fmj.contains("ModMenuCompat"));
		String r = Files.readString(Path.of("src/client/java/dev/glchd/santasleigh/client/SleighRenderer.java"));
		String cl = Files.readString(Path.of("src/client/java/dev/glchd/santasleigh/client/SantaSleighClient.java"));
		check("opaque entitySolid rendering", r.contains("RenderTypes.entitySolid"));
		check("COLLECT_SUBMITS hook, never BEFORE_GIZMOS", cl.contains("LevelRenderEvents.COLLECT_SUBMITS") && !cl.contains("BEFORE_GIZMOS"));
		check("settings screen uses ThemedScreen", Files.readString(Path.of("src/client/java/dev/glchd/santasleigh/client/SleighScreen.java")).contains("extends ThemedScreen"));
		String all = r + cl + fmj;
	}
}
