package dev.glchd.pixelartstudio.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.glchd.pixelartstudio.client.ui.Ui;
import dev.glchd.pixelartstudio.core.BlockPalette;
import dev.glchd.pixelartstudio.core.PixelCanvas;
import dev.glchd.pixelartstudio.core.StudioConfig;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.toasts.SystemToast;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/** The pixel art studio: canvas, tools, block palette, build blueprint and saved-artwork gallery. */
public class PixelArtScreen extends Screen {
	static final int GOLD = 0xFFF2C14E;
	static final int PAPER = 0xFFF4F1E6;
	static final int PAPER_ALT = 0xFFE6E2D4;
	static final Map<String, ItemStack> STACKS = new HashMap<>();

	enum Tool { PENCIL, ERASER, FILL, PICK }

	static final class Hit {
		final int x, y, w, h;
		final Runnable action;
		final @Nullable Runnable right;
		Hit(int x, int y, int w, int h, Runnable action, @Nullable Runnable right) { this.x = x; this.y = y; this.w = w; this.h = h; this.action = action; this.right = right; }
		boolean contains(double mx, double my) { return mx >= x && mx < x + w && my >= y && my < y + h; }
	}

	/** Shared across openings so a drawing stays until the game closes; also persisted in the config. */
	static @Nullable PixelCanvas shared;

	final @Nullable Screen parent;
	final List<Hit> hits = new ArrayList<>();
	int px, py, pw, ph, mouseX, mouseY;
	PixelCanvas canvas;
	Tool tool = Tool.PENCIL;
	int color = 3;
	boolean mirror;
	boolean grid;
	boolean blueprint;
	boolean gallery;
	int galleryScroll;
	boolean strokeActive;
	boolean strokeErase;
	int lastX = -1, lastY = -1;
	int hoverX = -1, hoverY = -1;
	// canvas geometry
	int cx, cy, cell, ruler;
	String toast = "";
	long toastUntil;
	int toastColor = Ui.C_GOOD;
	// naming dialog
	boolean naming;
	String nameBuf = "";
	boolean confirmClear;

	public PixelArtScreen(@Nullable Screen parent) {
		super(Component.literal("In-Game Pixel Art Studio"));
		this.parent = parent;
		StudioConfig c = cfg();
		if (shared == null) {
			shared = new PixelCanvas(c.defaultSize);
			try {
				int s = Integer.parseInt(c.currentSize);
				int[] d = PixelCanvas.decode(c.current, s);
				if (d != null) shared.load(s, d);
			} catch (Exception ignored) { }
		}
		canvas = shared;
		mirror = c.mirror;
		grid = c.showGrid;
		blueprint = c.showBlockCounts;
	}

	static StudioConfig cfg() { return PixelArtStudioClient.config(); }

	static void persist() {
		StudioConfig c = cfg();
		if (shared != null) {
			c.currentSize = String.valueOf(shared.size());
			c.current = shared.encode();
		}
		c.showGrid = shared != null && c.showGrid; // unchanged here
		PixelArtStudioClient.saveConfig();
	}

	// ------------------------------------------------------------------ helpers
	static ItemStack stack(String id) {
		return STACKS.computeIfAbsent(id, k -> {
			Identifier rid = Identifier.tryParse("minecraft:" + k);
			if (rid != null && BuiltInRegistries.ITEM.containsKey(rid)) return new ItemStack(BuiltInRegistries.ITEM.getValue(rid));
			return ItemStack.EMPTY;
		});
	}

	void item(GuiGraphicsExtractor g, String id, float ix, float iy, float scale) {
		ItemStack s = stack(id);
		if (s.isEmpty()) return;
		g.pose().pushMatrix();
		g.pose().translate(ix, iy);
		g.pose().scale(scale, scale);
		g.item(s, -8, -8);
		g.pose().popMatrix();
	}

	static void sound(net.minecraft.sounds.SoundEvent s, float pitch, float vol) {
		if (!cfg().soundEffects) return;
		try { Ver.ui(s, pitch, vol); } catch (Exception ignored) { }
	}

	static void click(float pitch) { sound(SoundEvents.UI_BUTTON_CLICK.value(), pitch, 0.35f); }

	void toast(String text, int col) {
		toast = text;
		toastColor = col;
		toastUntil = System.currentTimeMillis() + 2600;
	}

	static String trim(Font font, String s, int w) {
		return font.width(s) <= w ? s : font.plainSubstrByWidth(s, Math.max(0, w - 6)) + "..";
	}

	int button(GuiGraphicsExtractor g, int x, int y, int w, int h, String label, @Nullable Runnable action, int style) {
		boolean enabled = action != null;
		boolean hov = enabled && mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + h;
		int fill = style == 1 ? Ui.C_ACCENT : style == 2 ? 0xFF2F6B3A : style == 3 ? 0xFF6B2F35 : style == 4 ? 0xFF8A6A1E : style == 5 ? 0xFF2E4A7A : 0xFF22222E;
		if (hov) fill = Ui.mix(fill, 0xFFFFFFFF, 0.15f);
		if (!enabled) fill = 0xFF1A1A22;
		Ui.rrb(g, x, y, w, h, 3, fill, style >= 1 && enabled ? Ui.mix(fill, 0xFFFFFFFF, 0.25f) : Ui.C_CARD_BORDER);
		String l = trim(font, label, w - 4);
		g.text(font, l, x + (w - font.width(l)) / 2, y + (h - 8) / 2, enabled ? Ui.C_TEXT : 0xFF5A5A6C, false);
		if (enabled) hits.add(new Hit(x, y, w, h, action, null));
		return x + w;
	}

	int hdr(GuiGraphicsExtractor g, int right, String label, Runnable action) {
		int w = font.width(label) + 10;
		int x = right - w;
		button(g, x, py + 4, w, 14, label, action, 0);
		return x;
	}

	// ------------------------------------------------------------------ actions
	void selectTool(Tool t) { tool = t; click(1.2f); }

	void undo() { if (canvas.undo()) { click(0.8f); toast("Undo", Ui.C_SUB); } }
	void redo() { if (canvas.redo()) { click(1.4f); toast("Redo", Ui.C_SUB); } }

	void clearCanvas() {
		if (canvas.isEmpty()) return;
		canvas.pushUndo();
		canvas.clear();
		confirmClear = false;
		click(0.7f);
		toast("Canvas cleared (Undo brings it back)", Ui.C_WARN);
	}

	void setSize(int s) {
		if (s == canvas.size()) return;
		canvas.resize(s);
		click(1.1f);
		toast("Canvas " + s + "x" + s, Ui.C_SUB);
	}

	void exportPng() {
		try {
			Path f = canvas.exportPng(PixelArtStudioClient.exportDir(), System.currentTimeMillis());
			String rel = "screenshots/pixelart/" + f.getFileName();
			toast("Exported " + rel, Ui.C_GOOD);
			sound(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.4f, 0.6f);
			try {
				SystemToast.addOrUpdate(Minecraft.getInstance().gui.toastManager(), SystemToast.SystemToastId.PERIODIC_NOTIFICATION,
					Component.literal("Pixel art exported"), Component.literal(rel));
			} catch (RuntimeException ignored) { }
		} catch (Exception e) {
			toast("Export failed: " + e.getMessage(), Ui.C_BAD);
		}
	}

	void saveToGallery() {
		naming = true;
		nameBuf = "";
		click(1.1f);
	}

	void confirmSave() {
		StudioConfig c = cfg();
		String n = nameBuf.strip();
		if (c.saveArtwork(n, canvas.size(), canvas.encode(), System.currentTimeMillis())) {
			toast("Saved to gallery", Ui.C_GOOD);
			sound(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.2f, 0.6f);
		} else {
			toast("Gallery full (12). Delete one first.", Ui.C_BAD);
		}
		naming = false;
		PixelArtStudioClient.saveConfig();
	}

	void loadArtwork(int i) {
		StudioConfig c = cfg();
		if (i < 0 || i >= c.gallery.size()) return;
		StudioConfig.Artwork a = c.gallery.get(i);
		int[] d = PixelCanvas.decode(a.data, a.size);
		if (d == null) return;
		canvas.pushUndo();
		canvas.load(a.size, d);
		gallery = false;
		click(1.2f);
		toast("Loaded " + a.name, Ui.C_GOOD);
	}

	void loadTemplate(int i) {
		canvas.loadTemplate(PixelCanvas.TEMPLATES[i]);
		gallery = false;
		click(1.2f);
		toast("Loaded template " + PixelCanvas.TEMPLATES[i].name(), Ui.C_GOOD);
	}

	// ------------------------------------------------------------------ input
	@Override
	public boolean isPauseScreen() { return false; }

	@Override
	public void onClose() {
		StudioConfig c = cfg();
		c.currentSize = String.valueOf(canvas.size());
		c.current = canvas.encode();
		c.showGrid = grid;
		PixelArtStudioClient.saveConfig();
		Minecraft.getInstance().gui.setScreen(parent);
	}

	boolean cellAt(double mx, double my, int[] out) {
		if (cell <= 0) return false;
		int x = (int) Math.floor((mx - cx) / cell), y = (int) Math.floor((my - cy) / cell);
		if (mx < cx || my < cy || !canvas.inside(x, y)) return false;
		out[0] = x; out[1] = y;
		return true;
	}

	void applyAt(int x, int y, boolean first) {
		int col = strokeErase ? BlockPalette.EMPTY : color;
		switch (tool) {
			case PENCIL, ERASER -> {
				if (first || lastX < 0) canvas.plot(x, y, col, mirror);
				else canvas.line(lastX, lastY, x, y, col, mirror);
				lastX = x; lastY = y;
			}
			case FILL -> { if (first) canvas.fill(x, y, col, mirror); }
			case PICK -> {
				if (first) {
					int p = canvas.get(x, y);
					if (p != BlockPalette.EMPTY) { color = p; toast(BlockPalette.name(p), Ui.C_TEXT); }
					tool = Tool.PENCIL;
				}
			}
		}
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		double mx = event.x(), my = event.y();
		if (naming || gallery) {
			for (int i = hits.size() - 1; i >= 0; i--) {
				Hit h = hits.get(i);
				if (h.contains(mx, my)) { (event.button() == 1 && h.right != null ? h.right : h.action).run(); return true; }
			}
			return true;
		}
		int[] p = new int[2];
		boolean onCanvas = cellAt(mx, my, p);
		if (onCanvas && (event.button() == 0 || event.button() == 1)) {
			if (event.hasAltDown() || tool == Tool.PICK) {
				int v = canvas.get(p[0], p[1]);
				if (v != BlockPalette.EMPTY) { color = v; toast("Picked " + BlockPalette.name(v), Ui.C_TEXT); }
				click(1.5f);
				return true;
			}
			strokeErase = event.button() == 1 || tool == Tool.ERASER;
			if (tool == Tool.FILL && event.button() == 1) strokeErase = true;
			canvas.pushUndo();
			strokeActive = true;
			lastX = -1;
			Tool before = tool;
			if (strokeErase && tool == Tool.PENCIL) tool = Tool.ERASER;
			if (tool == Tool.FILL && strokeErase) {
				canvas.fill(p[0], p[1], BlockPalette.EMPTY, mirror);
			} else {
				applyAt(p[0], p[1], true);
			}
			tool = before;
			sound(SoundEvents.UI_BUTTON_CLICK.value(), strokeErase ? 0.7f : 1.6f, 0.12f);
			return true;
		}
		for (int i = hits.size() - 1; i >= 0; i--) {
			Hit h = hits.get(i);
			if (h.contains(mx, my)) {
				if (event.button() == 1 && h.right != null) h.right.run();
				else if (event.button() == 0) h.action.run();
				return true;
			}
		}
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
		if (strokeActive) {
			int[] p = new int[2];
			if (cellAt(event.x(), event.y(), p) && tool != Tool.FILL && tool != Tool.PICK) {
				Tool before = tool;
				if (strokeErase) tool = Tool.ERASER;
				if (p[0] != lastX || p[1] != lastY) applyAt(p[0], p[1], false);
				tool = before;
			}
			return true;
		}
		return super.mouseDragged(event, dx, dy);
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		if (strokeActive) {
			strokeActive = false;
			canvas.discardUndoIfUnchanged();
			lastX = -1;
			return true;
		}
		return super.mouseReleased(event);
	}

	@Override
	public boolean mouseScrolled(double mx, double my, double sx, double sy) {
		if (gallery) {
			galleryScroll = Math.max(0, galleryScroll - (int) Math.signum(sy));
			return true;
		}
		return super.mouseScrolled(mx, my, sx, sy);
	}

	@Override
	public boolean charTyped(CharacterEvent event) {
		if (naming) {
			int cp = event.codepoint();
			if (cp >= 32 && cp < 127 && nameBuf.length() < 24) nameBuf += (char) cp;
			return true;
		}
		return super.charTyped(event);
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		int k = event.key();
		if (naming) {
			if (k == InputConstants.KEY_ESCAPE) { naming = false; return true; }
			if (k == InputConstants.KEY_BACKSPACE) { if (!nameBuf.isEmpty()) nameBuf = nameBuf.substring(0, nameBuf.length() - 1); return true; }
			if (k == InputConstants.KEY_RETURN || k == InputConstants.KEY_NUMPADENTER) { confirmSave(); return true; }
			return true;
		}
		if (k == InputConstants.KEY_ESCAPE) {
			if (gallery) { gallery = false; return true; }
			onClose();
			return true;
		}
		if (gallery) return true;
		if (event.hasControlDown() && k == InputConstants.KEY_Z) { if (event.hasShiftDown()) redo(); else undo(); return true; }
		if (event.hasControlDown() && k == InputConstants.KEY_Y) { redo(); return true; }
		if (event.hasControlDown() && k == InputConstants.KEY_S) { saveToGallery(); return true; }
		switch (k) {
			case InputConstants.KEY_B -> selectTool(Tool.PENCIL);
			case InputConstants.KEY_E -> selectTool(Tool.ERASER);
			case InputConstants.KEY_F -> selectTool(Tool.FILL);
			case InputConstants.KEY_I -> selectTool(Tool.PICK);
			case InputConstants.KEY_M -> { mirror = !mirror; click(1.2f); }
			case InputConstants.KEY_G -> { grid = !grid; click(1.2f); }
			default -> { return super.keyPressed(event); }
		}
		return true;
	}

	// ------------------------------------------------------------------ drawing
	@Override
	public void extractBackground(GuiGraphicsExtractor g) { int mx = g.mouseX(); int my = g.mouseY(); float a = g.partialTicks();
		mouseX = mx;
		mouseY = my;
		hits.clear();
		g.fill(0, 0, width, height, 0xB0080810);
		pw = Math.min(500, width - 8);
		ph = Math.min(330, height - 6);
		px = (width - pw) / 2;
		py = (height - ph) / 2;
		Ui.rrb(g, px, py, pw, ph, 7, Ui.C_PANEL, Ui.C_CARD_BORDER);
		drawHeader(g);
		layoutCanvas();
		drawToolbar(g);
		drawCanvas(g);
		drawSide(g);
		if (gallery) drawGallery(g);
		if (naming) drawNaming(g);
		if (System.currentTimeMillis() < toastUntil && !toast.isEmpty()) {
			String t = trim(font, toast, pw - 30);
			int w = font.width(t) + 14;
			int x = px + (pw - w) / 2, y = py + ph - 22;
			Ui.rrb(g, x, y, w, 15, 4, 0xF01A1A26, toastColor);
			g.text(font, t, x + 7, y + 4, toastColor, false);
		}
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g) {
		super.extractRenderState(g);
	}

	void drawHeader(GuiGraphicsExtractor g) {
		g.text(font, "In-Game Pixel Art Studio", px + 10, py + 7, Ui.C_TEXT, false);
		int tx = px + 14 + font.width("In-Game Pixel Art Studio");
		String sub = canvas.size() + "x" + canvas.size();
		if (tx + font.width(sub) < px + pw - 200) g.text(font, sub, tx, py + 7, GOLD, false);
		int rx = px + pw - 8;
		rx = hdr(g, rx, "X", this::onClose);
		rx = hdr(g, rx - 4, "Settings", () -> { onCloseSaveOnly(); Minecraft.getInstance().gui.setScreen(new SettingsScreen(this)); });
		rx = hdr(g, rx - 4, "Pictionary", () -> { onCloseSaveOnly(); Minecraft.getInstance().gui.setScreen(new PixelArtOnlineScreen(this)); });
		hdr(g, rx - 4, "Gallery", () -> { gallery = !gallery; galleryScroll = 0; click(1.1f); });
		g.fill(px + 8, py + 21, px + pw - 8, py + 22, 0xFF23232F);
	}

	void onCloseSaveOnly() {
		StudioConfig c = cfg();
		c.currentSize = String.valueOf(canvas.size());
		c.current = canvas.encode();
		c.showGrid = grid;
		PixelArtStudioClient.saveConfig();
	}

	int sideW() { return 136; }
	int toolW() { return 58; }

	void layoutCanvas() {
		int left = px + 8 + toolW() + 6;
		int right = px + pw - 8 - sideW() - 6;
		int top = py + 26;
		int bottom = py + ph - 8;
		ruler = 9;
		int availW = right - left - ruler - 2;
		int availH = bottom - top - ruler - 2;
		cell = Math.max(2, Math.min(availW, availH) / canvas.size());
		int cs = cell * canvas.size();
		cx = left + ruler + (availW - cs) / 2 + 1;
		cy = top + ruler + (availH - cs) / 2 + 1;
	}

	void drawToolbar(GuiGraphicsExtractor g) {
		int x = px + 8, y = py + 27, w = toolW(), h = 16;
		Tool[] tools = {Tool.PENCIL, Tool.ERASER, Tool.FILL, Tool.PICK};
		String[] names = {"Pencil", "Eraser", "Fill", "Picker"};
		for (int i = 0; i < tools.length; i++) {
			Tool t = tools[i];
			button(g, x, y, w, h, names[i], () -> selectTool(t), tool == t ? 1 : 0);
			y += h + 3;
		}
		y += 3;
		button(g, x, y, w, h, mirror ? "Mirror:On" : "Mirror:Off", () -> { mirror = !mirror; click(1.2f); }, mirror ? 5 : 0);
		y += h + 3;
		button(g, x, y, w, h, grid ? "Grid:On" : "Grid:Off", () -> { grid = !grid; click(1.2f); }, grid ? 5 : 0);
		y += h + 8;
		// Full-width Undo / Redo: half-width buttons truncated the labels to "Un.." / "Re..".
		button(g, x, y, w, h, "Undo", canvas.canUndo() ? this::undo : null, 0);
		y += h + 3;
		button(g, x, y, w, h, "Redo", canvas.canRedo() ? this::redo : null, 0);
		y += h + 3;
		button(g, x, y, w, h, confirmClear ? "Sure?" : "Clear", () -> {
			if (confirmClear) clearCanvas();
			else if (!canvas.isEmpty()) { confirmClear = true; click(0.9f); }
		}, confirmClear ? 3 : 0);
		if (confirmClear && !(mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + h) && mouseX >= 0 && !mouseOverToolbarClear(x, y, w, h)) {
			// stays until pressed elsewhere; reset on other clicks handled below
		}
		y += h + 8;
		g.text(font, "Size", x + 2, y, Ui.C_SUB, false);
		y += 10;
		int sw = (w - 4) / 3;
		for (int i = 0; i < 3; i++) {
			int s = PixelCanvas.SIZES[i];
			button(g, x + i * (sw + 2), y, sw, 14, String.valueOf(s), () -> setSize(s), canvas.size() == s ? 1 : 0);
		}
	}

	boolean mouseOverToolbarClear(int x, int y, int w, int h) {
		return mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + h;
	}

	void drawCanvas(GuiGraphicsExtractor g) {
		int n = canvas.size();
		int cs = cell * n;
		// rulers
		Ui.rrb(g, cx - 2, cy - 2, cs + 4, cs + 4, 2, 0xFF0C0C12, Ui.C_CARD_BORDER);
		int step = n > 16 ? 4 : 2;
		for (int i = 0; i < n; i++) {
			if (i % step == 0 || i == n - 1) {
				String s = String.valueOf(i + 1);
				if (font.width(s) <= cell * step || step * cell >= 8) {
					// column numbers drawn small
				}
				drawSmall(g, s, cx + i * cell + cell / 2f, cy - ruler + 1, 0.75f, Ui.C_SUB, true);
				drawSmall(g, s, cx - ruler + 1, cy + i * cell + cell / 2f - 3, 0.75f, Ui.C_SUB, false);
			}
		}
		int[] hp = new int[2];
		boolean hover = cellAt(mouseX, mouseY, hp) && !gallery && !naming;
		hoverX = hover ? hp[0] : -1;
		hoverY = hover ? hp[1] : -1;
		for (int y = 0; y < n; y++) {
			for (int x = 0; x < n; x++) {
				int v = canvas.get(x, y);
				int col = v == BlockPalette.EMPTY ? (((x + y) & 1) == 0 ? PAPER : PAPER_ALT) : BlockPalette.argb(v);
				g.fill(cx + x * cell, cy + y * cell, cx + (x + 1) * cell, cy + (y + 1) * cell, col);
			}
		}
		if (grid && cell >= 4) {
			for (int i = 1; i < n; i++) {
				int gc = (i % 8 == 0) ? 0x70000000 : 0x38000000;
				g.fill(cx + i * cell, cy, cx + i * cell + 1, cy + cs, gc);
				g.fill(cx, cy + i * cell, cx + cs, cy + i * cell + 1, gc);
			}
		}
		if (mirror) {
			int mxp = cx + cs / 2;
			g.fill(mxp, cy, mxp + 1, cy + cs, 0xAA4F8CFF);
		}
		if (hover) {
			outline(g, cx + hoverX * cell, cy + hoverY * cell, cell, 0xFFFFFFFF);
			if (mirror) outline(g, cx + (n - 1 - hoverX) * cell, cy + hoverY * cell, cell, 0xFF9CC0FF);
		}
		// status under canvas? hover info goes to side
	}

	static void outline(GuiGraphicsExtractor g, int x, int y, int s, int col) {
		g.fill(x, y, x + s, y + 1, col);
		g.fill(x, y + s - 1, x + s, y + s, col);
		g.fill(x, y, x + 1, y + s, col);
		g.fill(x + s - 1, y, x + s, y + s, col);
	}

	void drawSmall(GuiGraphicsExtractor g, String s, float x, float y, float scale, int col, boolean centered) {
		g.pose().pushMatrix();
		g.pose().translate(x, y);
		g.pose().scale(scale, scale);
		g.text(font, s, centered ? -font.width(s) / 2 : 0, 0, col, false);
		g.pose().popMatrix();
	}

	void drawSide(GuiGraphicsExtractor g) {
		int x = px + pw - 8 - sideW(), y = py + 27, w = sideW();
		g.text(font, "Block Palette", x, y, Ui.C_TEXT, false);
		String sel = BlockPalette.name(color);
		y += 11;
		int cols = 6, sw = w / cols, sh = 17;
		for (int i = 0; i < BlockPalette.SIZE; i++) {
			int sx = x + (i % cols) * sw, sy = y + (i / cols) * (sh + 2);
			boolean selected = i == color;
			boolean hov = mouseX >= sx && mouseX < sx + sw - 2 && mouseY >= sy && mouseY < sy + sh;
			Ui.rrb(g, sx, sy, sw - 2, sh, 3, selected ? Ui.C_ACCENT : hov ? 0xFF3A3A4C : Ui.C_CARD_BORDER, selected ? 0xFFFFFFFF : Ui.C_CARD_BORDER);
			Ui.rr(g, sx + 2, sy + 2, sw - 6, sh - 4, 2, BlockPalette.argb(i));
			final int idx = i;
			hits.add(new Hit(sx, sy, sw - 2, sh, () -> { color = idx; if (tool == Tool.ERASER || tool == Tool.PICK) tool = Tool.PENCIL; click(1.3f); }, null));
		}
		y += 4 * (sh + 2) + 2;
		// selected block
		Ui.rrb(g, x, y, w, 20, 3, Ui.C_CARD, Ui.C_CARD_BORDER);
		item(g, BlockPalette.SWATCHES[color].id(), x + 11, y + 10, 1f);
		g.text(font, trim(font, sel, w - 26), x + 23, y + 6, Ui.C_TEXT, false);
		y += 24;

		int bottom = py + ph - 8;
		int btnH = 15;
		int by = bottom - btnH * 2 - 3;
		if (blueprint) {
			g.text(font, "Build Blueprint", x, y, GOLD, false);
			int total = BlockPalette.total(canvas.pixels());
			String tot = total + " blocks";
			g.text(font, tot, x + w - font.width(tot), y, Ui.C_SUB, false);
			y += 11;
			List<BlockPalette.Count> counts = BlockPalette.counts(canvas.pixels());
			int rows = Math.max(0, (by - 3 - y) / 11);
			if (counts.isEmpty()) g.text(font, "Empty canvas", x, y, Ui.C_SUB, false);
			for (int i = 0; i < counts.size() && i < rows; i++) {
				if (i == rows - 1 && counts.size() > rows) {
					g.text(font, "+" + (counts.size() - i) + " more block types", x, y, Ui.C_SUB, false);
					break;
				}
				BlockPalette.Count c = counts.get(i);
				Ui.rr(g, x, y, 8, 8, 1, BlockPalette.argb(c.index()));
				String cnt = "x" + c.count();
				g.text(font, trim(font, BlockPalette.name(c.index()), w - 14 - font.width(cnt)), x + 11, y, Ui.C_TEXT, false);
				g.text(font, cnt, x + w - font.width(cnt), y, Ui.C_SUB, false);
				y += 11;
			}
		} else {
			button(g, x, y, w, btnH, "Show Blueprint", () -> { blueprint = true; click(1.1f); }, 0);
		}
		int hw = (w - 3) / 2;
		button(g, x, by, hw, btnH, blueprint ? "Hide List" : "Blocks", () -> { blueprint = !blueprint; click(1.1f); }, 0);
		button(g, x + hw + 3, by, hw, btnH, "Templates", () -> { gallery = true; galleryScroll = 0; click(1.1f); }, 0);
		by += btnH + 3;
		button(g, x, by, hw, btnH, "Save", this::saveToGallery, 2);
		button(g, x + hw + 3, by, hw, btnH, "Export PNG", canvas.isEmpty() ? null : this::exportPng, 1);
	}

	void drawGallery(GuiGraphicsExtractor g) {
		hits.clear();
		g.fill(px, py, px + pw, py + ph, 0xC0000000);
		int w = Math.min(400, pw - 20), h = ph - 24;
		int x = px + (pw - w) / 2, y = py + 12;
		Ui.rrb(g, x, y, w, h, 6, Ui.C_PANEL, Ui.C_ACCENT);
		g.text(font, "Gallery & Templates", x + 10, y + 8, Ui.C_TEXT, false);
		button(g, x + w - 26, y + 5, 18, 14, "X", () -> { gallery = false; click(0.9f); }, 0);
		g.fill(x + 8, y + 22, x + w - 8, y + 23, 0xFF23232F);
		int yy = y + 28;
		g.text(font, "Starter templates (click to load & remix)", x + 10, yy, Ui.C_SUB, false);
		yy += 11;
		int tw = (w - 20 - 12) / 3;
		for (int i = 0; i < PixelCanvas.TEMPLATES.length; i++) {
			int tx = x + 10 + i * (tw + 6);
			Ui.rrb(g, tx, yy, tw, 44, 4, Ui.C_CARD, Ui.C_CARD_BORDER);
			drawThumb(g, PixelCanvas.templatePixels(PixelCanvas.TEMPLATES[i]), 16, tx + 4, yy + 3, 38);
			g.text(font, trim(font, PixelCanvas.TEMPLATES[i].name(), tw - 46), tx + 45, yy + 18, Ui.C_TEXT, false);
			final int idx = i;
			hits.add(new Hit(tx, yy, tw, 44, () -> loadTemplate(idx), null));
		}
		yy += 50;
		StudioConfig c = cfg();
		g.text(font, "Saved artworks (" + c.gallery.size() + "/" + StudioConfig.MAX_ARTWORKS + ")", x + 10, yy, Ui.C_SUB, false);
		g.text(font, "Right-click a saved artwork to delete", x + w - 10 - font.width("Right-click a saved artwork to delete"), yy, Ui.C_SUB, false);
		yy += 11;
		if (c.gallery.isEmpty()) g.text(font, "No saved artworks yet. Use Save in the studio.", x + 10, yy + 4, Ui.C_SUB, false);
		int cols = 4, cw = (w - 20 - (cols - 1) * 6) / cols, ch = 58;
		int rowsVisible = Math.max(1, (y + h - 8 - yy) / (ch + 6));
		int totalRows = (c.gallery.size() + cols - 1) / cols;
		galleryScroll = Math.min(galleryScroll, Math.max(0, totalRows - rowsVisible));
		for (int i = galleryScroll * cols; i < c.gallery.size(); i++) {
			int r = i / cols - galleryScroll, col = i % cols;
			if (r >= rowsVisible) break;
			int ax = x + 10 + col * (cw + 6), ay = yy + r * (ch + 6);
			StudioConfig.Artwork a = c.gallery.get(i);
			int[] d = PixelCanvas.decode(a.data, a.size);
			Ui.rrb(g, ax, ay, cw, ch, 4, Ui.C_CARD, Ui.C_CARD_BORDER);
			if (d != null) {
				int ts = 38;
				drawThumb(g, d, a.size, ax + (cw - ts) / 2, ay + 3, ts);
			}
			String nm = trim(font, a.name, cw - 6);
			g.text(font, nm, ax + (cw - font.width(nm)) / 2, ay + ch - 12, Ui.C_TEXT, false);
			final int idx = i;
			hits.add(new Hit(ax, ay, cw, ch, () -> loadArtwork(idx), () -> { cfg().deleteArtwork(idx); PixelArtStudioClient.saveConfig(); toast("Deleted artwork", Ui.C_WARN); click(0.8f); }));
		}
	}

	static void drawThumb(GuiGraphicsExtractor g, int[] d, int size, int x, int y, int ts) {
		g.fill(x, y, x + ts, y + ts, PAPER);
		for (int pyy = 0; pyy < ts; pyy++) {
			int sy = pyy * size / ts;
			for (int pxx = 0; pxx < ts; pxx++) {
				int sx = pxx * size / ts;
				int v = d[sy * size + sx];
				if (v != BlockPalette.EMPTY) g.fill(x + pxx, y + pyy, x + pxx + 1, y + pyy + 1, BlockPalette.argb(v));
			}
		}
	}

	void drawNaming(GuiGraphicsExtractor g) {
		hits.clear();
		g.fill(px, py, px + pw, py + ph, 0xC0000000);
		int w = 240, h = 84;
		int x = px + (pw - w) / 2, y = py + (ph - h) / 2;
		Ui.rrb(g, x, y, w, h, 6, Ui.C_PANEL, Ui.C_ACCENT);
		g.text(font, "Save artwork to gallery", x + 10, y + 8, Ui.C_TEXT, false);
		Ui.rrb(g, x + 10, y + 24, w - 20, 18, 3, 0xFF0C0C12, Ui.C_CARD_BORDER);
		boolean caret = (System.currentTimeMillis() / 500) % 2 == 0;
		String t = nameBuf.isEmpty() ? (caret ? "_" : "") : nameBuf + (caret ? "_" : "");
		if (nameBuf.isEmpty()) g.text(font, "Name (optional)", x + 15, y + 29, Ui.C_SUB, false);
		g.text(font, t, x + 15 + (nameBuf.isEmpty() ? font.width("Name (optional)") + 2 : 0), y + 29, Ui.C_TEXT, false);
		int bw = (w - 20 - 6) / 2;
		button(g, x + 10, y + h - 28, bw, 18, "Save", this::confirmSave, 2);
		button(g, x + 10 + bw + 6, y + h - 28, bw, 18, "Cancel", () -> { naming = false; click(0.9f); }, 0);
	}
}
