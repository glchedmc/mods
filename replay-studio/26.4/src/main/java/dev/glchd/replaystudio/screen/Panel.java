package dev.glchd.replaystudio.screen;

import com.mojang.blaze3d.platform.InputConstants;
import dev.glchd.replaystudio.ui.Ui;
import java.util.ArrayList;
import java.util.List;
import java.util.function.DoubleConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/**
 * Immediate-mode base for the gallery and the editor, in the same dark glass style as ThemedScreen: everything is drawn by
 * hand each frame and clicks are hit-tested against the regions recorded while drawing.
 */
public abstract class Panel extends Screen {
	protected final @Nullable Screen parent;
	protected int mouseX, mouseY;
	private final List<Hit> hits = new ArrayList<>();
	private final List<Hit> lastHits = new ArrayList<>();
	protected @Nullable Hit dragging;
	private int clipX0, clipY0, clipX1 = 100000, clipY1 = 100000;

	public interface Drag {
		void at(double mx, double my);
	}

	public static final class Hit {
		public int x, y, w, h;
		public @Nullable Runnable left, right, release;
		public @Nullable Drag drag;
		public @Nullable String tip;

		public boolean contains(double mx, double my) {
			return mx >= x && mx < x + w && my >= y && my < y + h;
		}
	}

	protected Panel(String title, @Nullable Screen parent) {
		super(Component.literal(title));
		this.parent = parent;
	}

	protected abstract void draw(GuiGraphicsExtractor g);

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public void onClose() {
		Minecraft.getInstance().gui.setScreen(parent);
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor g) { int mx = g.mouseX(); int my = g.mouseY(); float a = g.partialTicks();
		// no blur or dim: subclasses draw their own backdrop (the editor shows the world)
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g) { int mx = g.mouseX(); int my = g.mouseY(); float a = g.partialTicks();
		mouseX = mx;
		mouseY = my;
		hits.clear();
		clip(0, 0, width, height);
		draw(g);
		lastHits.clear();
		lastHits.addAll(hits);
		Hit h = find(mx, my);
		if (h != null && h.tip != null && dragging == null) {
			tooltip(g, h.tip, mx, my);
		}
	}

	protected void clip(int x0, int y0, int x1, int y1) {
		clipX0 = x0;
		clipY0 = y0;
		clipX1 = x1;
		clipY1 = y1;
	}

	/** Records a clickable region (clipped to the current clip rectangle); null when it's fully outside. */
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
		hits.add(hh);
		return hh;
	}

	protected @Nullable Hit find(double mx, double my) {
		for (int i = lastHits.size() - 1; i >= 0; i--) {
			if (lastHits.get(i).contains(mx, my)) {
				return lastHits.get(i);
			}
		}
		return null;
	}

	protected boolean hover(int x, int y, int w, int h) {
		return mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + h && mouseX >= clipX0 && mouseX < clipX1 && mouseY >= clipY0 && mouseY < clipY1;
	}

	// ============================================================================================ widgets
	protected String clipText(String s, int maxW) {
		if (font.width(s) <= maxW) {
			return s;
		}
		String e = "...";
		while (!s.isEmpty() && font.width(s + e) > maxW) {
			s = s.substring(0, s.length() - 1);
		}
		return s + e;
	}

	protected void label(GuiGraphicsExtractor g, String s, int x, int y, int color) {
		g.text(font, s, x, y, color, false);
	}

	protected void centered(GuiGraphicsExtractor g, String s, int cx, int y, int color) {
		g.text(font, s, cx - font.width(s) / 2, y, color, false);
	}

	/** Chip button; selected draws in the accent colour, disabled in grey. */
	protected @Nullable Hit button(GuiGraphicsExtractor g, int x, int y, int w, int h, String text, boolean selected, boolean enabled, @Nullable Runnable click,
		@Nullable String tip) {
		boolean hov = enabled && hover(x, y, w, h);
		int fill = !enabled ? 0xFF16161D : selected ? Ui.C_ACCENT : hov ? 0xFF2A2A3A : 0xFF1D1D28;
		int border = selected ? 0x667FAAFF : hov ? 0xFF3E3E54 : 0xFF2A2A38;
		// pill shape: fully rounded ends
		Ui.rrb(g, x, y, w, h, Math.min(w, h) / 2, fill, border);
		if (selected && enabled && h >= 12) {
			g.fill(x + h / 2, y + 1, x + w - h / 2, y + 2, 0x33FFFFFF);
		}
		String t = clipText(text, w - 4);
		g.text(font, t, x + (w - font.width(t)) / 2, y + (h - 8) / 2, !enabled ? 0xFF5A5A6E : selected || hov ? 0xFFFFFFFF : Ui.C_TEXT, false);
		Hit hh = hit(x, y, w, h);
		if (hh != null) {
			hh.left = enabled ? click : null;
			hh.tip = tip;
		}
		return hh;
	}

	/** Horizontal slider: label left, value right, track below. onChange gets values already snapped to step. */
	protected void slider(GuiGraphicsExtractor g, int x, int y, int w, String text, double min, double max, double step, double value, String shown,
		DoubleConsumer onChange, @Nullable String tip) {
		g.text(font, clipText(text, w - font.width(shown) - 6), x, y, Ui.C_TEXT, false);
		g.text(font, shown, x + w - font.width(shown), y, Ui.C_SUB, false);
		int ty = y + 12;
		double f = (Math.max(min, Math.min(max, value)) - min) / (max - min);
		Ui.rr(g, x, ty + 1, w, 3, 1, Ui.C_TRACK);
		Ui.rr(g, x, ty + 1, Math.max(3, (int) (w * f)), 3, 1, Ui.C_ACCENT);
		int kx = x + (int) (w * f);
		boolean kh = hover(x - 3, y, w + 6, 20);
		int kr = kh ? 5 : 4;
		Ui.rr(g, kx - kr - 1, ty + 2 - kr - 1 + 1, (kr + 1) * 2, (kr + 1) * 2, kr + 1, 0x40000000);
		Ui.rr(g, kx - kr, ty + 2 - kr + 1, kr * 2, kr * 2, kr, 0xFFFFFFFF);
		Ui.rr(g, kx - 1, ty + 1, 2, 2, 1, kh ? Ui.C_ACCENT : 0xFFB9C8EA);
		Hit hh = hit(x - 3, y, w + 6, 20);
		if (hh != null) {
			hh.tip = tip;
			Drag d = (mx, my) -> {
				double nf = Math.max(0, Math.min(1, (mx - x) / w));
				double v = min + nf * (max - min);
				if (step > 0) {
					v = Math.round(v / step) * step;
				}
				onChange.accept(Math.max(min, Math.min(max, v)));
			};
			hh.drag = d;
		}
	}

	protected void toggle(GuiGraphicsExtractor g, int x, int y, int w, String text, boolean on, Runnable flip, @Nullable String tip) {
		boolean hov = hover(x, y, w, 14);
		if (hov) {
			Ui.rr(g, x - 2, y - 1, w + 4, 15, 3, Ui.C_HOVER);
		}
		g.text(font, clipText(text, w - 28), x, y + 3, on ? Ui.C_TEXT : 0xFFB0B0C4, false);
		int sx = x + w - 22;
		Ui.rr(g, sx, y + 1, 22, 11, 5, on ? Ui.C_ACCENT : Ui.C_OFF);
		if (!on) Ui.rr(g, sx + 1, y + 2, 20, 9, 4, 0xFF23232F);
		Ui.rr(g, on ? sx + 12 : sx + 2, y + 3, 7, 7, 3, on ? 0xFFFFFFFF : 0xFFC8C8D8);
		Hit hh = hit(x, y, w, 14);
		if (hh != null) {
			hh.left = flip;
			hh.tip = tip;
		}
	}

	protected void header(GuiGraphicsExtractor g, int x, int y, int w, String text) {
		Ui.rr(g, x, y + 1, 2, 8, 1, Ui.C_ACCENT);
		g.text(font, text, x + 6, y + 1, Ui.C_TEXT, false);
		g.fill(x + 6 + font.width(text) + 4, y + 5, x + w, y + 6, 0x662A2A38);
	}

	protected List<String> wrap(String text, int maxW) {
		List<String> out = new ArrayList<>();
		StringBuilder line = new StringBuilder();
		for (String word : text.split(" ")) {
			String tryLine = line.isEmpty() ? word : line + " " + word;
			if (font.width(tryLine) > maxW && !line.isEmpty()) {
				out.add(line.toString());
				line = new StringBuilder(word);
			} else {
				line = new StringBuilder(tryLine);
			}
		}
		if (!line.isEmpty()) {
			out.add(line.toString());
		}
		return out;
	}

	protected void tooltip(GuiGraphicsExtractor g, String text, int mx, int my) {
		List<String> lines = wrap(text, 200);
		int w = 0;
		for (String l : lines) {
			w = Math.max(w, font.width(l));
		}
		int h = lines.size() * 10 + 6;
		int x = Math.min(mx + 10, width - w - 12), y = Math.min(my + 12, height - h - 4);
		Ui.rrb(g, x, y, w + 10, h, 4, 0xF0101018, 0xFF3A3A4E);
		for (int i = 0; i < lines.size(); i++) {
			g.text(font, lines.get(i), x + 5, y + 4 + i * 10, Ui.C_TEXT, false);
		}
	}

	// ============================================================================================ input
	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		double mx = event.x(), my = event.y();
		Hit h = find(mx, my);
		if (h != null) {
			if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
				if (h.left != null) {
					h.left.run();
				}
				if (h.drag != null) {
					dragging = h;
					h.drag.at(mx, my);
				}
				return true;
			}
			if (event.button() == InputConstants.MOUSE_BUTTON_RIGHT && h.right != null) {
				h.right.run();
				return true;
			}
		}
		return clickEmpty(mx, my, event.button(), doubleClick);
	}

	/** Click that hit no widget (the editor's viewport). */
	protected boolean clickEmpty(double mx, double my, int button, boolean doubleClick) {
		return false;
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
		if (dragging != null && dragging.drag != null) {
			dragging.drag.at(event.x(), event.y());
			return true;
		}
		return dragEmpty(event.x(), event.y(), event.button(), dx, dy);
	}

	protected boolean dragEmpty(double mx, double my, int button, double dx, double dy) {
		return false;
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		if (dragging != null) {
			Hit d = dragging;
			dragging = null;
			if (d.release != null) {
				d.release.run();
			}
			return true;
		}
		return releaseEmpty(event.button());
	}

	protected boolean releaseEmpty(int button) {
		return false;
	}
}
