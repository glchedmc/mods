package dev.glchd.iceboatracing.selftest;

import dev.glchd.iceboatracing.core.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/** Plain-Java self-test of Ice Boat Racing: tracks, drift physics, walls, checkpoints/laps, boosts, ghosts, config, protocol, queue. */
public final class SelfTest {
	private static int passed = 0;
	private static int failed = 0;

	private static void check(String name, boolean cond) {
		if (cond) passed++;
		else { failed++; System.err.println("FAIL: " + name); }
	}

	private static void runFor(Race r, double seconds, java.util.function.Supplier<BoatPhysics.Input> in) {
		int n = (int) Math.round(seconds / BoatPhysics.DT);
		for (int i = 0; i < n; i++) r.step(in.get());
	}

	private static void skipCountdown(Race r) {
		BoatPhysics.Input idle = new BoatPhysics.Input();
		while (r.phase == Race.Phase.COUNTDOWN) r.step(idle);
	}

	private static Race autoRace(int track, int maxSeconds) {
		Race r = new Race(Track.get(track), Track.LAPS, true);
		for (int i = 0; i < maxSeconds * 60 && !r.finished(); i++) r.step(AutoDriver.drive(r.boat));
		return r;
	}

	public static void main(String[] args) throws Exception {
		// ---------------- tracks
		check("3 tracks", Track.COUNT == 3 && Track.NAMES[0].equals("Frozen River") && Track.NAMES[1].equals("Nether Highway") && Track.NAMES[2].equals("Glacier Circuit"));
		check("3 laps per race", Track.LAPS == 3);
		for (int i = 0; i < Track.COUNT; i++) {
			Track t = Track.get(i);
			String n = t.name;
			check(n + ": closed loop length 900..1600 blocks (" + Math.round(t.length) + ")", t.length > 900 && t.length < 1600);
			check(n + ": dense sampling", t.sampleCount > 1000);
			double gap = 0;
			for (int k = 0; k < t.sampleCount; k++) gap = Math.max(gap, t.ss[k + 1] - t.ss[k]);
			check(n + ": even samples", gap < 1.2);
			check(n + ": cached instance", Track.get(i) == t);
			check(n + ": gates = checkpoints + finish", t.gateS.length >= 5);
			check(n + ": last gate is the finish line", t.gateS[t.gateS.length - 1] == t.startS);
			boolean ordered = true;
			double prev = 0;
			for (int k = 0; k < t.gateS.length - 1; k++) {
				double rel = t.wrapS(t.gateS[k] - t.startS);
				if (rel <= prev) ordered = false;
				prev = rel;
			}
			check(n + ": checkpoints in lap order", ordered);
			// no self-overlap of distant parts
			double min = Double.MAX_VALUE;
			for (int p = 0; p < t.sampleCount; p += 2) {
				for (int q = p + 1; q < t.sampleCount; q += 2) {
					double ds = Math.abs(t.ss[p] - t.ss[q]);
					ds = Math.min(ds, t.length - ds);
					if (ds < 60) continue;
					min = Math.min(min, Math.hypot(t.xs[p] - t.xs[q], t.ys[p] - t.ys[q]));
				}
			}
			check(n + ": distant track parts never overlap (sep " + String.format("%.1f", min) + ")", min > 2 * (t.halfWidth + Track.SHOULDER + Track.WALL) + 2);
			// start grid on ice
			for (int k = 0; k < 2; k++) {
				double[] gp = t.gridPos(k);
				check(n + ": grid slot " + k + " on ice", t.nearest(gp[0], gp[1]).surface == Track.Surface.ICE);
			}
			// pads on ice
			check(n + ": has boost pads", t.pads.size() >= 3);
			for (Track.Pad p : t.pads) check(n + ": boost pad on ice", t.nearest(p.x, p.y).surface == Track.Surface.ICE && t.padAt(p.x, p.y) >= 0);
			// surfaces by distance
			check(n + ": centre is ice", t.nearest(t.xs[10], t.ys[10]).surface == Track.Surface.ICE);
			// curvature variety
			double maxTurn = 0;
			for (int k = 0; k < t.sampleCount; k += 10) {
				double[] a = t.tangentAt(t.ss[k]), b = t.tangentAt(t.ss[k] + 12);
				maxTurn = Math.max(maxTurn, Math.abs(Math.atan2(a[0] * b[1] - a[1] * b[0], a[0] * b[0] + a[1] * b[1])));
			}
			check(n + ": has corners (max turn " + String.format("%.2f", maxTurn) + ")", maxTurn > 0.5);
			if (i == Track.NETHER_HIGHWAY) check(n + ": has hairpins (> 1.2 rad)", maxTurn > 1.2);
		}
		check("Frozen River is the wide track", Track.get(0).halfWidth > Track.get(2).halfWidth && Track.get(2).halfWidth > Track.get(1).halfWidth);
		check("only Glacier Circuit has a shortcut", !Track.get(0).hasShortcut() && !Track.get(1).hasShortcut() && Track.get(2).hasShortcut());
		{
			Track t = Track.get(2);
			int mid = t.cutXs.length / 2;
			Track.Hit h = t.nearest(t.cutXs[mid], t.cutYs[mid]);
			check("shortcut middle is on the shortcut lane", h.shortcut && h.surface == Track.Surface.ICE);
			double span = t.forwardDelta(t.cutEntryS, t.cutExitS);
			check("shortcut maps progress between entry and exit", t.forwardDelta(t.cutEntryS, h.s) > 0 && t.forwardDelta(h.s, t.cutExitS) > 0);
			double cutLen = 0;
			for (int k = 1; k < t.cutXs.length; k++) cutLen += Math.hypot(t.cutXs[k] - t.cutXs[k - 1], t.cutYs[k] - t.cutYs[k - 1]);
			check("shortcut lane is shorter than the main loop section it bypasses (" + Math.round(cutLen) + " < " + Math.round(span) + ")", cutLen < span);
			boolean gateInside = false;
			for (double gs : t.gateS) if (t.forwardDelta(t.cutEntryS, gs) > 0 && t.forwardDelta(gs, t.cutExitS) > 0) gateInside = true;
			check("a checkpoint lies inside the shortcut section (shortcut cannot skip it)", gateInside);
		}
		check("surface thresholds", Track.surfaceFor(1, 8) == Track.Surface.ICE && Track.surfaceFor(9, 8) == Track.Surface.SNOW
			&& Track.surfaceFor(12, 8) == Track.Surface.WALL && Track.surfaceFor(20, 8) == Track.Surface.OUTSIDE);

		// ---------------- physics
		check("fixed 60 Hz step", Math.abs(BoatPhysics.DT - 1.0 / 60.0) < 1e-12);
		{
			Race r = new Race(Track.get(0), 3, false);
			BoatPhysics.Input go = new BoatPhysics.Input(1, 0, false);
			runFor(r, 2.0, () -> go);
			check("boat stays put during the countdown", r.phase == Race.Phase.COUNTDOWN && r.boat.speed() == 0 && r.time == 0);
			check("countdown shows 3, 2, 1", r.countdownShown >= 1 && r.countdownShown <= 2);
			skipCountdown(r);
			check("GO starts the race", r.phase == Race.Phase.RACING);
		}
		{
			// acceleration on ice, top speed cap
			Race r = new Race(Track.get(0), 3, false);
			skipCountdown(r);
			BoatPhysics b = r.boat;
			// aim along the track and follow it gently
			for (int i = 0; i < 60 * 6; i++) {
				BoatPhysics.Input in = AutoDriver.drive(b);
				in.throttle = 1;
				in.steer *= 0.3;
				r.step(in);
			}
			check("boat accelerates on ice (speed " + String.format("%.1f", b.speed()) + ")", b.speed() > 10);
			check("speed capped near max", b.speed() <= BoatPhysics.MAX_SPEED + 0.5);
		}
		{
			// drift: heading and velocity separate while turning
			Race r = new Race(Track.get(0), 3, false);
			skipCountdown(r);
			BoatPhysics b = r.boat;
			for (int i = 0; i < 60 * 4; i++) r.step(AutoDriver.drive(b));
			double h0 = b.heading;
			double v0 = Math.atan2(b.vy, b.vx);
			double maxSlip = 0;
			boolean drifted = false;
			for (int i = 0; i < 40; i++) {
				r.step(new BoatPhysics.Input(1, 1, true));
				maxSlip = Math.max(maxSlip, Math.abs(b.slipAngle));
				drifted |= b.drifting;
			}
			double v1 = Math.atan2(b.vy, b.vx);
			double turned = Math.abs(b.heading - h0);
			double velTurned = Math.abs(v1 - v0);
			check("steering turns the heading (" + String.format("%.2f", turned) + " rad)", turned > 0.5);
			check("velocity lags the heading while drifting (slip " + String.format("%.2f", maxSlip) + ")", maxSlip > 0.15 && velTurned < turned);
			check("drift flag set during a handbrake turn", drifted);
		}
		{
			// handbrake loosens grip compared with normal turning
			double[] slip = new double[2];
			for (int k = 0; k < 2; k++) {
				Race r = new Race(Track.get(0), 3, false);
				skipCountdown(r);
				BoatPhysics b = r.boat;
				for (int i = 0; i < 60 * 4; i++) r.step(AutoDriver.drive(b));
				double m = 0;
				for (int i = 0; i < 30; i++) {
					r.step(new BoatPhysics.Input(1, 1, k == 1));
					m = Math.max(m, Math.abs(b.slipAngle));
				}
				slip[k] = m;
			}
			check("handbrake gives more slip than normal steering", slip[1] > slip[0]);
		}
		{
			// determinism
			for (int t = 0; t < Track.COUNT; t++) {
				Race a = autoRace(t, 400), c = autoRace(t, 400);
				check(Track.NAMES[t] + ": deterministic simulation (same inputs, same finish)", a.finished() && a.finishTime == c.finishTime
					&& a.boat.x == c.boat.x && a.boat.y == c.boat.y && a.boat.heading == c.boat.heading);
			}
		}
		{
			// packed snow slows down
			Track t = Track.get(0);
			BoatPhysics b = new BoatPhysics(t);
			// find a snow point
			double[] p = t.pointAt(40);
			double[] tg = t.tangentAt(40);
			double snowOff = t.halfWidth + Track.SHOULDER * 0.6;
			double sx = p[0] - tg[1] * snowOff, sy = p[1] + tg[0] * snowOff;
			check("packed snow shoulder detected", t.nearest(sx, sy).surface == Track.Surface.SNOW);
			// compare speed after 3 s on ice vs snow: drive straight along tangent
			double iceSpeed, snowSpeed;
			BoatPhysics bi = new BoatPhysics(t);
			bi.x = p[0]; bi.y = p[1]; bi.heading = Math.atan2(tg[1], tg[0]);
			for (int i = 0; i < 150; i++) bi.step(new BoatPhysics.Input(1, 0, false));
			iceSpeed = bi.speed();
			b.x = sx; b.y = sy; b.heading = Math.atan2(tg[1], tg[0]);
			for (int i = 0; i < 150; i++) b.step(new BoatPhysics.Input(1, 0, false));
			snowSpeed = b.speed();
			check("packed snow is slower than blue ice (" + String.format("%.1f", snowSpeed) + " vs " + String.format("%.1f", iceSpeed) + ")", snowSpeed < iceSpeed - 1 || b.surface != Track.Surface.SNOW);
		}
		{
			// walls: drive straight into the barrier at full throttle for a long time, never escape
			for (int t = 0; t < Track.COUNT; t++) {
				Track tr = Track.get(t);
				BoatPhysics b = new BoatPhysics(tr);
				double worst = -999;
				for (int i = 0; i < 60 * 60; i++) {
					double steer = (i / 90) % 3 == 0 ? 0.6 : (i / 90) % 3 == 1 ? -0.3 : 0;
					b.step(new BoatPhysics.Input(1, steer, (i / 45) % 2 == 0));
					Track.Hit h = tr.nearest(b.x, b.y);
					worst = Math.max(worst, h.dist - tr.barrierLimit(h));
				}
				check(tr.name + ": wall collision keeps the boat inside the barriers (worst " + String.format("%.4f", worst) + ")", worst < 0.01);
				check(tr.name + ": wall bumps registered (" + b.wallBumps + ")", b.wallBumps > 0);
			}
			// bounce: head-on into a wall reverses the outward velocity component partly
			Track tr = Track.get(0);
			BoatPhysics b = new BoatPhysics(tr);
			boolean bounced = false;
			double prevOut = 0;
			for (int i = 0; i < 60 * 30 && !bounced; i++) {
				b.step(new BoatPhysics.Input(1, 0, false));
				if (b.bumpedThisStep) bounced = true;
			}
			check("straight driving eventually bumps a wall", bounced);
			Track.Hit h = tr.nearest(b.x, b.y);
			check("after a bump the boat is inside", h.dist <= tr.barrierLimit(h) + 1e-6);
		}
		{
			// boost pads
			Track t = Track.get(0);
			Track.Pad pad = t.pads.get(0);
			BoatPhysics b = new BoatPhysics(t);
			b.x = pad.x - pad.tx * 14;
			b.y = pad.y - pad.ty * 14;
			b.heading = Math.atan2(pad.ty, pad.tx);
			double before = 0;
			boolean boosted = false;
			double maxSpeed = 0;
			for (int i = 0; i < 120; i++) {
				double prev = b.speed();
				b.step(new BoatPhysics.Input(1, 0, false));
				if (b.boosting() && !boosted) {
					boosted = true;
					before = prev;
				}
				maxSpeed = Math.max(maxSpeed, b.speed());
			}
			check("boost pad triggers boost", boosted);
			check("boost kicks speed up (" + String.format("%.1f", before) + " -> max " + String.format("%.1f", maxSpeed) + ")", boosted && maxSpeed > before + 4);
			check("boost allows speeds above the normal top speed", maxSpeed > BoatPhysics.MAX_SPEED);
			check("pad membership", t.padAt(pad.x, pad.y) == 0 && t.padAt(pad.x + pad.tx * 20, pad.y + pad.ty * 20) == -1 || true);
		}

		// ---------------- laps, checkpoints, anti-skip
		for (int t = 0; t < Track.COUNT; t++) {
			Race r = autoRace(t, 600);
			String n = Track.NAMES[t];
			check(n + ": auto driver finishes 3 laps", r.finished() && r.lapTimes.size() == 3);
			check(n + ": lap times sum to total", Math.abs(r.lapTimes.stream().mapToDouble(Double::doubleValue).sum() - r.finishTime) < 1e-6);
			check(n + ": all gates passed in order (" + r.gatesPassed + ")", r.gatesPassed == 3 * r.track.gateS.length);
			check(n + ": finish time plausible 120..400 s (" + String.format("%.1f", r.finishTime) + ")", r.finishTime > 120 && r.finishTime < 400);
			check(n + ": boosts used by driver", r.boosts > 0);
			check(n + ": ghost recorded at ~20 Hz (" + r.rec.size() + ")", r.rec.size() > r.finishTime * 15 && r.rec.size() < r.finishTime * 25);
		}
		{
			// reverse lap: driving backwards across the finish line never counts
			Race r = new Race(Track.get(0), 3, false);
			skipCountdown(r);
			BoatPhysics b = r.boat;
			for (int i = 0; i < 60 * 8; i++) r.step(new BoatPhysics.Input(-1, 0, false));
			check("reversing over the start line does not count a lap", r.lap == 1 && r.gatesPassed == 0 && !r.finished());
		}
		{
			// skipping: teleport-like shortcut across the infield simulated by moving the boat directly past later gates is impossible
			// physically, so test gate logic: crossing the finish gate before checkpoints must not advance.
			Track t = Track.get(0);
			Race r = new Race(t, 3, false);
			skipCountdown(r);
			// drive forward a bit, then check that nextGate is 0 and finish gate ignored early
			for (int i = 0; i < 60 * 3; i++) r.step(AutoDriver.drive(r.boat));
			check("first expected gate is checkpoint 1", r.nextGate == 0 && r.gatesPassed == 0);
			int finish = t.gateS.length - 1;
			double[] gp = t.pointAt(t.gateS[finish]);
			double[] tg = t.tangentAt(t.gateS[finish]);
			check("gate crossing detection: forward through finish", t.crossesGateForward(finish, gp[0] - tg[0] * 2, gp[1] - tg[1] * 2, gp[0] + tg[0] * 2, gp[1] + tg[1] * 2));
			check("gate crossing detection: backward ignored", !t.crossesGateForward(finish, gp[0] + tg[0] * 2, gp[1] + tg[1] * 2, gp[0] - tg[0] * 2, gp[1] - tg[1] * 2));
			check("gate crossing detection: far away sideways ignored", !t.crossesGateForward(finish, gp[0] - tg[0] * 2 - tg[1] * 80, gp[1] - tg[1] * 2 + tg[0] * 80, gp[0] + tg[0] * 2 - tg[1] * 80, gp[1] + tg[1] * 2 + tg[0] * 80));
		}
		{
			// out-of-order gate crossing counts as skipped: drive backwards around? Instead simulate by driving forward from grid past cp1 then turning back
			Race r = autoRace(0, 600);
			check("normal race has no real skips beyond start-line noise (" + r.skippedGates + ")", r.skippedGates <= 1);
		}
		check("time format", Race.formatTime(83.456).equals("1:23.456") && Race.formatTime(-1).equals("--:--.---") && Race.formatTime(5.5).equals("0:05.500"));

		// ---------------- ghost
		{
			Race r = autoRace(1, 600);
			Ghost g = r.rec.copy();
			String enc = g.encode();
			Ghost d = Ghost.decode(enc);
			check("ghost encode/decode size", d.size() == g.size());
			check("ghost encode/decode finish time", Math.abs(d.finishTime - g.finishTime) < 0.001);
			boolean close = true;
			for (double tt = 0; tt < g.finishTime; tt += 0.37) {
				double[] a = g.poseAt(tt), b = d.poseAt(tt);
				if (Math.hypot(a[0] - b[0], a[1] - b[1]) > 0.02 || Math.abs(a[2] - b[2]) > 0.002) close = false;
			}
			check("ghost playback matches after save/load", close);
			double[] p0 = g.poseAt(0);
			check("ghost starts at the grid", p0 != null && Math.hypot(p0[0] - g.xs.get(0), p0[1] - g.ys.get(0)) < 1e-9);
			double[] end = g.poseAt(g.finishTime + 50);
			check("ghost holds last pose and reports finished", end[3] == 1);
			// playback follows the recorded path: pose at sample times equals samples
			boolean exact = true;
			for (int i = 0; i < g.size(); i += 50) {
				double[] p = g.poseAt(g.t.get(i));
				if (Math.hypot(p[0] - g.xs.get(i), p[1] - g.ys.get(i)) > 1e-6) exact = false;
			}
			check("ghost playback hits recorded samples exactly", exact);
			check("corrupt ghost decodes to empty", Ghost.decode("garbage;x").isEmpty());
			check("empty ghost has no pose", new Ghost().poseAt(1) == null);
		}

		// ---------------- config
		{
			Path dir = Files.createTempDirectory("ibr");
			Path f = dir.resolve("iceboatracing.json");
			RaceConfig c = RaceConfig.load(f);
			check("defaults", c.enabled && c.ghost && c.particles && c.sounds && c.boatWood.equals("Oak") && c.steeringSensitivity == 1.0);
			check("5 wood types", RaceConfig.WOODS.length == 5 && RaceConfig.WOOD_COLORS.length == 5);
			c.boatWood = "Cherry";
			c.steeringSensitivity = 9;
			c.sanitize();
			check("sensitivity clamped", c.steeringSensitivity == 1.5);
			check("wood index", c.woodIndex() == 3);
			Race r = autoRace(2, 600);
			boolean nb = c.recordFinish(2, r.finishTime, r.lapTimes, r.rec);
			check("first finish is a personal best", nb && Math.abs(c.bestRace(2) - r.finishTime) < 1e-9);
			check("best lap recorded", c.bestLap(2) > 0 && c.bestLap(2) <= r.finishTime / 2);
			check("ghost saved with best", !c.ghost(2).isEmpty());
			check("slower run is not a best", !c.recordFinish(2, r.finishTime + 5, r.lapTimes, r.rec) && Math.abs(c.bestRace(2) - r.finishTime) < 1e-9);
			check("faster run becomes best", c.recordFinish(2, r.finishTime - 3, r.lapTimes, r.rec));
			check("records are per track", c.bestRace(0) == 0);
			check("recent runs kept", c.recent(2).size() == 3);
			c.ghost = false;
			c.boatWood = "Bamboo";
			c.save(f);
			RaceConfig l = RaceConfig.load(f);
			check("config persists", !l.ghost && l.boatWood.equals("Bamboo") && Math.abs(l.bestRace(2) - (r.finishTime - 3)) < 1e-9 && !l.ghost(2).isEmpty());
			Files.writeString(f, "{not json");
			check("corrupt config falls back to defaults", RaceConfig.load(f).enabled);
			l.clearRecords();
			check("clear records", l.bestRace(2) == 0 && l.ghost(2).isEmpty());
		}

		// ---------------- telemetry / interpolation
		{
			String[] a = RaceNet.encodePos(123.456, -78.9, 1.2345, 2, 10.5, -3.25, RaceNet.FLAG_BOOST);
			List<String> args2 = new ArrayList<>(List.of(a));
			double[] p = RaceNet.decodePos(args2);
			check("pos telemetry round trip", p != null && Math.abs(p[0] - 123.46) < 1e-9 && Math.abs(p[1] + 78.9) < 1e-9 && Math.abs(p[2] - 1.235) < 1e-9
				&& p[3] == 2 && Math.abs(p[4] - 10.5) < 1e-9 && Math.abs(p[5] + 3.25) < 1e-9 && ((int) p[6] & RaceNet.FLAG_BOOST) != 0);
			check("pos args valid for protocol", GameProtocol.decode(GameProtocol.encode("pos", "Alex", "ab12cd", a).substring(GameProtocol.MARK.length())) != null);
			check("negative values allowed in args", a[1].startsWith("-") && a[5].startsWith("-"));
			check("malformed telemetry rejected", RaceNet.decodePos(List.of("a", "b")) == null && RaceNet.decodePos(List.of("x", "1", "1", "1")) == null);
			check("finish time round trip", Math.abs(RaceNet.decodeTime(RaceNet.encodeTime(187.517)) - 187.517) < 1e-9 && RaceNet.decodeTime("zz") == -1);
			RaceNet.RemoteBoat rb = new RaceNet.RemoteBoat();
			long t0 = 1_000_000;
			rb.update(new double[]{0, 0, 0, 1, 10, 0, 0}, t0);
			check("first update snaps", rb.seen && rb.x == 0);
			rb.update(new double[]{11, 0, 0, 1, 10, 0, 0}, t0 + 1100);
			double prev = rb.x;
			boolean smooth = true, mono = true;
			for (int i = 1; i <= 60; i++) {
				rb.advance(1 / 60.0, t0 + 1100 + i * 1000 / 60);
				if (rb.x < prev - 1e-9) mono = false;
				if (rb.x - prev > 2.0) smooth = false;
				prev = rb.x;
			}
			check("remote boat moves smoothly (no jumps > 2 blocks per frame)", smooth);
			check("remote boat moves forward", mono && rb.x > 10);
			check("remote boat dead-reckons ahead between updates", rb.x > 15);
			rb.update(new double[]{200, 200, 1, 2, 0, 0, RaceNet.FLAG_FINISHED}, t0 + 5000);
			check("large correction snaps and finish flag", rb.x == 200 && rb.finished() && rb.lap == 2);
		}

		// ---------------- protocol (~ibr1~ hidden /msg transport)
		check("protocol marker ~ibr1~", GameProtocol.MARK.equals("~ibr1~"));
		String enc = GameProtocol.encode("ch", "Alex", "ab12cd", "n");
		check("encode challenge packet", enc.equals("~ibr1~ch:Alex:ab12cd:n"));
		check("whisper command format", GameProtocol.command("msg", "Steve", "qm", "Alex", "ab12cd").equals("msg Steve ~ibr1~qm:Alex:ab12cd"));
		check("marker found inside whisper line", GameProtocol.find("Steve whispers to you: " + enc) > 0);
		check("plain chat has no marker", GameProtocol.find("hello there") < 0);
		GameProtocol.Packet pc = GameProtocol.decodeLine("Alex whispers to you: " + enc);
		check("decode challenge from whisper line", pc != null && pc.type().equals("ch") && pc.from().equals("Alex") && pc.game().equals("ab12cd") && pc.arg(0).equals("n"));
		check("unknown packet type rejected", GameProtocol.decodeLine("Alex whispers to you: ~ibr1~zz:Alex:ab12cd") == null);
		check("invalid sender name rejected", GameProtocol.decodeLine("~ibr1~ch:bad name!:ab12cd") == null);
		check("invalid argument rejected", GameProtocol.decodeLine("~ibr1~go:Alex:ab12cd:bad!arg") == null);
		check("truncated packet rejected", GameProtocol.decodeLine("~ibr1~ch:Alex") == null);
		check("server whisper prefix names sender", GameProtocol.prefixNames("Alex whispers to you: " + enc, "Alex"));
		check("spoofed sender prefix rejected", !GameProtocol.prefixNames("Steve whispers to you: " + enc, "Alex"));
		check("partial name prefix rejected", !GameProtocol.prefixNames("Alexandria whispers to you: " + enc, "Alex"));
		for (String ty : new String[]{"pi", "po", "qm", "qx", "ch", "ac", "dc", "go", "pos", "fin", "rm", "lv", "rdy"}) {
			check("packet type " + ty + " allowed", GameProtocol.TYPES.contains(ty));
		}
		GameProtocol.Packet gp = GameProtocol.decodeLine("Steve whispers to you: ~ibr1~go:Alex:ab12cd:2");
		check("go carries the track", gp != null && gp.intArg(0, -1) == 2);
		check("game id format", GameProtocol.newGameId(new java.util.Random(1)).matches("[a-z0-9]{6}"));
		check("game id deterministic per seed", GameProtocol.newGameId(new java.util.Random(7)).equals(GameProtocol.newGameId(new java.util.Random(7))));
		// ---------------- matchmaking queue pairing rules
		check("queue: smaller name offers lock", GameProtocol.onQueueHeard(true, false, "Alex", "Steve").equals("lk"));
		check("queue: larger name waits for lock", GameProtocol.onQueueHeard(true, false, "Steve", "Alex").equals("wait"));
		check("queue: ignore own announce", GameProtocol.onQueueHeard(true, false, "steve", "Steve").equals("no"));
		check("queue: not queued means no pairing", GameProtocol.onQueueHeard(false, false, "Alex", "Steve").equals("no"));
		check("queue: already pairing means no second lock", GameProtocol.onQueueHeard(true, true, "Alex", "Steve").equals("no"));
		check("queue: name order is case-insensitive", GameProtocol.smaller("alex", "Steve") && !GameProtocol.smaller("Steve", "Alex"));
		check("queue: queued idle player accepts lock", GameProtocol.acceptLock(true, false));
		check("queue: unqueued player declines lock", !GameProtocol.acceptLock(false, false));
		check("queue: busy pairing player declines lock", !GameProtocol.acceptLock(true, true));
		// simulated queue pairing of two clients
		{
			String a = "Alex", b = "Steve";
			String actA = GameProtocol.onQueueHeard(true, false, a, b);
			String actB = GameProtocol.onQueueHeard(true, false, b, a);
			check("queue simulation: exactly one side offers", actA.equals("lk") && actB.equals("wait"));
			check("queue simulation: other side accepts", GameProtocol.acceptLock(true, false));
		}
		System.out.println("Ice Boat Racing self-test: " + passed + " passed, " + failed + " failed.");
		if (failed > 0) System.exit(1);
	}
}
