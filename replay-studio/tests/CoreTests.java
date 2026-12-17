import dev.glchd.replaystudio.core.*;
import java.io.*;
import java.util.*;

/** Pure-Java checks for the spline/easing, the clip ring buffer and the replay format. Run with tests/run.sh. */
public class CoreTests {
	static int fails, passes;

	static void check(boolean ok, String what) {
		if (ok) passes++; else { fails++; System.out.println("FAIL: " + what); }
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
		System.out.println(passes + " passed, " + fails + " failed");
		if (fails > 0) System.exit(1);
	}
}
