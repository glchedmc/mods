package dev.glchd.replaystudio.core;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Everything edited for one replay (saved next to it as .rsr.json). Times are replay ticks. */
public final class Project {
	public static final String[] LIMBS = {"Head", "Body", "Right arm", "Left arm", "Right leg", "Left leg"};

	public int version = 1;
	public double in = 0, out = -1;
	public Channel camera = new Channel(6, new boolean[] {false, false, false, true, true, false});
	public Channel speed = new Channel(1, null);
	public Channel time = new Channel(1, null);
	public Channel weather = new Channel(2, null);
	public Map<String, EntityTrack> tracks = new LinkedHashMap<>();
	public List<Marker> markers = new ArrayList<>();

	public boolean hideLive = true;
	public boolean recordedTime = true;
	public boolean recordedWeather = true;
	public boolean verticalGuide = false;

	public int renderFps = 30;
	public int renderFormat = 0; // 0 mp4 (ffmpeg), 1 png frames
	public int renderPreset = 2; // 0 Window, 1 720p, 2 1080p, 3 Shorts 9:16, 4 4K
	public boolean loop = true;
	public boolean showPath3d = true;
	public boolean renderHalf = false;
	public boolean renderVertical = false;

	public boolean chroma = false;
	public int chromaChoice = 0; // 0 green, 1 blue, 2 custom
	public int chromaCustom = 0xFF00FF00;
	public boolean chromaHideTerrain = false;

	public ShortsEdit shorts = new ShortsEdit();

	public static final class Marker {
		public double t;
		public String label = "";

		public Marker() {
		}

		public Marker(double t, String label) {
			this.t = t;
			this.label = label;
		}
	}

	/** Keyframed overrides for one recorded entity: position/rotation and humanoid limb poses (degrees). */
	public static final class EntityTrack {
		public String name = "";
		public String type = "";
		public Channel pos = new Channel(7, new boolean[] {false, false, false, true, true, true, true}); // x y z yaw pitch head body
		public Channel pose = new Channel(18, null);
		public boolean[] limbs = new boolean[6];

		public void normalize() {
			if (pos == null) pos = new Channel(7, new boolean[] {false, false, false, true, true, true, true});
			if (pose == null) pose = new Channel(18, null);
			if (limbs == null || limbs.length != 6) limbs = new boolean[6];
			Project.fix(pos, 7);
			Project.fix(pose, 18);
		}
	}

	static void fix(Channel c, int dims) {
		if (c.keys == null) c.keys = new ArrayList<>();
		c.dims = dims;
		c.keys.removeIf(k -> k == null || k.v == null || k.v.length != dims);
		for (Channel.Key k : c.keys) {
			if (k.ease == null) k.ease = Ease.SMOOTH;
		}
		c.sort();
	}

	public void normalize(int ticks) {
		if (camera == null) camera = new Channel(6, null);
		camera.angular = new boolean[] {false, false, false, true, true, false};
		if (speed == null) speed = new Channel(1, null);
		if (time == null) time = new Channel(1, null);
		if (weather == null) weather = new Channel(2, null);
		fix(camera, 6);
		fix(speed, 1);
		fix(time, 1);
		fix(weather, 2);
		if (tracks == null) tracks = new LinkedHashMap<>();
		for (EntityTrack t : tracks.values()) {
			t.normalize();
		}
		if (markers == null) markers = new ArrayList<>();
		double max = Math.max(1, ticks - 1);
		if (out < 0 || out > max) out = max;
		in = Math.max(0, Math.min(in, out - 1));
		renderFps = renderFps == 24 || renderFps == 60 ? renderFps : 30;
		renderPreset = Math.max(0, Math.min(RenderPreset.values().length - 1, renderPreset));
		if (shorts == null) shorts = new ShortsEdit();
		shorts.normalize();
	}

	public int chromaColor() {
		return switch (chromaChoice) {
			case 1 -> 0xFF0047BB;
			case 2 -> chromaCustom | 0xFF000000;
			default -> 0xFF00B140;
		};
	}

	public double speedAt(double t) {
		return speed.isEmpty() ? 1.0 : Math.max(0.05, Math.min(8.0, speed.sample(t)[0]));
	}

	/** Advances replay time by dt real seconds through the speed track (20 ticks per second at speed 1). */
	public double advance(double t, double dt) {
		return t + dt * 20.0 * speedAt(t);
	}

	/** Replay times of every output frame between in and out (time remapping included). */
	public double[] frameTimes(int fps, int limit) {
		if (shorts != null && (shorts.enabled || !shorts.cuts.isEmpty() || Math.abs(shorts.speedPreset - 1.0) > 1e-6)) {
			return shorts.frameTimes(in, out, fps, speed, limit);
		}
		List<Double> l = new ArrayList<>();
		double t = in;
		while (t <= out + 1e-9 && l.size() < limit) {
			l.add(t);
			t += 20.0 / fps * speedAt(t);
		}
		double[] a = new double[l.size()];
		for (int i = 0; i < a.length; i++) {
			a[i] = l.get(i);
		}
		return a;
	}
}
