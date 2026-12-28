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
			check(pj.contains("\"kind\": \"photo\"") && pj.contains("\"mcVersion\": \"26.4\"") && pj.contains("\"category\": \"other\""), "photo sidecar mcVersion/category fallback");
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

		System.out.println(passes + " passed, " + fails + " failed");
		if (fails > 0) System.exit(1);
	}
}
