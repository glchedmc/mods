package dev.glchd.skinchanger;

import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Deque;
import java.util.HashSet;
import java.util.Set;

/** The skin being edited plus every paint operation, undo/redo and mirroring. Pure data: no rendering here. */
public final class Editor {
	public enum Tool {PENCIL, ERASER, FILL, PICKER}

	public int[] px;
	public final int[] original;
	public boolean slim;
	public Model model;
	public Tool tool = Tool.PENCIL;
	public int layer = Model.BASE;
	public boolean mirror;
	public boolean fillWholeFace;
	public final boolean[] parts = {true, true, true, true, true, true};
	/** bumped on every change (the 3D view re-renders when it changes) */
	public int version;
	public String lastNote = "";
	private final Deque<int[]> undo = new ArrayDeque<>();
	private final Deque<int[]> redo = new ArrayDeque<>();
	private final Set<Integer> stroke = new HashSet<>();

	public Editor(int[] px, boolean slim) {
		this.px = px.clone();
		this.original = px.clone();
		setSlim(slim);
	}

	public void setSlim(boolean s) {
		slim = s;
		model = new Model(s);
		version++;
	}

	public boolean canUndo() {
		return !undo.isEmpty();
	}

	public boolean canRedo() {
		return !redo.isEmpty();
	}

	public void beginStroke() {
		undo.push(px.clone());
		while (undo.size() > 200) {
			undo.removeLast();
		}
		redo.clear();
		stroke.clear();
	}

	/** Drops the undo step if the stroke changed nothing (for example a pick or a click on a hidden spot). */
	public void endStroke() {
		if (!undo.isEmpty() && Arrays.equals(undo.peek(), px)) {
			undo.pop();
		}
		stroke.clear();
	}

	public void undo() {
		if (!undo.isEmpty()) {
			redo.push(px.clone());
			px = undo.pop();
			version++;
		}
	}

	public void redo() {
		if (!redo.isEmpty()) {
			undo.push(px.clone());
			px = redo.pop();
			version++;
		}
	}

	private static float opacity() {
		return Math.max(0, Math.min(100, Cfg.get().opacity)) / 100f;
	}

	/** Applies the current tool at a picked texel id ((layer << 12) | (v << 6) | u). Returns true if a pixel changed. */
	public boolean use(int id) {
		if (id < 0) {
			return false;
		}
		int l = id >> 12, v = (id >> 6) & 63, u = id & 63;
		if (tool == Tool.PICKER) {
			int c = px[v * 64 + u];
			if (l == Model.OUTER && (c >>> 24) == 0) {
				lastNote = "That outer-layer pixel is empty, so there's no color to pick.";
				return false;
			}
			Cfg.get().color = c & 0xFFFFFF;
			Cfg.get().pushRecent(Cfg.get().color);
			Cfg.save();
			lastNote = String.format("Picked #%06X", c & 0xFFFFFF);
			return false;
		}
		int before = Arrays.hashCode(px);
		applyAt(l, u, v);
		if (mirror) {
			int[] m = model.mirror(l, u, v);
			if (m != null && (m[0] != u || m[1] != v)) {
				applyAt(l, m[0], m[1]);
			}
		}
		boolean changed = Arrays.hashCode(px) != before;
		if (changed) {
			version++;
			if (tool != Tool.ERASER) {
				Cfg.get().pushRecent(Cfg.get().color);
			}
		}
		return changed;
	}

	private void applyAt(int l, int u, int v) {
		if (tool == Tool.FILL) {
			fill(l, u, v);
			return;
		}
		int key = (l << 12) | (v << 6) | u;
		if (!stroke.add(key)) {
			return; // each pixel once per stroke, so a slow drag doesn't stack opacity
		}
		int i = v * 64 + u;
		if (tool == Tool.ERASER) {
			px[i] = erase(l, i);
		} else {
			px[i] = blend(l, px[i]);
		}
	}

	private int erase(int l, int i) {
		if (l == Model.BASE) {
			lastNote = "The base layer can't be see-through, so the eraser puts back the pixel you started with.";
			return original[i];
		}
		int c = px[i];
		int a = Math.round((c >>> 24) * (1f - opacity()));
		return a == 0 ? 0 : (a << 24) | (c & 0xFFFFFF);
	}

	/** Paints the brush colour at the brush opacity over a pixel ("source over"). Base pixels end up solid. */
	public int blend(int l, int dst) {
		float a = opacity();
		int src = Cfg.get().color & 0xFFFFFF;
		float da = (dst >>> 24) / 255f;
		float oa = a + da * (1 - a);
		int r, g, b;
		if (oa <= 0) {
			return 0;
		}
		r = Math.round(((src >> 16 & 255) * a + (dst >> 16 & 255) * da * (1 - a)) / oa);
		g = Math.round(((src >> 8 & 255) * a + (dst >> 8 & 255) * da * (1 - a)) / oa);
		b = Math.round(((src & 255) * a + (dst & 255) * da * (1 - a)) / oa);
		int outA = l == Model.BASE ? 255 : Math.round(oa * 255);
		if (l == Model.BASE && a < 1f) {
			lastNote = "Base layer: Minecraft always draws it solid, so " + Cfg.get().opacity + "% opacity mixes the colors instead of making it see-through.";
		}
		return (outA << 24) | (r << 16) | (g << 8) | b;
	}

	private void fill(int l, int u, int v) {
		Model.Face f = model.faceOf(l, u, v);
		if (f == null) {
			return;
		}
		int target = px[v * 64 + u];
		ArrayDeque<int[]> q = new ArrayDeque<>();
		boolean[] seen = new boolean[64 * 64];
		q.add(new int[]{u, v});
		seen[v * 64 + u] = true;
		while (!q.isEmpty()) {
			int[] c = q.poll();
			int i = c[1] * 64 + c[0];
			int key = (l << 12) | i;
			if (stroke.add(key)) {
				px[i] = blend(l, px[i]);
			}
			int[][] nb = {{c[0] + 1, c[1]}, {c[0] - 1, c[1]}, {c[0], c[1] + 1}, {c[0], c[1] - 1}};
			for (int[] n : nb) {
				if (!f.containsTexel(n[0], n[1])) {
					continue;
				}
				int ni = n[1] * 64 + n[0];
				if (seen[ni]) {
					continue;
				}
				if (!fillWholeFace && original(ni, target)) {
					continue;
				}
				seen[ni] = true;
				q.add(n);
			}
		}
	}

	private boolean original(int ni, int target) {
		// stop at pixels of a different colour (compared before this fill changed anything)
		int[] base = undo.isEmpty() ? px : undo.peek();
		return base[ni] != target;
	}
}
