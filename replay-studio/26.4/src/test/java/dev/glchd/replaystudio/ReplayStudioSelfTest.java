package dev.glchd.replaystudio;

import com.google.gson.Gson;
import dev.glchd.replaystudio.core.*;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Pure-Java self-test suite for Replay and Clip Studio 1.2.0 core systems. */
public final class ReplayStudioSelfTest {
	private static int passed = 0;
	private static int failed = 0;

	private static void check(String name, boolean cond) {
		if (cond) {
			passed++;
		} else {
			failed++;
			System.err.println("FAIL: " + name);
		}
	}

	private static void near(String name, double actual, double expected, double eps) {
		if (Math.abs(actual - expected) <= eps) {
			passed++;
		} else {
			failed++;
			System.err.println("FAIL: " + name + " expected=" + expected + " actual=" + actual);
		}
	}

	public static void main(String[] args) throws Exception {
		testReplayIORoundTrip();
		testReplayMeta();
		testChannelInterpolationAndAngles();
		testEaseCurves();
		testProjectSpeedAndFrameTimes();
		testProjectHistoryUndoRedo();
		testPathPreview();
		testShortsEditMath();
		testRenderPresets();
		testConfigRoundTrip();

		System.out.println("ReplayStudioSelfTest: " + passed + " passed, " + failed + " failed");
		if (failed > 0) {
			System.exit(1);
		}
	}

	private static void testReplayIORoundTrip() throws Exception {
		Map<String, String> meta = new LinkedHashMap<>();
		meta.put("world", "DonutSMP");
		meta.put("dimension", "minecraft:overworld");
		meta.put("recorder", "GLCHD");
		ReplayIO.Writer w = new ReplayIO.Writer(meta, 100.5, 64.0, -25.25);
		w.tick(100.5f, 65.6f, -25.25f, 45f, 10f, 70f, 6000L, 0.0f, 0.0f);
		w.spawn(1, "minecraft:player", 111L, 222L, "GLCHD");
		Snap s1 = new Snap();
		s1.x = 100.5f; s1.y = 64.0f; s1.z = -25.25f; s1.yRot = 45f; s1.xRot = 10f; s1.headRot = 45f; s1.bodyRot = 45f;
		w.state(1, s1);
		w.marker("Clip Start");
		w.tick(101.5f, 65.6f, -24.25f, 50f, 12f, 70f, 6001L, 0.25f, 0.0f);
		Snap s2 = new Snap();
		s2.x = 101.5f; s2.y = 64.0f; s2.z = -24.25f; s2.yRot = 50f; s2.xRot = 12f; s2.headRot = 50f; s2.bodyRot = 50f;
		w.state(1, s2);
		w.end();

		ByteArrayOutputStream baos = new ByteArrayOutputStream();
		try (ReplayIO.Sink sink = new ReplayIO.Sink(baos)) {
			sink.write(w.drain());
		}
		ReplayData d = ReplayIO.read(new ByteArrayInputStream(baos.toByteArray()));
		check("ReplayIO meta world", "DonutSMP".equals(d.meta.get("world")));
		check("ReplayIO meta recorder", "GLCHD".equals(d.meta.get("recorder")));
		check("ReplayIO tick count", d.ticks == 2);
		check("ReplayIO entity spawned", d.ents.containsKey(1));
		check("ReplayIO marker preserved", d.markers.size() == 1 && "Clip Start".equals(d.markers.get(0).label()));
		double[] camMid = d.camera(0.5);
		near("ReplayIO camera midpoint X (origin + rel)", camMid[0], 201.5, 0.05);
		near("ReplayIO rain at tick 1", d.rainAt(1.0), 0.25, 0.01);
	}

	private static void testReplayMeta() throws Exception {
		Path tmp = Files.createTempDirectory("rs_meta_test");
		Path rsr = tmp.resolve("TestReplay.rsr");
		Map<String, String> meta = new LinkedHashMap<>();
		meta.put("world", "SurvivalBase");
		meta.put("recorder", "GLCHD");
		ReplayIO.Writer w = new ReplayIO.Writer(meta, 0, 64, 0);
		for (int i = 0; i < 40; i++) {
			w.tick(i, 65, 0, 0, 0, 70, 1000L + i, 0, 0);
		}
		w.marker("Intro");
		w.end();
		try (ReplayIO.Sink sink = new ReplayIO.Sink(Files.newOutputStream(rsr))) {
			sink.write(w.drain());
		}
		Project p = new Project();
		p.camera.put(0, new double[] {0, 65, 0, 0, 0, 70}, Ease.SMOOTH);
		p.camera.put(40, new double[] {40, 65, 0, 90, 0, 70}, Ease.SMOOTH);
		p.shorts.enabled = true;
		p.markers.add(new Project.Marker(20, "Action"));
		Files.writeString(rsr.resolveSibling("TestReplay.rsr.json"), new Gson().toJson(p));

		ReplayMeta rm = ReplayMeta.read(rsr);
		check("ReplayMeta world", "SurvivalBase".equals(rm.world));
		check("ReplayMeta ticks", rm.ticks == 40);
		near("ReplayMeta durationSeconds", rm.durationSeconds(), 2.0, 0.001);
		check("ReplayMeta keyframeCount", rm.keyframeCount == 2);
		check("ReplayMeta markerCount", rm.markerCount == 2);
		check("ReplayMeta hasProject", rm.hasProject);
		check("ReplayMeta shortsEnabled", rm.shortsEnabled);
	}

	private static void testChannelInterpolationAndAngles() {
		Channel lin = new Channel(1, null);
		lin.put(0, new double[] {0}, Ease.LINEAR);
		lin.put(10, new double[] {100}, Ease.LINEAR);
		near("Channel linear midpoint", lin.sample(5)[0], 50.0, 0.001);

		Channel hold = new Channel(1, null);
		hold.put(0, new double[] {10}, Ease.HOLD);
		hold.put(10, new double[] {90}, Ease.LINEAR);
		near("Channel hold mid", hold.sample(9.5)[0], 10.0, 0.001);
		near("Channel hold end", hold.sample(10.0)[0], 90.0, 0.001);

		Channel ang = new Channel(1, new boolean[] {true});
		ang.put(0, new double[] {170}, Ease.LINEAR);
		ang.put(10, new double[] {-170}, Ease.LINEAR);
		double midAng = ang.sample(5)[0];
		double dist180 = Math.abs(((midAng - 180 + 540) % 360) - 180);
		check("Channel angle unwraps shortest path across +-180", dist180 < 0.1);

		Channel spline = new Channel(1, null);
		spline.put(0, new double[] {0}, Ease.SMOOTH);
		spline.put(10, new double[] {10}, Ease.SMOOTH);
		spline.put(20, new double[] {20}, Ease.SMOOTH);
		spline.put(30, new double[] {30}, Ease.SMOOTH);
		near("Channel Catmull-Rom linear points stay linear", spline.sample(15)[0], 15.0, 0.01);
	}

	private static void testEaseCurves() {
		near("Ease LINEAR 0.5", Ease.LINEAR.apply(0.5), 0.5, 1e-6);
		near("Ease EASE_IN 0.5", Ease.EASE_IN.apply(0.5), 0.125, 1e-6);
		near("Ease EASE_OUT 0.5", Ease.EASE_OUT.apply(0.5), 0.875, 1e-6);
		near("Ease EASE_IN_OUT 0.5", Ease.EASE_IN_OUT.apply(0.5), 0.5, 1e-6);
		near("Ease HOLD 0.9", Ease.HOLD.apply(0.9), 0.0, 1e-6);
	}

	private static void testProjectSpeedAndFrameTimes() {
		Project p = new Project();
		p.in = 0;
		p.out = 20;
		p.normalize(100);
		double[] ft1x = p.frameTimes(20, 1000);
		check("Project frameTimes 1x @ 20fps for 20 ticks", ft1x.length == 21);

		p.speed.put(0, new double[] {2.0}, Ease.HOLD);
		p.speed.put(20, new double[] {2.0}, Ease.HOLD);
		double[] ft2x = p.frameTimes(20, 1000);
		check("Project frameTimes 2x has ~half frames", ft2x.length == 11);
		near("Project advance at 2x", p.advance(0, 0.5), 20.0, 0.001);
	}

	private static void testProjectHistoryUndoRedo() {
		ProjectHistory h = new ProjectHistory();
		Project p = new Project();
		p.normalize(100);
		check("History initially cannot undo", !h.canUndo());
		check("History initially cannot redo", !h.canRedo());

		h.checkpoint(p);
		p.in = 10;
		h.checkpoint(p);
		p.in = 25;
		check("History undoCount == 2", h.undoCount() == 2);

		Project u1 = h.undo(p, 100);
		check("Undo 1 restores in=10", u1 != null && Math.abs(u1.in - 10) < 0.01);
		check("After undo canRedo", h.canRedo());

		Project u2 = h.undo(u1, 100);
		check("Undo 2 restores in=0", u2 != null && Math.abs(u2.in - 0) < 0.01);

		Project r1 = h.redo(u2, 100);
		check("Redo 1 restores in=10", r1 != null && Math.abs(r1.in - 10) < 0.01);

		// New edit truncates redo branch
		h.checkpoint(r1);
		check("Checkpoint clears redo branch", !h.canRedo());

		// Capacity cap test
		for (int i = 0; i < 65; i++) {
			Project px = new Project();
			px.in = i;
			h.checkpoint(px);
		}
		check("History caps at MAX_STEPS", h.undoCount() == ProjectHistory.MAX_STEPS);
	}

	private static void testPathPreview() {
		Channel cam = new Channel(6, new boolean[] {false, false, false, true, true, false});
		cam.put(0, new double[] {0, 64, 0, 0, 0, 70}, Ease.SMOOTH);
		cam.put(20, new double[] {10, 66, 10, 90, -15, 60}, Ease.SMOOTH);
		cam.put(40, new double[] {20, 64, 0, 180, 0, 70}, Ease.SMOOTH);
		PathPreview.Geometry geo = PathPreview.build(cam, 10);
		check("PathPreview node count == 3", geo.nodes().size() == 3);
		check("PathPreview curve dense points", geo.curve().size() == 21);
		double[] lv = PathPreview.lookVector(0, 0);
		near("PathPreview lookVector(0,0) z == 1", lv[2], 1.0, 1e-6);
		near("PathPreview lookVector(0,0) length == 1", Math.hypot(Math.hypot(lv[0], lv[1]), lv[2]), 1.0, 1e-6);
	}

	private static void testShortsEditMath() {
		ShortsEdit sh = new ShortsEdit();
		sh.enabled = true;
		sh.addCut(10, 20);
		sh.addCut(18, 30); // overlaps -> merges to 10..30
		check("ShortsEdit merges overlapping cuts", sh.cuts.size() == 1 && sh.cuts.get(0).start == 10 && sh.cuts.get(0).end == 30);
		near("ShortsEdit skipCuts jumps to 30", sh.skipCuts(15), 30.0, 0.001);

		sh.addCaption("Epic Clutch!", 5, 15, ShortsEdit.POS_TOP, 0xFFE04A);
		check("ShortsEdit activeCaptions at t=10", sh.activeCaptions(10).size() == 1);
		check("ShortsEdit activeCaptions at t=20 empty", sh.activeCaptions(20).isEmpty());

		int[] r = ShortsEdit.cropRect(1920, 1080, 0.5, 0.5, 1.0, true);
		check("ShortsEdit 9:16 crop even width & height", (r[2] & 1) == 0 && (r[3] & 1) == 0);
		check("ShortsEdit 9:16 crop inside bounds", r[0] >= 0 && r[1] >= 0 && r[0] + r[2] <= 1920 && r[1] + r[3] <= 1080);

		int[] clamped = ShortsEdit.cropRect(1920, 1080, 0.0, 0.0, 2.0, true);
		check("ShortsEdit edge clamp keeps x>=0 y>=0", clamped[0] == 0 && clamped[1] == 0);

		sh.followCursor = true;
		sh.followSmoothing = 0.5;
		sh.followZoom = 1.8;
		double[] state = {Double.NaN, Double.NaN, Double.NaN};
		double[] s1 = sh.sampleCrop(0, new double[] {0.2, 0.3}, state);
		near("ShortsEdit follow init snaps to cursor", s1[0], 0.2, 0.001);
		double[] s2 = sh.sampleCrop(1, new double[] {0.8, 0.7}, state);
		check("ShortsEdit follow smooths toward new cursor", s2[0] > 0.2 && s2[0] < 0.8);

		sh.speedPreset = 1.0;
		double[] ft = sh.frameTimes(0, 40, 20, null, 1000);
		boolean anyInCut = false;
		for (double t : ft) if (t >= 10 && t < 30) anyInCut = true;
		check("ShortsEdit frameTimes skips cut ticks", !anyInCut && ft.length > 0);
	}

	private static void testRenderPresets() {
		int[] p720 = RenderPreset.HD_720.dimensions(1920, 1080, false, false);
		check("RenderPreset 720p", p720[0] == 1280 && p720[1] == 720);
		int[] p1080 = RenderPreset.FHD_1080.dimensions(1280, 720, false, false);
		check("RenderPreset 1080p", p1080[0] == 1920 && p1080[1] == 1080);
		int[] pShorts = RenderPreset.SHORTS_9_16.dimensions(1920, 1080, true, false);
		check("RenderPreset Shorts 9:16", pShorts[0] == 1080 && pShorts[1] == 1920);
		int[] p4k = RenderPreset.UHD_4K.dimensions(1920, 1080, false, false);
		check("RenderPreset 4K", p4k[0] == 3840 && p4k[1] == 2160);
		String cmd = RenderPreset.ffmpegCommand(Path.of("/tmp/test_png"), 60);
		check("RenderPreset ffmpegCommand includes fps and libx264", cmd.contains("-framerate 60") && cmd.contains("libx264"));
	}

	private static void testConfigRoundTrip() {
		Gson g = new Gson();
		Config c = new Config();
		c.autoRecord = true;
		c.pauseMenuButtons = false;
		c.flySpeed = 14.5;
		String json = g.toJson(c);
		Config back = g.fromJson(json, Config.class);
		check("Config JSON round-trip autoRecord", back.autoRecord);
		check("Config JSON round-trip pauseMenuButtons", !back.pauseMenuButtons);
		near("Config JSON round-trip flySpeed", back.flySpeed, 14.5, 0.001);
	}
}
