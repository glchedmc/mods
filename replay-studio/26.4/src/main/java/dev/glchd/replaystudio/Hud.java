package dev.glchd.replaystudio;

import dev.glchd.replaystudio.capture.Capture;
import dev.glchd.replaystudio.replay.Playback;
import dev.glchd.replaystudio.replay.Recorder;
import dev.glchd.replaystudio.ui.HudPanel;
import dev.glchd.replaystudio.ui.Ui;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** Small glass pills: replay/video REC indicators, pause state, marker count and toasts. */
public final class Hud {
	public static final int GOOD = Ui.C_GOOD, BAD = Ui.C_BAD, WARN = Ui.C_WARN, INFO = Ui.C_ACCENT;
	private static String toast = "";
	private static int toastColor;
	private static long toastUntil;

	private Hud() {
	}

	public static void toast(String text, int color) {
		toast = text;
		toastColor = color;
		toastUntil = System.currentTimeMillis() + 4000;
		ReplayStudio.LOG.info("[Replay Studio] {}", text);
	}

	public static void render(GuiGraphicsExtractor g) { net.minecraft.client.DeltaTracker delta = g.deltaTracker();
		Minecraft mc = Minecraft.getInstance();
		Font font = mc.font;
		long now = System.currentTimeMillis();
		if (Playback.active()) {
			return;
		}
		Config c = Config.get();
		if (c.enabled && c.showHud && !mc.gui.hud.isHidden()) {
			List<HudPanel.Line> lines = new ArrayList<>();
			boolean blink = (now / 500) % 2 == 0;
			int accent = Ui.C_BAD;
			if (Recorder.recording()) {
				String clock = Studio.fmtTime(Recorder.seconds()).replaceAll("\\.\\d+$", "");
				int mk = Recorder.markerCount();
				String mkStr = mk > 0 ? "  • " + mk + (mk == 1 ? " marker" : " markers") : "";
				if (Recorder.paused()) {
					accent = Ui.C_WARN;
					lines.add(HudPanel.Line.of("|| PAUSED  " + clock + mkStr, Ui.C_WARN));
				} else {
					lines.add(HudPanel.Line.of((blink ? "● " : "  ") + "REC REPLAY  " + clock + mkStr, Ui.C_BAD));
				}
				lines.add(HudPanel.Line.of("' Stop  •  /replay pause  •  /replay marker", Ui.C_SUB));
			}
			if (Capture.videoRecording()) {
				lines.add(HudPanel.Line.of((blink ? "● " : "  ") + "VIDEO " + Studio.fmtTime(Capture.videoSeconds()).replaceAll("\\.\\d+$", ""), Ui.C_BAD));
			}
			if (Capture.saving() > 0) {
				lines.add(HudPanel.Line.of("Saving clip...", Ui.C_WARN));
			}
			if (!lines.isEmpty()) {
				HudPanel.draw(g, font, 6, 6, lines, accent, 0.92f);
			}
		}
		if (now < toastUntil && !toast.isEmpty()) {
			float a = Math.min(1f, (toastUntil - now) / 400f);
			List<HudPanel.Line> l = List.of(HudPanel.Line.of(toast, Ui.alpha(Ui.C_TEXT, Math.max(0.1f, a))));
			int tw = HudPanel.width(font, l);
			HudPanel.draw(g, font, (g.guiWidth() - tw) / 2, 28, l, Ui.alpha(toastColor, Math.max(0.1f, a)), a);
		}
	}
}
