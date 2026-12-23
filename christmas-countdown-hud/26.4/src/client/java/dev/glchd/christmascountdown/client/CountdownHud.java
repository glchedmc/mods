package dev.glchd.christmascountdown.client;

import dev.glchd.christmascountdown.client.ui.Ui;
import dev.glchd.christmascountdown.core.CountdownConfig;
import dev.glchd.christmascountdown.core.CountdownMath;
import dev.glchd.christmascountdown.core.CountdownMath.State;
import java.time.LocalDateTime;
import java.util.Random;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** Dark-glass countdown card in a chosen corner, plus the festive confetti/snowflake burst. */
public final class CountdownHud {
	private static final int PARTICLES = 46;
	private static final int[] CONFETTI = {0xE23B3B, 0x3FBF5F, 0xFFD24A, 0xF2F7FF, 0x7FD4FF, 0xFF8AC6};

	private CountdownHud() {
	}

	public static void render(GuiGraphicsExtractor g) { net.minecraft.client.DeltaTracker delta = g.deltaTracker();
		try {
			draw(g);
		} catch (Exception e) {
			ChristmasCountdownClient.LOGGER.debug("HUD render failed: {}", e.toString());
		}
	}

	private static void draw(GuiGraphicsExtractor g) {
		CountdownConfig c = ChristmasCountdownClient.config();
		Minecraft mc = Minecraft.getInstance();
		if (!c.enabled || mc.level == null || mc.player == null || mc.gui.hud.isHidden()) {
			return;
		}
		boolean bursting = ChristmasCountdownClient.burstTicks > 0;
		if (!c.hudEnabled && !bursting) {
			return;
		}
		Font font = mc.font;
		State st = CountdownMath.compute(LocalDateTime.now(), c.targetMode());
		String title = st.celebration() ? (st.countingTo() == CountdownMath.Target.NEW_YEAR ? "New Year" : "Christmas") : CountdownMath.title(st);
		String main;
		if (st.celebration()) {
			main = st.celebrationText();
		} else {
			main = CountdownMath.format(st.secondsLeft(), c.showSeconds, c.compact);
		}
		String compactLine = st.celebration() ? main : CountdownMath.shortLabel(st) + ": " + main;

		int w, h;
		if (c.compact) {
			w = font.width(compactLine) + 16;
			h = 16;
		} else {
			w = Math.max(font.width(title), font.width(main)) + 18;
			h = 29;
		}
		float scale = (float) c.scale;
		int sw = (int) (g.guiWidth() / scale), sh = (int) (g.guiHeight() / scale);
		boolean right = c.corner == 1 || c.corner == 3;
		boolean bottom = c.corner >= 2;
		int x = right ? sw - w - c.offsetX : c.offsetX;
		int y = bottom ? sh - h - c.offsetY : c.offsetY;
		x = Math.max(0, Math.min(x, sw - w));
		y = Math.max(0, Math.min(y, sh - h));

		int accent = 0xFF000000 | c.accentColor;
		int text = 0xFF000000 | c.textColor;
		float op = (float) c.bgOpacity;
		g.pose().pushMatrix();
		g.pose().scale(scale, scale);
		try {
			if (c.hudEnabled) {
				int bg = Ui.withAlpha(c.bgColor, (int) (242 * op));
				int border = Ui.alpha(Ui.C_PANEL_BORDER, Math.max(op, 0.0f));
				if (bursting) {
					float pulse = (float) (0.5 + 0.5 * Math.sin(ChristmasCountdownClient.burstTicks * 0.35));
					border = Ui.mix(accent, 0xFFFFFFFF, pulse * 0.6f);
				}
				Ui.rrb(g, x, y, w, h, 4, bg, border);
				Ui.rr(g, x + 3, y + 3, 2, h - 6, 1, accent);
				if (c.compact) {
					g.text(font, compactLine, x + 9, y + 4, st.celebration() ? accent : text, true);
				} else {
					g.text(font, title, x + 9, y + 4, accent, true);
					g.fill(x + 9, y + 14, x + w - 4, y + 15, Ui.alpha(0xFF2E2E3E, Math.max(op, 0.3f)));
					g.text(font, main, x + 9, y + 18, st.celebration() ? accent : text, true);
				}
			}
			if (bursting) {
				burst(g, x, y, w, h, sw, sh);
			}
		} finally {
			g.pose().popMatrix();
		}
	}

	/** Confetti rectangles and snowflake crosses flying out around the card, fading near the end. */
	private static void burst(GuiGraphicsExtractor g, int x, int y, int w, int h, int sw, int sh) {
		float t = (ChristmasCountdownClient.BURST_LENGTH - ChristmasCountdownClient.burstTicks) / 20f; // seconds
		float life = ChristmasCountdownClient.BURST_LENGTH / 20f;
		float fade = Math.min(1f, ChristmasCountdownClient.burstTicks / 25f);
		float cx = x + w / 2f, cy = y + h / 2f;
		Random rnd = new Random(20261225L);
		for (int i = 0; i < PARTICLES; i++) {
			double ang = rnd.nextDouble() * Math.PI * 2;
			double speed = 22 + rnd.nextDouble() * 46;
			double size = 1 + rnd.nextInt(2);
			boolean snow = rnd.nextBoolean();
			int col = snow ? 0xF2F7FF : CONFETTI[rnd.nextInt(CONFETTI.length)];
			double sway = Math.sin(t * 3 + i) * 2.5;
			double px = cx + Math.cos(ang) * speed * t * 0.9 + sway;
			double py = cy + Math.sin(ang) * speed * t * 0.55 + 14 * t * t - h * 0.3;
			if (px < -4 || py < -4 || px > sw + 4 || py > sh + 4 || t > life) {
				continue;
			}
			int argb = Ui.withAlpha(col, (int) (255 * fade));
			int ix = (int) Math.round(px), iy = (int) Math.round(py);
			int s = (int) size;
			if (snow) {
				g.fill(ix - s - 1, iy, ix + s + 2, iy + 1, argb);
				g.fill(ix, iy - s - 1, ix + 1, iy + s + 2, argb);
			} else {
				boolean flip = ((int) (t * 8) + i) % 2 == 0;
				g.fill(ix, iy, ix + (flip ? s + 2 : 1), iy + (flip ? 1 : s + 2), argb);
			}
		}
	}
}
