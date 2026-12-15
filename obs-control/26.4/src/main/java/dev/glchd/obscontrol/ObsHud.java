package dev.glchd.obscontrol;

import dev.glchd.obscontrol.ui.Ui;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** REC dot + timer, streaming indicator, toasts and the Shorts frame. Elements fade and slide in; all state is read from volatile snapshots. */
public final class ObsHud {
	public enum Elem { REC, STREAM, TOAST }

	private record Toast(String text, int color, long born, long life) {
	}

	private static final List<Toast> TOASTS = new CopyOnWriteArrayList<>();
	private static float recA, streamA;
	private static long lastNs;
	private static long lastNotConnected;

	private ObsHud() {
	}

	// ============================================================================================ toasts (any thread)
	public static void toast(String text, int color) {
		long now = System.currentTimeMillis();
		for (Toast t : TOASTS) {
			if (t.text().equals(text) && now - t.born() < 1500) {
				return;
			}
		}
		TOASTS.add(new Toast(text, color, now, 3200));
		while (TOASTS.size() > 4) {
			TOASTS.remove(0);
		}
	}

	public static void clipToast(String label) {
		if (ObsConfig.get().showClipToast) {
			toast("Clipped: " + label, Ui.C_GOOD);
		}
	}

	/** One quiet message, at most every few seconds, only when the player pressed something that needs OBS. */
	public static void notConnected() {
		long now = System.currentTimeMillis();
		if (now - lastNotConnected > 4000) {
			lastNotConnected = now;
			toast("OBS not connected", Ui.C_WARN);
		}
	}

	// ============================================================================================ layout
	private static String recLabel() {
		return ObsClient.I.recPaused ? "PAUSED" : "REC";
	}

	/** {width, height} of an element. */
	public static int[] size(Font font, Elem e, String toastText) {
		ObsConfig c = ObsConfig.get();
		switch (e) {
			case REC -> {
				int w = 7 + 8 + 5 + font.width("REC") + 8;
				if (c.showTimer) {
					w += 6 + font.width("00:00:00");
				}
				return new int[]{w, 16};
			}
			case STREAM -> {
				return new int[]{7 + 8 + 5 + font.width("LIVE") + 8, 16};
			}
			default -> {
				return new int[]{font.width(toastText) + 24, 18};
			}
		}
	}

	/** Top-left corner of an element for a screen of this size. */
	public static int[] pos(Font font, Elem e, int W, int H, String toastText) {
		ObsConfig c = ObsConfig.get();
		int[] s = size(font, e, toastText);
		double fx, fy;
		switch (e) {
			case REC -> {
				fx = c.recX;
				fy = c.recY;
			}
			case STREAM -> {
				fx = c.streamX;
				fy = c.streamY;
			}
			default -> {
				fx = c.toastX;
				fy = c.toastY;
			}
		}
		int x = (int) Math.round(fx * W) - (e == Elem.TOAST ? s[0] / 2 : 0);
		int y = (int) Math.round(fy * H);
		x = Math.max(2, Math.min(W - s[0] - 2, x));
		y = Math.max(2, Math.min(H - s[1] - 2, y));
		return new int[]{x, y};
	}

	// ============================================================================================ drawing
	private static float ease(float t) {
		t = Math.max(0f, Math.min(1f, t));
		return t * t * (3f - 2f * t);
	}

	private static float approach(float cur, float target, float dt) {
		float next = cur + (target - cur) * Math.min(1f, dt * 11f);
		return Math.abs(next - target) < 0.01f ? target : next;
	}

	/** Draws one element at x, y. a = visibility 0..1 (fades and slides). */
	public static void drawElem(GuiGraphicsExtractor g, Font font, Elem e, int x, int y, float a, String toastText, int toastColor) {
		if (a <= 0.02f) {
			return;
		}
		float k = ease(a);
		int[] s = size(font, e, toastText);
		int w = s[0], h = s[1];
		long ms = System.currentTimeMillis();
		int bg = Ui.alpha(Ui.C_PANEL, k);
		int border = Ui.alpha(Ui.C_PANEL_BORDER, k);
		boolean text = k > 0.12f;
		switch (e) {
			case REC -> {
				int dx = Math.round((1f - k) * -14f);
				boolean paused = ObsClient.I.recPaused;
				float pulse = paused ? 1f : 0.65f + 0.35f * (float) Math.sin(ms / 300.0);
				Ui.rrb(g, x + dx, y, w, h, 4, bg, border);
				Ui.rr(g, x + dx + 7, y + 4, 8, 8, 4, Ui.alpha(paused ? Ui.C_WARN : 0xFFFF4444, k * pulse));
				if (text) {
					g.text(font, recLabel(), x + dx + 20, y + 4, Ui.alpha(Ui.C_TEXT, k), false);
					if (ObsConfig.get().showTimer) {
						String t = LauncherLink.timecode(ObsClient.I.recordingMillis());
						g.text(font, t, x + dx + w - 8 - font.width(t), y + 4, Ui.alpha(Ui.C_SUB, k), false);
					}
				}
			}
			case STREAM -> {
				int dx = Math.round((1f - k) * -14f);
				float pulse = 0.65f + 0.35f * (float) Math.sin(ms / 400.0);
				Ui.rrb(g, x + dx, y, w, h, 4, bg, border);
				Ui.rr(g, x + dx + 7, y + 4, 8, 8, 4, Ui.alpha(0xFF9B6BFF, k * pulse));
				if (text) {
					g.text(font, "LIVE", x + dx + 20, y + 4, Ui.alpha(Ui.C_TEXT, k), false);
				}
			}
			default -> {
				int dy = Math.round((1f - k) * -8f);
				Ui.rrb(g, x, y + dy, w, h, 5, bg, border);
				Ui.rr(g, x + 3, y + dy + 4, 2, h - 8, 1, Ui.alpha(toastColor, k));
				if (text) {
					g.text(font, toastText, x + 11, y + dy + 5, Ui.alpha(Ui.C_TEXT, k), false);
				}
			}
		}
	}

	public static void render(GuiGraphicsExtractor g) { net.minecraft.client.DeltaTracker delta = g.deltaTracker();
		Minecraft mc = Minecraft.getInstance();
		ObsConfig c = ObsConfig.get();
		long ns = System.nanoTime();
		float dt = lastNs == 0 ? 0.016f : Math.min(0.1f, (ns - lastNs) / 1e9f);
		lastNs = ns;
		if (!c.enabled) {
			recA = 0;
			streamA = 0;
			return;
		}
		ObsClient o = ObsClient.I;
		recA = approach(recA, c.showRec && o.recording ? 1f : 0f, dt);
		streamA = approach(streamA, c.showStream && o.streaming ? 1f : 0f, dt);
		int W = g.guiWidth(), H = g.guiHeight();
		Font font = mc.font;
		if (!mc.gui.hud.isHidden()) {
			if (recA > 0.02f) {
				int[] p = pos(font, Elem.REC, W, H, "");
				drawElem(g, font, Elem.REC, p[0], p[1], recA, "", 0);
			}
			if (streamA > 0.02f) {
				int[] p = pos(font, Elem.STREAM, W, H, "");
				drawElem(g, font, Elem.STREAM, p[0], p[1], streamA, "", 0);
			}
			long now = System.currentTimeMillis();
			int i = 0;
			for (Toast t : TOASTS) {
				long age = now - t.born();
				if (age > t.life()) {
					TOASTS.remove(t);
					continue;
				}
				float in = Math.min(1f, age / 260f);
				float out = Math.min(1f, (t.life() - age) / 420f);
				int[] p = pos(font, Elem.TOAST, W, H, t.text());
				drawElem(g, font, Elem.TOAST, p[0], p[1] + i * 21, Math.min(in, out), t.text(), t.color());
				i++;
			}
		}
		drawShorts(g, W, H, c);
	}

	private static void drawShorts(GuiGraphicsExtractor g, int W, int H, ObsConfig c) {
		if (!c.shortsFrame || (c.shortsHideWhileRecording && ObsClient.I.recording)) {
			return;
		}
		int fw = Math.min(W, Math.round(H * 9f / 16f));
		int x0 = (W - fw) / 2, x1 = x0 + fw;
		int dim = Math.round(c.shortsDim / 100f * 255f) << 24;
		if (dim != 0) {
			g.fill(0, 0, x0, H, dim);
			g.fill(x1, 0, W, H, dim);
		}
		int line = 0xCC4F8CFF;
		g.fill(x0 - 1, 0, x0, H, line);
		g.fill(x1, 0, x1 + 1, H, line);
		if (c.shortsThirds) {
			int faint = 0x55FFFFFF;
			g.fill(x0 + fw / 3, 0, x0 + fw / 3 + 1, H, faint);
			g.fill(x0 + fw * 2 / 3, 0, x0 + fw * 2 / 3 + 1, H, faint);
			g.fill(x0, H / 3, x1, H / 3 + 1, faint);
			g.fill(x0, H * 2 / 3, x1, H * 2 / 3 + 1, faint);
		}
		if (c.shortsUiZones) {
			int zone = 0x30FF5050;
			g.fill(x0, H - H / 5, x1, H, zone);
			g.fill(x1 - fw * 14 / 100, H / 3, x1, H - H / 5, zone);
			Font font = Minecraft.getInstance().font;
			g.text(font, "title / caption", x0 + 4, H - H / 5 + 3, 0x99FFFFFF, false);
			g.text(font, "buttons", x1 - fw * 14 / 100 + 2, H / 3 + 3, 0x99FFFFFF, false);
		}
		g.text(Minecraft.getInstance().font, "9:16", x0 + 4, 4, 0xAA4F8CFF, false);
	}
}
