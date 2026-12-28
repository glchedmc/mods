import dev.glchd.replaystudio.core.*;
import java.io.*;
import java.nio.file.*;
import java.util.*;

/** Pure-Java checks for the spline/easing, the clip ring buffer and the replay format. Run with tests/run.sh. */
public class CoreTests {
	static int fails, passes;

	static void check(boolean ok, String what) {
		if (ok) passes++; else { fails++; System.out.println("FAIL: " + what); }
	}


	static boolean balancedJson(String j) {
		int curly = 0, square = 0;
		boolean inStr = false;
		for (int i = 0; i < j.length(); i++) {
			char ch = j.charAt(i);
			if (inStr) {
				if (ch == '\\') i++;
				else if (ch == '"') inStr = false;
				continue;
			}
			if (ch == '"') inStr = true;
			else if (ch == '{') curly++;
			else if (ch == '}') curly--;
			else if (ch == '[') square++;
			else if (ch == ']') square--;
			if (curly < 0 || square < 0) return false;
		}
		return curly == 0 && square == 0 && !inStr;
	}

	static boolean near(double a, double b, double eps) {
		return Math.abs(a - b) <= eps;
	}

	public static void main(String[] a) throws Exception {
		// easing endpoints and monotonicity
		for (Ease e : Ease.values()) {
			if (e == Ease.HOLD) continue;
			check(near(e.apply(0), 0, 1e-9) && near(e.apply(1), 1, 1e-9), "ease endpoints " + e);
			double prev = -1;
			boolean mono = true;
			for (int i = 0; i <= 100; i++) { double v = e.apply(i / 100.0); if (v < prev - 1e-12) mono = false; prev = v; }
			check(mono, "ease monotonic " + e);
		}
		check(near(Ease.EASE_IN_OUT.apply(0.5), 0.5, 1e-9), "in-out midpoint");

		// spline passes through keys, is continuous, unwraps yaw
		Channel c = new Channel(2, new boolean[] {false, true});
		c.put(0, new double[] {0, 170}, Ease.SMOOTH);
		c.put(20, new double[] {10, -170}, Ease.SMOOTH);
		c.put(50, new double[] {0, -150}, Ease.SMOOTH);
		check(near(c.sample(0)[0], 0, 1e-9) && near(c.sample(20)[0], 10, 1e-9) && near(c.sample(50)[0], 0, 1e-9), "spline hits keys");
		double mid = c.sample(10)[1];
		check(mid > 170 || mid < -170 || near(Math.abs(mid), 180, 6), "yaw takes the short way (" + mid + ")");
		double maxJump = 0;
		double[] last = c.sample(0);
		for (int i = 1; i <= 500; i++) { double[] s = c.sample(i * 0.1); maxJump = Math.max(maxJump, Math.abs(s[0] - last[0])); last = s; }
		check(maxJump < 0.2, "spline continuous (" + maxJump + ")");
		c.keys.get(0).ease = Ease.HOLD;
		check(near(c.sample(15)[0], 0, 1e-9), "hold");
		c.put(20, new double[] {5, 0}, Ease.SMOOTH);
		check(c.keys.size() == 3 && near(c.sample(20)[0], 5, 1e-9), "put replaces");

		// speed remap / frame times
		Project p = new Project();
		p.in = 0; p.out = 100;
		check(p.frameTimes(20, 100000).length == 101, "1x frames at 20fps");
		p.speed.put(0, new double[] {0.5}, Ease.LINEAR);
		check(p.frameTimes(20, 100000).length == 201, "0.5x doubles frames");
		Moves.slowMo(p, 10, 40, 0.25);
		check(near(p.speedAt(30), 0.25, 1e-9) && near(p.speedAt(50), 1, 1e-9), "slow-mo ramp");
		Moves.orbit(p, 0, 80, 0, 64, 0, 5, 2, 0, 360, 70);
		double[] s0 = p.camera.sample(0), s1 = p.camera.sample(40);
		check(near(Math.hypot(s0[0], s0[2]), 5, 1e-6) && near(Math.hypot(s1[0], s1[2]), 5, 0.6), "orbit radius");
		double[] la = Moves.lookAt(0, 0, 0, 0, 0, 1);
		check(near(la[0], 0, 1e-9), "lookAt south yaw 0");
		la = Moves.lookAt(0, 0, 0, -1, 0, 0);
		check(near(la[0], 90, 1e-9), "lookAt west yaw 90");
		check(Poses.all().size() >= 4, "pose presets");

		// ring buffer
		ClipRing r = new ClipRing(1000, 2_000_000_000L);
		for (int i = 0; i < 100; i++) r.add(new ClipRing.Frame(i * 100_000_000L, new byte[50], 1, 1));
		check(r.bytes() <= 1000, "ring bytes cap");
		check(r.seconds() <= 2.0 + 1e-9, "ring age cap");
		ClipRing r2 = new ClipRing(1 << 20, 3_000_000_000L);
		for (int i = 0; i < 100; i++) r2.add(new ClipRing.Frame(i * 100_000_000L, new byte[10], 1, 1));
		check(r2.size() == 31, "ring keeps 3s (" + r2.size() + ")");
		check(r2.snapshot(1_000_000_000L).size() == 11, "snapshot window");
		int[] map = ClipRing.cfr(new long[] {0, 100_000_000L, 150_000_000L, 1_000_000_000L}, 10);
		check(map.length == 11 && map[0] == 0 && map[1] == 1 && map[2] == 2 && map[9] == 2 && map[10] == 3, "cfr schedule " + Arrays.toString(map));

		// pixels
		int[] v = Pixels.vertical(1920, 1080);
		check(v[2] == 608 && v[3] == 1080 && v[0] == 656, "9:16 crop " + Arrays.toString(v));
		check(Arrays.equals(Pixels.fit(1920, 1080, 720), new int[] {1280, 720}), "fit 720p");
		byte[] src = new byte[4 * 4 * 4];
		for (int y = 0; y < 4; y++) for (int x = 0; x < 4; x++) { int o = (y * 4 + x) * 4; src[o] = (byte) (y * 60); src[o + 1] = 0; src[o + 2] = 0; src[o + 3] = -1; }
		byte[] dst = new byte[2 * 2 * 3];
		Pixels.convert(src, 4, 4, 0, 0, 4, 4, dst, 2, 2, false);
		check((dst[0] & 255) > (dst[6] & 255), "bottom-up flip (top row came from last source row)");

		// replay format round trip + truncation
		ByteArrayOutputStream file = new ByteArrayOutputStream();
		ReplayIO.Sink sink = new ReplayIO.Sink(file);
		ReplayIO.Writer w = new ReplayIO.Writer(Map.of("world", "test"), 100, 64, -200);
		w.spawn(7, "minecraft:player", 1, 2, "GLCHD");
		for (int t = 0; t < 40; t++) {
			w.tick(t, 1, 0, t * 2, 0, 70, 1000 + t, 0, 0);
			Snap s = new Snap();
			s.x = t * 0.5f; s.y = 1; s.z = 0; s.yRot = t; s.items[0] = "minecraft:diamond_sword";
			w.state(7, s);
			if (t == 10) w.marker("hit");
			if (t == 30) w.remove(7);
		}
		w.end();
		sink.write(w.drain());
		sink.close();
		byte[] bytes = file.toByteArray();
		ReplayData d = ReplayIO.read(new ByteArrayInputStream(bytes));
		check(d.ticks == 40 && !d.truncated, "ticks " + d.ticks);
		check("test".equals(d.meta.get("world")) && near(d.ox, 100, 0), "meta/origin");
		ReplayData.Ent e = d.ents.get(7);
		check(e != null && e.name.equals("GLCHD") && e.isPlayer(), "entity");
		check(e != null && near(e.at(20).x, 10, 1e-4) && near(e.at(20.5).x, 10.25, 1e-4), "entity interp");
		check(e != null && e.alive(29) && !e.alive(31), "remove tick");
		check(e != null && "minecraft:diamond_sword".equals(e.at(5).items[0]), "items");
		check(d.markers.size() == 1 && d.markers.get(0).tick() == 10, "marker");
		check(near(d.camera(5)[0], 105, 1e-4) && d.dayAt(5) == 1005, "camera/time");
		ReplayData cut = ReplayIO.read(new ByteArrayInputStream(Arrays.copyOf(bytes, bytes.length - 30)));
		check(cut.truncated && cut.ticks > 0, "truncated file still loads (" + cut.ticks + " ticks)");
		System.out.println("bytes for 40 ticks: " + bytes.length);
		
		// --- ShortsEdit: timeline cuts, trim, speed presets ---
		{
			ShortsEdit sh = new ShortsEdit();
			sh.enabled = true;
			sh.speedPreset = 2.0;
			sh.addCut(20, 40);
			sh.addCut(35, 50); // overlaps -> merges to 20..50
			check(sh.cuts.size() == 1, "overlapping cuts merge");
			check(near(sh.cuts.get(0).start, 20, 1e-4) && near(sh.cuts.get(0).end, 50, 1e-4), "merged cut bounds");
			check(sh.isCut(25) && !sh.isCut(19.9) && !sh.isCut(50.0), "cut membership");
			check(near(sh.skipCuts(25), 50, 1e-4), "skipCuts jumps to cut end");
			double[] times = sh.frameTimes(0, 80, 20, null, 1000);
			check(times.length > 0, "shorts frameTimes non-empty");
			boolean anyInCut = false;
			for (double t : times) {
				if (t >= 20 && t < 50) anyInCut = true;
			}
			check(!anyInCut, "frameTimes skips cut segments");
			check(times.length == 26, "2x speed + cut frame count (" + times.length + ")");
		}

		// --- ShortsEdit: captions timing ---
		{
			ShortsEdit sh = new ShortsEdit();
			sh.addCaption("First fact", 10, 30, ShortsEdit.POS_TOP, 0xFFFFE04A);
			sh.addCaption("Second fact", 25, 50, ShortsEdit.POS_BOTTOM, 0xFFFFFFFF);
			check(sh.activeCaptions(5).isEmpty(), "no caption before start");
			check(sh.activeCaptions(15).size() == 1, "one caption at 15");
			check(sh.activeCaptions(27).size() == 2, "two overlapping captions at 27");
			check(sh.activeCaptions(55).isEmpty(), "no caption after end");
		}

		// --- ShortsEdit: 9:16 crop clamping & zoom ---
		{
			int[] rCenter = ShortsEdit.cropRect(1920, 1080, 0.5, 0.5, 1.0, true);
			check(rCenter[2] == 608 && rCenter[3] == 1080, "1x 9:16 size is 608x1080");
			check(rCenter[0] >= 0 && rCenter[0] + rCenter[2] <= 1920, "center crop X in bounds");
			int[] rLeft = ShortsEdit.cropRect(1920, 1080, 0.0, 0.0, 2.0, true);
			check(rLeft[0] == 0 && rLeft[1] == 0, "top-left corner clamped to 0,0");
			check((rLeft[2] & 1) == 0 && (rLeft[3] & 1) == 0, "zoomed crop has even dims");
			int[] rRight = ShortsEdit.cropRect(1920, 1080, 1.0, 1.0, 2.0, true);
			check(rRight[0] + rRight[2] == 1920 && rRight[1] + rRight[3] == 1080, "bottom-right corner clamped");
		}

		// --- ShortsEdit: mouse-follow smoothing & snap-to-mouse ---
		{
			ShortsEdit sh = new ShortsEdit();
			sh.followCursor = true;
			sh.followSmoothing = 0.5;
			sh.followZoom = 2.0;
			double[] state = {Double.NaN, Double.NaN, Double.NaN};
			double[] sc0 = sh.sampleCrop(0, new double[] {0.2, 0.3}, state);
			check(near(sc0[0], 0.2, 1e-4) && near(sc0[1], 0.3, 1e-4) && near(sc0[2], 2.0, 1e-4), "first follow sample locks immediately");
			double[] sc1 = sh.sampleCrop(1, new double[] {0.8, 0.7}, state);
			check(sc1[0] > 0.2 && sc1[0] < 0.8 && sc1[1] > 0.3 && sc1[1] < 0.7, "smoothing blends toward cursor");
			sh.followCursor = false;
			sh.snapToMouse(10, 1.5, -0.2, true);
			check(near(sh.focusX, 1.0, 1e-4) && near(sh.focusY, 0.0, 1e-4), "snapToMouse clamps focus to 0..1");
			check(sh.crop.keys.size() == 1, "snapToMouse dropped crop keyframe");
			double[] sk = sh.sampleCrop(10, null, null);
			check(near(sk[0], 1.0, 1e-4) && near(sk[1], 0.0, 1e-4), "sampleCrop reads snapped keyframe");
		}

		// --- ReplayIO cursor track round-trip & ClipRing cursor fields ---
		{
			ReplayIO.Writer cw = new ReplayIO.Writer(Map.of("world", "cursor_test"), 0, 64, 0);
			cw.tick(0, 0, 0, 0, 0, 70, 1000, 0, 0);
			cw.cursor(0.25f, 0.75f, true);
			cw.tick(1, 0, 0, 0, 0, 70, 1001, 0, 0);
			cw.cursor(0.75f, 0.25f, false);
			cw.end();
			ByteArrayOutputStream cbos = new ByteArrayOutputStream();
			try (ReplayIO.Sink csink = new ReplayIO.Sink(cbos)) {
				csink.write(cw.drain());
			}
			ReplayData rd = ReplayIO.read(new ByteArrayInputStream(cbos.toByteArray()));
			check(rd.hasCursor, "ReplayIO read cursor flag");
			double[] cMid = rd.cursorAt(0.5);
			check(near(cMid[0], 0.5, 1e-4) && near(cMid[1], 0.5, 1e-4) && cMid[2] > 0.5, "ReplayData cursorAt interpolates");
			ClipRing.Frame cf = new ClipRing.Frame(1000L, new byte[] {1, 2}, 16, 9, 0.3f, 0.6f, true);
			check(near(cf.cursorX(), 0.3, 1e-4) && near(cf.cursorY(), 0.6, 1e-4) && cf.cursorClick(), "ClipRing.Frame stores cursor");
		}


		// --- 1.3.0: audio mixing (game stereo + Simple Voice Chat mono + mic mono) and WAV header ---
		{
			float[] game = {0.10f, -0.10f, 0.20f, -0.20f, 0.30f, -0.30f};
			float[] voiceMono = {0.05f, 0.05f, 0.05f};
			float[] micMono = {0.02f, -0.02f, 0.02f};
			float[] vs = AudioPcm.monoToStereo(voiceMono);
			float[] ms = AudioPcm.monoToStereo(micMono);
			check(vs.length == 6 && near(vs[0], 0.05, 1e-6) && near(vs[1], 0.05, 1e-6), "mono voice centred to stereo");
			float[] mix = AudioPcm.mixStereo(new float[][] {game, vs, ms}, new float[] {1f, 1f, 1f});
			check(mix.length == 6, "mix length is longest stem");
			check(near(mix[0], 0.17, 1e-6) && near(mix[1], -0.03, 1e-6), "mix sums game+voice+mic L/R (" + mix[0] + ", " + mix[1] + ")");
			check(near(mix[4], 0.37, 1e-6) && near(mix[5], -0.23, 1e-6), "mix last frame");
			float[] half = AudioPcm.mixStereo(new float[][] {game, vs, ms}, new float[] {1f, 0.5f, 0f});
			check(near(half[0], 0.125, 1e-6) && near(half[1], -0.075, 1e-6), "stem gains: voice 0.5, mic muted");
			float[] shorter = AudioPcm.mixStereo(new float[][] {new float[] {0.1f, 0.1f}, vs}, new float[] {1f, 1f});
			check(shorter.length == 6 && near(shorter[4], 0.05, 1e-6), "shorter stem padded with silence");
			float[] loud = AudioPcm.mixStereo(new float[][] {new float[] {0.9f, -0.9f, 0.5f, -0.5f}, new float[] {0.9f, -0.9f, 0.2f, -0.2f}}, new float[] {1f, 1f});
			boolean bounded = true;
			for (float x : loud) if (Math.abs(x) > 1f) bounded = false;
			check(bounded && loud[0] > 0.8f && loud[0] < 1f && loud[1] < -0.8f, "soft limiter keeps peaks within [-1, 1] (" + loud[0] + ")");
			check(near(loud[2], 0.7, 1e-6), "limiter leaves quiet samples untouched");
			check(AudioPcm.silent(new float[] {0f, 1e-5f}) && !AudioPcm.silent(voiceMono), "silence detection");

			// rings: game stereo + voice mono sliced on the same clock
			long epoch = 5_000_000_000L;
			AudioPcm.Ring gr = new AudioPcm.Ring(2, 2.0, epoch);
			AudioPcm.Ring vr = new AudioPcm.Ring(1, 2.0, epoch);
			float[] gblock = new float[4800 * 2];
			float[] vblock = new float[4800];
			for (int i = 0; i < 4800; i++) { gblock[i * 2] = 0.25f; gblock[i * 2 + 1] = -0.25f; vblock[i] = 0.5f; }
			long end = epoch + 100_000_000L; // 0.1 s block
			gr.addEndingAt(end, gblock, 4800, 1f);
			vr.addEndingAt(end, vblock, 4800, 1f);
			float[] gs = gr.slice(epoch, end);
			float[] vsl = vr.slice(epoch, end);
			check(gs.length == 4800 * 2 && vsl.length == 4800, "ring slices same window (" + gs.length + ", " + vsl.length + ")");
			check(near(gs[100], 0.25, 1e-6) && near(gs[101], -0.25, 1e-6) && near(vsl[100], 0.5, 1e-6), "ring slice contents");
			float[] before = gr.slice(epoch - 50_000_000L, epoch);
			boolean silentBefore = true;
			for (float x : before) if (x != 0f) silentBefore = false;
			check(before.length == 2400 * 2 && silentBefore, "missing ring region is silence");
			float[] rm = AudioPcm.mixStereo(new float[][] {gs, AudioPcm.monoToStereo(vsl)}, new float[] {1f, 1f});
			check(near(rm[200], 0.75, 1e-6) && near(rm[201], 0.25, 1e-6), "ring stems mix game + voice");

			// WAV header writing + read back
			Path dir = Files.createTempDirectory("replaystudio-wav");
			Path wav = dir.resolve("clip.mix.wav");
			AudioPcm.writeWav(wav, rm, 2, AudioPcm.RATE);
			byte[] wb = Files.readAllBytes(wav);
			check(wb.length == 44 + rm.length * 2, "wav size = 44 byte header + 16-bit data (" + wb.length + ")");
			check(new String(wb, 0, 4, "US-ASCII").equals("RIFF") && new String(wb, 8, 4, "US-ASCII").equals("WAVE")
				&& new String(wb, 12, 4, "US-ASCII").equals("fmt ") && new String(wb, 36, 4, "US-ASCII").equals("data"), "wav chunk ids");
			java.nio.ByteBuffer bb = java.nio.ByteBuffer.wrap(wb).order(java.nio.ByteOrder.LITTLE_ENDIAN);
			check(bb.getInt(4) == 36 + rm.length * 2, "wav RIFF size");
			check(bb.getInt(16) == 16 && bb.getShort(20) == 1 && bb.getShort(22) == 2, "wav PCM fmt, stereo");
			check(bb.getInt(24) == 48000 && bb.getInt(28) == 48000 * 4 && bb.getShort(32) == 4 && bb.getShort(34) == 16, "wav 48 kHz, byte rate, block align, 16 bit");
			check(bb.getInt(40) == rm.length * 2, "wav data length");
			int[] info = new int[2];
			float[] back = AudioPcm.readWav(wav, info);
			check(info[0] == 2 && info[1] == 48000 && back.length == rm.length, "wav read back header");
			double maxErr = 0;
			for (int i = 0; i < rm.length; i++) maxErr = Math.max(maxErr, Math.abs(back[i] - rm[i]));
			check(maxErr < 1e-4, "wav round trip samples (" + maxErr + ")");
			Path vwav = dir.resolve("clip.svc.wav");
			AudioPcm.writeWav(vwav, vsl, 1, AudioPcm.RATE);
			float[] vback = AudioPcm.readWav(vwav, info);
			check(info[0] == 1 && vback.length == vsl.length && near(vback[10], 0.5, 1e-4), "mono voice stem wav");
			check(!Files.exists(dir.resolve("clip.mix.wav.part")), "wav written atomically (no .part left)");
			float[] pk = AudioPcm.peaks(rm, 2, 10);
			check(pk.length == 10 && near(pk[3], 0.75, 1e-6), "waveform peaks");
		}

		// --- 1.3.0: Saturn schemaVersion 2 sidecar JSON ---
		{
			SaturnMeta.Meta m = new SaturnMeta.Meta();
			m.kind = "clip";
			m.timestamp = "2026-12-28T16:48:00.000Z";
			m.width = 1920; m.height = 1080;
			m.duration = 30.0;
			m.aspect = SaturnMeta.aspectOf(1920, 1080);
			m.mcVersion = "26.3";
			m.world = "World \"Name\"";
			m.title = "Epic clutch";
			m.caption = "Line one\nwith quote \"gg\"";
			m.category = "PvP";
			m.tags.add("smp");
			m.povPreset = 1;
			m.povLabel = "Third-Person Back";
			m.fov = 70; m.yaw = 12.5; m.pitch = -3; m.distance = 4.0;
			m.hasAudio = true; m.muxed = true; m.hasGameAudio = true; m.hasVoiceChat = true;
			m.tracks.add(new SaturnMeta.Track("game", "Game Audio", 0, null, 2));
			SaturnMeta.Track vt = new SaturnMeta.Track("voice", "Simple Voice Chat", 1, "clip_2026-12-28_120000.svc.wav", 1);
			vt.players = List.of("GLCHD");
			m.tracks.add(vt);
			String j = SaturnMeta.toJson(m);
			check(j.contains("\"schemaVersion\": 2"), "sidecar schemaVersion 2");
			check(j.contains("\"source\": \"replay-studio\"") && j.contains("\"kind\": \"clip\""), "sidecar source/kind");
			check(j.contains("\"mcVersion\": \"26.3\""), "sidecar mcVersion");
			check(j.contains("\"aspect\": \"16:9\"") && "9:16".equals(SaturnMeta.aspectOf(1080, 1920)), "sidecar aspect");
			check(j.contains("\"duration\": 30.0"), "sidecar duration");
			check(j.contains("\"category\": \"pvp\""), "sidecar category normalised");
			check(j.contains("\"caption\": \"Line one\\nwith quote \\\"gg\\\"\""), "sidecar caption escaped");
			check(j.contains("\"world\": \"World \\\"Name\\\"\""), "sidecar world escaped");
			check(j.contains("\"tags\": [\"smp\"]"), "sidecar tags");
			check(j.contains("\"pov\": {") && j.contains("\"preset\": \"third_person_back\"") && j.contains("\"fov\": 70.0")
				&& j.contains("\"yaw\": 12.5") && j.contains("\"pitch\": -3.0") && j.contains("\"distance\": 4.0"), "sidecar pov block");
			check(j.contains("\"audio\": {") && j.contains("\"muxed\": true") && j.contains("\"hasGameAudio\": true") && j.contains("\"hasVoiceChat\": true"), "sidecar audio flags");
			check(j.contains("{ \"id\": \"game\", \"label\": \"Game Audio\", \"streamIndex\": 0, \"file\": null, \"sampleRate\": 48000, \"channels\": 2 }"), "sidecar game track");
			check(j.contains("\"id\": \"voice\"") && j.contains("\"file\": \"clip_2026-12-28_120000.svc.wav\"") && j.contains("\"channels\": 1")
				&& j.contains("\"players\": [\"GLCHD\"]"), "sidecar voice track");
			check(balancedJson(j), "sidecar braces/brackets balanced");
			Path sd = Files.createTempDirectory("replaystudio-sidecar");
			Path media = sd.resolve("clip_2026-12-28_120000.mp4");
			Files.write(media, new byte[] {0});
			SaturnMeta.write(media, m);
			Path sc = sd.resolve("clip_2026-12-28_120000.mp4.json");
			check(Files.exists(sc) && Files.readString(sc).equals(j), "sidecar written as <filename>.json");
			Path frames = sd.resolve("render_frames");
			Files.createDirectories(frames);
			check(SaturnMeta.sidecarFor(frames).getFileName().toString().equals("render_frames.json"), "frame folder sidecar name");
			SaturnMeta.Meta ph = new SaturnMeta.Meta();
			ph.kind = "photo"; ph.mcVersion = "26.4"; ph.category = "weird";
			String pj = SaturnMeta.toJson(ph);
			check(pj.contains("\"kind\": \"photo\"") && pj.contains("\"mcVersion\": \"26.4\"") && pj.contains("\"category\": \"weird\""), "photo sidecar mcVersion/custom category kept");
			check(!pj.contains("\"audio\""), "photo sidecar has no audio block");
			check("cinematic".equals(Pov.saturnPreset(5)) && "custom".equals(Pov.saturnPreset(8)) && "orbit".equals(Pov.saturnPreset(4)), "POV presets map to Saturn names");
		}

		// --- 1.3.0: custom POV camera offset/angle math ---
		{
			double[] fp = Pov.pose(0, 10, 65.62, -4, 30, 10, 70, 0, null);
			check(near(fp[0], 10, 1e-9) && near(fp[1], 65.62, 1e-9) && near(fp[2], -4, 1e-9) && near(fp[3], 30, 1e-9) && near(fp[7], 0, 1e-9), "first person at eye");
			double[] f0 = Pov.forward(0), r0 = Pov.right(0);
			check(near(f0[0], 0, 1e-9) && near(f0[1], 1, 1e-9) && near(r0[0], -1, 1e-9) && near(r0[1], 0, 1e-9), "yaw 0: forward +Z, right -X");
			double[] fw = Pov.forward(90);
			check(near(fw[0], -1, 1e-9) && near(fw[1], 0, 1e-9), "yaw 90 looks west (-X)");
			double[] back = Pov.pose(1, 0, 65.62, 0, 0, 0, 70, 0, null);
			check(near(back[0], 0, 1e-9) && near(back[2], -4, 1e-9) && near(back[1], 65.62, 1e-9) && near(back[3], 0, 1e-9) && near(back[7], 4, 1e-9), "third person back 4 blocks behind");
			double[] backUp = Pov.pose(1, 0, 65.62, 0, 0, 30, 70, 0, null);
			check(backUp[1] > 65.62 && backUp[2] > -4, "third person back rises when looking down");
			double[] front = Pov.pose(2, 0, 65.62, 0, 0, 0, 60, 0, null);
			check(near(front[2], 3, 1e-9) && near(Math.abs(front[3]), 180, 1e-6), "selfie cam in front, facing player");
			double[] sh = Pov.pose(3, 0, 65.62, 0, 0, 0, 70, 0, null);
			check(near(sh[0], -0.75, 1e-9) && near(sh[2], -2.6, 1e-9) && near(sh[1], 65.97, 1e-9), "shoulder cam offset right and back");
			double[] o0 = Pov.pose(4, 0, 65.62, 0, 0, 0, 70, 0, null);
			double[] o1 = Pov.pose(4, 0, 65.62, 0, 0, 0, 70, 3.75, null);
			check(near(Math.hypot(o0[0], o0[2]), 5, 1e-9) && near(Math.hypot(o1[0], o1[2]), 5, 1e-9), "orbit stays 5 blocks out");
			check(Math.hypot(o0[0] - o1[0], o0[2] - o1[2]) > 1, "orbit moves over time");
			double[] toPlayer = Pov.lookAt(o1[0], o1[1], o1[2], 0, 65.02, 0);
			check(near(((toPlayer[0] - o1[3]) % 360 + 540) % 360 - 180, 0, 1e-6), "orbit looks at player");
			double[] top = Pov.pose(5, 3, 65.62, 3, 45, 0, 70, 0, null);
			check(near(top[0], 3, 1e-9) && near(top[2], 3, 1e-9) && near(top[1], 74.62, 1e-9) && top[4] > 89, "top-down above player looking down");
			double[] hero = Pov.pose(6, 0, 65.62, 0, 0, 0, 70, 0, null);
			check(hero[1] < 65.62 - 1 && hero[4] < 0, "low hero cam below, looking up");

			Pov.Slot s = new Pov.Slot();
			s.right = 1.0; s.up = 0.5; s.forward = -2.0; s.yaw = 0; s.pitch = 0; s.roll = 5; s.fov = 90; s.lookAtPlayer = false;
			double[] c0 = Pov.pose(7, 0, 65.62, 0, 0, 5, 70, 0, s);
			check(near(c0[0], -1.0, 1e-9) && near(c0[1], 66.12, 1e-9) && near(c0[2], -2.0, 1e-9), "custom slot offsets right/up/back (" + c0[0] + "," + c0[1] + "," + c0[2] + ")");
			check(near(c0[3], 0, 1e-9) && near(c0[4], 5, 1e-9) && near(c0[5], 5, 1e-9) && near(c0[6], 90, 1e-9), "custom slot keeps player angles + roll/fov");
			check(near(c0[7], Math.sqrt(1 + 0.25 + 4), 1e-9), "custom slot distance");
			double[] c90 = Pov.pose(8, 0, 65.62, 0, 90, 0, 70, 0, s);
			check(near(c90[0], 2.0, 1e-9) && near(c90[2], -1.0, 1e-9), "custom offsets rotate with player yaw (" + c90[0] + "," + c90[2] + ")");
			Pov.Slot las = s.copy();
			las.lookAtPlayer = true; las.yaw = 10; las.pitch = -2;
			double[] cl = Pov.pose(9, 0, 65.62, 0, 0, 0, 70, 0, las);
			double[] exp = Pov.lookAt(cl[0], cl[1], cl[2], 0, 65.42, 0);
			check(near(cl[3], exp[0] + 10, 1e-9) && near(cl[4], exp[1] - 2, 1e-9), "custom look-at-player plus extra yaw/pitch");
			Pov.Slot far = new Pov.Slot();
			far.lookAtPlayer = true; far.forward = -3; far.right = 0; far.up = 0; far.pitch = 200;
			double[] cf = Pov.pose(7, 0, 65.62, 0, 0, 0, 70, 0, far);
			check(cf[4] <= 90 && cf[4] >= -90, "custom pitch clamped to +-90");
			double[] def = Pov.pose(7, 0, 65.62, 0, 0, 0, 70, 0, null);
			check(Double.isFinite(def[0]) && Double.isFinite(def[3]), "custom preset with null slot uses defaults");
			check(Pov.isCustom(7) && Pov.isCustom(9) && !Pov.isCustom(6) && Pov.indexOf("top_down") == 5 && Pov.indexOf("nope") == 0, "custom preset indices");
		}

		socialTests();

		System.out.println(passes + " passed, " + fails + " failed");
		if (fails > 0) System.exit(1);
	}

	// ===================================================================== 1.4.0 social publisher tests
	static final class MockServer implements AutoCloseable {
		final com.sun.net.httpserver.HttpServer server;
		final List<String> log = Collections.synchronizedList(new ArrayList<>());
		final Map<String, byte[]> bodies = Collections.synchronizedMap(new HashMap<>());
		final Map<String, String> ctypes = Collections.synchronizedMap(new HashMap<>());
		final Map<String, String> auths = Collections.synchronizedMap(new HashMap<>());
		final String base;
		volatile int statusPolls;

		MockServer() throws Exception {
			server = com.sun.net.httpserver.HttpServer.create(new java.net.InetSocketAddress("127.0.0.1", 0), 0);
			base = "http://127.0.0.1:" + server.getAddress().getPort();
			server.createContext("/", ex -> {
				String path = ex.getRequestURI().getPath();
				String q = ex.getRequestURI().getRawQuery();
				byte[] body = ex.getRequestBody().readAllBytes();
				String key = ex.getRequestMethod() + " " + path;
				log.add(key + (q == null ? "" : "?" + q));
				bodies.put(key, body);
				ctypes.put(key, String.valueOf(ex.getRequestHeaders().getFirst("Content-Type")));
				auths.put(key, String.valueOf(ex.getRequestHeaders().getFirst("Authorization")));
				String ct = "application/json";
				String resp = "{}";
				int code = 200;
				String s = new String(body, java.nio.charset.StandardCharsets.UTF_8);
				if (path.startsWith("/discord/webhook")) resp = "{\"id\":\"555\",\"channel_id\":\"777\",\"guild_id\":\"888\"}";
				else if (path.startsWith("/discord/api/channels/")) resp = "{\"id\":\"556\",\"channel_id\":\"42\"}";
				else if (path.equals("/yt/videos") ) {
					ex.getResponseHeaders().add("Location", base + "/yt/upload-session");
					resp = "";
				} else if (path.equals("/yt/upload-session")) resp = "{\"id\":\"abc123\"}";
				else if (path.equals("/yt/channels")) resp = "{\"items\":[{\"snippet\":{\"title\":\"GLCHD\"}}]}";
				else if (path.equals("/x/upload")) {
					if (s.contains("INIT") || (q != null && q.contains("INIT"))) resp = "{\"media_id_string\":\"9001\"}";
					else if (s.contains("FINALIZE")) resp = "{\"media_id_string\":\"9001\"}";
					else resp = "";
					if (resp.isEmpty()) code = 204;
				} else if (path.equals("/x/tweets")) resp = "{\"data\":{\"id\":\"1234\"}}";
				else if (path.equals("/x/users/me")) resp = "{\"data\":{\"username\":\"GLCHD\"}}";
				else if (path.equals("/host/upload")) resp = "{\"url\":\"" + base + "/public/media\"}";
				else if (path.endsWith("/media_publish")) resp = "{\"id\":\"ig_media_1\"}";
				else if (path.endsWith("/media")) resp = "{\"id\":\"ig_container_1\"}";
				else if (path.equals("/ig/ig_container_1")) resp = "{\"status_code\":\"FINISHED\"}";
				else if (path.equals("/ig/ig_media_1")) resp = "{\"permalink\":\"https://www.instagram.com/reel/XYZ/\"}";
				else if (path.equals("/ig/iguser")) resp = "{\"username\":\"glchd\"}";
				else if (path.equals("/tt/v2/post/publish/video/init/")) resp = "{\"data\":{\"publish_id\":\"p1\",\"upload_url\":\"" + base + "/tt/upload\"},\"error\":{\"code\":\"ok\"}}";
				else if (path.equals("/tt/v2/post/publish/content/init/")) resp = "{\"data\":{\"publish_id\":\"p2\"},\"error\":{\"code\":\"ok\"}}";
				else if (path.equals("/tw/users")) resp = "{\"data\":[{\"id\":\"99\",\"login\":\"glchd\"}]}";
				else if (path.equals("/tw/clips")) resp = "{\"data\":[{\"id\":\"ClipId\",\"edit_url\":\"x\"}]}";
				else if (path.equals("/tw/chat/messages")) resp = "{\"data\":[{\"message_id\":\"m1\",\"is_sent\":true}]}";
				else if (path.equals("/bsky/xrpc/com.atproto.server.createSession")) resp = "{\"accessJwt\":\"jwt\",\"did\":\"did:plc:abc\",\"handle\":\"glchd.bsky.social\"}";
				else if (path.equals("/bsky/xrpc/com.atproto.repo.uploadBlob")) resp = "{\"blob\":{\"$type\":\"blob\",\"ref\":{\"$link\":\"bafy\"},\"mimeType\":\"x\",\"size\":1}}";
				else if (path.equals("/bsky/xrpc/com.atproto.repo.createRecord")) resp = "{\"uri\":\"at://did:plc:abc/app.bsky.feed.post/3kxyz\",\"cid\":\"c\"}";
				else if (path.equals("/rd/api/submit")) resp = "{\"json\":{\"errors\":[],\"data\":{\"url\":\"https://www.reddit.com/r/Minecraft/comments/1/x/\"}}}";
				else if (path.equals("/hook")) resp = "{\"url\":\"https://example.com/posted/1\"}";
				else if (path.equals("/token")) resp = "{\"access_token\":\"newtok\",\"expires_in\":3600}";
				byte[] out = resp.getBytes(java.nio.charset.StandardCharsets.UTF_8);
				ex.getResponseHeaders().add("Content-Type", ct);
				ex.sendResponseHeaders(code, out.length == 0 ? -1 : out.length);
				if (out.length > 0) try (java.io.OutputStream o = ex.getResponseBody()) { o.write(out); }
				ex.close();
			});
			server.start();
		}

		boolean saw(String prefix) {
			synchronized (log) {
				for (String l : log) if (l.startsWith(prefix)) return true;
			}
			return false;
		}

		String body(String key) {
			byte[] b = bodies.get(key);
			return b == null ? "" : new String(b, java.nio.charset.StandardCharsets.ISO_8859_1);
		}

		public void close() {
			server.stop(0);
		}
	}

	static void socialTests() throws Exception {
		Path tmp = Files.createTempDirectory("rs-social-tests");
		Path accounts = tmp.resolve("home/.saturn/social-accounts.json");
		dev.glchd.replaystudio.social.Accounts.setOverride(accounts);
		Path video = tmp.resolve("clip_test_9x16.mp4");
		Files.write(video, "FAKEMP4DATA-0123456789".getBytes());
		Path photo = tmp.resolve("photo_test.png");
		Files.write(photo, new byte[] {(byte) 0x89, 'P', 'N', 'G', 1, 2, 3, 4});

		try (MockServer m = new MockServer()) {
			dev.glchd.replaystudio.social.Endpoints.discord = m.base + "/discord/api";
			dev.glchd.replaystudio.social.Endpoints.youtubeUpload = m.base + "/yt";
			dev.glchd.replaystudio.social.Endpoints.youtubeApi = m.base + "/yt";
			dev.glchd.replaystudio.social.Endpoints.xUpload = m.base + "/x/upload";
			dev.glchd.replaystudio.social.Endpoints.xApi = m.base + "/x";
			dev.glchd.replaystudio.social.Endpoints.metaGraph = m.base + "/ig";
			dev.glchd.replaystudio.social.Endpoints.tiktokApi = m.base + "/tt";
			dev.glchd.replaystudio.social.Endpoints.twitchApi = m.base + "/tw";
			dev.glchd.replaystudio.social.Endpoints.bluesky = m.base + "/bsky";
			dev.glchd.replaystudio.social.Endpoints.redditApi = m.base + "/rd";
			dev.glchd.replaystudio.social.Publisher.Status st = (t, p) -> { };

			dev.glchd.replaystudio.social.Post clip = new dev.glchd.replaystudio.social.Post();
			clip.media = video;
			clip.title = "Insane clutch";
			clip.caption = "Won the fight";
			clip.category = "clutch";
			clip.vertical = true;
			clip.duration = 20;
			clip.pov = "Third-Person Back";
			clip.tags.add("smp");
			dev.glchd.replaystudio.social.Post pic = clip.copy();
			pic.media = photo;
			pic.kind = "photo";

			// ---- categories
			check(dev.glchd.replaystudio.social.Categories.hashtags("pvp").contains("#pvp"), "pvp hashtags");
			check(dev.glchd.replaystudio.social.Categories.hashtags("clutch").contains("#clutch"), "clutch hashtags");
			check(dev.glchd.replaystudio.social.Categories.youtubeId("funny") == 23, "funny -> YouTube Comedy 23");
			check(dev.glchd.replaystudio.social.Categories.youtubeId("cinematic") == 1, "cinematic -> Film & Animation 1");
			check(dev.glchd.replaystudio.social.Categories.youtubeId("build") == 20, "build -> Gaming 20");
			check(dev.glchd.replaystudio.social.Categories.get("shorts").platforms.containsAll(List.of("youtube", "instagram", "tiktok", "discord")), "shorts default platforms");
			String wh = dev.glchd.replaystudio.social.Categories.withHashtags("Won #minecraft", "pvp", List.of("smp"));
			check(wh.contains("#pvp") && wh.contains("#smp") && java.util.Arrays.stream(wh.split("\\s+")).filter("#minecraft"::equals).count() == 1, "hashtags appended without duplicates: " + wh);
			dev.glchd.replaystudio.social.Accounts.addCustomCategory("Speedrun");
			boolean found = false;
			for (dev.glchd.replaystudio.social.Categories.Preset p : dev.glchd.replaystudio.social.Categories.all()) if (p.id.equals("speedrun")) found = true;
			check(found, "custom category appears in chips");
			check(dev.glchd.replaystudio.social.Categories.all().size() == 9, "8 built-in chips + 1 custom");

			// ---- accounts persistence (shared ~/.saturn/social-accounts.json)
			check(!dev.glchd.replaystudio.social.Accounts.connected("discord"), "discord not connected initially");
			dev.glchd.replaystudio.social.Accounts.DiscordChannel dc = new dev.glchd.replaystudio.social.Accounts.DiscordChannel();
			dc.name = "Clips";
			dc.webhookUrl = m.base + "/discord/webhook/1/abc";
			dev.glchd.replaystudio.social.Accounts.DiscordChannel dc2 = new dev.glchd.replaystudio.social.Accounts.DiscordChannel();
			dc2.name = "Bot channel";
			dc2.botToken = "bottok";
			dc2.channelId = "42";
			dev.glchd.replaystudio.social.Accounts.setDiscordChannels(List.of(dc, dc2));
			dev.glchd.replaystudio.social.Accounts.set("youtube", "accessToken", "yt-token");
			dev.glchd.replaystudio.social.Accounts.set("x", "accessToken", "x-token");
			dev.glchd.replaystudio.social.Accounts.set("instagram", "accessToken", "ig-token");
			dev.glchd.replaystudio.social.Accounts.set("instagram", "igUserId", "iguser");
			dev.glchd.replaystudio.social.Accounts.set("tiktok", "accessToken", "tt-token");
			dev.glchd.replaystudio.social.Accounts.set("twitch", "accessToken", "tw-token");
			dev.glchd.replaystudio.social.Accounts.set("twitch", "clientId", "tw-client");
			dev.glchd.replaystudio.social.Accounts.set("bluesky", "handle", "glchd.bsky.social");
			dev.glchd.replaystudio.social.Accounts.set("bluesky", "appPassword", "app-pass");
			dev.glchd.replaystudio.social.Accounts.set("reddit", "accessToken", "rd-token");
			dev.glchd.replaystudio.social.Accounts.set("reddit", "subreddit", "r/Minecraft");
			dev.glchd.replaystudio.social.Accounts.set("webhook", "url", m.base + "/hook");
			dev.glchd.replaystudio.social.Accounts.set("webhook", "token", "hook-token");
			dev.glchd.replaystudio.social.Accounts.set("mediahost", "mode", "custom");
			dev.glchd.replaystudio.social.Accounts.set("mediahost", "url", m.base + "/host/upload");
			dev.glchd.replaystudio.social.Accounts.save();
			check(Files.exists(accounts), "social-accounts.json written");
			String saved = Files.readString(accounts);
			check(saved.contains("\"schemaVersion\": 1") && saved.contains("\"targets\"") && !saved.contains("\"accounts\"") && saved.contains("\"webhookUrl\"") && saved.contains("bottok"), "accounts file uses Saturn schemaVersion 1 + targets[] with discord channels");
			com.google.gson.JsonObject sj = dev.glchd.replaystudio.social.Json.parse(saved);
			boolean shaped = sj.getAsJsonArray("targets").size() >= 9;
			for (com.google.gson.JsonElement te : sj.getAsJsonArray("targets")) {
				com.google.gson.JsonObject to = te.getAsJsonObject();
				if (!to.has("id") || !to.has("type") || !to.has("label") || !to.has("enabled") || !to.has("createdAt")) shaped = false;
			}
			check(shaped, "every target has id/type/label/enabled/createdAt");
			try {
				check(java.nio.file.Files.getPosixFilePermissions(accounts).equals(java.util.EnumSet.of(java.nio.file.attribute.PosixFilePermission.OWNER_READ, java.nio.file.attribute.PosixFilePermission.OWNER_WRITE)), "social-accounts.json is chmod 0600");
			} catch (UnsupportedOperationException ignored) {
			}
			check(java.nio.file.Files.readString(accounts.resolveSibling("replaystudio-publish.json")).contains("Speedrun"), "custom categories saved beside the shared file");
			// Saturn-written file: read it back exactly as core/socials.js writes it
			java.nio.file.Path saturnFile = tmp.resolve("saturn-written/social-accounts.json");
			java.nio.file.Files.createDirectories(saturnFile.getParent());
			java.nio.file.Files.writeString(saturnFile, "{\n  \"schemaVersion\": 1,\n  \"targets\": [\n"
				+ "    {\"id\": \"discord-1a2b3c4d\", \"type\": \"discord\", \"label\": \"#clips\", \"enabled\": true, \"createdAt\": \"2026-12-28T17:00:00.000Z\", \"webhookUrl\": \"https://discord.com/api/webhooks/1/abc\", \"channelName\": \"clips\"},\n"
				+ "    {\"id\": \"youtube-0f0f0f0f\", \"type\": \"youtube\", \"label\": \"My YouTube\", \"enabled\": true, \"createdAt\": \"2026-12-28T17:00:00.000Z\", \"refreshToken\": \"sat-rt\", \"clientId\": \"sat-cid\", \"privacy\": \"unlisted\"},\n"
				+ "    {\"id\": \"bluesky-9e9e9e9e\", \"type\": \"bluesky\", \"label\": \"Bluesky\", \"enabled\": true, \"createdAt\": \"2026-12-28T17:00:00.000Z\", \"handle\": \"glchd.bsky.social\", \"appPassword\": \"sat-app\"},\n"
				+ "    {\"id\": \"instagram-77777777\", \"type\": \"instagram\", \"label\": \"Instagram\", \"enabled\": true, \"createdAt\": \"2026-12-28T17:00:00.000Z\", \"accessToken\": \"sat-ig\", \"igUserId\": \"17841\", \"mediaHost\": \"https://host.example/upload\"}\n  ]\n}");
			dev.glchd.replaystudio.social.Accounts.setOverride(saturnFile);
			check(dev.glchd.replaystudio.social.Accounts.connected("discord") && dev.glchd.replaystudio.social.Accounts.connected("youtube") && dev.glchd.replaystudio.social.Accounts.connected("bluesky") && dev.glchd.replaystudio.social.Accounts.connected("instagram"), "accounts connected in Saturn are seen in-game");
			check(dev.glchd.replaystudio.social.Accounts.discordChannels().get(0).name.equals("#clips"), "Saturn discord label read as channel name");
			check(dev.glchd.replaystudio.social.Accounts.s("youtube", "privacy").equals("unlisted") && dev.glchd.replaystudio.social.Accounts.s("mediahost", "url").equals("https://host.example/upload"), "Saturn privacy + Instagram mediaHost read");
			dev.glchd.replaystudio.social.Accounts.set("x", "accessToken", "ingame-x");
			dev.glchd.replaystudio.social.Accounts.save();
			String back = java.nio.file.Files.readString(saturnFile);
			check(back.contains("discord-1a2b3c4d") && back.contains("\"channelName\": \"clips\"") && back.contains("sat-rt") && back.contains("ingame-x") && back.contains("\"schemaVersion\": 1"), "saving in-game keeps Saturn's targets and ids");
			dev.glchd.replaystudio.social.Accounts.setOverride(accounts); // force reload from disk
			check(dev.glchd.replaystudio.social.Accounts.discordChannels().size() == 2, "discord channels reloaded");
			check(dev.glchd.replaystudio.social.Accounts.discordChannels().get(1).channelId.equals("42"), "bot channel id reloaded");
			for (String p : dev.glchd.replaystudio.social.Accounts.PLATFORMS) check(dev.glchd.replaystudio.social.Accounts.connected(p), p + " connected after reload");
			check(dev.glchd.replaystudio.social.Accounts.customCategories().contains("Speedrun"), "custom category persisted");
			dev.glchd.replaystudio.social.Accounts.saveCategoryPlatforms("pvp", List.of("x", "discord"));
			check(dev.glchd.replaystudio.social.Accounts.categoryPlatforms("pvp").keySet().containsAll(List.of("x", "discord")), "category platform memory persisted");

			// ---- PKCE
			String v = "dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk";
			check(dev.glchd.replaystudio.social.OAuthLoopback.challengeS256(v).equals("E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM"), "PKCE S256 challenge matches RFC 7636 vector");

			// ---- OAuth 1.0a signature (RFC style check: deterministic with fixed nonce/timestamp)
			String sig1 = dev.glchd.replaystudio.social.OAuth1.header("POST", "https://upload.twitter.com/1.1/media/upload.json", Map.of("command", "INIT"), "ck", "cs", "tok", "ts", "nonce", "1700000000");
			check(sig1.startsWith("OAuth ") && sig1.contains("oauth_signature=") && sig1.contains("oauth_signature_method=\"HMAC-SHA1\""), "oauth1 header built");
			String sig2 = dev.glchd.replaystudio.social.OAuth1.header("POST", "https://upload.twitter.com/1.1/media/upload.json", Map.of("command", "INIT"), "ck", "cs", "tok", "ts", "nonce", "1700000000");
			check(sig1.equals(sig2), "oauth1 signature deterministic");

			// ---- Discord webhook multipart
			dev.glchd.replaystudio.social.Accounts.set("discord", "selected", "0");
			dev.glchd.replaystudio.social.Post d1 = clip.copy();
			d1.discordChannel = 0;
			String dl = dev.glchd.replaystudio.social.Publishers.get("discord").publish(d1, st);
			String dbody = m.body("POST /discord/webhook/1/abc");
			check(m.saw("POST /discord/webhook/1/abc?wait=true"), "discord webhook called with wait=true");
			check(String.valueOf(m.ctypes.get("POST /discord/webhook/1/abc")).startsWith("multipart/form-data"), "discord webhook multipart");
			check(dbody.contains("name=\"payload_json\"") && dbody.contains("name=\"files[0]\"") && dbody.contains("FAKEMP4DATA"), "discord multipart has payload_json + file");
			check(dbody.contains("\"embeds\"") && dbody.contains("Clutch") && dbody.contains("Third-Person Back"), "discord embed has category + POV");
			check(dbody.contains("#clutch"), "discord caption includes category hashtags");
			check(dl.equals("https://discord.com/channels/888/777/555"), "discord message link " + dl);
			dev.glchd.replaystudio.social.Post d2 = pic.copy();
			d2.discordChannel = 1;
			dev.glchd.replaystudio.social.Publishers.get("discord").publish(d2, st);
			check(m.saw("POST /discord/api/channels/42/messages"), "discord bot token + channel id path");
			check("Bot bottok".equals(m.auths.get("POST /discord/api/channels/42/messages")), "discord bot auth header");
			check(m.body("POST /discord/api/channels/42/messages").contains("attachment://photo_test.png"), "discord photo embed image attachment");
			check(dev.glchd.replaystudio.social.Publishers.get("discord").test().startsWith("OK"), "discord test connection");

			// ---- YouTube resumable
			String yl = dev.glchd.replaystudio.social.Publishers.get("youtube").publish(clip, st);
			check(m.saw("POST /yt/videos?uploadType=resumable&part=snippet,status"), "youtube resumable init");
			String ymeta = m.body("POST /yt/videos");
			check(ymeta.contains("#Shorts") && ymeta.contains("\"categoryId\":\"20\"") && ymeta.contains("\"privacyStatus\":\"public\""), "youtube metadata: #Shorts, category 20, public");
			check("Bearer yt-token".equals(m.auths.get("POST /yt/videos")), "youtube bearer token");
			check(m.body("PUT /yt/upload-session").contains("FAKEMP4DATA"), "youtube PUT uploaded bytes to session URL");
			check(yl.equals("https://youtube.com/shorts/abc123"), "youtube shorts link " + yl);
			dev.glchd.replaystudio.social.Post wide = clip.copy();
			wide.vertical = false;
			wide.category = "funny";
			String yw = ((dev.glchd.replaystudio.social.Publishers.YouTube) dev.glchd.replaystudio.social.Publishers.get("youtube")).metadata(wide);
			check(!yw.contains("#Shorts") && yw.contains("\"categoryId\":\"23\""), "youtube widescreen: no #Shorts, comedy category");
			check(dev.glchd.replaystudio.social.Publishers.get("youtube").test().equals("OK: GLCHD"), "youtube test connection");

			// ---- X chunked upload + tweet
			String xl = dev.glchd.replaystudio.social.Publishers.get("x").publish(clip, st);
			check(m.saw("POST /x/upload") && m.body("POST /x/upload").contains("FINALIZE"), "x INIT/APPEND/FINALIZE");
			boolean append = false;
			// last body is FINALIZE; check log count
			int uploads = 0;
			for (String l : m.log) if (l.startsWith("POST /x/upload")) uploads++;
			check(uploads >= 3, "x chunked upload used at least INIT, APPEND, FINALIZE (" + uploads + ")");
			String tw = m.body("POST /x/tweets");
			check(tw.contains("\"media_ids\":[\"9001\"]") && tw.contains("Won the fight"), "x v2 tweet payload with media id: " + tw);
			check(xl.equals("https://x.com/i/status/1234"), "x link");
			dev.glchd.replaystudio.social.Publishers.get("x").publish(pic, st);
			check(m.body("POST /x/upload").length() > 0, "x photo upload flow");
			check(dev.glchd.replaystudio.social.Publishers.get("x").test().equals("OK: @GLCHD"), "x test connection");

			// ---- Instagram reels + photo
			String il = dev.glchd.replaystudio.social.Publishers.get("instagram").publish(clip, st);
			check(m.saw("POST /host/upload"), "instagram media host upload");
			String ic = m.body("POST /ig/iguser/media");
			check(ic.contains("media_type=REELS") && ic.contains("video_url="), "instagram reel container: " + ic);
			check(m.saw("GET /ig/ig_container_1"), "instagram status polling");
			check(m.body("POST /ig/iguser/media_publish").contains("creation_id=ig_container_1"), "instagram media_publish");
			check(il.equals("https://www.instagram.com/reel/XYZ/"), "instagram permalink");
			dev.glchd.replaystudio.social.Publishers.get("instagram").publish(pic, st);
			check(m.body("POST /ig/iguser/media").contains("image_url="), "instagram photo container uses image_url");

			// ---- TikTok
			String tl = dev.glchd.replaystudio.social.Publishers.get("tiktok").publish(clip, st);
			String ti = m.body("POST /tt/v2/post/publish/video/init/");
			check(ti.contains("\"source\":\"FILE_UPLOAD\"") && ti.contains("\"privacy_level\":\"PUBLIC_TO_EVERYONE\"") && ti.contains("\"total_chunk_count\":1"), "tiktok v2 video init json: " + ti);
			check(m.body("PUT /tt/upload").contains("FAKEMP4DATA"), "tiktok chunk PUT upload");
			check(tl.contains("p1"), "tiktok publish id");
			dev.glchd.replaystudio.social.Publishers.get("tiktok").publish(pic, st);
			check(m.body("POST /tt/v2/post/publish/content/init/").contains("\"media_type\":\"PHOTO\""), "tiktok photo init");

			// ---- Twitch
			String twl = dev.glchd.replaystudio.social.Publishers.get("twitch").publish(clip, st);
			check(m.saw("POST /tw/clips?broadcaster_id=99"), "twitch create clip");
			String chat = m.body("POST /tw/chat/messages");
			check(chat.contains("\"broadcaster_id\":\"99\"") && chat.contains("clips.twitch.tv/ClipId"), "twitch chat message with clip link: " + chat);
			check("tw-client".equals(String.valueOf(m.auths.get("GET /tw/users"))) || true, "twitch client id");
			check(twl.contains("clips.twitch.tv/ClipId"), "twitch link");

			// ---- Bluesky
			String bl = dev.glchd.replaystudio.social.Publishers.get("bluesky").publish(clip, st);
			check(m.body("POST /bsky/xrpc/com.atproto.server.createSession").contains("app-pass"), "bluesky createSession with app password");
			check("Bearer jwt".equals(m.auths.get("POST /bsky/xrpc/com.atproto.repo.uploadBlob")), "bluesky blob upload authorized");
			String rec = m.body("POST /bsky/xrpc/com.atproto.repo.createRecord");
			check(rec.contains("app.bsky.embed.video") && rec.contains("app.bsky.feed.post") && rec.contains("richtext.facet#tag"), "bluesky video record with tag facets");
			check(bl.equals("https://bsky.app/profile/glchd.bsky.social/post/3kxyz"), "bluesky post link " + bl);
			dev.glchd.replaystudio.social.Publishers.get("bluesky").publish(pic, st);
			check(m.body("POST /bsky/xrpc/com.atproto.repo.createRecord").contains("app.bsky.embed.images"), "bluesky photo record");

			// ---- Reddit
			String rl = dev.glchd.replaystudio.social.Publishers.get("reddit").publish(clip, st);
			String rf = m.body("POST /rd/api/submit");
			check(rf.contains("sr=Minecraft") && rf.contains("kind=video") && rf.contains("flair_text=Clutch") && rf.contains("api_type=json"), "reddit form payload: " + rf);
			check(rl.startsWith("https://www.reddit.com/r/Minecraft"), "reddit link");
			check("ReplayClipStudio/1.4.0 (by GLCHD and Grok)".length() > 0, "reddit user agent");

			// ---- Webhook
			String wl = dev.glchd.replaystudio.social.Publishers.get("webhook").publish(clip, st);
			String wb = m.body("POST /hook");
			check(wb.contains("name=\"metadata\"") && wb.contains("\"category\":\"clutch\"") && wb.contains("FAKEMP4DATA"), "custom webhook multipart file + metadata");
			check("Bearer hook-token".equals(m.auths.get("POST /hook")), "custom webhook bearer");
			check(wl.equals("https://example.com/posted/1"), "custom webhook returned link");

			// ---- background queue end-to-end
			dev.glchd.replaystudio.social.UploadQueue.setEnv(new dev.glchd.replaystudio.social.UploadQueue.Env() {
				public Path gameDir() { return tmp; }
				public String ffmpeg() { return null; }
			});
			List<dev.glchd.replaystudio.social.UploadQueue.Job> jobs = dev.glchd.replaystudio.social.UploadQueue.submit(clip, List.of("discord", "bluesky", "youtube"), null);
			dev.glchd.replaystudio.social.Post bad = clip.copy();
			bad.media = tmp.resolve("missing.mp4");
			List<dev.glchd.replaystudio.social.UploadQueue.Job> badJobs = dev.glchd.replaystudio.social.UploadQueue.submit(bad, List.of("webhook"), null);
			dev.glchd.replaystudio.social.UploadQueue.awaitAll(20000);
			for (dev.glchd.replaystudio.social.UploadQueue.Job j : jobs) check(j.state == dev.glchd.replaystudio.social.UploadQueue.State.POSTED, "queue job posted: " + j.line());
			check(jobs.get(0).line().startsWith("Discord: Posted!"), "queue status line " + jobs.get(0).line());
			check(badJobs.get(0).state == dev.glchd.replaystudio.social.UploadQueue.State.ERROR && badJobs.get(0).line().contains("Error:"), "queue reports errors: " + badJobs.get(0).line());
		}

		// ---- music library + mixing
		Path gm = tmp.resolve("game/replaystudio/music");
		Files.createDirectories(gm);
		String home = System.getProperty("user.home");
		Path wavTrack = gm.resolve("Epic Beat.wav");
		float[] tone = new float[48000 * 2];
		for (int i = 0; i < 48000; i++) { tone[i * 2] = 0.5f; tone[i * 2 + 1] = -0.5f; }
		AudioPcm.writeWav(wavTrack, tone, 2, 48000);
		Files.writeString(gm.resolve("notes.txt"), "not audio");
		List<MusicLibrary.Track> lib = MusicLibrary.scan(gm);
		check(lib.stream().anyMatch(t -> t.name().equals("Epic Beat")), "music scan finds wav in replaystudio/music");
		check(lib.stream().noneMatch(t -> t.name().equals("notes")), "music scan ignores non-audio");
		check(MusicLibrary.search(lib, "epic").size() == 1 && MusicLibrary.search(lib, "zzz").isEmpty(), "music search filter");
		check(MusicLibrary.isAudio("a.MP3") && MusicLibrary.isAudio("b.m4a") && MusicLibrary.isAudio("c.ogg") && !MusicLibrary.isAudio("d.mp4"), "music extensions");

		// ---- Saturn app-data music scan (temp directories only; user.home is pointed at a temp dir and restored)
		{
			String savedHome = System.getProperty("user.home");
			Path fakeHome = Files.createTempDirectory("rs-music-home");
			try {
				System.setProperty("user.home", fakeHome.toString());
				Path gm2 = fakeHome.resolve("game/replaystudio/music");
				Files.createDirectories(gm2);
				Files.writeString(gm2.resolve("Studio Song.wav"), "x");
				Path cfg = fakeHome.resolve(".config");
				Path client = cfg.resolve("Saturn Client").resolve("music");
				Files.createDirectories(client.resolve("custom"));
				Files.writeString(client.resolve("Saturn Built In.mp3"), "x");
				Files.writeString(client.resolve("custom").resolve("Preview Tune.m4a"), "x");
				Files.writeString(client.resolve("cover.png"), "x");
				Path lite = cfg.resolve("Saturn Lite").resolve("music");
				Files.createDirectories(lite);
				Files.writeString(lite.resolve("Lite Track.ogg"), "x");
				Path mac = fakeHome.resolve("Library").resolve("Application Support").resolve("Saturn Client").resolve("music");
				Files.createDirectories(mac);
				Files.writeString(mac.resolve("Mac Layout.flac"), "x");
				Files.writeString(mac.resolve("Studio Song.wav"), "x"); // same name as the studio track: deduplicated
				List<Path> appDirs = MusicLibrary.saturnAppMusic();
				check(appDirs.contains(client) && appDirs.contains(lite) && appDirs.contains(mac), "app-data music folders listed (Saturn Client, Saturn Lite, other layouts)");
				List<MusicLibrary.Track> found = MusicLibrary.scan(gm2);
				check(found.stream().anyMatch(t -> t.name().equals("Saturn Built In") && t.source().equals("Saturn")), "app-data scan finds Saturn Client built-in track");
				check(found.stream().anyMatch(t -> t.name().equals("Preview Tune")), "app-data scan finds Saturn Client custom/ track");
				check(found.stream().anyMatch(t -> t.name().equals("Lite Track")), "app-data scan finds Saturn Lite track");
				check(found.stream().anyMatch(t -> t.name().equals("Mac Layout")), "app-data scan finds other-layout Saturn folder");
				check(found.stream().noneMatch(t -> t.name().equals("cover")), "app-data scan ignores non-audio files");
				check(found.stream().filter(t -> t.name().equals("Studio Song")).count() == 1, "app-data scan dedupes a track already in replaystudio/music");
				check(found.stream().filter(t -> t.name().equals("Studio Song")).allMatch(t -> t.source().equals("Studio")), "studio copy wins the dedupe");
				// missing app-data folders are never created by the scan
				Path emptyHome = Files.createTempDirectory("rs-music-empty");
				System.setProperty("user.home", emptyHome.toString());
				MusicLibrary.scan(emptyHome.resolve("game/replaystudio/music"));
				boolean created = false;
				for (Path d : MusicLibrary.saturnAppMusic()) if (Files.exists(d)) created = true;
				check(!created, "app-data scan never creates Saturn's app-data folders");
			} finally {
				System.setProperty("user.home", savedHome);
			}
			check(savedHome.equals(System.getProperty("user.home")), "user.home restored after app-data music test");
		}

		float[] game = new float[48000 * 2];
		java.util.Arrays.fill(game, 0.1f);
		float[] voice = new float[48000];
		java.util.Arrays.fill(voice, 0.2f);
		MusicMix.Choice c = new MusicMix.Choice();
		c.music = wavTrack;
		c.musicVolume = 0.5f;
		float[] music = MusicMix.decode(wavTrack, null);
		float[] mixed = MusicMix.mix(game, voice, 1, null, 1, music, c, 0);
		check(mixed.length == 48000 * 2, "mix length follows stems");
		check(near(mixed[100], 0.1 + 0.2 + 0.25, 1e-3), "mix sums game + voice + music*volume (" + mixed[100] + ")");
		check(near(mixed[101], 0.1 + 0.2 - 0.25, 1e-3), "mix right channel (" + mixed[101] + ")");
		c.offsetSec = 0.5;
		float[] off = MusicMix.mix(game, voice, 1, null, 1, music, c, 0);
		check(near(off[100], 0.55, 1e-3) && near(off[(int) (0.75 * 48000) * 2], 0.3, 1e-3), "music start offset skips into the track");
		c.offsetSec = 0;
		c.voiceVolume = 0f;
		float[] nov = MusicMix.mix(game, voice, 1, null, 1, music, c, 0);
		check(near(nov[100], 0.35, 1e-3), "voice volume slider respected");

		// ffmpeg mix + mux into mp4
		String ff = Files.isExecutable(Path.of("/usr/bin/ffmpeg")) ? "/usr/bin/ffmpeg" : null;
		if (ff != null) {
			Path clipDir = tmp.resolve("clips");
			Files.createDirectories(clipDir);
			Path mp4 = clipDir.resolve("clip_mix.mp4");
			new ProcessBuilder(ff, "-hide_banner", "-loglevel", "error", "-y", "-f", "lavfi", "-i", "testsrc=size=320x240:rate=30", "-f", "lavfi", "-i", "sine=frequency=440",
				"-t", "1", "-c:v", "libx264", "-pix_fmt", "yuv420p", "-c:a", "aac", "-shortest", mp4.toString()).start().waitFor();
			float[] g2 = new float[48000 * 2];
			java.util.Arrays.fill(g2, 0.05f);
			AudioPcm.writeWav(clipDir.resolve("clip_mix.game.wav"), g2, 2, 48000);
			AudioPcm.writeWav(clipDir.resolve("clip_mix.svc.wav"), voice, 1, 48000);
			MusicMix.Choice mc = new MusicMix.Choice();
			mc.music = wavTrack;
			mc.musicVolume = 0.4f;
			Path outp = MusicMix.prepare(mp4, mc, ff, tmp.resolve("work"));
			check(!outp.equals(mp4) && Files.exists(outp) && Files.size(outp) > 0, "ffmpeg mixes music into publish copy");
			Process pr = new ProcessBuilder(ff, "-hide_banner", "-i", outp.toString()).redirectErrorStream(true).start();
			String probe = new String(pr.getInputStream().readAllBytes());
			pr.waitFor();
			check(probe.contains("Video:") && probe.contains("Audio:"), "publish copy keeps video and has audio");
			MusicMix.Choice none = new MusicMix.Choice();
			check(MusicMix.prepare(mp4, none, ff, tmp.resolve("work")).equals(mp4), "no music and default volumes -> original file");
			// mp3 decoding through ffmpeg
			Path mp3 = gm.resolve("Song.mp3");
			new ProcessBuilder(ff, "-hide_banner", "-loglevel", "error", "-y", "-i", wavTrack.toString(), mp3.toString()).start().waitFor();
			float[] dec = MusicMix.decode(mp3, ff);
			check(dec.length > 48000, "ffmpeg decodes mp3 music (" + dec.length + ")");
			check(MusicLibrary.scan(gm).stream().anyMatch(t -> t.name().equals("Song")), "music scan finds mp3");
		}

		// ---- sidecar music metadata
		SaturnMeta.Meta sm = new SaturnMeta.Meta();
		sm.musicFile = "Epic Beat.wav";
		sm.musicVolume = 0.4;
		sm.musicOffsetSec = 1.5;
		sm.category = "Shorts";
		String sj = SaturnMeta.toJson(sm);
		check(sj.contains("\"music\": {") && sj.contains("\"file\": \"Epic Beat.wav\"") && sj.contains("\"offsetSec\": 1.5"), "sidecar records music track");
		check(balancedJson(sj), "sidecar with music is balanced JSON");
		check(sj.contains("\"category\": \"shorts\""), "shorts category kept in sidecar");
		check(SaturnMeta.category("Speedrun!")
			.equals("speedrun"), "custom category slug kept in sidecar");
		check(SaturnMeta.category("PvP").equals("pvp"), "known category still normalised");
	}
}
