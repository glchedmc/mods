package dev.glchd.spotifyvc.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.glchd.spotifyvc.core.AudioHub;
import dev.glchd.spotifyvc.core.DeviceRank;
import dev.glchd.spotifyvc.core.LoopbackAudioCapture;
import dev.glchd.spotifyvc.core.Pcm;
import dev.glchd.spotifyvc.core.SpotifyBridge;
import dev.glchd.spotifyvc.core.SpotifyParse;
import dev.glchd.spotifyvc.core.SvcConfig;
import java.util.ArrayList;
import java.util.List;
import java.util.function.DoubleConsumer;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/** Spotify-desktop-styled player + settings screen: left sidebar, main panel, bottom playback bar. */
public final class SpotifyScreen extends Screen {
	// Spotify palette
	static final int BLACK = 0xFF000000;
	static final int BASE = 0xFF121212;
	static final int CARD = 0xFF181818;
	static final int ELEV = 0xFF282828;
	static final int HOVER = 0xFF2A2A2A;
	static final int GREEN = 0xFF1DB954;
	static final int GREEN_HI = 0xFF1ED760;
	static final int WHITE = 0xFFFFFFFF;
	static final int GREY = 0xFFB3B3B3;
	static final int DIM = 0xFF6A6A6A;
	static final int TRACK = 0xFF4D4D4D;

	private static final String[] NAV = {"Now Playing", "Search", "Voice Chat", "Settings"};
	private static int lastTab;

	private final @Nullable Screen parent;
	private int tab = lastTab;
	private final List<Hit> hits = new ArrayList<>();
	private @Nullable Hit dragging;
	private int mx, my;
	private int x0, y0, W, H;
	private int sideW, barH, mainX, mainY, mainW, mainH;
	private double scroll;
	private double contentH;
	private List<LoopbackAudioCapture.Device> devices = new ArrayList<>();
	private @Nullable EditBox searchBox;
	private @Nullable EditBox uriBox;
	private @Nullable EditBox clientBox;
	private @Nullable EditBox wavBox;
	private String message = "";
	private long messageAt;
	private float vu;

	private static final class Hit {
		int x, y, w, h;
		@Nullable Runnable click;
		@Nullable DoubleConsumer drag;
		int trackX, trackW;

		boolean in(double px, double py) {
			return px >= x && px < x + w && py >= y && py < y + h;
		}
	}

	public SpotifyScreen(@Nullable Screen parent) {
		super(Component.literal("Spotify Voice Chat"));
		this.parent = parent;
	}

	private SvcConfig cfg() {
		return SpotifyConfig.get();
	}

	private AudioHub hub() {
		return SpotifyVoiceChatClient.hub();
	}

	private SpotifyBridge sp() {
		return SpotifyVoiceChatClient.spotify();
	}

	@Override
	protected void init() {
		devices = LoopbackAudioCapture.listDevices();
		searchBox = box("What do you want to play?", 100);
		uriBox = box("spotify:track:... or open.spotify.com link", 200);
		clientBox = box("Spotify app Client ID", 64);
		clientBox.setValue(cfg().clientId);
		clientBox.setResponder(v -> {
			cfg().clientId = v.trim();
			SpotifyConfig.save();
		});
		wavBox = box("Path to a local .wav file (optional)", 300);
		wavBox.setValue(cfg().testWavPath);
		wavBox.setResponder(v -> {
			cfg().testWavPath = v.trim();
			SpotifyConfig.save();
		});
	}

	private EditBox box(String hint, int max) {
		EditBox b = new EditBox(font, 0, 0, 100, 12, Component.literal(hint));
		b.setBordered(false);
		b.setMaxLength(max);
		b.setHint(Component.literal(hint));
		b.setTextColor(0xFFFFFFFF);
		b.setVisible(false);
		addRenderableWidget(b);
		return b;
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public void onClose() {
		lastTab = tab;
		SpotifyConfig.save();
		minecraft.gui.setScreen(parent);
	}

	private void msg(String s) {
		message = s;
		messageAt = System.currentTimeMillis();
	}

	// ------------------------------------------------------------------ drawing helpers

	private static void rr(GuiGraphicsExtractor g, int x, int y, int w, int h, int r, int c) {
		if (w <= 0 || h <= 0) return;
		r = Math.max(0, Math.min(r, Math.min(w, h) / 2));
		g.fill(x, y + r, x + w, y + h - r, c);
		for (int i = 0; i < r; i++) {
			int inset = r - (int) Math.round(Math.sqrt(Math.max(0, r * r - (r - i - 0.5) * (r - i - 0.5))));
			g.fill(x + inset, y + i, x + w - inset, y + i + 1, c);
			g.fill(x + inset, y + h - 1 - i, x + w - inset, y + h - i, c);
		}
	}

	private static void circle(GuiGraphicsExtractor g, int cx, int cy, int r, int c) {
		for (int dy = -r; dy < r; dy++) {
			int dx = (int) Math.round(Math.sqrt(Math.max(0, r * r - (dy + 0.5) * (dy + 0.5))));
			g.fill(cx - dx, cy + dy, cx + dx, cy + dy + 1, c);
		}
	}

	private boolean hover(int x, int y, int w, int h) {
		return mx >= x && mx < x + w && my >= y && my < y + h;
	}

	private Hit hit(int x, int y, int w, int h, @Nullable Runnable click) {
		Hit t = new Hit();
		t.x = x; t.y = y; t.w = w; t.h = h; t.click = click;
		hits.add(t);
		return t;
	}

	/** Pill button. kind 0 = green primary, 1 = dark outlined, 2 = white. */
	private void pill(GuiGraphicsExtractor g, int x, int y, int w, int h, String label, int kind, Runnable action) {
		boolean hv = hover(x, y, w, h);
		int bg, fg;
		if (kind == 0) {
			bg = hv ? GREEN_HI : GREEN;
			fg = BLACK;
		} else if (kind == 2) {
			bg = hv ? 0xFFF0F0F0 : WHITE;
			fg = BLACK;
		} else {
			bg = hv ? 0xFF3E3E3E : ELEV;
			fg = WHITE;
		}
		rr(g, x, y, w, h, h / 2, bg);
		g.centeredText(font, label, x + w / 2, y + (h - 8) / 2, fg);
		hit(x, y, w, h, action);
	}

	private void toggle(GuiGraphicsExtractor g, int x, int y, boolean on, Runnable action) {
		int w = 30, h = 16;
		boolean hv = hover(x, y, w, h);
		rr(g, x, y, w, h, h / 2, on ? (hv ? GREEN_HI : GREEN) : (hv ? 0xFF5A5A5A : 0xFF3E3E3E));
		circle(g, on ? x + w - 8 : x + 8, y + 8, 6, WHITE);
		hit(x - 2, y - 2, w + 4, h + 4, action);
	}

	private void slider(GuiGraphicsExtractor g, int x, int y, int w, double v01, int color, DoubleConsumer set) {
		v01 = Math.max(0, Math.min(1, v01));
		int ty = y + 5;
		rr(g, x, ty, w, 4, 2, TRACK);
		int fw = (int) Math.round(w * v01);
		rr(g, x, ty, Math.max(2, fw), 4, 2, hover(x - 3, y, w + 6, 14) || dragging != null ? color : WHITE);
		if (hover(x - 3, y, w + 6, 14)) {
			circle(g, x + fw, ty + 2, 5, WHITE);
		}
		Hit h = hit(x - 3, y, w + 6, 14, null);
		h.drag = set;
		h.trackX = x;
		h.trackW = w;
	}

	private void field(GuiGraphicsExtractor g, EditBox b, int x, int y, int w, int h, boolean round) {
		rr(g, x, y, w, h, round ? h / 2 : 4, b.isFocused() ? 0xFF2A2A2A : ELEV);
		if (b.isFocused()) {
			// focus ring
			g.fill(x + h / 2, y, x + w - h / 2, y + 1, WHITE);
			g.fill(x + h / 2, y + h - 1, x + w - h / 2, y + h, WHITE);
		}
		b.setX(x + 10);
		b.setY(y + (h - 8) / 2);
		b.setWidth(w - 20);
		b.setVisible(true);
		hit(x, y, w, h, () -> {
			setFocused(b);
			b.setFocused(true);
		});
	}

	private void hide(EditBox... boxes) {
		for (EditBox b : boxes) {
			if (b != null) b.setVisible(false);
		}
	}

	private String clip(String s, int w) {
		if (font.width(s) <= w) return s;
		while (!s.isEmpty() && font.width(s + "...") > w) {
			s = s.substring(0, s.length() - 1);
		}
		return s + "...";
	}

	/** Stylized album art tile with a tint derived from the track name. */
	private void art(GuiGraphicsExtractor g, int x, int y, int s, SpotifyParse.Track t) {
		int h = Math.abs((t.title + t.album).hashCode());
		int hue = h % 360;
		int c1 = t.known ? hsv(hue / 360f, 0.55f, 0.55f) : 0xFF282828;
		int c2 = t.known ? hsv(((hue + 40) % 360) / 360f, 0.65f, 0.28f) : 0xFF1A1A1A;
		rr(g, x, y, s, s, Math.max(3, s / 16), c2);
		int bands = 8;
		for (int i = 0; i < bands; i++) {
			int yy = y + s * i / bands;
			int col = mix(c1, c2, i / (float) bands);
			g.fill(x + 1, yy, x + s - 1, y + s * (i + 1) / bands, col);
		}
		// music note
		int u = Math.max(1, s / 16);
		int nx = x + s / 2 - 2 * u, ny = y + s / 2 - 3 * u;
		g.fill(nx + 3 * u, ny, nx + 4 * u, ny + 6 * u, 0xE6FFFFFF);
		g.fill(nx + 3 * u, ny, nx + 7 * u, ny + u, 0xE6FFFFFF);
		g.fill(nx + 6 * u, ny, nx + 7 * u, ny + 5 * u, 0xE6FFFFFF);
		circle(g, nx + 2 * u, ny + 6 * u, Math.max(2, (int) (1.5 * u)), 0xE6FFFFFF);
		circle(g, nx + 5 * u, ny + 5 * u, Math.max(2, (int) (1.5 * u)), 0xE6FFFFFF);
	}

	private static int hsv(float h, float s, float v) {
		int i = (int) (h * 6) % 6;
		float f = h * 6 - (int) (h * 6);
		float p = v * (1 - s), q = v * (1 - f * s), t = v * (1 - (1 - f) * s);
		float r, g, b;
		switch (i) {
			case 0 -> { r = v; g = t; b = p; }
			case 1 -> { r = q; g = v; b = p; }
			case 2 -> { r = p; g = v; b = t; }
			case 3 -> { r = p; g = q; b = v; }
			case 4 -> { r = t; g = p; b = v; }
			default -> { r = v; g = p; b = q; }
		}
		return 0xFF000000 | ((int) (r * 255) << 16) | ((int) (g * 255) << 8) | (int) (b * 255);
	}

	private static int mix(int a, int b, float t) {
		int r = (int) (((a >> 16) & 255) * (1 - t) + ((b >> 16) & 255) * t);
		int gg = (int) (((a >> 8) & 255) * (1 - t) + ((b >> 8) & 255) * t);
		int bl = (int) ((a & 255) * (1 - t) + (b & 255) * t);
		return 0xFF000000 | (r << 16) | (gg << 8) | bl;
	}

	private void speaker(GuiGraphicsExtractor g, int x, int y, int c) {
		g.fill(x, y + 2, x + 2, y + 6, c);
		g.fill(x + 2, y + 1, x + 4, y + 7, c);
		g.fill(x + 3, y, x + 4, y + 8, c);
		g.fill(x + 6, y + 2, x + 7, y + 6, c);
	}

	// ------------------------------------------------------------------ main render

	@Override
	public void extractBackground(GuiGraphicsExtractor g) { int mx = g.mouseX(); int my = g.mouseY(); float a = g.partialTicks();
		g.fill(0, 0, width, height, BLACK);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g) { int mx = g.mouseX(); int my = g.mouseY(); float a = g.partialTicks();
		this.mx = mx;
		this.my = my;
		hits.clear();
		hide(searchBox, uriBox, clientBox, wavBox);
		W = Math.min(width - 8, 640);
		H = Math.min(height - 8, 380);
		x0 = (width - W) / 2;
		y0 = (height - H) / 2;
		sideW = W < 420 ? 84 : 118;
		barH = 48;
		g.fill(x0, y0, x0 + W, y0 + H, BLACK);
		sidebar(g);
		mainX = x0 + sideW + 6;
		mainY = y0 + 6;
		mainW = x0 + W - 6 - mainX;
		mainH = y0 + H - barH - 6 - mainY;
		rr(g, mainX, mainY, mainW, mainH, 8, BASE);
		switch (tab) {
			case 1 -> search(g);
			case 2 -> voiceChat(g);
			case 3 -> settings(g);
			default -> nowPlaying(g);
		}
		bottomBar(g);
		super.extractRenderState(g);
	}

	private void sidebar(GuiGraphicsExtractor g) {
		int x = x0 + 6, y = y0 + 6, w = sideW - 6, h = H - barH - 12;
		rr(g, x, y, w, h, 8, BASE);
		// brand: green circle with waves
		circle(g, x + 16, y + 17, 8, GREEN);
		g.fill(x + 15, y + 14, x + 17, y + 20, BLACK);
		g.fill(x + 12, y + 16, x + 14, y + 18, BLACK);
		g.fill(x + 18, y + 16, x + 20, y + 18, BLACK);
		if (sideW > 90) {
			g.text(font, "Spotify VC", x + 29, y + 13, WHITE, false);
		}
		int ny = y + 40;
		for (int i = 0; i < NAV.length; i++) {
			int rh = 22;
			boolean sel = tab == i;
			boolean hv = hover(x + 4, ny, w - 8, rh);
			if (sel || hv) {
				rr(g, x + 4, ny, w - 8, rh, 4, sel ? ELEV : CARD);
			}
			int col = sel ? WHITE : (hv ? WHITE : GREY);
			// tiny icon
			int ix = x + 10, iy = ny + 7;
			g.fill(ix, iy, ix + 8, iy + 8, sel ? GREEN : col);
			String label = sideW > 90 ? NAV[i] : NAV[i].split(" ")[0];
			g.text(font, clip(label, w - 28), x + 23, ny + 7, col, false);
			final int idx = i;
			hit(x + 4, ny, w - 8, rh, () -> {
				tab = idx;
				scroll = 0;
			});
			ny += rh + 2;
		}
		// VC status pill
		AudioHub hub = hub();
		boolean live = hub.svcActive();
		int py = y + h - 40;
		rr(g, x + 6, py, w - 12, 32, 6, CARD);
		circle(g, x + 14, py + 10, 3, live ? GREEN : DIM);
		String st = live ? "VC Live" : (SvcBridge.installed() ? "VC Idle" : "No SVC");
		g.text(font, clip(st, w - 26), x + 21, py + 6, live ? WHITE : GREY, false);
		int bw = w - 24;
		rr(g, x + 12, py + 21, bw, 4, 2, TRACK);
		double target = Pcm.meter(Math.max(hub.outLevel, hub.capture.level() * 0.8));
		vu += (float) ((target - vu) * 0.35);
		int fw = (int) (bw * Math.min(1, vu));
		if (fw > 0) rr(g, x + 12, py + 21, Math.max(2, fw), 4, 2, GREEN);
	}

	// ------------------------------------------------------------------ Now Playing

	private void nowPlaying(GuiGraphicsExtractor g) {
		SvcConfig c = cfg();
		AudioHub hub = hub();
		SpotifyBridge sp = sp();
		SpotifyParse.Track t = sp.now;
		int pad = 12;
		int x = mainX + pad, y = mainY + pad;
		int artS = Math.min(mainH - 2 * pad - 4, Math.min(120, mainW / 3));
		art(g, x, y, artS, t);
		int tx = x + artS + 12;
		int tw = mainX + mainW - pad - tx;
		g.text(font, t.playing ? "NOW PLAYING" : (t.known ? "PAUSED" : "SPOTIFY"), tx, y + 2, GREY, false);
		String title = t.known && !t.title.isEmpty() ? t.title : "Nothing playing";
		g.text(font, clip(title, tw), tx, y + 16, WHITE, false);
		// fake bigger title by drawing twice? keep simple
		g.text(font, clip(t.artist, tw), tx, y + 30, GREY, false);
		if (!t.album.isEmpty()) {
			g.text(font, clip(t.album, tw), tx, y + 42, DIM, false);
		}
		// broadcast pill
		boolean on = c.broadcast && c.enabled;
		int by = y + 58;
		String bl = on ? "Broadcasting to VC" : "Broadcast to VC";
		int bw = Math.min(tw, font.width(bl) + 24);
		pill(g, tx, by, bw, 20, bl, on ? 0 : 2, () -> SpotifyVoiceChatClient.toggleBroadcast());
		int cy = by + 26;
		if (tw > 150) {
			pill(g, tx, cy, 118, 18, "Send Test Chime", 1, this::chime);
		} else {
			pill(g, tx, cy, tw, 18, "Test Chime", 1, this::chime);
		}
		// visualizer bars
		int vy = y + artS + 10;
		int vx = x, vw = mainW - 2 * pad;
		if (vy + 34 < mainY + mainH) {
			double lvl = Pcm.meter(Math.max(hub.outLevel, c.broadcast ? hub.capture.level() : 0));
			int bars = Math.max(8, vw / 9);
			double time = System.currentTimeMillis() / 1000.0;
			boolean live = hub.sendingMusic || hub.capture.level() > 0.002;
			for (int i = 0; i < bars; i++) {
				double wob = live ? 0.55 + 0.45 * Math.sin(time * 7 + i * 0.9) * Math.sin(time * 3.1 + i * 0.37) : 0.05;
				int bh = (int) Math.max(2, 28 * lvl * Math.abs(wob) + (live ? 2 : 0));
				int bx = vx + i * vw / bars;
				g.fill(bx, vy + 30 - bh, bx + Math.max(2, vw / bars - 3), vy + 30, live ? GREEN : 0xFF3E3E3E);
			}
			String status;
			int scol;
			if (!SvcBridge.installed()) {
				status = "Simple Voice Chat: Not detected";
				scol = 0xFFF15E6C;
			} else if (hub.svcActive()) {
				status = "Simple Voice Chat: Connected" + (hub.pauseReason.isEmpty() ? "" : "  -  " + hub.pauseReason);
				scol = GREEN;
			} else {
				status = "Simple Voice Chat: Connected (join a server with voice chat)";
				scol = GREY;
			}
			g.text(font, clip(status, vw), vx, vy + 34, scol, false);
		}
		// mac loopback hint
		if (SpotifyBridge.isMac() && !LoopbackAudioCapture.anyLoopback(devices)) {
			int hy = mainY + mainH - 26;
			if (hy > vy + 44) {
				rr(g, x, hy, vw, 20, 4, CARD);
				g.text(font, clip("Mac tip: install free BlackHole 2ch and send Spotify to a Multi-Output Device (BlackHole + speakers).", vw - 12), x + 6, hy + 6, 0xFFFFD24A, false);
			}
		}
		if (!message.isEmpty() && System.currentTimeMillis() - messageAt < 4000) {
			g.text(font, clip(message, tw), tx, cy + 22, GREY, false);
		}
	}

	private void chime() {
		if (!SvcBridge.installed()) {
			msg("Simple Voice Chat is not installed");
			return;
		}
		String wav = cfg().testWavPath;
		if (wav != null && !wav.isBlank()) {
			String err = hub().capture.playWav(wav);
			msg(err == null ? "Sending WAV to voice chat" : err);
		} else {
			hub().capture.playChime();
			msg("Sending test chime to voice chat");
		}
	}

	// ------------------------------------------------------------------ Search

	private void search(GuiGraphicsExtractor g) {
		SpotifyBridge sp = sp();
		int pad = 12;
		int x = mainX + pad, y = mainY + pad;
		int w = mainW - 2 * pad;
		g.text(font, "Search", x, y, WHITE, false);
		y += 14;
		field(g, searchBox, x, y, w - 64, 20, true);
		pill(g, x + w - 58, y + 1, 58, 18, "Search", 0, this::doSearch);
		y += 28;
		boolean web = sp.backend().equals("web");
		if (web) {
			List<SpotifyParse.Track> res = sp.results;
			if (sp.searching) {
				g.text(font, "Searching...", x, y, GREY, false);
			} else if (res.isEmpty()) {
				g.text(font, sp.resultsFor.isEmpty() ? "Type a song or artist, then press Search or Enter." : "No results for \"" + sp.resultsFor + "\"", x, y, GREY, false);
			}
			int ry = y + 12;
			for (int i = 0; i < res.size() && ry + 24 < mainY + mainH - 30; i++) {
				SpotifyParse.Track t = res.get(i);
				boolean hv = hover(x, ry, w, 24);
				if (hv) rr(g, x, ry, w, 24, 4, HOVER);
				art(g, x + 3, ry + 3, 18, t);
				g.text(font, clip(t.title, w / 2 - 30), x + 27, ry + 3, WHITE, false);
				g.text(font, clip(t.artist, w / 2 - 30), x + 27, ry + 13, GREY, false);
				g.text(font, clip(t.album, w / 2 - 40), x + w / 2 + 10, ry + 8, GREY, false);
				g.text(font, SpotifyParse.fmtTime(t.durationMs), x + w - 30, ry + 8, GREY, false);
				final String uri = t.uri;
				hit(x, ry, w, 24, () -> {
					sp.playUriOrSearch(uri);
					msg("Playing " + t.title);
				});
				ry += 25;
			}
		} else {
			g.text(font, clip(SpotifyBridge.isMac() ? "macOS app mode: Search opens the results in Spotify." : "Connect the Spotify Web API (Settings) for results inside the game.", w), x, y, GREY, false);
			y += 16;
			field(g, uriBox, x, y, w - 64, 20, true);
			pill(g, x + w - 58, y + 1, 58, 18, "Play", 0, () -> {
				String v = uriBox.getValue();
				if (!v.isBlank()) {
					sp.playUriOrSearch(v);
					msg("Sent to Spotify");
				}
			});
			y += 28;
			g.text(font, "Recent", x, y, WHITE, false);
			y += 12;
			for (String r : sp.recent()) {
				if (y + 14 > mainY + mainH - 4) break;
				boolean hv = hover(x, y, w, 14);
				if (hv) rr(g, x, y - 1, w, 15, 3, HOVER);
				g.text(font, clip(r, w - 8), x + 4, y + 2, hv ? WHITE : GREY, false);
				hit(x, y, w, 14, () -> sp.playUriOrSearch(r));
				y += 15;
			}
		}
	}

	private void doSearch() {
		String q = searchBox.getValue();
		if (q.isBlank()) return;
		if (sp().backend().equals("web")) {
			sp().search(q);
		} else {
			sp().playUriOrSearch(SpotifyParse.searchUri(q));
			msg("Opened search in Spotify");
		}
	}

	// ------------------------------------------------------------------ Voice Chat & Settings cards

	private int cardY;

	private int card(GuiGraphicsExtractor g, String title, int rows) {
		int x = mainX + 10, w = mainW - 20;
		int h = 20 + rows * 22 + 4;
		int y = cardY;
		if (y + h > mainY - 400 && y < mainY + mainH && y + h > mainY + 18) {
			rr(g, x, y, w, h, 6, CARD);
			g.text(font, title, x + 10, y + 7, WHITE, false);
		}
		cardY += h + 8;
		return y + 20;
	}

	private boolean vis(int y, int h) {
		return y >= mainY + 16 && y + h <= mainY + mainH;
	}

	private void label(GuiGraphicsExtractor g, int y, String s, @Nullable String sub) {
		int x = mainX + 20;
		g.text(font, s, x, y + (sub == null ? 6 : 2), WHITE, false);
		if (sub != null) g.text(font, clip(sub, mainW - 110), x, y + 12, GREY, false);
	}

	private void beginScroll(GuiGraphicsExtractor g) {
		g.enableScissor(mainX, mainY + 18, mainX + mainW, mainY + mainH - 2);
		cardY = mainY + 22 - (int) scroll;
	}

	private void endScroll(GuiGraphicsExtractor g, String title) {
		g.disableScissor();
		contentH = cardY + scroll - (mainY + 22);
		g.text(font, title, mainX + 12, mainY + 7, WHITE, false);
		// scrollbar
		double max = Math.max(0, contentH - (mainH - 26));
		if (max > 0) {
			int th = mainH - 26;
			int kh = Math.max(12, (int) (th * th / contentH));
			int ky = mainY + 20 + (int) ((th - kh) * (scroll / max));
			g.fill(mainX + mainW - 5, ky, mainX + mainW - 3, ky + kh, 0xFF5A5A5A);
		}
	}

	private void voiceChat(GuiGraphicsExtractor g) {
		SvcConfig c = cfg();
		AudioHub hub = hub();
		beginScroll(g);
		int rx = mainX + mainW - 20;

		// status
		int y = card(g, "Simple Voice Chat", 2);
		if (vis(y, 22)) {
			boolean inst = SvcBridge.installed();
			label(g, y, SvcBridge.badge(), inst ? (hub.svcActive() ? "Voice chat is active on this server" : "Not in a voice chat session right now") : "Install Simple Voice Chat to broadcast music");
			circle(g, rx - 4, y + 10, 4, inst ? GREEN : 0xFFF15E6C);
		}
		y += 22;
		if (vis(y, 22)) {
			label(g, y, "Broadcast music to voice chat", hub.pauseReason.isEmpty() ? null : hub.pauseReason);
			toggle(g, rx - 30, y + 3, c.broadcast, () -> SpotifyVoiceChatClient.toggleBroadcast());
		}

		// devices
		int rows = 3 + devices.size() + 1;
		y = card(g, "Audio Input Device", rows);
		if (vis(y, 22)) {
			label(g, y, "Capture", hub.capture.status());
			pill(g, rx - 100, y + 2, 100, 18, "Refresh Devices", 1, () -> devices = LoopbackAudioCapture.listDevices());
		}
		y += 22;
		if (vis(y, 20)) deviceRow(g, y, "", "Auto (best loopback device)");
		y += 20;
		for (LoopbackAudioCapture.Device d : devices) {
			if (vis(y, 20)) deviceRow(g, y, d.name, d.name + (DeviceRank.isLoopback(d.name) ? "  (loopback)" : ""));
			y += 20;
		}
		if (vis(y, 22)) {
			label(g, y, "Test", "Sends a chime (or the WAV below) into voice chat");
			pill(g, rx - 118, y + 2, 118, 18, "Send Test Chime to VC", 0, this::chime);
		}
		y += 22;
		if (vis(y, 20)) {
			field(g, wavBox, mainX + 20, y + 1, mainW - 40, 18, false);
		} else {
			wavBox.setVisible(false);
		}
		if (SpotifyBridge.isMac() && !LoopbackAudioCapture.anyLoopback(devices)) {
			y = card(g, "Mac setup", 2);
			if (vis(y, 22)) g.text(font, clip("1. Install BlackHole 2ch (free). 2. In Audio MIDI Setup make a", mainW - 40), mainX + 20, y + 2, GREY, false);
			if (vis(y + 10, 12)) g.text(font, clip("Multi-Output Device (speakers + BlackHole), select it as Mac output, pick BlackHole here.", mainW - 40), mainX + 20, y + 14, GREY, false);
			y += 22;
			if (vis(y, 22)) g.text(font, clip("The Test Chime works without BlackHole.", mainW - 40), mainX + 20, y + 4, GREY, false);
		}

		// mixing
		y = card(g, "Mixing", 4);
		if (vis(y, 22)) {
			label(g, y, "Broadcast Mode", null);
			segmented(g, rx - 150, y + 2, 150, SvcConfig.MODES, c.broadcastMode, v -> c.broadcastMode = v);
		}
		y += 22;
		if (vis(y, 22)) {
			label(g, y, "Mic Ducking", "Lower music while you talk (Mix with Mic)");
			toggle(g, rx - 30, y + 3, c.micDucking, () -> c.micDucking = !c.micDucking);
		}
		y += 22;
		if (vis(y, 22)) {
			label(g, y, "Music Volume  " + (int) c.musicVolume + "%", null);
			slider(g, rx - 110, y + 4, 110, c.musicVolume / 200.0, GREEN, v -> c.musicVolume = Math.round(v * 200));
		}
		y += 22;
		if (vis(y, 22)) {
			label(g, y, "Auto-Pause Broadcast when Spotify Pauses", null);
			toggle(g, rx - 30, y + 3, c.autoPause, () -> c.autoPause = !c.autoPause);
		}
		endScroll(g, "Voice Chat");
	}

	private void deviceRow(GuiGraphicsExtractor g, int y, String id, String name) {
		SvcConfig c = cfg();
		int x = mainX + 20, w = mainW - 40;
		boolean sel = c.audioDevice.equals(id);
		boolean hv = hover(x, y, w, 19);
		if (sel || hv) rr(g, x, y, w, 19, 4, sel ? ELEV : HOVER);
		circle(g, x + 9, y + 9, 4, sel ? GREEN : 0xFF3E3E3E);
		if (sel) circle(g, x + 9, y + 9, 2, BLACK);
		g.text(font, clip(name, w - 24), x + 19, y + 6, sel ? WHITE : GREY, false);
		hit(x, y, w, 19, () -> {
			c.audioDevice = id;
			SpotifyConfig.save();
			SpotifyVoiceChatClient.restartCapture();
		});
	}

	private void segmented(GuiGraphicsExtractor g, int x, int y, int w, String[] opts, int sel, java.util.function.IntConsumer set) {
		rr(g, x, y, w, 18, 9, ELEV);
		int ow = w / opts.length;
		for (int i = 0; i < opts.length; i++) {
			int ox = x + i * ow;
			boolean s = i == sel;
			if (s) rr(g, ox + 1, y + 1, ow - 2, 16, 8, WHITE);
			g.centeredText(font, clip(opts[i], ow - 4), ox + ow / 2, y + 5, s ? BLACK : GREY);
			final int idx = i;
			hit(ox, y, ow, 18, () -> {
				set.accept(idx);
				SpotifyConfig.save();
			});
		}
	}

	private void settings(GuiGraphicsExtractor g) {
		SvcConfig c = cfg();
		SpotifyBridge sp = sp();
		beginScroll(g);
		int rx = mainX + mainW - 20;

		int y = card(g, "Spotify Connection", 4);
		if (vis(y, 22)) {
			label(g, y, "Mode", "Now using: " + sp.backendLabel());
			segmented(g, rx - 180, y + 2, 180, SvcConfig.SPOTIFY_MODES, c.spotifyMode, v -> c.spotifyMode = v);
		}
		y += 22;
		if (vis(y, 20)) {
			field(g, clientBox, mainX + 20, y + 1, mainW - 40, 18, false);
		} else {
			clientBox.setVisible(false);
		}
		y += 22;
		if (vis(y, 22)) {
			boolean conn = sp.webConnected();
			label(g, y, conn ? "Spotify Web API: Connected" : "Spotify Web API: Not connected", sp.status.isEmpty() ? "Optional. Needs a free Client ID from developer.spotify.com" : sp.status);
			if (conn) {
				pill(g, rx - 80, y + 2, 80, 18, "Disconnect", 1, sp::disconnect);
			} else {
				pill(g, rx - 100, y + 2, 100, 18, "Connect Spotify", 0, () -> {
					String err = sp.connect();
					if (err != null) msg(err);
				});
			}
		}
		y += 22;
		if (vis(y, 22)) {
			g.text(font, clip("Web API redirect URI: " + SpotifyBridge.REDIRECT + "  (Premium needed for playback control)", mainW - 40), mainX + 20, y + 6, DIM, false);
		}

		y = card(g, "Now Playing HUD", 3);
		if (vis(y, 22)) {
			label(g, y, "Show HUD overlay", null);
			toggle(g, rx - 30, y + 3, c.hudEnabled, () -> c.hudEnabled = !c.hudEnabled);
		}
		y += 22;
		if (vis(y, 22)) {
			label(g, y, "Corner", null);
			segmented(g, rx - 200, y + 2, 200, new String[]{"Top Left", "Top Right", "Bottom Left", "Bottom Right"}, c.corner, v -> c.corner = v);
		}
		y += 22;
		if (vis(y, 22)) {
			label(g, y, "Show only while broadcasting", null);
			toggle(g, rx - 30, y + 3, c.hudOnlyWhenBroadcasting, () -> c.hudOnlyWhenBroadcasting = !c.hudOnlyWhenBroadcasting);
		}

		y = card(g, "General", 2);
		if (vis(y, 22)) {
			label(g, y, "Spotify Voice Chat enabled", "Also in Mod Hub");
			toggle(g, rx - 30, y + 3, c.enabled, () -> c.enabled = !c.enabled);
		}
		y += 22;
		if (vis(y, 22)) {
			g.text(font, clip("Commands: /spotifyvc (or /svc), toggle, play, pause, next, prev, vol <0-200>, status", mainW - 40), mainX + 20, y + 6, GREY, false);
		}
		endScroll(g, "Settings");
	}

	// ------------------------------------------------------------------ bottom bar

	private void bottomBar(GuiGraphicsExtractor g) {
		SvcConfig c = cfg();
		SpotifyBridge sp = sp();
		AudioHub hub = hub();
		SpotifyParse.Track t = sp.now;
		int y = y0 + H - barH;
		g.fill(x0, y, x0 + W, y0 + H, BLACK);
		int cy = y + barH / 2;
		// left
		art(g, x0 + 8, y + 7, 34, t);
		int lw = sideW + 40;
		g.text(font, clip(t.known && !t.title.isEmpty() ? t.title : "Nothing playing", lw - 56), x0 + 48, y + 14, WHITE, false);
		g.text(font, clip(t.artist, lw - 56), x0 + 48, y + 26, GREY, false);
		// right
		int rightW = Math.min(190, W / 3);
		int rxr = x0 + W - 8;
		boolean on = c.broadcast && c.enabled;
		int pw = 74;
		pill(g, rxr - pw, cy - 9, pw, 18, on ? "VC ON" : "VC OFF", on ? 0 : 1, () -> SpotifyVoiceChatClient.toggleBroadcast());
		int sw = 60;
		int sx = rxr - pw - 12 - sw;
		speaker(g, sx - 12, cy - 4, GREY);
		slider(g, sx, cy - 7, sw, c.musicVolume / 200.0, GREEN, v -> c.musicVolume = Math.round(v * 200));
		// mini VU
		int vux = sx - 20;
		int vh = (int) (22 * Pcm.meter(hub.outLevel));
		g.fill(vux, cy + 11 - 22, vux + 3, cy + 11, TRACK);
		if (vh > 0) g.fill(vux, cy + 11 - vh, vux + 3, cy + 11, GREEN);

		// center
		int leftEnd = x0 + 48 + lw - 50;
		int rightStart = vux - 8;
		int cx = (leftEnd + rightStart) / 2;
		if (rightStart - leftEnd > 120) {
			// prev
			icon(g, cx - 26, cy - 14, 0, sp::previous);
			// play/pause
			boolean hv = hover(cx - 9, cy - 23, 18, 18);
			circle(g, cx, cy - 14, 9, hv ? 0xFFF0F0F0 : WHITE);
			if (t.playing) {
				g.fill(cx - 3, cy - 18, cx - 1, cy - 10, BLACK);
				g.fill(cx + 1, cy - 18, cx + 3, cy - 10, BLACK);
			} else {
				for (int i = 0; i < 6; i++) {
					g.fill(cx - 2 + i, cy - 18 + i / 2 + (i > 3 ? 0 : 0), cx - 1 + i, cy - 10 - i / 2, BLACK);
				}
			}
			hit(cx - 9, cy - 23, 18, 18, sp::playPause);
			icon(g, cx + 18, cy - 14, 1, sp::next);
			// progress
			int bw = Math.min(260, rightStart - leftEnd - 60);
			int bx = cx - bw / 2;
			int py = cy + 4;
			String a = SpotifyParse.fmtTime(sp.positionMs());
			String b = SpotifyParse.fmtTime(t.durationMs);
			g.text(font, a, bx - font.width(a) - 5, py - 3, GREY, false);
			g.text(font, b, bx + bw + 5, py - 3, GREY, false);
			double frac = t.durationMs > 0 ? Math.min(1, sp.positionMs() / (double) t.durationMs) : 0;
			boolean ph = hover(bx - 2, py - 4, bw + 4, 10);
			rr(g, bx, py, bw, 3, 1, TRACK);
			int fw = (int) (bw * frac);
			rr(g, bx, py, Math.max(1, fw), 3, 1, ph ? GREEN : WHITE);
			if (ph) circle(g, bx + fw, py + 1, 4, WHITE);
			if (t.durationMs > 0) {
				Hit h = hit(bx - 2, py - 4, bw + 4, 10, null);
				h.trackX = bx;
				h.trackW = bw;
				long dur = t.durationMs;
				h.click = null;
				h.drag = v -> sp.seek((long) (v * dur));
			}
		}
	}

	/** Previous (dir 0) / next (dir 1) icon button. */
	private void icon(GuiGraphicsExtractor g, int x, int cy, int dir, Runnable action) {
		boolean hv = hover(x, cy - 8, 10, 16);
		int col = hv ? WHITE : GREY;
		for (int i = 0; i < 6; i++) {
			int xx = dir == 0 ? x + 9 - i : x + i;
			g.fill(xx, cy - i, xx + 1, cy + i + 1, col);
		}
		if (dir == 0) g.fill(x, cy - 5, x + 2, cy + 6, col);
		else g.fill(x + 8, cy - 5, x + 10, cy + 6, col);
		hit(x - 2, cy - 8, 14, 16, action);
	}

	// ------------------------------------------------------------------ input

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		double px = event.x(), py = event.y();
		if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
			for (int i = hits.size() - 1; i >= 0; i--) {
				Hit h = hits.get(i);
				if (h.in(px, py)) {
					if (getFocused() instanceof EditBox eb && !(h.click != null && isFieldHit(h))) {
						// keep focus only when clicking the field itself
						if (!fieldContains(eb, px, py)) {
							eb.setFocused(false);
							setFocused(null);
						}
					}
					if (h.drag != null) {
						dragging = h;
						h.drag.accept(Math.max(0, Math.min(1, (px - h.trackX) / Math.max(1, h.trackW))));
					}
					if (h.click != null) h.click.run();
					return true;
				}
			}
		}
		if (getFocused() instanceof EditBox eb) {
			eb.setFocused(false);
			setFocused(null);
		}
		return super.mouseClicked(event, doubleClick);
	}

	private boolean isFieldHit(Hit h) {
		return true;
	}

	private boolean fieldContains(EditBox eb, double px, double py) {
		return eb.isVisible() && px >= eb.getX() - 10 && px <= eb.getX() + eb.getWidth() + 10 && py >= eb.getY() - 6 && py <= eb.getY() + 14;
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
		if (dragging != null && dragging.drag != null) {
			dragging.drag.accept(Math.max(0, Math.min(1, (event.x() - dragging.trackX) / Math.max(1, dragging.trackW))));
			return true;
		}
		return super.mouseDragged(event, dx, dy);
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		if (dragging != null) {
			dragging = null;
			SpotifyConfig.save();
			return true;
		}
		return super.mouseReleased(event);
	}

	@Override
	public boolean mouseScrolled(double x, double y, double sx, double sy) {
		if (tab >= 2) {
			double max = Math.max(0, contentH - (mainH - 26));
			scroll = Math.max(0, Math.min(max, scroll - sy * 18));
		}
		return true;
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		boolean typing = getFocused() instanceof EditBox b && b.isFocused();
		if (typing && (event.key() == InputConstants.KEY_RETURN || event.key() == InputConstants.KEY_NUMPADENTER)) {
			if (getFocused() == searchBox) {
				doSearch();
			} else if (getFocused() == uriBox && !uriBox.getValue().isBlank()) {
				sp().playUriOrSearch(uriBox.getValue());
			}
			return true;
		}
		if (event.key() == InputConstants.KEY_ESCAPE) {
			if (typing) {
				((EditBox) getFocused()).setFocused(false);
				setFocused(null);
				return true;
			}
			onClose();
			return true;
		}
		if (!typing && SpotifyVoiceChatClient.OPEN != null && SpotifyVoiceChatClient.OPEN.matches(event)) {
			onClose();
			return true;
		}
		return super.keyPressed(event);
	}
}
