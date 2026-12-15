package dev.glchd.schematicbuilder.ui;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.DoubleConsumer;
import java.util.function.DoubleSupplier;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;
import java.util.function.Supplier;
import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/**
 * The Entity ESP menu look as a reusable base screen: a dark rounded panel with a header (title, subtitle, master switch,
 * close button), scrollable cards of settings (toggles, sliders, segmented choices, colour swatches, text fields, buttons),
 * an optional right-hand pane drawn by the subclass, a footer, tooltips and a colour-picker popup.
 * Everything is drawn by hand and hit-tested against regions recorded while drawing.
 * 26.3 numbers mouse buttons LEFT=1, RIGHT=3, so InputConstants.MOUSE_BUTTON_* is always used (never raw 0/1).
 */
public abstract class ThemedScreen extends Screen {
	protected final @Nullable Screen parent;
	private final String titleText;

	// layout (protected so subclasses can lay out their right pane)
	protected int px, py, pw, ph;
	protected int lx, ly, lw, lh;
	protected int rx, ry, rw, rh;
	protected int mouseX, mouseY;

	private int scroll, content;
	private final List<Hit> hits = new ArrayList<>();
	private final List<Hit> popupHits = new ArrayList<>();
	private int clipX0, clipY0, clipX1, clipY1;
	private @Nullable Hit dragging;
	private boolean inPopupDraw;
	private final List<Section> sections = new ArrayList<>();
	private final List<EditBox> fields = new ArrayList<>();
	private @Nullable ColorTarget popup;
	private final int[] popupRect = new int[4];

	private @Nullable BooleanSupplier masterGet;
	private @Nullable Consumer<Boolean> masterSet;
	private @Nullable String masterTip;

	/** A clickable region recorded while drawing. */
	public static final class Hit {
		public int x, y, w, h;
		public @Nullable Runnable left;
		public @Nullable Runnable right;
		public @Nullable DoubleConsumer drag;
		public @Nullable List<String> tip;
		int trackX, trackW;

		public boolean contains(double mx, double my) {
			return mx >= x && mx < x + w && my >= y && my < y + h;
		}

		public Hit tip(String... lines) {
			this.tip = List.of(lines);
			return this;
		}
	}

	private record ColorTarget(String title, IntSupplier get, IntConsumer set, @Nullable Runnable reset) {
	}

	public interface RowDraw {
		void draw(GuiGraphicsExtractor g, int x, int y, int w);
	}

	private record Row(int h, RowDraw draw) {
	}

	public static final class Section {
		final String title;
		final List<Row> rows = new ArrayList<>();

		Section(String title) {
			this.title = title;
		}

		int height() {
			int h = 20;
			for (Row r : rows) {
				h += r.h;
			}
			return h + 4;
		}
	}

	protected ThemedScreen(String title, @Nullable Screen parent) {
		super(Component.literal(title));
		this.titleText = title;
		this.parent = parent;
	}

	// ============================================================================================ subclass hooks
	/** Add sections and rows here (called from init, so on every resize). */
	protected abstract void build();

	/** Persist settings; called after every change and when the screen closes. */
	protected abstract void save();

	protected String subtitle() {
		return "";
	}

	protected String footerLeft() {
		return "Esc close";
	}

	protected String footerRight() {
		return "";
	}

	/** Width of the optional right pane, or 0 for a settings-only screen (cards then flow in two columns). */
	protected int rightPaneWidth(int panelWidth) {
		return 0;
	}

	/** Create right-pane widgets here (called from init after layout). */
	protected void initRightPane() {
	}

	protected void drawRightPane(GuiGraphicsExtractor g) {
	}

	protected boolean scrollRightPane(double x, double y, double amount) {
		return false;
	}

	/** True for the key that opened this screen: pressing it again closes it. */
	protected boolean isOpenKey(KeyEvent event) {
		return false;
	}

	protected int preferredWidth() {
		return 500;
	}

	protected int preferredHeight() {
		return 312;
	}

	/** Called by keyPressed before the default handling; return true to consume. */
	protected boolean extraKey(KeyEvent event) {
		return false;
	}

	// ============================================================================================ rows
	protected void master(BooleanSupplier get, Consumer<Boolean> set, String tip) {
		masterGet = get;
		masterSet = set;
		masterTip = tip;
	}

	protected Section section(String title) {
		Section s = new Section(title);
		sections.add(s);
		return s;
	}

	protected void row(Section s, int h, RowDraw d) {
		s.rows.add(new Row(h, d));
	}

	protected void toggle(Section s, String label, BooleanSupplier get, Consumer<Boolean> set, @Nullable String tip) {
		row(s, 17, (g, x, y, w) -> {
			boolean on = get.getAsBoolean();
			g.text(font, clip(label, w - 46), x + 8, y + 5, on ? Ui.C_TEXT : 0xFFB0B0C4, false);
			drawSwitch(g, x + w - 8 - 22, y + 3, on);
			Hit h = hit(x + 2, y, w - 4, 17);
			if (h != null) {
				RECTS.put("toggle:" + label, new int[]{h.x, h.y, h.w, h.h});
				h.left = () -> {
					set.accept(!get.getAsBoolean());
					save();
				};
				h.tip = tip == null ? null : List.of(tip);
				if (h.contains(mouseX, mouseY)) {
					Ui.rr(g, x + 2, y, w - 4, 17, 3, Ui.C_HOVER);
				}
			}
		});
	}

	protected void slider(Section s, String label, double min, double max, double step, DoubleSupplier get, DoubleConsumer set, String unit, @Nullable String tip) {
		row(s, 26, (g, x, y, w) -> {
			double v = get.getAsDouble();
			String val = fmt(v) + unit;
			g.text(font, clip(label, w - 20 - font.width(val)), x + 8, y + 3, Ui.C_TEXT, false);
			g.text(font, val, x + w - 8 - font.width(val), y + 3, Ui.C_SUB, false);
			int tx = x + 8, tw = w - 16, ty = y + 17;
			float frac = (float) Math.max(0, Math.min(1, (v - min) / (max - min)));
			Ui.rr(g, tx, ty, tw, 4, 2, Ui.C_TRACK);
			Ui.rr(g, tx, ty, Math.max(4, (int) (tw * frac)), 4, 2, Ui.C_ACCENT);
			int kx = tx + (int) ((tw - 8) * frac);
			Ui.rr(g, kx, ty - 2, 8, 8, 4, 0xFFFFFFFF);
			Hit h = hit(tx - 2, y + 12, tw + 4, 13);
			if (h != null) {
				RECTS.put("slider:" + label, new int[]{tx + 4, ty, tw - 8, 4});
				h.trackX = tx + 4;
				h.trackW = tw - 8;
				h.drag = fr -> {
					double nv = min + Math.max(0, Math.min(1, fr)) * (max - min);
					nv = Math.round(nv / step) * step;
					set.accept(Math.max(min, Math.min(max, nv)));
				};
				h.tip = tip == null ? null : List.of(tip);
				h.left = () -> {
				};
			}
		});
	}

	protected void segmented(Section s, String label, String[] labels, IntSupplier get, IntConsumer set, @Nullable String tip) {
		row(s, 30, (g, x, y, w) -> {
			g.text(font, clip(label, w - 16), x + 8, y + 3, Ui.C_TEXT, false);
			int n = labels.length;
			int bx = x + 8, bw = w - 16, by = y + 14;
			int sw = bw / n;
			int cur = get.getAsInt();
			Ui.rr(g, bx, by, sw * n, 14, 4, Ui.C_TRACK);
			for (int i = 0; i < n; i++) {
				boolean sel = i == cur;
				int sx = bx + i * sw;
				if (sel) {
					Ui.rr(g, sx + 1, by + 1, sw - 2, 12, 3, Ui.C_ACCENT);
				}
				String t = clip(labels[i], sw - 4);
				g.text(font, t, sx + (sw - font.width(t)) / 2, by + 3, sel ? 0xFFFFFFFF : Ui.C_SUB, false);
				final int idx = i;
				Hit h = hit(sx, by, sw, 14);
				if (h != null) {
					RECTS.put("seg:" + label + ":" + i, new int[]{h.x, h.y, h.w, h.h});
					h.left = () -> {
						set.accept(idx);
						save();
					};
					h.tip = tip == null ? null : List.of(tip);
					if (!sel && h.contains(mouseX, mouseY)) {
						Ui.rr(g, sx + 1, by + 1, sw - 2, 12, 3, Ui.C_HOVER);
					}
				}
			}
		});
	}

	protected <E extends Enum<E>> void segmented(Section s, String label, E[] values, Supplier<E> get, Consumer<E> set, @Nullable String tip) {
		String[] labels = new String[values.length];
		for (int i = 0; i < values.length; i++) {
			labels[i] = pretty(values[i]);
		}
		segmented(s, label, labels, () -> get.get().ordinal(), i -> set.accept(values[i]), tip);
	}

	/** Colour swatch row: click the row to open the picker. */
	protected void color(Section s, String label, IntSupplier get, IntConsumer set, int def, @Nullable String tip) {
		row(s, 19, (g, x, y, w) -> {
			int col = 0xFF000000 | get.getAsInt();
			g.text(font, clip(label, w - 40), x + 8, y + 6, Ui.C_TEXT, false);
			Ui.rrb(g, x + w - 8 - 22, y + 3, 22, 13, 4, col, Ui.mix(col, 0xFF000000, 0.45f));
			Hit h = hit(x + 2, y, w - 4, 19);
			if (h != null) {
				h.left = () -> openColor(label, get, set, () -> set.accept(def & 0xFFFFFF));
				h.tip = List.of(tip != null ? tip : "Click to change the color");
				if (h.contains(mouseX, mouseY)) {
					Ui.rr(g, x + 2, y, w - 4, 19, 3, Ui.C_HOVER);
				}
			}
		});
	}

	/** Entity ESP's category row: colour swatch (opens the picker), name, and an on/off switch. */
	protected void toggleColor(Section s, String label, BooleanSupplier get, Consumer<Boolean> set, IntSupplier colGet, IntConsumer colSet, int def, @Nullable String tip) {
		row(s, 19, (g, x, y, w) -> {
			boolean on = get.getAsBoolean();
			int col = 0xFF000000 | colGet.getAsInt();
			Ui.rrb(g, x + 8, y + 3, 14, 13, 4, col, Ui.mix(col, 0xFF000000, 0.45f));
			Hit sw = hit(x + 6, y + 1, 18, 17);
			if (sw != null) {
				sw.left = () -> openColor(label + " color", colGet, colSet, () -> colSet.accept(def & 0xFFFFFF));
				sw.tip = List.of("Change the " + label.toLowerCase(Locale.ROOT) + " color");
			}
			g.text(font, clip(label, w - 66), x + 28, y + 6, on ? Ui.C_TEXT : 0xFFB0B0C4, false);
			drawSwitch(g, x + w - 8 - 22, y + 4, on);
			Hit h = hit(x + 26, y, w - 28, 19);
			if (h != null) {
				h.left = () -> {
					set.accept(!get.getAsBoolean());
					save();
				};
				h.tip = tip == null ? null : List.of(tip);
				if (h.contains(mouseX, mouseY)) {
					Ui.rr(g, x + 26, y, w - 28, 19, 3, Ui.C_HOVER);
				}
			}
		});
	}

	/** A row of equal-width chip buttons. */
	protected void buttons(Section s, String[] labels, Runnable[] actions, String @Nullable [] tips) {
		row(s, 19, (g, x, y, w) -> {
			int n = labels.length;
			int bw = (w - 16 - (n - 1) * 3) / n;
			for (int i = 0; i < n; i++) {
				int bx = x + 8 + i * (bw + 3);
				final Runnable act = actions[i];
				chip(g, bx, y + 2, bw, 14, labels[i], false, () -> {
					act.run();
					save();
				}, tips == null ? null : tips[i]);
			}
		});
	}

	/** Label on the left, live value on the right (read-only). */
	protected void info(Section s, String label, Supplier<String> value) {
		row(s, 14, (g, x, y, w) -> {
			String v = value.get();
			g.text(font, clip(label, w - 20 - font.width(v)), x + 8, y + 3, 0xFFB0B0C4, false);
			g.text(font, v, x + w - 8 - font.width(v), y + 3, Ui.C_SUB, false);
		});
	}

	/** Shows the key currently bound to a mapping (change it in Options > Controls). */
	protected void keyInfo(Section s, String label, KeyMapping key) {
		row(s, 15, (g, x, y, w) -> {
			String v = key.getTranslatedKeyMessage().getString();
			g.text(font, clip(label, w - 30 - font.width(v)), x + 8, y + 4, 0xFFB0B0C4, false);
			int kw = font.width(v) + 8;
			Ui.rrb(g, x + w - 8 - kw, y + 1, kw, 13, 3, 0xFF1E1E2A, Ui.C_CARD_BORDER);
			g.text(font, v, x + w - 4 - kw, y + 3, Ui.C_TEXT, false);
			Hit h = hit(x + 2, y, w - 4, 15);
			if (h != null) {
				h.tip = List.of("Rebind in Options > Controls > Key Binds");
			}
		});
	}

	/** Small grey wrapped note. */
	protected void note(Section s, String text) {
		row(s, 4 + 10 * Math.max(1, estimateLines(text)), (g, x, y, w) -> {
			List<String> ls = wrap(text, w - 16);
			for (int i = 0; i < ls.size(); i++) {
				g.text(font, ls.get(i), x + 8, y + 2 + i * 10, 0xFF6C6C84, false);
			}
		});
	}

	private int estimateLines(String text) {
		// card width is unknown while building; assume a narrow card so the row is never too short
		return wrap(text, 150).size();
	}

	/** Text field row (label above, dark rounded input below). */
	protected void textField(Section s, String label, Supplier<String> get, Consumer<String> set, String hint, int maxLen, @Nullable String tip) {
		EditBox box = new EditBox(font, 0, 0, 100, 10, Component.literal(label));
		box.setBordered(false);
		box.setMaxLength(maxLen);
		box.setHint(Component.literal(hint).withStyle(ChatFormatting.DARK_GRAY));
		box.setValue(get.get());
		box.setResponder(v -> {
			set.accept(v);
			save();
		});
		box.setVisible(false);
		addRenderableWidget(box);
		fields.add(box);
		row(s, 32, (g, x, y, w) -> {
			g.text(font, clip(label, w - 16), x + 8, y + 3, Ui.C_TEXT, false);
			int fx = x + 8, fy = y + 14, fw = w - 16;
			Ui.rrb(g, fx, fy, fw, 16, 5, 0xFF14141C, box.isFocused() ? Ui.C_ACCENT : Ui.C_CARD_BORDER);
			box.setX(fx + 5);
			box.setY(fy + 4);
			box.setWidth(fw - 10 - (box.getValue().isEmpty() ? 0 : 10));
			boolean inView = fy >= clipY0 && fy + 16 <= clipY1;
			final int cy0 = clipY0, cy1 = clipY1;
			box.setVisible(inView);
			Hit h = hit(fx, fy, fw, 16);
			if (h != null) {
				RECTS.put("field:" + label, new int[]{h.x, h.y, h.w, h.h});
				h.left = () -> {
					if (!inView) {
						// only partly scrolled into view: bring it fully in, otherwise it could not take typing
						if (fy < cy0) {
							scroll = Math.max(0, scroll - (cy0 - fy) - 4);
						} else if (fy + 16 > cy1) {
							scroll += fy + 16 - cy1 + 4;
						}
					}
					setFocused(box);
					box.setFocused(true);
				};
				h.tip = tip == null ? null : List.of(tip);
			}
			if (!box.getValue().isEmpty()) {
				g.text(font, "×", fx + fw - 10, fy + 4, Ui.C_SUB, false);
				Hit c = hit(fx + fw - 12, fy, 12, 16);
				if (c != null) {
					c.left = () -> box.setValue("");
				}
			}
		});
	}

	// ============================================================================================ drawing helpers for subclasses
	protected void drawSwitch(GuiGraphicsExtractor g, int x, int y, boolean on) {
		Ui.rr(g, x, y, 22, 11, 5, on ? Ui.C_ACCENT : Ui.C_OFF);
		Ui.rr(g, on ? x + 12 : x + 2, y + 2, 7, 7, 3, 0xFFFFFFFF);
	}

	/** Entity ESP's quick-button chip. */
	protected @Nullable Hit chip(GuiGraphicsExtractor g, int x, int y, int w, int h, String label, boolean selected, @Nullable Runnable onClick, @Nullable String tip) {
		Hit hh = hit(x, y, w, h);
		boolean hov = hh != null && hh.contains(mouseX, mouseY);
		int fill = selected ? Ui.C_ACCENT : (hov ? 0xFF2B2B3B : 0xFF1E1E2A);
		int border = selected ? 0xFF7FAAFF : (hov ? 0xFF4A4A62 : Ui.C_CARD_BORDER);
		Ui.rrb(g, x, y, w, h, 4, fill, border);
		String t = clip(label, w - 4);
		g.text(font, t, x + (w - font.width(t)) / 2, y + (h - 8) / 2, selected || hov ? 0xFFFFFFFF : Ui.C_TEXT, false);
		if (hh != null) {
			hh.left = onClick;
			hh.tip = tip == null ? null : List.of(tip);
		}
		return hh;
	}

	protected void scrollbar(GuiGraphicsExtractor g, int x, int y, int h, int total, int scr) {
		if (total <= h) {
			return;
		}
		Ui.rr(g, x, y, 3, h, 1, 0xFF1D1D28);
		int bh = Math.max(14, h * h / total);
		int by = y + (int) ((long) (h - bh) * scr / (total - h));
		Ui.rr(g, x, by, 3, bh, 1, 0xFF5A5A72);
	}

	/** Record a clickable rectangle, clipped to the current clip region; null when fully clipped. */
	protected @Nullable Hit hit(int x, int y, int w, int h) {
		int x0 = Math.max(x, clipX0), y0 = Math.max(y, clipY0), x1 = Math.min(x + w, clipX1), y1 = Math.min(y + h, clipY1);
		if (x1 <= x0 || y1 <= y0) {
			return null;
		}
		Hit hh = new Hit();
		hh.x = x0;
		hh.y = y0;
		hh.w = x1 - x0;
		hh.h = y1 - y0;
		(popup != null && inPopupDraw ? popupHits : hits).add(hh);
		return hh;
	}

	protected void setClip(int x0, int y0, int x1, int y1) {
		clipX0 = x0;
		clipY0 = y0;
		clipX1 = x1;
		clipY1 = y1;
	}

	protected void openColor(String title, IntSupplier get, IntConsumer set, @Nullable Runnable reset) {
		popup = new ColorTarget(title, get, set, reset);
	}

	protected String clip(String s, int maxW) {
		if (font.width(s) <= maxW) {
			return s;
		}
		String e = "…";
		int n = s.length();
		while (n > 0 && font.width(s.substring(0, n) + e) > maxW) {
			n--;
		}
		return s.substring(0, n) + e;
	}

	protected List<String> wrap(String text, int maxW) {
		List<String> out = new ArrayList<>();
		StringBuilder line = new StringBuilder();
		for (String word : text.split(" ")) {
			String test = line.isEmpty() ? word : line + " " + word;
			if (font.width(test) > maxW && !line.isEmpty()) {
				out.add(line.toString());
				line = new StringBuilder(word);
			} else {
				line = new StringBuilder(test);
			}
		}
		if (!line.isEmpty()) {
			out.add(line.toString());
		}
		return out;
	}

	public static String fmt(double d) {
		return d == Math.rint(d) ? Long.toString((long) d) : String.format(Locale.ROOT, "%.1f", d);
	}

	public static String pretty(Object v) {
		String s = String.valueOf(v).replace('_', ' ').toLowerCase(Locale.ROOT);
		return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
	}

	// ============================================================================================ lifecycle
	@Override
	protected void init() {
		sections.clear();
		fields.clear();
		pw = Math.min(width - 10, preferredWidth());
		ph = Math.min(height - 10, preferredHeight());
		px = (width - pw) / 2;
		py = (height - ph) / 2;
		int right = rightPaneWidth(pw);
		ly = py + 28;
		lh = ph - 28 - 18;
		lx = px + 8;
		if (right > 0) {
			lw = pw - 16 - 8 - right;
			rx = lx + lw + 8;
			rw = px + pw - 8 - rx;
		} else {
			lw = pw - 16;
			rx = px + pw - 8;
			rw = 0;
		}
		ry = ly;
		rh = lh;
		build();
		initRightPane();
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public void removed() {
		save();
	}

	@Override
	public void onClose() {
		Minecraft.getInstance().gui.setScreen(parent);
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor g) { int mx = g.mouseX(); int my = g.mouseY(); float a = g.partialTicks();
		mouseX = mx;
		mouseY = my;
		hits.clear();
		popupHits.clear();
		RECTS.clear();
		inPopupDraw = false;
		g.fill(0, 0, width, height, Ui.C_DIM);
		Ui.rrb(g, px - 1, py - 1, pw + 2, ph + 2, 6, Ui.C_PANEL, Ui.C_PANEL_BORDER);
		setClip(0, 0, width, height);
		drawHeader(g);
		drawCards(g);
		if (rw > 0) {
			setClip(rx, ry, rx + rw, ry + rh);
			drawRightPane(g);
			setClip(0, 0, width, height);
		}
		drawFooter(g);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g) { int mx = g.mouseX(); int my = g.mouseY(); float a = g.partialTicks();
		super.extractRenderState(g);
		setClip(0, 0, width, height);
		if (popup != null) {
			drawPopup(g);
		}
		drawTooltip(g);
	}

	private void drawHeader(GuiGraphicsExtractor g) {
		Ui.rr(g, px + 8, py + 8, 3, 12, 1, Ui.C_ACCENT);
		Component t = Component.literal(titleText).withStyle(ChatFormatting.BOLD);
		g.text(font, t, px + 16, py + 10, Ui.C_TEXT, false);
		int cx = px + pw - 22;
		int subX = px + 16 + font.width(t) + 8;
		int subMax = cx - subX - (masterGet != null ? 70 : 8);
		String sub = subtitle();
		if (!sub.isEmpty() && subMax > 20) {
			g.text(font, clip(sub, subMax), subX, py + 10, Ui.C_SUB, false);
		}
		boolean closeHover = mouseX >= cx && mouseX < cx + 14 && mouseY >= py + 6 && mouseY < py + 20;
		Ui.rr(g, cx, py + 6, 14, 14, 4, closeHover ? 0xFF5A2D35 : 0xFF23232F);
		g.text(font, "×", cx + 4, py + 9, closeHover ? 0xFFFF8080 : Ui.C_SUB, false);
		Hit ch = hit(cx, py + 6, 14, 14);
		if (ch != null) {
			ch.left = this::onClose;
		}
		if (masterGet != null && masterSet != null) {
			boolean on = masterGet.getAsBoolean();
			String lab = on ? "ON" : "OFF";
			int sx = cx - 8 - 22;
			drawSwitch(g, sx, py + 8, on);
			g.text(font, lab, sx - 6 - font.width(lab), py + 10, on ? Ui.C_GOOD : Ui.C_SUB, false);
			Hit mh = hit(sx - 6 - font.width(lab) - 4, py + 4, font.width(lab) + 38, 18);
			if (mh != null) {
				final Consumer<Boolean> set = masterSet;
				final BooleanSupplier get = masterGet;
				mh.left = () -> {
					set.accept(!get.getAsBoolean());
					save();
				};
				mh.tip = masterTip == null ? null : List.of(masterTip);
			}
		}
		g.fill(px + 8, py + 25, px + pw - 8, py + 26, 0xFF23232F);
	}

	private void drawCards(GuiGraphicsExtractor g) {
		boolean twoCols = rw == 0 && lw >= 300 && sections.size() > 1;
		int cols = twoCols ? 2 : 1;
		int[] colH = new int[cols];
		int[] place = new int[sections.size()];
		int[] placeY = new int[sections.size()];
		for (int i = 0; i < sections.size(); i++) {
			int c = 0;
			for (int k = 1; k < cols; k++) {
				if (colH[k] < colH[c]) {
					c = k;
				}
			}
			place[i] = c;
			placeY[i] = colH[c];
			colH[c] += sections.get(i).height() + 5;
		}
		int total = 0;
		for (int h : colH) {
			total = Math.max(total, h);
		}
		content = total;
		scroll = Math.max(0, Math.min(scroll, Math.max(0, total - lh)));
		int avail = lw - (total > lh ? 6 : 0);
		int cw = cols == 2 ? (avail - 6) / 2 : avail;
		for (EditBox b : fields) {
			b.setVisible(false); // text rows re-show their box when drawn in view
		}
		g.enableScissor(lx, ly, lx + lw, ly + lh);
		setClip(lx, ly, lx + lw, ly + lh);
		for (int i = 0; i < sections.size(); i++) {
			Section s = sections.get(i);
			int x = lx + place[i] * (cw + 6);
			int y = ly - scroll + placeY[i];
			int h = s.height();
			boolean visible = y + h > ly - 2 && y < ly + lh + 2;
			if (visible) {
				Ui.rrb(g, x, y, cw, h, 5, Ui.C_CARD, Ui.C_CARD_BORDER);
				g.text(font, s.title, x + 8, y + 6, Ui.C_ACCENT, false);
			}
			int ry2 = y + 20;
			for (Row r : s.rows) {
				if (visible && ry2 + r.h > ly - 2 && ry2 < ly + lh + 2) {
					r.draw.draw(g, x, ry2, cw);
				}
				ry2 += r.h;
			}
		}
		g.disableScissor();
		scrollbar(g, lx + lw - 3, ly, lh, total, scroll);
		setClip(0, 0, width, height);
	}

	private void drawFooter(GuiGraphicsExtractor g) {
		int fy = py + ph - 14;
		g.fill(px + 8, fy - 3, px + pw - 8, fy - 2, 0xFF23232F);
		String r = footerRight();
		int rwid = font.width(r);
		g.text(font, clip(footerLeft(), pw - 30 - rwid), px + 10, fy + 2, 0xFF6C6C84, false);
		g.text(font, r, px + pw - 10 - rwid, fy + 2, Ui.C_SUB, false);
	}

	// ============================================================================================ colour popup
	private static final int[] PALETTE = {
		0xFF5252, 0xFF8A50, 0xFFD740, 0xC6FF00, 0x69F0AE, 0x1DE9B6, 0x4FC3F7, 0x4F8CFF, 0x7C4DFF, 0xE040FB, 0xFF4081, 0xFFFFFF,
		0xB71C1C, 0xE65100, 0xF9A825, 0x7CB342, 0x00A152, 0x00ACC1, 0x0277BD, 0x303F9F, 0x6A1B9A, 0x880E4F, 0x9E9E9E, 0x424242
	};

	private void drawPopup(GuiGraphicsExtractor g) {
		ColorTarget t = popup;
		inPopupDraw = true;
		g.nextStratum();
		g.fill(0, 0, width, height, 0x99000000);
		hits.clear();
		setClip(0, 0, width, height);
		int w = 12 * 13 + 14, h = 98;
		int x = (width - w) / 2, y = (height - h) / 2;
		Ui.rrb(g, x, y, w, h, 6, 0xFF14141C, 0xFF3A3A50);
		g.text(font, clip(t.title, w - 50), x + 8, y + 7, Ui.C_TEXT, false);
		int cur = t.get.getAsInt() & 0xFFFFFF;
		Ui.rrb(g, x + w - 8 - 24, y + 5, 24, 12, 4, 0xFF000000 | cur, 0xFF3A3A50);
		for (int i = 0; i < PALETTE.length; i++) {
			int sx = x + 7 + (i % 12) * 13, sy = y + 22 + (i / 12) * 13;
			int c = PALETTE[i];
			Ui.rrb(g, sx, sy, 11, 11, 3, 0xFF000000 | c, c == cur ? 0xFFFFFFFF : Ui.mix(0xFF000000 | c, 0xFF000000, 0.5f));
			Hit hh = hit(sx, sy, 11, 11);
			if (hh != null) {
				hh.left = () -> {
					t.set.accept(c);
					save();
				};
			}
		}
		int hx = x + 7, hy = y + 52, hw = w - 14;
		for (int i = 0; i < hw; i++) {
			g.fill(hx + i, hy, hx + i + 1, hy + 10, 0xFF000000 | Ui.hsv(i / (float) hw, 0.85f, 1f));
		}
		Hit hue = hit(hx, hy - 2, hw, 14);
		if (hue != null) {
			hue.trackX = hx;
			hue.trackW = hw;
			hue.drag = fr -> {
				t.set.accept(Ui.hsv((float) Math.max(0, Math.min(0.999, fr)), 0.85f, 1f));
				save();
			};
			hue.left = () -> {
			};
		}
		g.text(font, "Hue", hx, hy + 13, Ui.C_SUB, false);
		int by = y + h - 18;
		if (t.reset != null) {
			Ui.rrb(g, x + 7, by, 70, 13, 4, 0xFF1E1E2A, Ui.C_CARD_BORDER);
			g.text(font, "Reset", x + 7 + (70 - font.width("Reset")) / 2, by + 3, Ui.C_TEXT, false);
			Hit rh = hit(x + 7, by, 70, 13);
			if (rh != null) {
				rh.left = () -> {
					t.reset.run();
					save();
				};
			}
		}
		Ui.rrb(g, x + w - 7 - 70, by, 70, 13, 4, Ui.C_ACCENT, 0xFF7FAAFF);
		g.text(font, "Done", x + w - 7 - 70 + (70 - font.width("Done")) / 2, by + 3, 0xFFFFFFFF, false);
		Hit dh = hit(x + w - 77, by, 70, 13);
		if (dh != null) {
			dh.left = () -> popup = null;
		}
		inPopupDraw = false;
		popupRect[0] = x;
		popupRect[1] = y;
		popupRect[2] = w;
		popupRect[3] = h;
	}

	private void drawTooltip(GuiGraphicsExtractor g) {
		if (dragging != null) {
			return;
		}
		List<Hit> src = popup != null ? popupHits : hits;
		Hit over = find(src, mouseX, mouseY);
		if (over == null || over.tip == null || over.tip.isEmpty()) {
			return;
		}
		int w = 0;
		for (String s : over.tip) {
			w = Math.max(w, font.width(s));
		}
		int h = over.tip.size() * 10 + 6;
		int x = Math.max(2, Math.min(mouseX + 10, width - w - 10));
		int y = Math.min(mouseY + 10, height - h - 4);
		g.nextStratum();
		Ui.rrb(g, x, y, w + 8, h, 4, 0xF0101018, 0xFF3A3A50);
		for (int i = 0; i < over.tip.size(); i++) {
			g.text(font, over.tip.get(i), x + 4, y + 4 + i * 10, i == 0 ? 0xFFFFFFFF : Ui.C_SUB, false);
		}
	}

	// ============================================================================================ input
	private static @Nullable Hit find(List<Hit> list, double mx, double my) {
		for (int i = list.size() - 1; i >= 0; i--) {
			if (list.get(i).contains(mx, my)) {
				return list.get(i);
			}
		}
		return null;
	}

	private @Nullable EditBox fieldAt(double mx, double my) {
		for (net.minecraft.client.gui.components.events.GuiEventListener l : children()) {
			if (l instanceof EditBox b && b.isVisible() && mx >= b.getX() - 6 && mx < b.getX() + b.getWidth() + 4 && my >= b.getY() - 4 && my < b.getY() + 12) {
				return b;
			}
		}
		return null;
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		double mx = event.x();
		double my = event.y();
		if (popup != null) {
			Hit h = find(popupHits, mx, my);
			if (h != null && event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
				if (h.left != null) {
					h.left.run();
				}
				if (h.drag != null) {
					dragging = h;
					h.drag.accept((mx - h.trackX) / Math.max(1, h.trackW));
				}
			} else if (h == null && (mx < popupRect[0] || mx > popupRect[0] + popupRect[2] || my < popupRect[1] || my > popupRect[1] + popupRect[3])) {
				popup = null;
			}
			return true;
		}
		EditBox field = fieldAt(mx, my);
		if (getFocused() instanceof EditBox focused && focused != field) {
			focused.setFocused(false);
			setFocused(null);
		}
		if (field != null) {
			setFocused(field);
			field.setFocused(true);
			super.mouseClicked(event, doubleClick);
			// the clear "×" sits next to the box, so still allow hits to its right
			Hit clear = find(hits, mx, my);
			if (clear != null && mx > field.getX() + field.getWidth() + 2 && clear.left != null && event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
				clear.left.run();
			}
			return true;
		}
		Hit h = find(hits, mx, my);
		if (h != null) {
			if (event.button() == InputConstants.MOUSE_BUTTON_LEFT && h.left != null) {
				h.left.run();
			}
			if (event.button() == InputConstants.MOUSE_BUTTON_RIGHT && h.right != null) {
				h.right.run();
			}
			if (event.button() == InputConstants.MOUSE_BUTTON_LEFT && h.drag != null) {
				dragging = h;
				h.drag.accept((mx - h.trackX) / Math.max(1, h.trackW));
			}
			return true;
		}
		return mx >= px && mx < px + pw && my >= py && my < py + ph || super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
		if (dragging != null && dragging.drag != null) {
			dragging.drag.accept((event.x() - dragging.trackX) / Math.max(1, dragging.trackW));
			return true;
		}
		return super.mouseDragged(event, dx, dy);
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		if (dragging != null) {
			dragging = null;
			save();
			return true;
		}
		return super.mouseReleased(event);
	}

	@Override
	public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
		if (popup != null) {
			return true;
		}
		if (rw > 0 && x >= rx && x < rx + rw && y >= ry && y < ry + rh && scrollRightPane(x, y, scrollY)) {
			return true;
		}
		int step = (int) Math.round(-scrollY * 20);
		scroll = Math.max(0, Math.min(Math.max(0, content - lh), scroll + step));
		return true;
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		boolean typing = getFocused() instanceof EditBox b && b.isFocused();
		if (event.key() == InputConstants.KEY_ESCAPE) {
			if (popup != null) {
				popup = null;
				return true;
			}
			if (typing) {
				getFocused().setFocused(false);
				setFocused(null);
				return true;
			}
			onClose();
			return true;
		}
		if (!typing) {
			if (isOpenKey(event)) {
				popup = null;
				onClose();
				return true;
			}
			if (extraKey(event)) {
				return true;
			}
		}
		return super.keyPressed(event);
	}

	// ============================================================================================ big buttons (Schematic Builder)
	/** Where each id'd button was drawn last frame (gui coordinates x, y, w, h). Used by the game tests to click real buttons. */
	public static final java.util.Map<String, int[]> RECTS = new java.util.concurrent.ConcurrentHashMap<>();

	/** One big button: id (for tests), live label, action, enabled check, selected check, tooltip. */
	public record Btn(String id, Supplier<String> label, Runnable action, @Nullable BooleanSupplier enabled, @Nullable BooleanSupplier selected, @Nullable String tip) {
		public static Btn of(String id, String label, Runnable action, @Nullable String tip) {
			return new Btn(id, () -> label, action, null, null, tip);
		}
	}

	/** Draws a big (20 px) button and records its rect under id. Disabled buttons are greyed and do nothing. */
	protected void bigButton(GuiGraphicsExtractor g, int x, int y, int w, int h, Btn b) {
		boolean en = b.enabled() == null || b.enabled().getAsBoolean();
		boolean sel = b.selected() != null && b.selected().getAsBoolean();
		String label = b.label().get();
		if (en) {
			chip(g, x, y, w, h, label, sel, () -> {
				b.action().run();
				save();
			}, b.tip());
		} else {
			Ui.rrb(g, x, y, w, h, 4, 0xFF16161E, 0xFF22222C);
			String t = clip(label, w - 4);
			g.text(font, t, x + (w - font.width(t)) / 2, y + (h - 8) / 2, 0xFF55556A, false);
			Hit hh = hit(x, y, w, h);
			if (hh != null && b.tip() != null) {
				hh.tip = List.of(b.tip());
			}
		}
		if (b.id() != null) {
			int x0 = Math.max(x, clipX0), y0 = Math.max(y, clipY0), x1 = Math.min(x + w, clipX1), y1 = Math.min(y + h, clipY1);
			if (x1 > x0 && y1 > y0) {
				RECTS.put(b.id(), new int[]{x0, y0, x1 - x0, y1 - y0});
			}
		}
	}

	/** A row of equal-width big buttons. */
	protected void bigButtons(Section s, Btn... buttons) {
		row(s, 24, (g, x, y, w) -> {
			int n = buttons.length;
			int bw = (w - 16 - (n - 1) * 4) / n;
			for (int i = 0; i < n; i++) {
				bigButton(g, x + 8 + i * (bw + 4), y + 2, bw, 20, buttons[i]);
			}
		});
	}

	/** Lets subclasses record a rect for an id (tests). */
	protected void rect(String id, int x, int y, int w, int h) {
		RECTS.put(id, new int[]{x, y, w, h});
	}
}
