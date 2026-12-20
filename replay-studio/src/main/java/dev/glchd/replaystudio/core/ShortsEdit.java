package dev.glchd.replaystudio.core;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Built-in 9:16 Shorts Editor state & pure-Java math: timeline cuts, speed presets, text captions,
 * zoom/pan crop keyframes, and Mouse-Follow / Cursor-Snap tracking.
 */
public final class ShortsEdit {
	public static final double[] SPEED_PRESETS = {0.5, 1.0, 1.5, 2.0};
	public static final int POS_TOP = 0, POS_CENTER = 1, POS_BOTTOM = 2;

	public boolean enabled = false;
	public boolean safeZones = true;
	public double speedPreset = 1.0;

	// Timeline cuts (ticks to skip during playback & export)
	public List<Cut> cuts = new ArrayList<>();

	// Text captions / titles
	public List<Caption> captions = new ArrayList<>();

	// Zoom & pan keyframes: dims = 3 -> {cx (0..1), cy (0..1), zoom (1..4)}
	public Channel crop = new Channel(3, null);

	// Mouse-follow / cursor-snap settings
	public boolean followCursor = false;
	public double followSmoothing = 0.25; // 0 = instant snap, 1 = very smooth
	public double followZoom = 1.6;       // 1.0 .. 3.5
	public boolean edgeClamp = true;

	// Live preview focus (used when no crop keyframes exist yet)
	public double focusX = 0.5;
	public double focusY = 0.5;
	public double focusZoom = 1.0;

	public static final class Cut {
		public double start;
		public double end;

		public Cut() {
		}

		public Cut(double start, double end) {
			this.start = Math.min(start, end);
			this.end = Math.max(start, end);
		}

		public boolean contains(double t) {
			return t >= start && t < end;
		}
	}

	public static final class Caption {
		public String text = "";
		public double start;
		public double end;
		public int position = POS_BOTTOM; // 0 top, 1 center, 2 bottom
		public int color = 0xFFFFFFFF;
		public float scale = 1.0f;

		public Caption() {
		}

		public Caption(String text, double start, double end, int position, int color) {
			this.text = text == null ? "" : text;
			this.start = Math.min(start, end);
			this.end = Math.max(start, end);
			this.position = Math.max(0, Math.min(2, position));
			this.color = color | 0xFF000000;
		}

		public boolean activeAt(double t) {
			return text != null && !text.isBlank() && t >= start && t <= end;
		}
	}

	public void normalize() {
		if (cuts == null) cuts = new ArrayList<>();
		cuts.removeIf(c -> c == null || c.end <= c.start + 0.5);
		cuts.sort(Comparator.comparingDouble(c -> c.start));
		if (captions == null) captions = new ArrayList<>();
		captions.removeIf(c -> c == null || c.end <= c.start);
		captions.sort(Comparator.comparingDouble(c -> c.start));
		if (crop == null) crop = new Channel(3, null);
		Project.fix(crop, 3);
		speedPreset = clamp(speedPreset, 0.25, 4.0);
		followSmoothing = clamp(followSmoothing, 0.0, 1.0);
		followZoom = clamp(followZoom, 1.0, 3.5);
		focusX = clamp(focusX, 0.0, 1.0);
		focusY = clamp(focusY, 0.0, 1.0);
		focusZoom = clamp(focusZoom, 1.0, 4.0);
	}

	public static double clamp(double v, double lo, double hi) {
		return Math.max(lo, Math.min(hi, v));
	}

	public boolean isCut(double t) {
		if (cuts == null) return false;
		for (Cut c : cuts) {
			if (c.contains(t)) return true;
		}
		return false;
	}

	/** If t falls inside a cut, jumps to the end of the cut; otherwise returns t. */
	public double skipCuts(double t) {
		if (cuts == null || cuts.isEmpty()) return t;
		boolean moved = true;
		while (moved) {
			moved = false;
			for (Cut c : cuts) {
				if (c.contains(t)) {
					t = c.end;
					moved = true;
				}
			}
		}
		return t;
	}

	public void addCut(double start, double end) {
		double a = Math.min(start, end), b = Math.max(start, end);
		if (b - a < 1.0) return;
		cuts.add(new Cut(a, b));
		cuts.sort(Comparator.comparingDouble(c -> c.start));
		// Merge overlapping cuts
		List<Cut> merged = new ArrayList<>();
		for (Cut c : cuts) {
			if (!merged.isEmpty() && c.start <= merged.get(merged.size() - 1).end) {
				merged.get(merged.size() - 1).end = Math.max(merged.get(merged.size() - 1).end, c.end);
			} else {
				merged.add(c);
			}
		}
		cuts = merged;
	}

	public void addCaption(String text, double start, double end, int position, int color) {
		if (text == null || text.isBlank()) return;
		captions.add(new Caption(text.trim(), start, Math.max(start + 1.0, end), position, color));
		captions.sort(Comparator.comparingDouble(c -> c.start));
	}

	public List<Caption> activeCaptions(double t) {
		List<Caption> out = new ArrayList<>();
		if (captions == null) return out;
		for (Caption c : captions) {
			if (c.activeAt(t)) out.add(c);
		}
		return out;
	}

	/** Snaps focus to normalized mouse coordinates (0..1, 0..1) and optionally drops a crop keyframe. */
	public void snapToMouse(double t, double normX, double normY, boolean dropKeyframe) {
		focusX = clamp(normX, 0.0, 1.0);
		focusY = clamp(normY, 0.0, 1.0);
		double z = followCursor ? Math.max(focusZoom, followZoom) : focusZoom;
		focusZoom = clamp(z, 1.0, 4.0);
		if (dropKeyframe) {
			crop.put(t, new double[] {focusX, focusY, focusZoom}, Ease.SMOOTH);
		}
	}

	/**
	 * Computes smoothed {cx, cy, zoom} at tick t.
	 * If followCursor is enabled and cursorXY != null, smoothly tracks cursorXY with followSmoothing & followZoom.
	 * Otherwise samples crop keyframes (or falls back to focusX/focusY/focusZoom).
	 * prevState is an optional 3-element array {cx, cy, zoom} mutated in place for temporal smoothing.
	 */
	public double[] sampleCrop(double t, double[] cursorXY, double[] prevState) {
		double tx, ty, tz;
		if (followCursor && cursorXY != null && cursorXY.length >= 2) {
			tx = clamp(cursorXY[0], 0.0, 1.0);
			ty = clamp(cursorXY[1], 0.0, 1.0);
			tz = clamp(followZoom, 1.0, 4.0);
		} else if (!crop.isEmpty()) {
			double[] s = crop.sample(t);
			tx = clamp(s[0], 0.0, 1.0);
			ty = clamp(s[1], 0.0, 1.0);
			tz = clamp(s[2], 1.0, 4.0);
		} else {
			tx = clamp(focusX, 0.0, 1.0);
			ty = clamp(focusY, 0.0, 1.0);
			tz = clamp(focusZoom, 1.0, 4.0);
		}
		if (prevState != null && prevState.length >= 3 && followCursor) {
			double alpha = 1.0 - 0.88 * clamp(followSmoothing, 0.0, 1.0);
			if (Double.isNaN(prevState[0])) {
				prevState[0] = tx;
				prevState[1] = ty;
				prevState[2] = tz;
			} else {
				prevState[0] += (tx - prevState[0]) * alpha;
				prevState[1] += (ty - prevState[1]) * alpha;
				prevState[2] += (tz - prevState[2]) * alpha;
			}
			return new double[] {prevState[0], prevState[1], prevState[2]};
		}
		return new double[] {tx, ty, tz};
	}

	/**
	 * Computes an even-sized 9:16 crop rectangle {x, y, w, h} inside a srcW x srcH frame,
	 * centered on normalized (cx, cy) with zoom >= 1.0. Clamps cleanly to frame bounds when edgeClamp is true.
	 */
	public static int[] cropRect(int srcW, int srcH, double cx, double cy, double zoom, boolean edgeClamp) {
		int[] base = Pixels.vertical(srcW, srcH);
		double z = clamp(zoom, 1.0, 4.0);
		int cw = Math.max(18, ((int) Math.round(base[2] / z)) & ~1);
		int ch = Math.max(32, ((int) Math.round(base[3] / z)) & ~1);
		if (cw > srcW) cw = srcW & ~1;
		if (ch > srcH) ch = srcH & ~1;
		int x = (int) Math.round(clamp(cx, 0.0, 1.0) * srcW - cw / 2.0);
		int y = (int) Math.round(clamp(cy, 0.0, 1.0) * srcH - ch / 2.0);
		if (edgeClamp) {
			x = Math.max(0, Math.min(srcW - cw, x));
			y = Math.max(0, Math.min(srcH - ch, y));
		} else {
			x = Math.max(0, Math.min(srcW - cw, x));
			y = Math.max(0, Math.min(srcH - ch, y));
		}
		return new int[] {x, y, cw, ch};
	}

	/** Generates output frame replay times between in..out applying speedPreset, speed channel, and skipping cuts. */
	public double[] frameTimes(double in, double out, int fps, Channel speedCh, int limit) {
		List<Double> l = new ArrayList<>();
		double t = skipCuts(in);
		double preset = clamp(speedPreset, 0.25, 4.0);
		while (t <= out + 1e-9 && l.size() < limit) {
			if (!isCut(t)) {
				l.add(t);
			}
			double chSpeed = (speedCh == null || speedCh.isEmpty()) ? 1.0 : clamp(speedCh.sample(t)[0], 0.05, 8.0);
			t += (20.0 / fps) * chSpeed * preset;
			t = skipCuts(t);
		}
		double[] a = new double[l.size()];
		for (int i = 0; i < a.length; i++) {
			a[i] = l.get(i);
		}
		return a;
	}
}
