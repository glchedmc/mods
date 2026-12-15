package dev.glchd.skinchanger;

import com.mojang.blaze3d.platform.InputConstants;
import dev.glchd.skinchanger.ui.ThemedScreen;
import dev.glchd.skinchanger.ui.Ui;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.RenderPipelines;
import org.jspecify.annotations.Nullable;

/**
 * The simple 3D skin editor: paint straight onto the player model. Left pane = tools, colour, layers, save/apply;
 * right pane = the model. Left-drag on the model paints, right-drag (or Shift/Alt-drag, or dragging the background)
 * rotates, scroll / two-finger swipe zooms (sideways swipe turns).
 */
public class EditorScreen extends ThemedScreen {
	public static final int[] PALETTE = {
		0x000000, 0x404040, 0x808080, 0xFFFFFF, 0xFF5252, 0xFF9800, 0xFFEB3B, 0x4CAF50, 0x00BCD4, 0x2196F3, 0x7C4DFF, 0xE040FB,
		0x5D4037, 0xF5C6A5, 0xC68642, 0x8D5524, 0x1B5E20, 0x0D47A1, 0x4A148C, 0x880E4F, 0xB71C1C, 0xFFCDD2, 0xB2EBF2, 0xD1C4E9
	};

	public final Editor ed;
	public String name;
	public final View3D view = new View3D("editor_view");
	private final Tex sv = new Tex("editor_sv", 32, 32);
	private float hue = -1, sat, val;
	private int svFor = -1;
	private int[] svRect = new int[4], hueRect = new int[4];
	private int dragMode; // 0 none, 1 paint, 2 rotate, 3 sv, 4 hue
	private double lastX, lastY;
	/** true when the "base layer is always solid" warning was drawn last frame (tests read it) */
	public boolean baseNoteShown;
	public String status = "";

	public EditorScreen(@Nullable Screen parent, String name, int[] px, boolean slim) {
		super("Skin Editor", parent);
		this.ed = new Editor(px, slim);
		this.name = name;
	}

	@Override
	protected String subtitle() {
		return "paint right on the 3D model";
	}

	@Override
	protected String footerLeft() {
		return "Left-drag paint · Right-drag or Shift-drag rotate · Scroll zoom · Ctrl/Cmd+Z undo";
	}

	@Override
	protected int preferredWidth() {
		return 640;
	}

	@Override
	protected int preferredHeight() {
		return 360;
	}

	@Override
	protected int rightPaneWidth(int panelWidth) {
		return (int) (panelWidth * 0.5);
	}

	@Override
	protected void save() {
		Cfg.save();
	}

	private String layerName() {
		return ed.layer == Model.BASE ? "base" : "outer";
	}

	@Override
	protected void build() {
		Cfg c = Cfg.get();
		var tools = section("TOOLS");
		bigButtons(tools,
			tool("tool:pencil", "Pencil", Editor.Tool.PENCIL, "Paint one pixel at a time (drag to paint more). Key 1"),
			tool("tool:eraser", "Eraser", Editor.Tool.ERASER, "Outer layer: makes pixels see-through. Base layer: puts back the original pixel. Key 2"));
		bigButtons(tools,
			tool("tool:fill", "Fill", Editor.Tool.FILL, "Fills the touching same-color pixels on one face (or the whole face). Key 3"),
			tool("tool:picker", "Eyedropper", Editor.Tool.PICKER, "Click the model to pick up a color. Key 4"));
		segmented(tools, "Fill mode", new String[]{"Same color", "Whole face"}, () -> ed.fillWholeFace ? 1 : 0, i -> ed.fillWholeFace = i == 1, "What the Fill tool covers");

		var col = section("COLOR");
		row(col, 70, this::drawColorPicker);
		slider(col, "Brush opacity", 0, 100, 1, () -> c.opacity, v -> c.opacity = (int) Math.round(v), "%", "100% = solid. Lower = see-through, but only on the outer layer (Minecraft draws the base layer solid)");
		row(col, 26, this::drawOpacityNote);
		row(col, 34, (g, x, y, w) -> swatches(g, x, y, w, "Recent", "recent:", c.recent.stream().mapToInt(Integer::intValue).toArray()));
		row(col, 46, (g, x, y, w) -> swatches(g, x, y, w, "Palette", "pal:", PALETTE));

		var lay = section("LAYER & BODY PARTS");
		segmented(lay, "Layer", new String[]{"Base (skin)", "Outer (hat/jacket)"}, () -> ed.layer, i -> {
			ed.layer = i;
			ed.version++;
		}, "Base = the body itself. Outer = the second layer that sits on top (hat, jacket, sleeves, pants)");
		row(lay, 42, this::drawPartChips);
		toggle(lay, "Mirror left/right", () -> ed.mirror, v -> ed.mirror = v, "Paint both sides at once: the right arm copies to the left arm, and so on");
		segmented(lay, "Arms", new String[]{"Classic (4 px)", "Slim (3 px)"}, () -> ed.slim ? 1 : 0, i -> ed.setSlim(i == 1), "Slim = Alex-style thinner arms");
		toggle(lay, "Pixel grid", () -> c.grid, v -> c.grid = v, "Thin lines between pixels when zoomed in");

		var hist = section("UNDO & VIEW");
		bigButtons(hist,
			new Btn("undo", () -> "Undo", () -> ed.undo(), ed::canUndo, null, "Ctrl/Cmd+Z"),
			new Btn("redo", () -> "Redo", () -> ed.redo(), ed::canRedo, null, "Ctrl/Cmd+Shift+Z"),
			Btn.of("reset_view", "Reset view", view::reset, "Front view, normal zoom"));

		var out = section("SAVE & APPLY");
		textField(out, "Skin name", () -> name, v -> name = v, "my_skin", 40, "File name in the skins folder");
		bigButtons(out, Btn.of("save", "Save to library", this::saveToLibrary, "Saves a PNG to config/skin-changer/skins"));
		bigButtons(out, new Btn("apply", () -> Actions.busy ? "Uploading..." : "Apply to my account", () -> Actions.apply(ed.px, ed.slim), () -> !Actions.busy, null,
			"Changes your REAL Minecraft skin through Mojang (works on every server, other players see it after you rejoin)"));
		bigButtons(out, new Btn("preview", () -> SkinOverride.kind() == SkinOverride.Kind.LOCAL ? "Stop local preview" : "Local preview (only me)", () -> {
			if (SkinOverride.kind() == SkinOverride.Kind.LOCAL) {
				Actions.stopPreview();
			} else {
				Actions.preview(ed.px, ed.slim, "");
			}
		}, null, null, "Shows this skin on your own screen only. Nothing is uploaded"));
		row(out, 34, this::drawStatus);
	}

	private Btn tool(String id, String label, Editor.Tool t, String tip) {
		return new Btn(id, () -> label, () -> ed.tool = t, null, () -> ed.tool == t, tip);
	}

	private void saveToLibrary() {
		try {
			String file = Library.save(name, ed.px, ed.slim);
			status = "Saved " + file + " to your skins folder.";
		} catch (Exception e) {
			status = "Couldn't save: " + e.getMessage();
		}
	}

	// ------------------------------------------------------------------ left pane custom rows
	private void syncHsv() {
		int c = Cfg.get().color & 0xFFFFFF;
		if (c == svFor) {
			return;
		}
		float r = (c >> 16 & 255) / 255f, g = (c >> 8 & 255) / 255f, b = (c & 255) / 255f;
		float max = Math.max(r, Math.max(g, b)), min = Math.min(r, Math.min(g, b)), d = max - min;
		float h;
		if (d == 0) {
			h = hue < 0 ? 0 : hue;
		} else if (max == r) {
			h = ((g - b) / d / 6f + 1f) % 1f;
		} else if (max == g) {
			h = ((b - r) / d + 2f) / 6f;
		} else {
			h = ((r - g) / d + 4f) / 6f;
		}
		boolean hueChanged = h != hue;
		hue = h;
		sat = max == 0 ? 0 : d / max;
		val = max;
		svFor = c;
		if (hueChanged || svFor == -1) {
			uploadSv();
		}
	}

	private void uploadSv() {
		int[] px = new int[32 * 32];
		for (int y = 0; y < 32; y++) {
			for (int x = 0; x < 32; x++) {
				px[y * 32 + x] = 0xFF000000 | Ui.hsv(hue, x / 31f, 1f - y / 31f);
			}
		}
		sv.upload(px);
	}

	private void setColor(int rgb, boolean keepHue) {
		Cfg.get().color = rgb & 0xFFFFFF;
		if (keepHue) {
			svFor = rgb & 0xFFFFFF;
		}
	}

	private void drawColorPicker(GuiGraphicsExtractor g, int x, int y, int w) {
		syncHsv();
		int size = 64;
		int sx = x + 8, sy = y + 3;
		g.blit(RenderPipelines.GUI_TEXTURED, sv.id, sx, sy, 0, 0, size, size, 32, 32, 32, 32);
		svRect = new int[]{sx, sy, size, size};
		int kx = sx + Math.round(sat * (size - 1)), ky = sy + Math.round((1 - val) * (size - 1));
		g.fill(kx - 2, ky, kx + 3, ky + 1, 0xFFFFFFFF);
		g.fill(kx, ky - 2, kx + 1, ky + 3, 0xFFFFFFFF);
		int hx = sx + size + 6;
		for (int i = 0; i < size; i++) {
			g.fill(hx, sy + i, hx + 10, sy + i + 1, 0xFF000000 | Ui.hsv(i / (float) size, 1f, 1f));
		}
		int hy = sy + Math.round(hue * (size - 1));
		g.fill(hx - 1, hy, hx + 11, hy + 1, 0xFFFFFFFF);
		hueRect = new int[]{hx, sy, 10, size};
		rect("color:sv", sx, sy, size, size);
		rect("color:hue", hx, sy, 10, size);
		int cx = hx + 18;
		int c = 0xFF000000 | Cfg.get().color;
		Ui.rrb(g, cx, sy, Math.max(24, w - (cx - x) - 10), 26, 4, c, Ui.mix(c, 0xFF000000, 0.5f));
		g.text(font, String.format("#%06X", Cfg.get().color & 0xFFFFFF), cx, sy + 32, Ui.C_TEXT, false);
		g.text(font, Cfg.get().opacity + "% opacity", cx, sy + 44, Ui.C_SUB, false);
	}

	private void drawOpacityNote(GuiGraphicsExtractor g, int x, int y, int w) {
		boolean warn = ed.layer == Model.BASE && Cfg.get().opacity < 100;
		baseNoteShown = warn;
		String text = warn
			? "Base layer is always solid in Minecraft: lower opacity mixes colors here. Switch to Outer for see-through pixels."
			: ed.layer == Model.OUTER ? "Outer layer: see-through pixels work in game." : "Tip: the Outer layer can be see-through.";
		List<String> ls = wrap(text, w - 16);
		for (int i = 0; i < Math.min(2, ls.size()); i++) {
			g.text(font, ls.get(i), x + 8, y + 2 + i * 10, warn ? Ui.C_WARN : 0xFF6C6C84, false);
		}
	}

	private void swatches(GuiGraphicsExtractor g, int x, int y, int w, String label, String idPrefix, int[] colors) {
		g.text(font, label, x + 8, y + 2, Ui.C_SUB, false);
		int per = 12;
		int sw = Math.max(10, Math.min(18, (w - 16) / per - 2));
		if (colors.length == 0) {
			g.text(font, "Colors you paint with show up here", x + 8, y + 15, 0xFF6C6C84, false);
			return;
		}
		for (int i = 0; i < colors.length; i++) {
			int bx = x + 8 + (i % per) * (sw + 2), by = y + 13 + (i / per) * (sw + 2);
			int c = 0xFF000000 | colors[i];
			boolean sel = (colors[i] & 0xFFFFFF) == (Cfg.get().color & 0xFFFFFF);
			Ui.rrb(g, bx, by, sw, sw, 3, c, sel ? 0xFFFFFFFF : Ui.mix(c, 0xFF000000, 0.5f));
			Hit h = hit(bx, by, sw, sw);
			final int col = colors[i];
			if (h != null) {
				rect(idPrefix + i, h.x, h.y, h.w, h.h);
				h.left = () -> setColor(col, false);
				h.tip = List.of(String.format("#%06X", col & 0xFFFFFF));
			}
		}
	}

	private void drawPartChips(GuiGraphicsExtractor g, int x, int y, int w) {
		g.text(font, "Show parts (hide some to reach hidden spots)", x + 8, y + 1, Ui.C_SUB, false);
		Model.Part[] ps = Model.Part.values();
		int bw = (w - 16 - 2 * 4) / 3;
		for (int i = 0; i < ps.length; i++) {
			Model.Part p = ps[i];
			int bx = x + 8 + (i % 3) * (bw + 4), by = y + 12 + (i / 3) * 15;
			Hit h = chip(g, bx, by, bw, 13, p.label, ed.parts[i], () -> {
				ed.parts[p.ordinal()] = !ed.parts[p.ordinal()];
				ed.version++;
			}, "Show or hide the " + p.label.toLowerCase());
			if (h != null) {
				rect("part:" + p.name(), h.x, h.y, h.w, h.h);
			}
		}
	}

	private void drawStatus(GuiGraphicsExtractor g, int x, int y, int w) {
		String s = !Actions.status.isEmpty() && (Actions.busy || status.isEmpty()) ? Actions.status : status;
		if (!Actions.status.isEmpty() && !status.isEmpty() && Actions.uploads > 0 && !Actions.busy && statusAge < Actions.uploads) {
			s = Actions.status;
		}
		if (s.isEmpty()) {
			s = "Apply needs a real (Microsoft) Minecraft account. Mojang allows a few changes per minute.";
		}
		List<String> ls = wrap(s, w - 16);
		for (int i = 0; i < Math.min(3, ls.size()); i++) {
			g.text(font, ls.get(i), x + 8, y + 2 + i * 10, Ui.C_SUB, false);
		}
	}

	private int statusAge;

	// ------------------------------------------------------------------ right pane: the model
	@Override
	protected void drawRightPane(GuiGraphicsExtractor g) {
		int hintH = 22;
		view.x = rx;
		view.y = ry;
		view.w = rw;
		view.h = rh - hintH;
		int hover = dragMode == 2 || dragMode == 3 || dragMode == 4 || ed.tool == Editor.Tool.FILL && false ? -1 : view.pickAt(mouseX, mouseY);
		view.draw(g, ed.model, ed.px, ed.version, true, ed.layer == Model.OUTER, ed.layer, ed.parts, hover, ed.layer == Model.OUTER ? 0.25f : 0f);
		Ui.rrb(g, rx, ry, rw, view.h, 4, 0x00000000, Ui.C_CARD_BORDER);
		String top = "Painting: " + layerName() + " layer · " + pretty(ed.tool) + (ed.mirror ? " · mirror" : "");
		g.text(font, clip(top, rw - 12), rx + 6, ry + 5, Ui.C_SUB, false);
		if (hover >= 0) {
			int u = hover & 63, v = (hover >> 6) & 63;
			Model.Face f = ed.model.faceOf(hover >> 12, u, v);
			String where = (f == null ? "" : f.part.label + " ") + "(" + u + ", " + v + ")";
			g.text(font, where, rx + 6, ry + view.h - 12, Ui.C_SUB, false);
		}
		String note = ed.lastNote;
		if (!note.isEmpty()) {
			g.text(font, clip(note, rw - 8), rx + 4, ry + view.h + 3, Ui.C_WARN, false);
		}
		g.text(font, clip("Drag background or right-drag: rotate · Scroll: zoom", rw - 8), rx + 4, ry + view.h + 12, 0xFF6C6C84, false);
	}

	// ------------------------------------------------------------------ mouse
	private static boolean inRect(int[] r, double x, double y) {
		return x >= r[0] && x < r[0] + r[2] && y >= r[1] && y < r[1] + r[3];
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		double mx = event.x(), my = event.y();
		if (!popupOpen()) {
			if (event.button() == InputConstants.MOUSE_BUTTON_LEFT && inRect(svRect, mx, my) && my >= ly && my < ly + lh) {
				dragMode = 3;
				dragSv(mx, my);
				return true;
			}
			if (event.button() == InputConstants.MOUSE_BUTTON_LEFT && inRect(hueRect, mx, my) && my >= ly && my < ly + lh) {
				dragMode = 4;
				dragHue(my);
				return true;
			}
			if (view.contains(mx, my)) {
				lastX = mx;
				lastY = my;
				int id = view.pickAt(mx, my);
				boolean rotateMod = event.hasShiftDown() || event.hasAltDown();
				if (event.button() == InputConstants.MOUSE_BUTTON_LEFT && !rotateMod && id >= 0) {
					dragMode = 1;
					ed.lastNote = "";
					ed.beginStroke();
					ed.use(id);
				} else {
					dragMode = 2;
				}
				return true;
			}
		}
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
		double mx = event.x(), my = event.y();
		switch (dragMode) {
			case 1 -> {
				if (ed.tool == Editor.Tool.PENCIL || ed.tool == Editor.Tool.ERASER) {
					int f = view.factor();
					double dist = Math.hypot(mx - lastX, my - lastY) * f;
					int steps = Math.max(1, (int) Math.ceil(dist));
					for (int i = 1; i <= steps; i++) {
						double t = i / (double) steps;
						ed.use(view.pickAt(lastX + (mx - lastX) * t, lastY + (my - lastY) * t));
					}
				}
				lastX = mx;
				lastY = my;
				return true;
			}
			case 2 -> {
				view.rotate(mx - lastX, my - lastY);
				lastX = mx;
				lastY = my;
				return true;
			}
			case 3 -> {
				dragSv(mx, my);
				return true;
			}
			case 4 -> {
				dragHue(my);
				return true;
			}
			default -> {
				return super.mouseDragged(event, dx, dy);
			}
		}
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		if (dragMode != 0) {
			if (dragMode == 1) {
				ed.endStroke();
				Cfg.save();
			}
			if (dragMode == 3 || dragMode == 4) {
				Cfg.save();
			}
			dragMode = 0;
			return true;
		}
		return super.mouseReleased(event);
	}

	private void dragSv(double mx, double my) {
		sat = (float) Math.max(0, Math.min(1, (mx - svRect[0]) / (svRect[2] - 1)));
		val = (float) Math.max(0, Math.min(1, 1 - (my - svRect[1]) / (svRect[3] - 1)));
		setColor(Ui.hsv(hue, sat, val), true);
	}

	private void dragHue(double my) {
		hue = (float) Math.max(0, Math.min(0.999, (my - hueRect[1]) / hueRect[3]));
		uploadSv();
		if (sat == 0 && val == 0) {
			sat = 1;
			val = 1;
		}
		setColor(Ui.hsv(hue, Math.max(sat, 0.01f), val), true);
	}

	@Override
	public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
		if (!popupOpen() && view.contains(x, y)) {
			view.zoomBy(scrollY);
			if (scrollX != 0) {
				view.rotate(-scrollX * 12, 0);
			}
			return true;
		}
		return super.mouseScrolled(x, y, scrollX, scrollY);
	}

	@Override
	protected boolean extraKey(KeyEvent event) {
		boolean ctrl = event.hasControlDown() || event.hasControlDownWithQuirk();
		int k = event.key();
		if (ctrl && k == InputConstants.KEY_Z) {
			if (event.hasShiftDown()) {
				ed.redo();
			} else {
				ed.undo();
			}
			return true;
		}
		if (ctrl && k == InputConstants.KEY_Y) {
			ed.redo();
			return true;
		}
		if (!ctrl) {
			if (k == InputConstants.KEY_1) {
				ed.tool = Editor.Tool.PENCIL;
				return true;
			}
			if (k == InputConstants.KEY_2) {
				ed.tool = Editor.Tool.ERASER;
				return true;
			}
			if (k == InputConstants.KEY_3) {
				ed.tool = Editor.Tool.FILL;
				return true;
			}
			if (k == InputConstants.KEY_4) {
				ed.tool = Editor.Tool.PICKER;
				return true;
			}
		}
		return false;
	}

	@Override
	public void removed() {
		super.removed();
		view.close();
		sv.close();
	}

	/** Test helper: GUI position of a visible texel on the current pick layer, or null. */
	public double @Nullable [] texelPos(int layer, int u, int v) {
		return view.locate((layer << 12) | (v << 6) | u);
	}
}
