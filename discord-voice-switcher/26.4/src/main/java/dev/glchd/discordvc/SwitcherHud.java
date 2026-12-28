package dev.glchd.discordvc;

import dev.glchd.discordvc.core.DvcConfig;
import dev.glchd.discordvc.core.MicMode;
import dev.glchd.discordvc.discord.DiscordRpc;
import dev.glchd.discordvc.ui.Ui;
import java.util.List;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** In-game pill: active mic mode, Discord call status, who is speaking in Discord, input/output meters. */
public final class SwitcherHud {
	private SwitcherHud() {
	}

	public static void render(GuiGraphicsExtractor g) { net.minecraft.client.DeltaTracker delta = g.deltaTracker();
		try {
			draw(g);
		} catch (Exception e) {
			DiscordVoiceSwitcher.LOGGER.debug("HUD render failed: {}", e.toString());
		}
	}

	private static void draw(GuiGraphicsExtractor g) {
		DvcConfig c = DiscordVoiceSwitcher.config();
		Minecraft mc = Minecraft.getInstance();
		DiscordRpc rpc = DiscordVoiceSwitcher.rpc();
		if (c == null || rpc == null || !c.enabled || !c.hudEnabled || mc.level == null || mc.gui.hud.isHidden()) {
			return;
		}
		if (c.hudOnlyInCall && !rpc.inCall()) {
			return;
		}
		Font font = mc.font;
		MicMode mode = DiscordVoiceSwitcher.mode();
		String title = "Mic: " + mode.label + (DiscordVoiceSwitcher.machine().holding() ? " (hold)" : "");
		String call;
		if (!rpc.discordRunning()) {
			call = "Discord: not running";
		} else if (rpc.inCall()) {
			call = "Discord call" + (rpc.channelName().isEmpty() ? "" : ": " + rpc.channelName());
		} else {
			call = rpc.ready() ? "Discord: not in a call" : "Discord: open";
		}
		List<String> speakers = c.hudShowSpeakers && rpc.ready() ? rpc.speakers() : List.of();
		String spk = speakers.isEmpty() ? null : "Speaking: " + String.join(", ", speakers);
		String mics = "Discord mic " + (mode.discordLive ? "on" : "off") + "   VC mic " + (mode.vcLive ? "on" : "off");

		int w = Math.max(font.width(title), Math.max(font.width(call), font.width(mics)));
		if (spk != null) {
			w = Math.max(w, font.width(spk));
		}
		w = Math.min(220, Math.max(120, w + 26));
		int lines = 3 + (spk != null ? 1 : 0);
		int h = 8 + lines * 10 + (c.hudShowMeters ? 16 : 0);
		int sw = g.guiWidth(), sh = g.guiHeight();
		boolean right = c.hudCorner == 1 || c.hudCorner == 3;
		boolean bottom = c.hudCorner >= 2;
		int x = right ? sw - w - c.hudOffsetX : c.hudOffsetX;
		int y = bottom ? sh - h - c.hudOffsetY : c.hudOffsetY;

		Ui.rrb(g, x, y, w, h, 5, 0xE6101016, Ui.C_PANEL_BORDER);
		Ui.rr(g, x + 3, y + 4, 3, h - 8, 1, 0xFF000000 | c.hudColor);
		int tx = x + 11;
		int ty = y + 5;
		g.fill(tx, ty + 2, tx + 5, ty + 7, mode.color);
		g.text(font, clip(font, title, w - 24), tx + 9, ty, Ui.C_TEXT, false);
		ty += 10;
		g.text(font, clip(font, call, w - 16), tx, ty, rpc.inCall() ? Ui.C_GOOD : Ui.C_SUB, false);
		ty += 10;
		if (spk != null) {
			g.text(font, clip(font, spk, w - 16), tx, ty, 0xFF8EA1FF, false);
			ty += 10;
		}
		g.text(font, clip(font, mics, w - 16), tx, ty, Ui.C_SUB, false);
		ty += 11;
		if (c.hudShowMeters) {
			int half = (w - 22 - 14) / 2;
			meter(g, font, "In", tx, ty, half, inputLevel(c));
			meter(g, font, "Out", tx + half + 14, ty, half, outputLevel());
		}
	}

	/** Live mic input: system mic monitor if running, otherwise Simple Voice Chat mic frames. */
	public static float inputLevel(DvcConfig c) {
		float a = c.micMeter ? DiscordVoiceSwitcher.MIC_MONITOR.meter.level() : 0f;
		return Math.max(a, SvcBridge.MIC.level());
	}

	/** Output: incoming Simple Voice Chat audio, or full when someone speaks in Discord. */
	public static float outputLevel() {
		float a = SvcBridge.INCOMING.level();
		DiscordRpc rpc = DiscordVoiceSwitcher.rpc();
		if (rpc != null && rpc.anyoneSpeaking()) {
			a = Math.max(a, 0.7f);
		}
		return a;
	}

	private static void meter(GuiGraphicsExtractor g, Font font, String label, int x, int y, int w, float v) {
		g.text(font, label, x, y, Ui.C_SUB, false);
		int bx = x + font.width(label) + 3;
		int bw = Math.max(8, w - font.width(label) - 3);
		Ui.rr(g, bx, y + 2, bw, 5, 2, Ui.C_TRACK);
		int fill = (int) (bw * Math.max(0, Math.min(1, v)));
		if (fill > 1) {
			Ui.rr(g, bx, y + 2, fill, 5, 2, v > 0.9f ? Ui.C_BAD : v > 0.7f ? Ui.C_WARN : Ui.C_GOOD);
		}
	}

	private static String clip(Font font, String s, int w) {
		if (font.width(s) <= w) {
			return s;
		}
		while (!s.isEmpty() && font.width(s + "...") > w) {
			s = s.substring(0, s.length() - 1);
		}
		return s + "...";
	}
}
