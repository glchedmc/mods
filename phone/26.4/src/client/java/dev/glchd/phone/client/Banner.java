package dev.glchd.phone.client;

import dev.glchd.phone.client.ui.Ui;
import java.util.ArrayDeque;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** iPhone-style notification banners: slide down from the top of the screen, stay a few seconds, slide back up. */
public final class Banner {
	private record Item(String title, String body, boolean call) {
	}

	private static final ArrayDeque<Item> QUEUE = new ArrayDeque<>();
	private static Item cur;
	private static long shownAt;
	public static int shown;

	private Banner() {
	}

	public static void push(String title, String body, boolean call) {
		if (QUEUE.size() < 6) {
			QUEUE.add(new Item(title, body, call));
		}
	}

	private static final long IN = 260, OUT = 260;

	public static void draw(GuiGraphicsExtractor g, Font font, int screenW) {
		long now = System.currentTimeMillis();
		if (cur != null && now - shownAt > IN + hold(cur) + OUT) {
			cur = null;
		}
		if (cur == null) {
			cur = QUEUE.poll();
			if (cur == null) {
				return;
			}
			shownAt = now;
			shown++;
		}
		long t = now - shownAt;
		float slide = t < IN ? t / (float) IN : t > IN + hold(cur) ? 1f - (t - IN - hold(cur)) / (float) OUT : 1f;
		slide = Math.max(0f, Math.min(1f, slide));
		float ease = 1f - (1f - slide) * (1f - slide);
		int w = Math.min(screenW - 12, 190), h = 30;
		int x = (screenW - w) / 2;
		int y = Math.round(-h - 4 + (h + 10) * ease);
		Ui.rrb(g, x, y, w, h, 8, 0xF01C1C1E, 0xFF48484A);
		int ic = cur.call ? PhoneScreen.GREEN : cur.title.equals("Messages") ? PhoneScreen.GREEN : PhoneScreen.BLUE;
		Ui.rr(g, x + 5, y + 6, 18, 18, 5, ic);
		g.text(font, cur.call ? "\u260E" : cur.title.equals("Messages") ? "\u2709" : "!", x + 11, y + 11, 0xFFFFFFFF, false);
		g.text(font, font.plainSubstrByWidth(cur.title.toUpperCase(), w - 36), x + 29, y + 6, 0xFF8E8E93, false);
		g.text(font, font.plainSubstrByWidth(cur.body, w - 36), x + 29, y + 17, 0xFFFFFFFF, false);
	}

	private static long hold(Item i) {
		return i.call ? 6000 : 3600;
	}
}
