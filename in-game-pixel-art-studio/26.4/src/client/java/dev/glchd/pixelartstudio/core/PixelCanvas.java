package dev.glchd.pixelartstudio.core;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Deque;
import javax.imageio.ImageIO;

/**
 * The drawing model: a size x size grid of palette indices ({@link BlockPalette#EMPTY} = blank paper), drawing
 * primitives (Bresenham lines for gap-free fast drags, flood fill, mirror X) and a 40-step undo/redo history.
 * Pure Java so the self-test can exercise every rule.
 */
public final class PixelCanvas {
	public static final int[] SIZES = {16, 24, 32};
	public static final int MAX_HISTORY = 40;

	private int size;
	private int[] px;
	private final Deque<int[]> undo = new ArrayDeque<>();
	private final Deque<int[]> redo = new ArrayDeque<>();

	public PixelCanvas(int size) {
		this.size = validSize(size) ? size : 16;
		this.px = empty(this.size);
	}

	public static boolean validSize(int s) {
		for (int v : SIZES) if (v == s) return true;
		return false;
	}

	private static int[] empty(int size) {
		int[] a = new int[size * size];
		Arrays.fill(a, BlockPalette.EMPTY);
		return a;
	}

	public int size() { return size; }
	public int[] pixels() { return px.clone(); }
	public int get(int x, int y) { return inside(x, y) ? px[y * size + x] : BlockPalette.EMPTY; }
	public boolean inside(int x, int y) { return x >= 0 && y >= 0 && x < size && y < size; }

	/** Changes the canvas size, keeping the top-left part of the drawing. Clears history. */
	public void resize(int newSize) {
		if (!validSize(newSize) || newSize == size) return;
		int[] n = empty(newSize);
		int m = Math.min(size, newSize);
		for (int y = 0; y < m; y++) for (int x = 0; x < m; x++) n[y * newSize + x] = px[y * size + x];
		size = newSize;
		px = n;
		undo.clear();
		redo.clear();
	}

	// ------------------------------------------------------------------ history
	/** Saves the current state for undo. Call once at the start of each stroke/action. */
	public void pushUndo() {
		undo.push(px.clone());
		while (undo.size() > MAX_HISTORY) undo.removeLast();
		redo.clear();
	}

	public boolean canUndo() { return !undo.isEmpty(); }
	public boolean canRedo() { return !redo.isEmpty(); }
	public int undoDepth() { return undo.size(); }
	public int redoDepth() { return redo.size(); }

	public boolean undo() {
		if (undo.isEmpty()) return false;
		redo.push(px.clone());
		px = undo.pop();
		return true;
	}

	public boolean redo() {
		if (redo.isEmpty()) return false;
		undo.push(px.clone());
		while (undo.size() > MAX_HISTORY) undo.removeLast();
		px = redo.pop();
		return true;
	}

	/** Drops the last undo snapshot if the stroke changed nothing. */
	public void discardUndoIfUnchanged() {
		if (!undo.isEmpty() && Arrays.equals(undo.peek(), px)) undo.pop();
	}

	// ------------------------------------------------------------------ drawing (no history management)
	/** Sets one pixel and, when mirror is on, its horizontal mirror. Returns true if anything changed. */
	public boolean plot(int x, int y, int color, boolean mirror) {
		boolean ch = set(x, y, color);
		if (mirror) ch |= set(size - 1 - x, y, color);
		return ch;
	}

	private boolean set(int x, int y, int color) {
		if (!inside(x, y)) return false;
		if (color != BlockPalette.EMPTY && !BlockPalette.valid(color)) return false;
		int i = y * size + x;
		if (px[i] == color) return false;
		px[i] = color;
		return true;
	}

	/** Bresenham line from (x0,y0) to (x1,y1), inclusive. */
	public boolean line(int x0, int y0, int x1, int y1, int color, boolean mirror) {
		boolean ch = false;
		int dx = Math.abs(x1 - x0), dy = -Math.abs(y1 - y0);
		int sx = x0 < x1 ? 1 : -1, sy = y0 < y1 ? 1 : -1;
		int err = dx + dy;
		while (true) {
			ch |= plot(x0, y0, color, mirror);
			if (x0 == x1 && y0 == y1) break;
			int e2 = 2 * err;
			if (e2 >= dy) { err += dy; x0 += sx; }
			if (e2 <= dx) { err += dx; y0 += sy; }
		}
		return ch;
	}

	/** 4-connected flood fill of the region with the same colour as (x,y). Mirror fills the mirrored start too. */
	public boolean fill(int x, int y, int color, boolean mirror) {
		boolean ch = flood(x, y, color);
		if (mirror && size - 1 - x != x) ch |= flood(size - 1 - x, y, color);
		return ch;
	}

	private boolean flood(int x, int y, int color) {
		if (!inside(x, y)) return false;
		int target = px[y * size + x];
		if (target == color) return false;
		Deque<int[]> stack = new ArrayDeque<>();
		stack.push(new int[] {x, y});
		while (!stack.isEmpty()) {
			int[] p = stack.pop();
			int cx = p[0], cy = p[1];
			if (!inside(cx, cy) || px[cy * size + cx] != target) continue;
			px[cy * size + cx] = color;
			stack.push(new int[] {cx + 1, cy});
			stack.push(new int[] {cx - 1, cy});
			stack.push(new int[] {cx, cy + 1});
			stack.push(new int[] {cx, cy - 1});
		}
		return true;
	}

	public boolean clear() {
		boolean ch = false;
		for (int p : px) if (p != BlockPalette.EMPTY) { ch = true; break; }
		Arrays.fill(px, BlockPalette.EMPTY);
		return ch;
	}

	public boolean isEmpty() {
		for (int p : px) if (p != BlockPalette.EMPTY) return false;
		return true;
	}

	public void setPixels(int[] data) {
		if (data.length != px.length) throw new IllegalArgumentException("size mismatch");
		for (int i = 0; i < data.length; i++) px[i] = BlockPalette.valid(data[i]) ? data[i] : BlockPalette.EMPTY;
	}

	public void load(int newSize, int[] data) {
		if (!validSize(newSize) || data.length != newSize * newSize) throw new IllegalArgumentException("bad art");
		size = newSize;
		px = empty(newSize);
		setPixels(data);
		undo.clear();
		redo.clear();
	}

	// ------------------------------------------------------------------ serialization
	/** One character per cell: '.' empty, 'a'..'x' palette 0..23. */
	public String encode() {
		return encode(px);
	}

	public static String encode(int[] px) {
		StringBuilder sb = new StringBuilder(px.length);
		for (int p : px) sb.append(BlockPalette.valid(p) ? (char) ('a' + p) : '.');
		return sb.toString();
	}

	public static int[] decode(String s, int size) {
		if (s == null || s.length() != size * size) return null;
		int[] a = new int[s.length()];
		for (int i = 0; i < a.length; i++) {
			char c = s.charAt(i);
			if (c == '.') a[i] = BlockPalette.EMPTY;
			else if (c >= 'a' && c < 'a' + BlockPalette.SIZE) a[i] = c - 'a';
			else return null;
		}
		return a;
	}

	// ------------------------------------------------------------------ PNG export
	public static final int EXPORT_SCALE = 16;
	/** Paper colour used for empty cells in exports. */
	public static final int PAPER = 0xF4F1E6;

	public BufferedImage toImage(int scale) {
		scale = Math.max(1, scale);
		BufferedImage img = new BufferedImage(size * scale, size * scale, BufferedImage.TYPE_INT_RGB);
		for (int y = 0; y < size; y++) {
			for (int x = 0; x < size; x++) {
				int p = px[y * size + x];
				int rgb = BlockPalette.valid(p) ? BlockPalette.SWATCHES[p].rgb() : PAPER;
				for (int dy = 0; dy < scale; dy++) for (int dx = 0; dx < scale; dx++) img.setRGB(x * scale + dx, y * scale + dy, rgb);
			}
		}
		return img;
	}

	public byte[] toPng(int scale) throws IOException {
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		ImageIO.write(toImage(scale), "png", out);
		return out.toByteArray();
	}

	/** Writes art_<timestamp>.png into dir (created if needed) and returns the file. */
	public Path exportPng(Path dir, long timestamp) throws IOException {
		Files.createDirectories(dir);
		Path f = dir.resolve("art_" + timestamp + ".png");
		int n = 1;
		while (Files.exists(f)) f = dir.resolve("art_" + timestamp + "_" + (n++) + ".png");
		Files.write(f, toPng(EXPORT_SCALE));
		return f;
	}

	// ------------------------------------------------------------------ templates
	public record Template(String name, String[] rows, String legend) {
	}

	/**
	 * Starter templates, 16x16. Legend maps characters to palette ids; '.' is empty.
	 */
	public static final Template[] TEMPLATES = {
		new Template("Creeper Face", new String[] {
			"................",
			"................",
			"................",
			"...gggggggggg...",
			"...gggggggggg...",
			"...gGGggggGGg...",
			"...gGGggggGGg...",
			"...ggggGGgggg...",
			"...gggGGGGggg...",
			"...gggGGGGggg...",
			"...gggGggGggg...",
			"...gggGggGggg...",
			"...gggggggggg...",
			"................",
			"................",
			"................",
		}, "g=lime_concrete,G=green_concrete"),
		new Template("Diamond Sword", new String[] {
			".............dd.",
			"............dDDd",
			"...........dDDd.",
			"..........dDDd..",
			".........dDDd...",
			"........dDDd....",
			".......dDDd.....",
			"..b...dDDd......",
			"..bb.dDDd.......",
			"...bbDd.........",
			"...bbb..........",
			"..bBbbb.........",
			".bB..bb.........",
			"bB....b.........",
			"B...............",
			"................",
		}, "d=light_blue_concrete,D=diamond_block,b=brown_concrete,B=brown_terracotta"),
		new Template("Heart", new String[] {
			"................",
			"................",
			"...rr....rr.....",
			"..rRRr..rRRr....",
			".rRRRRrrRRRRr...",
			".rRRRRRRRRRRr...",
			".rRRRRRRRRRRr...",
			"..rRRRRRRRRr....",
			"...rRRRRRRr.....",
			"....rRRRRr......",
			".....rRRr.......",
			"......rr........",
			"................",
			"................",
			"................",
			"................",
		}, "r=red_terracotta,R=red_concrete"),
	};

	public static int[] templatePixels(Template t) {
		int[] a = new int[256];
		java.util.Map<Character, Integer> map = new java.util.HashMap<>();
		for (String part : t.legend().split(",")) {
			String[] kv = part.split("=");
			map.put(kv[0].charAt(0), indexOfId(kv[1]));
		}
		for (int y = 0; y < 16; y++) {
			String row = t.rows()[y];
			for (int x = 0; x < 16; x++) {
				char c = row.charAt(x);
				Integer v = map.get(c);
				a[y * 16 + x] = v == null ? BlockPalette.EMPTY : v;
			}
		}
		return a;
	}

	private static int indexOfId(String id) {
		int i = BlockPalette.indexOf(id);
		if (i < 0) throw new IllegalStateException("unknown template block " + id);
		return i;
	}

	/** Loads a template centred on the current canvas size (history-aware). */
	public void loadTemplate(Template t) {
		pushUndo();
		int[] src = templatePixels(t);
		int[] n = empty(size);
		int off = (size - 16) / 2;
		for (int y = 0; y < 16; y++) for (int x = 0; x < 16; x++) n[(y + off) * size + x + off] = src[y * 16 + x];
		px = n;
		discardUndoIfUnchanged();
	}
}
