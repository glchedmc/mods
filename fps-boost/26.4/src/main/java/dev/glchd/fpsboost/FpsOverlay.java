package dev.glchd.fpsboost;

import dev.glchd.fpsboost.ui.HudPanel;
import dev.glchd.fpsboost.ui.Ui;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** Live FPS / frame-time overlay. Frame times are sampled once per drawn frame. */
public final class FpsOverlay {
	private FpsOverlay() {
	}

	private static final int N = 512;
	private static final long[] FRAMES = new long[N];
	private static int head, count;
	private static long last;
	public static long rendered; // frames the overlay drew (game test)

	private static long statsAt;
	private static double avgMs, lowFps, maxMs;

	static void sample() {
		long now = System.nanoTime();
		if (last != 0) {
			long d = now - last;
			if (d > 0 && d < 2_000_000_000L) {
				FRAMES[head] = d;
				head = (head + 1) % N;
				count = Math.min(N, count + 1);
			}
		}
		last = now;
		if (now - statsAt > 250_000_000L && count > 0) {
			statsAt = now;
			long[] c = new long[count];
			for (int i = 0; i < count; i++) {
				c[i] = FRAMES[(head - 1 - i + N) % N];
			}
			long sum = 0;
			for (long v : c) {
				sum += v;
			}
			avgMs = sum / (double) count / 1e6;
			Arrays.sort(c);
			int k = Math.max(1, count / 100);
			long worst = 0;
			for (int i = 0; i < k; i++) {
				worst += c[count - 1 - i];
			}
			lowFps = 1e9 / (worst / (double) k);
			maxMs = c[count - 1] / 1e6;
		}
	}

	public static double avgMs() {
		return avgMs;
	}

	public static double onePercentLow() {
		return lowFps;
	}

	public static List<String> lines(Minecraft mc) {
		FpsConfig c = FpsConfig.get();
		List<String> out = new ArrayList<>();
		out.add(mc.getFps() + " FPS");
		if (c.overlayFrameTime) {
			out.add(String.format(Locale.ROOT, "%.1f ms  (max %.0f)", avgMs, maxMs));
		}
		if (c.overlayLows) {
			out.add(String.format(Locale.ROOT, "1%% low %.0f", lowFps));
		}
		if (c.overlayDistance) {
			out.add("RD " + mc.options.renderDistance().get() + "  SD " + mc.options.simulationDistance().get()
				+ (c.autoDistance ? "  auto" : ""));
		}
		return out;
	}

	public static void render(GuiGraphicsExtractor g) { net.minecraft.client.DeltaTracker delta = g.deltaTracker();
		sample();
		FpsConfig c = FpsConfig.get();
		Minecraft mc = Minecraft.getInstance();
		if (!c.enabled || !c.overlay || mc.gui.hud.isHidden()) {
			return;
		}
		rendered++;
		List<String> text = lines(mc);
		int col = 0xFF000000 | c.overlayColor;
		float s = c.overlayScale / 100f;
		g.pose().pushMatrix();
		g.pose().translate(c.overlayX, c.overlayY);
		g.pose().scale(s, s);
		if (c.overlayPanel) {
			List<HudPanel.Line> lines = new ArrayList<>();
			for (int i = 0; i < text.size(); i++) {
				lines.add(HudPanel.Line.of(text.get(i), i == 0 ? col : Ui.C_TEXT));
			}
			HudPanel.draw(g, mc.font, 0, 0, lines, col, c.overlayOpacity);
		} else {
			int y = 0;
			for (int i = 0; i < text.size(); i++) {
				g.text(mc.font, text.get(i), 0, y, i == 0 ? col : 0xFFE8E8F0, true);
				y += 10;
			}
		}
		g.pose().popMatrix();
	}
}
