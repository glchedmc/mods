package dev.glchd.spotifyvc.client;

import dev.glchd.spotifyvc.core.AudioHub;
import dev.glchd.spotifyvc.core.Pcm;
import dev.glchd.spotifyvc.core.SpotifyBridge;
import dev.glchd.spotifyvc.core.SpotifyParse;
import dev.glchd.spotifyvc.core.SvcConfig;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** Compact Now Playing + VC live card in Spotify colours (#121212 card, green accent). */
public final class SpotifyHud {
	private SpotifyHud() {
	}

	public static void render(GuiGraphicsExtractor g) { net.minecraft.client.DeltaTracker delta = g.deltaTracker();
		try {
			draw(g);
		} catch (Exception e) {
			SpotifyVoiceChatClient.LOGGER.debug("HUD render failed: {}", e.toString());
		}
	}

	private static void draw(GuiGraphicsExtractor g) {
		SvcConfig c = SpotifyConfig.get();
		Minecraft mc = Minecraft.getInstance();
		AudioHub hub = SpotifyVoiceChatClient.hub();
		SpotifyBridge sp = SpotifyVoiceChatClient.spotify();
		if (!c.enabled || !c.hudEnabled || hub == null || sp == null || mc.level == null || mc.gui.hud.isHidden()) {
			return;
		}
		boolean live = c.broadcast && hub.sendingMusic;
		if (c.hudOnlyWhenBroadcasting && !live) {
			return;
		}
		Font font = mc.font;
		SpotifyParse.Track t = sp.now;
		String title = t.known && !t.title.isEmpty() ? t.title : "Nothing playing";
		String artist = t.artist;
		int accent = 0xFF000000 | c.accentColor;
		int tw = Math.max(font.width(title), font.width(artist));
		tw = Math.min(170, Math.max(90, tw));
		int w = 8 + 22 + 6 + tw + 8;
		int h = 34;
		int sw = g.guiWidth(), sh = g.guiHeight();
		boolean right = c.corner == 1 || c.corner == 3;
		boolean bottom = c.corner >= 2;
		int x = right ? sw - w - 4 : 4;
		int y = bottom ? sh - h - 4 : 4;
		// card
		g.fill(x + 2, y, x + w - 2, y + h, 0xF2121212);
		g.fill(x, y + 2, x + w, y + h - 2, 0xF2121212);
		g.fill(x + 1, y + 1, x + w - 1, y + h - 1, 0xF2121212);
		// album tile
		int ax = x + 7, ay = y + 6;
		g.fill(ax, ay, ax + 22, ay + 22, 0xFF282828);
		g.fill(ax + 8, ay + 8, ax + 14, ay + 14, accent);
		int tx = ax + 28;
		g.text(font, clip(font, title, tw), tx, y + 5, 0xFFFFFFFF, false);
		g.text(font, clip(font, artist, tw), tx, y + 15, 0xFFB3B3B3, false);
		// progress
		int pw = w - (tx - x) - 8;
		g.fill(tx, y + 27, tx + pw, y + 29, 0xFF4D4D4D);
		if (t.durationMs > 0) {
			int filled = (int) (pw * Math.min(1.0, sp.positionMs() / (double) t.durationMs));
			g.fill(tx, y + 27, tx + filled, y + 29, accent);
		}
		// live dot + level
		int dot = live && hub.svcActive() ? accent : 0xFF6A6A6A;
		g.fill(x + w - 9, y + 5, x + w - 5, y + 9, dot);
		if (live) {
			int lvl = (int) (18 * Pcm.meter(hub.outLevel));
			g.fill(x + w - 8, y + 26 - lvl, x + w - 6, y + 26, accent);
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
