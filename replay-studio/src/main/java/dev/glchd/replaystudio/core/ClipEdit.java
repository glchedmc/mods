package dev.glchd.replaystudio.core;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Pure-Java model + ffmpeg filtergraph builder for editing a saved clip/video (MP4): trim in/out, playback speed,
 * 9:16 Shorts crop with pan/zoom and follow-cursor crop keyframes, text captions, and export.
 */
public final class ClipEdit {
	public static final double[] SPEEDS = {0.25, 0.5, 0.75, 1.0, 1.5, 2.0, 3.0, 4.0};
	public static final int[] COLORS = {0xFFFFFF, 0xFFE04A, 0x5CE1E6, 0xFF5E5E, 0x6BFF7B, 0xD580FF};
	public static final String[] COLOR_NAMES = {"White", "Yellow", "Cyan", "Red", "Green", "Purple"};

	public double duration = 10;
	public double in = 0;
	public double out = -1;
	public double speed = 1.0;
	public boolean vertical = false;
	public double cropX = 0.5;
	public double cropY = 0.5;
	public double zoom = 1.0;
	public boolean followCursor = false;
	public int preset = 0; // 0 source size, 1 720p, 2 1080p, 3 1080x1920 shorts
	public List<Caption> captions = new ArrayList<>();
	/** Follow-cursor crop keyframes: {t seconds, cx, cy, zoom, click} from the recorded cursor track. */
	public transient List<double[]> cursorTrack = new ArrayList<>();

	public static final class Caption {
		public String text = "";
		public double start;
		public double end;
		public int position = 2; // 0 top, 1 middle, 2 bottom
		public int color = 0;

		public Caption() {
		}

		public Caption(String text, double start, double end, int position, int color) {
			this.text = text;
			this.start = start;
			this.end = end;
			this.position = position;
			this.color = color;
		}

		public boolean activeAt(double t) {
			return t >= start && t <= end;
		}
	}

	public void normalize() {
		if (duration <= 0 || Double.isNaN(duration)) duration = 10;
		if (out < 0 || out > duration) out = duration;
		in = clamp(in, 0, Math.max(0, out - 0.05));
		if (out - in < 0.05) out = Math.min(duration, in + 0.05);
		speed = clamp(speed, 0.25, 4.0);
		cropX = clamp(cropX, 0, 1);
		cropY = clamp(cropY, 0, 1);
		zoom = clamp(zoom, 1, 4);
		preset = Math.max(0, Math.min(3, preset));
		if (captions == null) captions = new ArrayList<>();
		captions.removeIf(c -> c == null);
		for (Caption c : captions) {
			if (c.text == null) c.text = "";
			c.start = clamp(c.start, 0, duration);
			c.end = clamp(Math.max(c.end, c.start + 0.1), 0, duration);
			c.position = Math.max(0, Math.min(2, c.position));
			c.color = Math.max(0, Math.min(COLORS.length - 1, c.color));
		}
		captions.sort(Comparator.comparingDouble(c -> c.start));
		if (cursorTrack == null) cursorTrack = new ArrayList<>();
	}

	public static double clamp(double v, double lo, double hi) {
		return Math.max(lo, Math.min(hi, v));
	}

	public double trimmedLength() {
		return Math.max(0, out - in);
	}

	public double outputLength() {
		return trimmedLength() / speed;
	}

	/** Output time (after trim + speed) for a source time. */
	public double toOutputTime(double t) {
		return (t - in) / speed;
	}

	/** 9:16 crop rectangle {x, y, w, h} (even sizes) inside srcW x srcH. */
	public static int[] cropRect(int srcW, int srcH, double cx, double cy, double zoom) {
		int[] base = Pixels.vertical(srcW, srcH);
		double z = clamp(zoom, 1, 4);
		int cw = Math.max(18, ((int) Math.round(base[2] / z)) & ~1);
		int ch = Math.max(32, ((int) Math.round(base[3] / z)) & ~1);
		cw = Math.min(cw, srcW & ~1);
		ch = Math.min(ch, srcH & ~1);
		int x = (int) Math.round(clamp(cx, 0, 1) * srcW - cw / 2.0);
		int y = (int) Math.round(clamp(cy, 0, 1) * srcH - ch / 2.0);
		x = Math.max(0, Math.min(srcW - cw, x));
		y = Math.max(0, Math.min(srcH - ch, y));
		return new int[] {x, y, cw, ch};
	}

	/** Smoothed follow-cursor focus {cx, cy, zoom} at source time t (falls back to the static crop). */
	public double[] focusAt(double t) {
		if (!followCursor || cursorTrack == null || cursorTrack.isEmpty()) {
			return new double[] {cropX, cropY, zoom};
		}
		double sx = 0, sy = 0, n = 0;
		// smooth over +-0.25 s
		for (double[] k : cursorTrack) {
			if (Math.abs(k[0] - t) <= 0.25) {
				sx += k[1];
				sy += k[2];
				n++;
			}
		}
		if (n == 0) {
			double[] best = cursorTrack.get(0);
			for (double[] k : cursorTrack) {
				if (Math.abs(k[0] - t) < Math.abs(best[0] - t)) best = k;
			}
			return new double[] {best[1], best[2], Math.max(zoom, 1.6)};
		}
		return new double[] {sx / n, sy / n, Math.max(zoom, 1.6)};
	}

	private static String f(double v) {
		return String.format(Locale.ROOT, "%.4f", v);
	}

	private static String esc(String s) {
		StringBuilder b = new StringBuilder();
		for (char c : s.toCharArray()) {
			if (c == '\\' || c == '\'' || c == ':' || c == '%' || c == ',') b.append('\\');
			if (c == '\n' || c == '\r') continue;
			b.append(c);
		}
		return b.toString();
	}

	public static String findFont() {
		String[] c = {"/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf", "/usr/share/fonts/truetype/liberation/LiberationSans-Bold.ttf",
			"/System/Library/Fonts/Supplemental/Arial Bold.ttf", "/Library/Fonts/Arial Bold.ttf", "C:\\Windows\\Fonts\\arialbd.ttf",
			"/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf"};
		for (String p : c) {
			if (java.nio.file.Files.isRegularFile(java.nio.file.Path.of(p))) return p;
		}
		return null;
	}

	/**
	 * Builds the ffmpeg -vf filtergraph for this edit. srcW/srcH = source size; font may be null (captions skipped).
	 * Order: trim -> reset timestamps -> speed -> 9:16 crop -> scale preset -> captions (timed in output time).
	 */
	public String filterGraph(int srcW, int srcH, String font) {
		List<String> fl = new ArrayList<>();
		fl.add("trim=start=" + f(in) + ":end=" + f(out));
		fl.add("setpts=PTS-STARTPTS");
		if (Math.abs(speed - 1.0) > 1e-6) {
			fl.add("setpts=PTS/" + f(speed));
		}
		boolean vert = vertical || preset == 3;
		if (vert) {
			if (followCursor && cursorTrack != null && !cursorTrack.isEmpty()) {
				// piecewise: one crop per ~0.5 s segment via sendcmd is complex; use averaged segments with enable
				double seg = 0.5;
				double[] first = focusAt(in);
				int[] r0 = cropRect(srcW, srcH, first[0], first[1], first[2]);
				// Use time-varying expressions sampled from the track by nearest segment (nested if on t, output time).
				StringBuilder xe = new StringBuilder(), ye = new StringBuilder();
				List<double[]> segs = new ArrayList<>();
				for (double t = in; t < out; t += seg) {
					double[] fc = focusAt(Math.min(out, t + seg / 2));
					int[] r = cropRect(srcW, srcH, fc[0], fc[1], fc[2]);
					segs.add(new double[] {toOutputTime(t), toOutputTime(Math.min(out, t + seg)), r[0], r[1]});
				}
				xe.append(r0[0]);
				ye.append(r0[1]);
				for (int i = segs.size() - 1; i >= 0; i--) {
					double[] s = segs.get(i);
					xe.insert(0, "if(gte(t," + f(s[0]) + "),").append(",").append((int) s[2]).append(")");
					ye.insert(0, "if(gte(t," + f(s[0]) + "),").append(",").append((int) s[3]).append(")");
				}
				// crop size from first segment focus zoom (constant size keeps encoder happy)
				fl.add("crop=" + r0[2] + ":" + r0[3] + ":'" + xe + "':'" + ye + "'");
			} else {
				int[] r = cropRect(srcW, srcH, cropX, cropY, zoom);
				fl.add("crop=" + r[2] + ":" + r[3] + ":" + r[0] + ":" + r[1]);
			}
		}
		if (preset == 1) {
			fl.add(vert ? "scale=720:1280" : "scale=-2:720");
		} else if (preset == 2) {
			fl.add(vert ? "scale=1080:1920" : "scale=-2:1080");
		} else if (preset == 3) {
			fl.add("scale=1080:1920");
		} else {
			fl.add("scale=trunc(iw/2)*2:trunc(ih/2)*2");
		}
		if (font != null) {
			for (Caption c : captions) {
				if (c.text.isBlank()) continue;
				double a = Math.max(0, toOutputTime(Math.max(c.start, in)));
				double b = toOutputTime(Math.min(c.end, out));
				if (b <= a) continue;
				String y = switch (c.position) {
					case 0 -> "h*0.12";
					case 1 -> "(h-text_h)/2";
					default -> "h*0.76-text_h";
				};
				fl.add("drawtext=fontfile='" + font.replace(":", "\\:") + "':text='" + esc(c.text) + "':fontsize=h/18:fontcolor=0x"
					+ String.format("%06X", COLORS[c.color]) + ":expansion=none:borderw=3:bordercolor=black@0.8:x=(w-text_w)/2:y=" + y
					+ ":enable='between(t," + f(a) + "," + f(b) + ")'");
			}
		}
		
		return String.join(",", fl);
	}
}
