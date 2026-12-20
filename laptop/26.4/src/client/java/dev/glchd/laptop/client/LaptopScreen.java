package dev.glchd.laptop.client;

import com.mojang.blaze3d.platform.InputConstants;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.PlayerFaceExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.player.PlayerSkin;
import org.jspecify.annotations.Nullable;

/**
 * The laptop in use: a full-screen MacBook with a macOS-style desktop. The lid rises from the hinge, the display wakes
 * (boot chime the first time per session), then menu bar, widgets, dock and windows. Apps: Finder, Clips, Messages,
 * FaceTime, Notes, Calculator, 2048 and Settings. Not a pause screen: the world keeps running behind it.
 */
public final class LaptopScreen extends Screen {
	public enum App {
		FINDER("Finder"), CLIPS("Clips"), MESSAGES("Messages"), FACETIME("FaceTime"), SOCIAL("Social"), MARKET("Market"), FINDMY("Find My"), NOTES("Notes"), CALC("Calculator"), GAME("2048"), SETTINGS("Settings");

		public final String title;

		App(String title) {
			this.title = title;
		}
	}

	static final class Win {
		final App app;
		int x, y, w, h;
		boolean min, max;
		int scroll;
		final long opened = System.currentTimeMillis();

		Win(App app) {
			this.app = app;
		}
	}

	private record Hit(int x, int y, int w, int h, Runnable run) {
	}

	public static @Nullable LaptopScreen current;
	public static final Map<String, int[]> RECTS = new HashMap<>();
	public static float animScale = 1f;
	private static boolean booted;
	private static final List<String[]> BANNERS = new ArrayList<>();
	private static final List<Long> BANNER_AT = new ArrayList<>();

	private final @Nullable Screen parent;
	private final boolean settingsOnly;
	private int dx, dy, dw, dh;
	private final List<Win> wins = new ArrayList<>();
	private final List<Hit> hits = new ArrayList<>();
	private Win dragging;
	private int dragOX, dragOY;
	private @Nullable String focus;
	private final Map<String, StringBuilder> fields = new HashMap<>();
	private long openT, closeT;
	private boolean spotlight;
	private int mx, my;
	private boolean dark;
	private int accent;
	private int cBg, cSide, cTitle, cText, cSub, cSep, cField;

	// app state
	private int finderPlace;
	private int finderSel = -1;
	private long lastClick;
	private int lastClickIdx = -1;
	private int clipsTab;
	private @Nullable List<Path> viewList;
	private int viewIdx;
	private Ver.Img viewImg;
	private @Nullable Path viewImgPath;
	private @Nullable String msgPeer;
	private long lastTyping;
	private int noteSel;
	private int caret;
	private String calcIn = "0";
	private double calcAcc;
	private char calcOp;
	private boolean calcFresh = true;
	private int settingsPane;
	private static int[][] grid;
	private static int score;
	private static boolean over;

	public LaptopScreen() {
		this(null, false);
	}

	private LaptopScreen(@Nullable Screen parent, boolean settingsOnly) {
		super(Component.literal("Laptop"));
		this.parent = parent;
		this.settingsOnly = settingsOnly;
		this.openT = System.currentTimeMillis();
	}

	/** Mod Menu: the Settings app on its own. */
	public static Screen settingsOnly(Screen parent) {
		LaptopScreen s = new LaptopScreen(parent, true);
		s.openApp(App.SETTINGS);
		return s;
	}

	public static void banner(String title, String body) {
		BANNERS.add(new String[] {title, body});
		BANNER_AT.add(System.currentTimeMillis());
		while (BANNERS.size() > 3) {
			BANNERS.remove(0);
			BANNER_AT.remove(0);
		}
	}

	// ============================================================================================ lifecycle
	@Override
	protected void init() {
		current = this;
		int maxW = width - 24, maxH = height - 34;
		dw = Math.min(maxW, maxH * 16 / 10);
		dh = dw * 10 / 16;
		dx = (width - dw) / 2;
		dy = 8;
		for (Win w : wins) {
			clampWin(w);
		}
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public void onClose() {
		if (closeT == 0) {
			closeT = System.currentTimeMillis();
			focus = null;
			if (LaptopData.get().sounds && !settingsOnly) {
				Ver.pageTurn(1.4f);
			}
		}
	}

	@Override
	public void tick() {
		if (closeT > 0 && System.currentTimeMillis() - closeT > 300 * animScale) {
			minecraft.gui.setScreen(parent);
		}
	}

	@Override
	public void removed() {
		if (current == this) {
			current = null;
		}
		if (!settingsOnly) {
			LaptopView.closed();
		}
		Media.releaseThumbs();
		if (viewImg != null) {
			Ver.release(viewImg);
			viewImg = null;
		}
		LaptopData.touch();
		LaptopData.save();
	}

	// ============================================================================================ gametest hooks
	public static String state() {
		LaptopScreen s = current;
		if (s == null) {
			return "closed";
		}
		Win top = s.top();
		return (s.ready() ? "desktop" : "opening") + (top == null ? "" : ":" + top.app.name());
	}

	public boolean ready() {
		return progress() >= 1f && bootLeft() <= 0f && closeT == 0;
	}

	public void openApp(App a) {
		for (Win w : wins) {
			if (w.app == a) {
				w.min = false;
				wins.remove(w);
				wins.add(w);
				return;
			}
		}
		Win w = new Win(a);
		int[] size = switch (a) {
			case CALC -> new int[] {118, 170};
			case GAME -> new int[] {170, 200};
			case FACETIME -> new int[] {300, 200};
			case SOCIAL -> new int[] {280, 236};
			case MARKET -> new int[] {320, 230};
			case FINDMY -> new int[] {330, 220};
			case SETTINGS -> new int[] {300, 210};
			default -> new int[] {320, 210};
		};
		w.w = size[0];
		w.h = size[1];
		int n = wins.size();
		w.x = dx + (dw - w.w) / 2 + (n % 5) * 14 - 28;
		w.y = dy + 22 + (n % 5) * 10;
		if (settingsOnly) {
			w.x = dx + (dw - w.w) / 2;
			w.y = dy + (dh - w.h) / 2;
		}
		clampWin(w);
		wins.add(w);
		if (a == App.GAME && grid == null) {
			newGame();
		}
		if (a == App.MESSAGES && msgPeer == null) {
			List<String> f = Messenger.get().friends();
			msgPeer = f.isEmpty() ? null : f.get(0);
		}
		focus = null;
	}

	public void closeApp(App a) {
		wins.removeIf(w -> w.app == a);
		if (focus != null && a == App.MESSAGES && (focus.equals("msg") || focus.equals("add"))) {
			focus = null;
		}
	}

	public void setField(String id, String text) {
		fields.put(id, new StringBuilder(text));
		focus = id;
	}

	public void selectPeer(String p) {
		msgPeer = p;
	}

	public void setSettingsPane(int p) {
		settingsPane = p;
	}

	public List<Win> wins() {
		return wins;
	}

	public void socialCompose(boolean on) {
		socialCompose = on;
		socialPick = on ? 0 : -1;
		if (on) {
			fields.put("cap", new StringBuilder());
		}
	}

	public void socialSelect(@Nullable String id) {
		socialSel = id;
		focus = id == null ? null : "fc";
		fields.put("fc", new StringBuilder());
	}

	public void setClipsTab(int t) {
		clipsTab = t;
	}

	public void toggleSpotlight() {
		spotlight = !spotlight;
		if (spotlight) {
			fields.put("spot", new StringBuilder());
			focus = "spot";
		} else if ("spot".equals(focus)) {
			focus = null;
		}
	}

	private Win top() {
		for (int i = wins.size() - 1; i >= 0; i--) {
			if (!wins.get(i).min) {
				return wins.get(i);
			}
		}
		return null;
	}

	private void clampWin(Win w) {
		w.w = Math.min(w.w, dw - 8);
		w.h = Math.min(w.h, Math.max(100, dh - 48));
		w.x = Math.max(dx + 2, Math.min(w.x, dx + dw - w.w - 2));
		w.y = Math.max(dy + 13, Math.min(w.y, Math.max(dy + 13, dy + dh - w.h - 34)));
	}

	// ============================================================================================ animation
	private float elapsed() {
		return (System.currentTimeMillis() - openT) / (1000f * animScale);
	}

	private float delay() {
		return settingsOnly ? 0f : (LaptopData.get().glide && minecraft.options.getCameraType().isFirstPerson() ? 0.45f : 0.1f);
	}

	/** 0..1 lid rise of the on-screen laptop. */
	private float progress() {
		if (settingsOnly) {
			return 1f;
		}
		float p = Math.max(0f, Math.min(1f, (elapsed() - delay()) / 0.5f));
		if (closeT > 0) {
			p = Math.min(p, 1f - (System.currentTimeMillis() - closeT) / (300f * animScale));
		}
		return Math.max(0f, p);
	}

	/** Seconds of boot screen left (first open each session). */
	private float bootLeft() {
		if (settingsOnly || booted) {
			return 0f;
		}
		float left = delay() + 0.5f + 1.3f - elapsed();
		if (left <= 0f) {
			booted = true;
		}
		return Math.max(0f, left);
	}

	// ============================================================================================ palette
	private void palette() {
		dark = Desktop.dark();
		accent = Desktop.accent();
		cBg = dark ? 0xFF242428 : 0xFFFFFFFF;
		cSide = dark ? 0xFF1D1D21 : 0xFFF1F1F5;
		cTitle = dark ? 0xFF2E2E33 : 0xFFE8E8ED;
		cText = dark ? 0xFFF2F2F7 : 0xFF1C1C1E;
		cSub = dark ? 0xFF9A9AA3 : 0xFF6E6E76;
		cSep = dark ? 0xFF3A3A40 : 0xFFDCDCE2;
		cField = dark ? 0xFF1A1A1E : 0xFFF0F0F4;
	}

	// ============================================================================================ drawing helpers
	private void txt(GuiGraphicsExtractor g, String s, int x, int y, int c) {
		g.text(font, s, x, y, c, false);
	}

	private void ctxt(GuiGraphicsExtractor g, String s, int cx, int y, int c) {
		g.text(font, s, cx - font.width(s) / 2, y, c, false);
	}

	private void rtxt(GuiGraphicsExtractor g, String s, int rx, int y, int c) {
		g.text(font, s, rx - font.width(s), y, c, false);
	}

	private void bold(GuiGraphicsExtractor g, String s, int x, int y, int c) {
		g.text(font, Component.literal(s).withStyle(net.minecraft.ChatFormatting.BOLD), x, y, c, false);
	}

	private int boldW(String s) {
		return font.width(Component.literal(s).withStyle(net.minecraft.ChatFormatting.BOLD));
	}

	private void stxt(GuiGraphicsExtractor g, String s, float x, float y, float k, int c) {
		g.pose().pushMatrix();
		g.pose().translate(x, y);
		g.pose().scale(k, k);
		g.text(font, s, 0, 0, c, false);
		g.pose().popMatrix();
	}

	private String fit(String s, int w) {
		if (font.width(s) <= w) {
			return s;
		}
		while (s.length() > 1 && font.width(s + "...") > w) {
			s = s.substring(0, s.length() - 1);
		}
		return s + "...";
	}

	private List<String> wrap(String text, int w) {
		List<String> out = new ArrayList<>();
		for (String para : text.split("\n", -1)) {
			StringBuilder line = new StringBuilder();
			for (String word : para.split(" ", -1)) {
				String tryS = line.length() == 0 ? word : line + " " + word;
				if (font.width(tryS) <= w) {
					line.setLength(0);
					line.append(tryS);
				} else {
					if (line.length() > 0) {
						out.add(line.toString());
					}
					String wd = word;
					while (font.width(wd) > w && wd.length() > 1) {
						int n = wd.length();
						while (n > 1 && font.width(wd.substring(0, n)) > w) {
							n--;
						}
						out.add(wd.substring(0, n));
						wd = wd.substring(n);
					}
					line.setLength(0);
					line.append(wd);
				}
			}
			out.add(line.toString());
		}
		return out;
	}

	private boolean over(int x, int y, int w, int h) {
		return mx >= x && mx < x + w && my >= y && my < y + h;
	}

	private void hit(int x, int y, int w, int h, Runnable r) {
		hits.add(new Hit(x, y, w, h, r));
	}

	private void hit(String id, int x, int y, int w, int h, Runnable r) {
		hits.add(new Hit(x, y, w, h, r));
		RECTS.put(id, new int[] {x, y, w, h});
	}

	private void circle(GuiGraphicsExtractor g, int cx, int cy, int r, int c) {
		Ui.rr(g, cx - r, cy - r, r * 2, r * 2, r, c);
	}

	/** Right-pointing triangle. */
	private void play(GuiGraphicsExtractor g, int x, int y, int h, int c) {
		for (int i = 0; i < h; i++) {
			int w = (int) Math.round((h / 2.0 - Math.abs(i + 0.5 - h / 2.0)) * 1.6);
			g.fill(x, y + i, x + Math.max(1, w), y + i + 1, c);
		}
	}

	private boolean button(GuiGraphicsExtractor g, String id, String label, int x, int y, int w, int h, boolean primary, Runnable r) {
		boolean hov = over(x, y, w, h);
		int bg = primary ? accent : (dark ? 0xFF3A3A40 : 0xFFE4E4EA);
		if (hov) {
			bg = Desktop.mix(bg, 0xFFFFFFFF, dark || primary ? 0.12f : 0f);
			if (!dark && !primary) {
				bg = 0xFFD6D6DE;
			}
		}
		Ui.rr(g, x, y, w, h, 3, bg);
		ctxt(g, label, x + w / 2, y + (h - 8) / 2, primary ? 0xFFFFFFFF : cText);
		hit(id, x, y, w, h, r);
		return hov;
	}

	private void toggle(GuiGraphicsExtractor g, String id, int x, int y, boolean on, Runnable r) {
		Ui.rr(g, x, y, 18, 10, 5, on ? 0xFF30D158 : (dark ? 0xFF48484E : 0xFFD1D1D6));
		circle(g, on ? x + 13 : x + 5, y + 5, 4, 0xFFFFFFFF);
		hit(id, x, y, 18, 10, r);
	}

	private void face(GuiGraphicsExtractor g, String name, int x, int y, int size) {
		PlayerSkin skin = DefaultPlayerSkin.getDefaultSkin();
		if (minecraft.getConnection() != null) {
			PlayerInfo i = minecraft.getConnection().getPlayerInfoIgnoreCase(name);
			if (i != null) {
				skin = i.getSkin();
			}
		}
		if (name.equalsIgnoreCase(minecraft.getUser().getName()) && minecraft.player != null && minecraft.getConnection() != null) {
			PlayerInfo i = minecraft.getConnection().getPlayerInfo(minecraft.player.getUUID());
			if (i != null) {
				skin = i.getSkin();
			}
		}
		PlayerFaceExtractor.extractRenderState(g, skin, x, y, size);
	}

	private String clock() {
		return LocalTime.now().format(DateTimeFormatter.ofPattern(LaptopData.get().use24h ? "HH:mm" : "h:mm a", Locale.US));
	}

	private static String when(long ts) {
		LocalDateTime t = LocalDateTime.ofInstant(Instant.ofEpochMilli(ts), ZoneId.systemDefault());
		boolean today = t.toLocalDate().equals(java.time.LocalDate.now());
		return t.format(DateTimeFormatter.ofPattern(today ? (LaptopData.get().use24h ? "HH:mm" : "h:mm a") : "MMM d", Locale.US));
	}

	// ============================================================================================ frame
	@Override
	public void extractBackground(GuiGraphicsExtractor g) { int mouseX = g.mouseX(); int mouseY = g.mouseY(); float a = g.partialTicks();
		if (minecraft.level == null) {
			g.fill(0, 0, width, height, 0xFF0B0B0E);
		}
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g) { int mouseX = g.mouseX(); int mouseY = g.mouseY(); float a = g.partialTicks();
		mx = mouseX;
		my = mouseY;
		hits.clear();
		palette();
		float p = LaptopView.ease(progress());
		if (p <= 0f) {
			return;
		}
		// slight vignette so the laptop reads against the world
		g.fill(0, 0, width, height, ((int) (0x55 * p) << 24));
		int hingeY = dy + dh + 6;
		// keyboard deck slides up
		g.pose().pushMatrix();
		g.pose().translate(0, (1f - p) * 50f);
		drawDeck(g, hingeY);
		g.pose().popMatrix();
		// lid rises from the hinge
		g.pose().pushMatrix();
		g.pose().translate(0, hingeY + (1f - p) * 50f);
		g.pose().scale(1f, Math.max(0.02f, p));
		g.pose().translate(0, -hingeY);
		drawLid(g);
		float boot = bootLeft();
		if (p < 1f) {
			g.fill(dx, dy, dx + dw, dy + dh, 0xFF000000);
		} else if (boot > 0f) {
			drawBoot(g, boot);
		} else {
			g.enableScissor(dx, dy, dx + dw, dy + dh);
			drawDesktop(g);
			g.disableScissor();
			float wake = elapsed() - delay() - 0.5f - (bootShown ? 1.3f : 0f);
			if (wake < 0.35f && !settingsOnly) {
				g.fill(dx, dy, dx + dw, dy + dh, ((int) (255 * Math.max(0f, 1f - wake / 0.35f)) << 24));
			}
		}
		g.pose().popMatrix();
	}

	private void drawLid(GuiGraphicsExtractor g) {
		int b = 6;
		int body = LaptopRenderer.BODY[Math.floorMod(LaptopData.get().body, LaptopRenderer.BODY.length)][0];
		// thin aluminium rim, then black glass bezel
		Ui.rr(g, dx - b - 1, dy - b - 1, dw + b * 2 + 2, dh + b * 2 + 2, 9, Desktop.mix(body, 0xFF000000, 0.35f));
		Ui.rr(g, dx - b, dy - b, dw + b * 2, dh + b * 2, 8, 0xFF0A0A0C);
		// notch with camera
		int nw = 34;
		Ui.rr(g, dx + dw / 2 - nw / 2, dy - 1, nw, 6, 2, 0xFF0A0A0C);
		circle(g, dx + dw / 2, dy + 1, 1, 0xFF1E2A3A);
		g.fill(dx, dy, dx + dw, dy + dh, 0xFF000000);
	}

	private void drawDeck(GuiGraphicsExtractor g, int y0) {
		int[] col = LaptopRenderer.BODY[Math.floorMod(LaptopData.get().body, LaptopRenderer.BODY.length)];
		int w0 = dw + 14;
		int rows = height - y0 + 60;
		for (int i = 0; i < rows; i++) {
			float t = i / 60f;
			int half = (int) (w0 / 2 + t * 70);
			int c = Desktop.mix(col[0], Desktop.mix(col[0], 0xFF000000, 0.25f), Math.min(1f, t * 0.8f));
			g.fill(width / 2 - half, y0 + i, width / 2 + half, y0 + i + 1, c);
		}
		// hinge shadow and the front lip of the lid
		g.fill(width / 2 - w0 / 2 + 6, y0, width / 2 + w0 / 2 - 6, y0 + 2, Desktop.mix(col[0], 0xFF000000, 0.45f));
		// key rows in perspective
		int key = col[1];
		int ky = y0 + 6;
		for (int r = 0; r < 4 && ky < height + 10; r++) {
			float t = (ky - y0) / 60f;
			int half = (int) ((w0 / 2 - 40) + t * 70);
			int kh = 5 + r * 2;
			int n = 14;
			int gap = 2 + r / 2;
			int kw = (half * 2 - gap * (n - 1)) / n;
			for (int i = 0; i < n; i++) {
				int x = width / 2 - half + i * (kw + gap);
				g.fill(x, ky, x + kw, ky + kh, key);
			}
			ky += kh + gap + 1;
		}
	}

	private boolean bootShown;

	private void drawBoot(GuiGraphicsExtractor g, float left) {
		bootShown = true;
		g.fill(dx, dy, dx + dw, dy + dh, 0xFF000000);
		float t = 1.3f - left;
		int a = (int) (255 * Math.min(1f, t / 0.3f));
		int c = (a << 24) | 0xF2F2F2;
		int cx = dx + dw / 2, cy = dy + dh / 2 - 12;
		// boot logo: a little glowing grass block
		Ui.rr(g, cx - 9, cy - 9, 18, 18, 3, (a << 24) | 0x6B4A2B);
		Ui.rr(g, cx - 9, cy - 9, 18, 7, 3, (a << 24) | 0x5FB045);
		g.fill(cx - 9, cy - 4, cx + 9, cy - 2, (a << 24) | 0x5FB045);
		int bw = 70;
		Ui.rr(g, cx - bw / 2, cy + 24, bw, 3, 1, (Math.min(a, 90) << 24) | 0xFFFFFF);
		Ui.rr(g, cx - bw / 2, cy + 24, (int) (bw * Math.min(1f, t / 1.1f)), 3, 1, c);
		if (t < 0.05f && LaptopData.get().sounds) {
			Ver.ui(SoundEvents.NOTE_BLOCK_CHIME, 0.75f);
		}
	}

	// ============================================================================================ desktop
	private void drawDesktop(GuiGraphicsExtractor g) {
		RECTS.clear();
		drawWallpaper(g, dx, dy, dw, dh, Desktop.WALLPAPERS[Math.floorMod(LaptopData.get().wallpaper, Desktop.WALLPAPERS.length)]);
		// clicking the bare desktop unfocuses fields and closes Spotlight
		hit(dx, dy, dw, dh, () -> {
			focus = null;
			spotlight = false;
		});
		// widgets sit on the desktop only: hide them as soon as a window would cover any part of them
		boolean covered = false;
		for (Win w : wins) {
			if (w.min) {
				continue;
			}
			int wx = w.max ? dx + 2 : w.x, wy = w.max ? dy + 13 : w.y, ww = w.max ? dw - 4 : w.w, wh = w.max ? dh - 46 : w.h;
			covered |= wx < dx + 10 + WIDGET_W + 6 && wx + ww > dx + 4 && wy < dy + 18 + 52 + 58 + 56 && wy + wh > dy + 14;
		}
		if (LaptopData.get().widgets && !covered) {
			drawWidgets(g);
		}
		for (Win w : new ArrayList<>(wins)) {
			if (!w.min) {
				drawWindow(g, w, w == top());
			}
		}
		drawMenuBar(g);
		drawDock(g);
		drawCallBanner(g);
		drawBanners(g);
		if (spotlight) {
			drawSpotlight(g);
		}
	}

	void drawWallpaper(GuiGraphicsExtractor g, int x, int y, int w, int h, Desktop.Wallpaper wp) {
		int[] c = wp.colors();
		g.fillGradient(x, y, x + w, y + h / 2, c[0], c[1]);
		g.fillGradient(x, y + h / 2, x + w, y + h, c[1], c[2]);
		if (wp.waves()) {
			float time = (System.currentTimeMillis() % 600000L) / 1000f;
			for (int k = 0; k < 3; k++) {
				int col = Desktop.mix(c[2], 0xFFFFFFFF, 0.25f + k * 0.15f) & 0x00FFFFFF | (0x22 + k * 0x0C) << 24;
				float base = y + h * (0.45f + k * 0.14f);
				float amp = h * (0.06f + k * 0.02f);
				for (int i = 0; i < w; i += 2) {
					float yy = base + (float) Math.sin(i / (float) w * Math.PI * (2.0 + k) + k * 1.7 + time * 0.08) * amp;
					g.fill(x + i, (int) yy, x + Math.min(w, i + 2), y + h, col);
				}
			}
		} else {
			// Overworld: blocky hills
			for (int i = 0; i < w; i += 8) {
				int hh = (int) (h * 0.22 + Math.sin(i * 0.05) * h * 0.06 + Math.sin(i * 0.013) * h * 0.08);
				g.fill(x + i, y + h - hh, x + Math.min(w, i + 8), y + h - hh + 4, 0xFF6DBB45);
				g.fill(x + i, y + h - hh + 4, x + Math.min(w, i + 8), y + h, 0xFF8A5A33);
			}
		}
	}

	private void drawMenuBar(GuiGraphicsExtractor g) {
		int h = 11;
		g.fill(dx, dy, dx + dw, dy + h, dark ? 0xCC18181C : 0xCCF4F4F8);
		int fg = dark ? 0xFFF2F2F7 : 0xFF1C1C1E;
		// logo: tiny grass block
		int lx = dx + 7, ly = dy + 2;
		g.fill(lx, ly, lx + 7, ly + 7, 0xFF8A5A33);
		g.fill(lx, ly, lx + 7, ly + 3, 0xFF5FB045);
		Win t = top();
		String app = t == null ? "Finder" : t.app.title;
		int x = lx + 13;
		bold(g, app, x, dy + 2, fg);
		x += boldW(app) + 9;
		for (String m : new String[] {"File", "Edit", "View", "Window", "Help"}) {
			txt(g, m, x, dy + 2, fg);
			x += font.width(m) + 9;
		}
		// right side: clock, battery (your health), signal (server), search
		LocalDateTime now = LocalDateTime.now();
		String clock = now.format(DateTimeFormatter.ofPattern("EEE MMM d", Locale.US)) + "  " + clock();
		int rx = dx + dw - 7;
		rtxt(g, clock, rx, dy + 2, fg);
		rx -= font.width(clock) + 9;
		float hp = minecraft.player == null ? 1f : Math.max(0f, Math.min(1f, minecraft.player.getHealth() / minecraft.player.getMaxHealth()));
		Ui.rrb(g, rx - 15, dy + 2, 14, 7, 2, dark ? 0xFF18181C : 0xFFF4F4F8, fg);
		g.fill(rx - 13, dy + 4, rx - 13 + Math.max(1, (int) (10 * hp)), dy + 7, hp < 0.25f ? 0xFFFF453A : fg);
		g.fill(rx - 1, dy + 4, rx, dy + 7, fg);
		rx -= 24;
		boolean online = minecraft.getConnection() != null && !minecraft.hasSingleplayerServer();
		for (int i = 0; i < 3; i++) {
			g.fill(rx - 9 + i * 3, dy + 8 - (i + 1) * 2, rx - 7 + i * 3, dy + 9, online ? fg : (fg & 0x00FFFFFF) | 0x55000000);
		}
		rx -= 18;
		// search glass
		boolean hov = over(rx - 9, dy, 11, h);
		Ui.rr(g, rx - 8, dy + 2, 6, 6, 3, fg);
		Ui.rr(g, rx - 7, dy + 3, 4, 4, 2, dark ? 0xFF18181C : 0xFFF4F4F8);
		g.fill(rx - 3, dy + 7, rx - 1, dy + 9, fg);
		if (hov) {
			g.fill(rx - 10, dy, rx + 1, dy + h, 0x22FFFFFF);
		}
		hit("menu:search", rx - 10, dy, 12, h, this::toggleSpotlight);
	}

	static final int WIDGET_W = 120;

	private void drawWidgets(GuiGraphicsExtractor g) {
		int x = dx + 10, y = dy + 18, w = WIDGET_W;
		int glass = dark ? 0xB0202024 : 0xC8FFFFFF;
		int fg = dark ? 0xFFF2F2F7 : 0xFF1C1C1E, sub = dark ? 0xFFB0B0B8 : 0xFF5E5E66;
		// world widget: biome, time of day, weather
		Ui.rr(g, x, y, w, 52, 7, glass);
		String biome = "Unknown";
		String time = "";
		String weather = "";
		if (minecraft.level != null && minecraft.player != null) {
			BlockPos pos = minecraft.player.blockPosition();
			biome = minecraft.level.getBiome(pos).unwrapKey().map(k -> pretty(k.identifier().getPath())).orElse("Unknown");
			long t = Math.floorMod(minecraft.level.getOverworldClockTime(), 24000L);
			int hrs = (int) ((t / 1000 + 6) % 24), mins = (int) (t % 1000 * 60 / 1000);
			time = LaptopData.get().use24h ? String.format(Locale.ROOT, "%02d:%02d", hrs, mins) : String.format(Locale.ROOT, "%d:%02d %s", hrs % 12 == 0 ? 12 : hrs % 12, mins, hrs < 12 ? "AM" : "PM");
			weather = minecraft.level.isThundering() ? "Thunderstorm" : minecraft.level.isRaining() ? "Rain" : (hrs >= 6 && hrs < 19 ? "Sunny" : "Clear night");
		}
		txt(g, fit(biome, w - 12), x + 7, y + 6, fg);
		stxt(g, time, x + 7, y + 18, Math.min(1.6f, (w - 34) / (float) Math.max(1, font.width(time))), fg);
		txt(g, weather, x + 7, y + 38, sub);
		boolean day = weather.equals("Sunny");
		if (day) {
			circle(g, x + w - 15, y + 15, 7, 0xFFFFC83D);
		} else if (weather.equals("Clear night")) {
			circle(g, x + w - 15, y + 15, 6, 0xFFE8E8F0);
			circle(g, x + w - 12, y + 13, 5, glass | 0xFF000000);
		} else {
			Ui.rr(g, x + w - 24, y + 11, 18, 8, 4, 0xFFC8CCD6);
			Ui.rr(g, x + w - 20, y + 7, 9, 8, 4, 0xFFC8CCD6);
		}
		// friends widget
		y += 58;
		Messenger m = Messenger.get();
		List<String> on = new ArrayList<>();
		for (String f : m.friends()) {
			if (LaptopNet.online(f)) {
				on.add(f);
			}
		}
		int fh = 22 + Math.min(3, Math.max(1, on.size())) * 11;
		Ui.rr(g, x, y, w, fh, 7, glass);
		txt(g, fit("Friends online", w - 26), x + 7, y + 6, fg);
		rtxt(g, String.valueOf(on.size()), x + w - 7, y + 6, sub);
		if (on.isEmpty()) {
			txt(g, fit(m.friends().isEmpty() ? "Add friends in Messages" : "Nobody right now", w - 14), x + 7, y + 19, sub);
		}
		for (int i = 0; i < Math.min(3, on.size()); i++) {
			circle(g, x + 10, y + 23 + i * 11, 2, 0xFF30D158);
			txt(g, fit(on.get(i), w - 22), x + 16, y + 19 + i * 11, fg);
		}
	}

	private static String pretty(String id) {
		StringBuilder b = new StringBuilder();
		for (String p : id.split("_")) {
			if (!p.isEmpty()) {
				b.append(b.length() == 0 ? "" : " ").append(Character.toUpperCase(p.charAt(0))).append(p.substring(1));
			}
		}
		return b.toString();
	}

	/** Pointer position at the last dock click; the dock tooltip stays hidden until the pointer moves. */
	private int tipHushX = Integer.MIN_VALUE, tipHushY = Integer.MIN_VALUE;

	private void drawDock(GuiGraphicsExtractor g) {
		App[] apps = App.values();
		int base = 20, gap = 4;
		int dockY = dy + dh - base - 8;
		boolean near = my >= dockY - 14 && my < dy + dh && mx >= dx && mx < dx + dw;
		float[] sizes = new float[apps.length];
		float total = 0;
		int approxX = dx + dw / 2 - (apps.length * (base + gap)) / 2;
		for (int i = 0; i < apps.length; i++) {
			float cx = approxX + i * (base + gap) + base / 2f;
			float d = Math.abs(mx - cx);
			sizes[i] = base + (near ? Math.max(0f, 1f - d / 42f) * 10f : 0f);
			total += sizes[i] + gap;
		}
		int panelW = (int) total + 8;
		int px = dx + dw / 2 - panelW / 2;
		Ui.rr(g, px, dockY - 3, panelW, base + 9, 7, dark ? 0x99303036 : 0x99F6F6FA);
		g.fill(px + 5, dockY - 3, px + panelW - 5, dockY - 2, 0x33FFFFFF);
		float x = px + 4 + gap / 2f;
		Messenger m = Messenger.get();
		for (int i = 0; i < apps.length; i++) {
			App app = apps[i];
			int s = Math.round(sizes[i]);
			int ix = Math.round(x), iy = dockY + base - s;
			icon(g, app, ix, iy, s);
			int badge = app == App.MESSAGES ? m.totalUnread() : app == App.SOCIAL ? Feed.unseen() : app == App.MARKET ? Market.unseen() : app == App.FINDMY ? FindMy.ASKING.size() : app == App.FACETIME && m.callState().equals("RINGING") ? 1 : 0;
			if (badge > 0) {
				circle(g, ix + s - 2, iy + 2, 4, 0xFFFF3B30);
				ctxt(g, badge > 9 ? "9+" : String.valueOf(badge), ix + s - 2, iy - 2, 0xFFFFFFFF);
			}
			boolean running = false;
			for (Win w : wins) {
				running |= w.app == app;
			}
			if (running) {
				g.fill(ix + s / 2, dockY + base + 2, ix + s / 2 + 2, dockY + base + 4, dark ? 0xFFE0E0E6 : 0xFF3A3A40);
			}
			if (near && over(ix, iy, s, s) && (mx != tipHushX || my != tipHushY)) {
				int tw = font.width(app.title) + 10;
				Ui.rr(g, ix + s / 2 - tw / 2, iy - 16, tw, 12, 4, dark ? 0xEE2A2A2E : 0xEEF6F6FA);
				ctxt(g, app.title, ix + s / 2, iy - 14, cText);
			}
			final App fa = app;
			hit("app:" + app.title, ix, iy, s, s, () -> {
				tipHushX = mx;
				tipHushY = my;
				openApp(fa);
				click();
			});
			x += sizes[i] + gap;
		}
	}

	private void click() {
		if (LaptopData.get().sounds) {
			Ver.ui(SoundEvents.UI_BUTTON_CLICK, 1.8f);
		}
	}

	/** App icons, drawn with shapes (no textures). */
	void icon(GuiGraphicsExtractor g, App app, int x, int y, int s) {
		int r = Math.max(3, s / 4);
		switch (app) {
			case MARKET -> {
				Ui.rr(g, x, y, s, s, r, 0xFFFF9500);
				Ui.rr(g, x + s * 20 / 100, y + s * 36 / 100, s * 60 / 100, s * 46 / 100, Math.max(2, r / 2), 0xFFFFFFFF);
				Ui.rr(g, x + s * 32 / 100, y + s * 20 / 100, s * 36 / 100, s * 20 / 100, Math.max(2, r / 2), 0xFFFFFFFF);
				Ui.rr(g, x + s * 38 / 100, y + s * 26 / 100, s * 24 / 100, s * 14 / 100, 1, 0xFFFF9500);
			}
			case FINDER -> {
				Ui.rr(g, x, y, s, s, r, 0xFF1E7BE6);
				Ui.rr(g, x, y, s / 2, s, r, 0xFF7CCBFF);
				g.fill(x + s / 2 - 1, y + 2, x + s / 2 + 1, y + s - 2, 0xFF0E3E7A);
				g.fill(x + s / 4, y + s / 3, x + s / 4 + 2, y + s / 3 + 3, 0xFF0E3E7A);
				g.fill(x + s * 3 / 4 - 2, y + s / 3, x + s * 3 / 4, y + s / 3 + 3, 0xFFFFFFFF);
				g.fill(x + s / 4, y + s * 2 / 3, x + s * 3 / 4, y + s * 2 / 3 + 1, 0xFF0E3E7A);
			}
			case CLIPS -> {
				g.fillGradient(x, y + r, x + s, y + s - r, 0xFFFFB13B, 0xFFFF3B6E);
				Ui.rr(g, x, y, s, r * 2, r, 0xFFFFB13B);
				Ui.rr(g, x, y + s - r * 2, s, r * 2, r, 0xFFFF3B6E);
				Ui.rr(g, x + s / 5, y + s / 4, s * 3 / 5, s / 2, 2, 0xFFFFFFFF);
				play(g, x + s / 2 - s / 10, y + s / 4 + s / 8, s / 4, 0xFFFF5A5A);
			}
			case MESSAGES -> {
				Ui.rr(g, x, y, s, s, r, 0xFF34C759);
				Ui.rr(g, x + s / 6, y + s / 5, s * 2 / 3, s / 2, s / 4, 0xFFFFFFFF);
				g.fill(x + s / 4, y + s * 6 / 10, x + s / 4 + 3, y + s * 3 / 4, 0xFFFFFFFF);
			}
			case FACETIME -> {
				Ui.rr(g, x, y, s, s, r, 0xFF2FBF5B);
				Ui.rr(g, x + s / 6, y + s / 3, s / 2, s / 3, 2, 0xFFFFFFFF);
				for (int i = 0; i < s / 3; i++) {
					int w = Math.max(1, s / 6 - Math.abs(i - s / 6) / 2);
					g.fill(x + s * 2 / 3, y + s / 3 + i, x + s * 2 / 3 + w + 1, y + s / 3 + i + 1, 0xFFFFFFFF);
				}
			}
			case SOCIAL -> {
				// warm gradient tile with a white camera outline
				g.fillGradient(x, y + r, x + s, y + s - r, 0xFF8A3CF0, 0xFFFF7A3D);
				Ui.rr(g, x, y, s, r * 2, r, 0xFF8A3CF0);
				Ui.rr(g, x, y + s - r * 2, s, r * 2, r, 0xFFFF7A3D);
				int b = Math.max(1, s / 14), m = s / 5;
				Ui.rrb(g, x + m, y + m, s - 2 * m, s - 2 * m, Math.max(2, s / 6), 0x00000000, 0xFFFFFFFF);
				if (b > 1) {
					Ui.rrb(g, x + m + 1, y + m + 1, s - 2 * m - 2, s - 2 * m - 2, Math.max(2, s / 6 - 1), 0x00000000, 0xFFFFFFFF);
				}
				circle(g, x + s / 2, y + s / 2, Math.max(2, s / 6), 0xFFFFFFFF);
				circle(g, x + s / 2, y + s / 2, Math.max(1, s / 6 - b - 1), 0xFFC0508A);
				g.fill(x + s - m - b * 3 - 1, y + m + b * 2, x + s - m - b * 2, y + m + b * 3 + 1, 0xFFFFFFFF);
			}
			case FINDMY -> {
				Ui.rr(g, x, y, s, s, r, 0xFFF2F2F7);
				circle(g, x + s / 2, y + s / 2, s * 3 / 8, 0xFF34C759);
				circle(g, x + s / 2, y + s / 2, s / 4, 0xFFF2F2F7);
				circle(g, x + s / 2, y + s / 2, Math.max(1, s / 6), 0xFF0A84FF);
				circle(g, x + s / 2, y + s / 2, Math.max(1, s / 10), 0xFFFFFFFF);
			}
			case NOTES -> {
				Ui.rr(g, x, y, s, s, r, 0xFFFFFFFF);
				Ui.rr(g, x, y, s, s / 3, r, 0xFFFFD54A);
				g.fill(x, y + s / 3 - 2, x + s, y + s / 3, 0xFFFFD54A);
				for (int i = 0; i < 3; i++) {
					g.fill(x + s / 6, y + s / 2 + i * (s / 7), x + s - s / 6, y + s / 2 + i * (s / 7) + 1, 0xFFCFCFD4);
				}
			}
			case CALC -> {
				Ui.rr(g, x, y, s, s, r, 0xFF3A3A40);
				int cell = Math.max(2, s / 6);
				for (int i = 0; i < 3; i++) {
					for (int j = 0; j < 3; j++) {
						int c = j == 2 ? 0xFFFF9F0A : 0xFFB8B8C0;
						Ui.rr(g, x + s / 6 + j * (cell + 2), y + s / 6 + i * (cell + 2), cell, cell, 1, c);
					}
				}
			}
			case GAME -> {
				Ui.rr(g, x, y, s, s, r, 0xFFEDC22E);
				float k = s / 34f;
				g.pose().pushMatrix();
				g.pose().translate(x + s / 2f, y + s / 2f - 4 * k * 1.3f);
				g.pose().scale(k * 1.3f, k * 1.3f);
				g.text(font, "2048", -font.width("2048") / 2, 0, 0xFFFFFFFF, false);
				g.pose().popMatrix();
			}
			case SETTINGS -> {
				Ui.rr(g, x, y, s, s, r, 0xFF8E8E96);
				int cx = x + s / 2, cy = y + s / 2, R = s / 3;
				for (int i = 0; i < 8; i++) {
					double a = Math.PI * i / 4;
					int tx = cx + (int) Math.round(Math.cos(a) * R), ty = cy + (int) Math.round(Math.sin(a) * R);
					g.fill(tx - 1, ty - 1, tx + 2, ty + 2, 0xFF3A3A40);
				}
				circle(g, cx, cy, R - 1, 0xFF3A3A40);
				circle(g, cx, cy, Math.max(1, R / 2), 0xFF8E8E96);
			}
		}
	}

	private void drawWindow(GuiGraphicsExtractor g, Win w, boolean focused) {
		int x = w.x, y = w.y, ww = w.w, hh = w.h;
		if (w.max) {
			x = dx + 2;
			y = dy + 13;
			ww = dw - 4;
			hh = dh - 46;
		}
		float age = (System.currentTimeMillis() - w.opened) / (150f * animScale);
		boolean anim = age < 1f;
		if (anim) {
			float k = 0.9f + 0.1f * LaptopView.ease(age);
			g.pose().pushMatrix();
			g.pose().translate(x + ww / 2f, y + hh / 2f);
			g.pose().scale(k, k);
			g.pose().translate(-(x + ww / 2f), -(y + hh / 2f));
		}
		// shadow
		Ui.rr(g, x - 3, y - 1, ww + 6, hh + 6, 8, focused ? 0x30000000 : 0x18000000);
		Ui.rr(g, x - 1, y, ww + 2, hh + 2, 6, 0x22000000);
		Ui.rr(g, x - 1, y - 1, ww + 2, hh + 2, 6, dark ? 0xFF4A4A50 : 0xFFC4C4CA);
		Ui.rr(g, x, y, ww, hh, 5, cBg);
		// focus blocker: clicks on the window land here unless a control is on top
		final Win fw = w;
		hit(x, y, ww, hh, () -> {
			wins.remove(fw);
			wins.add(fw);
		});
		int th = 14;
		boolean darkTitle = w.app == App.FACETIME;
		Ui.rr(g, x, y, ww, th + 4, 5, darkTitle ? 0xFF1C1C1E : cTitle);
		g.fill(x, y + th, x + ww, y + th + 4, w.app == App.FACETIME ? 0xFF1C1C1E : cBg);
		g.fill(x, y + th, x + ww, y + th + 1, darkTitle ? 0xFF2A2A2E : cSep);
		// traffic lights
		boolean lightsHover = over(x + 3, y + 2, 32, 10);
		int[] cols = {0xFFFF5F57, 0xFFFEBC2E, 0xFF28C840};
		for (int i = 0; i < 3; i++) {
			int cx = x + 8 + i * 10, cy = y + 7;
			circle(g, cx, cy, 3, focused || lightsHover ? cols[i] : (dark ? 0xFF4A4A50 : 0xFFCDCDD2));
			if (lightsHover) {
				g.fill(cx - 1, cy - 1, cx + 1, cy + 1, 0x99000000);
			}
		}
		ctxt(g, fit(w.app.title, ww - 90), x + ww / 2, y + 3, darkTitle ? 0xFFE8E8EE : (focused ? cText : cSub));
		hit(x + 14, y, ww - 14, th, () -> {
			wins.remove(fw);
			wins.add(fw);
			if (!fw.max) {
				dragging = fw;
				dragOX = mx - fw.x;
				dragOY = my - fw.y;
			}
		});
		hit("close:" + w.app.title, x + 4, y + 3, 8, 8, () -> closeApp(fw.app));
		hit("min:" + w.app.title, x + 14, y + 3, 8, 8, () -> fw.min = true);
		hit("max:" + w.app.title, x + 24, y + 3, 8, 8, () -> fw.max = !fw.max);
		int cx0 = x + 1, cy0 = y + th + 1, cw = ww - 2, ch = hh - th - 2;
		g.enableScissor(cx0, cy0, cx0 + cw, cy0 + ch);
		switch (w.app) {
			case FINDER -> drawFinder(g, w, cx0, cy0, cw, ch);
			case CLIPS -> drawClips(g, w, cx0, cy0, cw, ch);
			case MESSAGES -> drawMessages(g, w, cx0, cy0, cw, ch);
			case FACETIME -> drawFaceTime(g, w, cx0, cy0, cw, ch);
			case SOCIAL -> drawSocial(g, w, cx0, cy0, cw, ch);
			case MARKET -> drawMarket(g, w, cx0, cy0, cw, ch);
			case FINDMY -> drawFindMy(g, w, cx0, cy0, cw, ch);
			case NOTES -> drawNotes(g, w, cx0, cy0, cw, ch);
			case CALC -> drawCalc(g, w, cx0, cy0, cw, ch);
			case GAME -> drawGame(g, w, cx0, cy0, cw, ch);
			case SETTINGS -> drawSettings(g, w, cx0, cy0, cw, ch);
		}
		g.disableScissor();
		if (anim) {
			g.pose().popMatrix();
		}
	}

	private void drawSpotlight(GuiGraphicsExtractor g) {
		int w = 230, x = dx + dw / 2 - w / 2, y = dy + dh / 4;
		String q = fields.getOrDefault("spot", new StringBuilder()).toString().toLowerCase(Locale.ROOT).strip();
		List<String[]> res = new ArrayList<>();
		for (App a : App.values()) {
			if (q.isEmpty() || a.title.toLowerCase(Locale.ROOT).contains(q)) {
				res.add(new String[] {"app", a.name(), a.title, "Application"});
			}
		}
		if (!q.isEmpty()) {
			List<LaptopData.Note> notes = LaptopData.get().notes;
			for (int i = 0; i < notes.size(); i++) {
				if (notes.get(i).text.toLowerCase(Locale.ROOT).contains(q)) {
					res.add(new String[] {"note", String.valueOf(i), noteTitle(notes.get(i)), "Note"});
				}
			}
			for (String f : Messenger.get().friends()) {
				if (f.toLowerCase(Locale.ROOT).contains(q)) {
					res.add(new String[] {"friend", f, "Message " + f, "Contact"});
				}
			}
		}
		int rows = Math.min(6, res.size());
		int h = 22 + (rows > 0 ? rows * 13 + 6 : 0);
		Ui.rr(g, x - 1, y - 1, w + 2, h + 2, 8, 0x55000000);
		Ui.rr(g, x, y, w, h, 7, dark ? 0xF02A2A2E : 0xF5F8F8FB);
		Ui.rr(g, x + 8, y + 7, 7, 7, 3, cSub);
		Ui.rr(g, x + 9, y + 8, 5, 5, 2, dark ? 0xFF2A2A2E : 0xFFF8F8FB);
		g.fill(x + 13, y + 13, x + 15, y + 15, cSub);
		String typed = fields.getOrDefault("spot", new StringBuilder()).toString();
		txt(g, typed.isEmpty() ? "Spotlight Search" : typed, x + 22, y + 7, typed.isEmpty() ? cSub : cText);
		if ("spot".equals(focus) && System.currentTimeMillis() / 500 % 2 == 0) {
			g.fill(x + 22 + font.width(typed), y + 6, x + 23 + font.width(typed), y + 16, accent);
		}
		hit(x, y, w, h, () -> focus = "spot");
		for (int i = 0; i < rows; i++) {
			String[] r = res.get(i);
			int ry = y + 24 + i * 13;
			boolean sel = i == 0 || over(x + 4, ry - 1, w - 8, 13);
			if (sel) {
				Ui.rr(g, x + 4, ry - 1, w - 8, 13, 3, i == 0 ? accent : (dark ? 0x33FFFFFF : 0x22000000));
			}
			if (r[0].equals("app")) {
				icon(g, App.valueOf(r[1]), x + 8, ry, 10);
			} else {
				Ui.rr(g, x + 8, ry, 10, 10, 2, r[0].equals("note") ? 0xFFFFD54A : 0xFF34C759);
			}
			txt(g, fit(r[2], w - 90), x + 22, ry + 1, i == 0 ? 0xFFFFFFFF : cText);
			rtxt(g, r[3], x + w - 9, ry + 1, i == 0 ? 0xDDFFFFFF : cSub);
			hit(x + 4, ry - 1, w - 8, 13, () -> runResult(r));
		}
		spotFirst = res.isEmpty() ? null : res.get(0);
	}

	private String @Nullable [] spotFirst;

	private void runResult(String[] r) {
		spotlight = false;
		focus = null;
		switch (r[0]) {
			case "app" -> openApp(App.valueOf(r[1]));
			case "note" -> {
				noteSel = Integer.parseInt(r[1]);
				openApp(App.NOTES);
			}
			default -> {
				msgPeer = r[1];
				openApp(App.MESSAGES);
			}
		}
	}

	private void drawBanners(GuiGraphicsExtractor g) {
		long now = System.currentTimeMillis();
		int y = dy + 15;
		for (int i = 0; i < BANNERS.size(); i++) {
			long age = now - BANNER_AT.get(i);
			if (age > 4500) {
				continue;
			}
			float slide = Math.min(1f, age / 250f) * Math.min(1f, (4500 - age) / 250f);
			int w = 140, h = 30;
			int x = dx + dw - 6 - (int) (w * LaptopView.ease(slide));
			Ui.rr(g, x, y, w, h, 7, dark ? 0xF0303036 : 0xF5FAFAFC);
			String[] b = BANNERS.get(i);
			App a = b[0].equals("FaceTime") ? App.FACETIME : b[0].equals("Messages") ? App.MESSAGES : App.SETTINGS;
			icon(g, a, x + 6, y + 7, 16);
			txt(g, fit(b[0], w - 34), x + 27, y + 5, cText);
			txt(g, fit(b[1], w - 34), x + 27, y + 16, cSub);
			final App fa = a;
			hit(x, y, w, h, () -> openApp(fa));
			y += h + 4;
		}
	}

	private void drawCallBanner(GuiGraphicsExtractor g) {
		Messenger m = Messenger.get();
		if (!m.callState().equals("RINGING")) {
			return;
		}
		Win t = top();
		if (t != null && t.app == App.FACETIME) {
			return;
		}
		String who = m.callPeer() == null ? "Someone" : m.callPeer();
		int w = 170, h = 34, x = dx + dw - w - 6, y = dy + dh - h - 40;
		Ui.rr(g, x, y, w, h, 8, 0xF0202024);
		face(g, who, x + 7, y + 9, 16);
		txt(g, fit(who, 70), x + 28, y + 7, 0xFFFFFFFF);
		txt(g, "FaceTime Video", x + 28, y + 18, 0xFFAAAAB2);
		circle(g, x + w - 38, y + h / 2, 8, 0xFFFF3B30);
		circle(g, x + w - 16, y + h / 2, 8, 0xFF30D158);
		hit("call:decline", x + w - 46, y + h / 2 - 8, 16, 16, m::hangUp);
		hit("call:accept", x + w - 24, y + h / 2 - 8, 16, 16, () -> {
			m.answer();
			openApp(App.FACETIME);
		});
	}

	// ============================================================================================ Finder
	private static final String[] PLACES = {"Screenshots", "Phone Photos", "Clips", "Game Folder"};

	private List<Media.Item> placeItems(int place) {
		return switch (place) {
			case 0 -> Media.list(Media.screenshots(), "img");
			case 1 -> Media.list(Media.phonePhotos(), "img");
			case 2 -> Media.clips();
			default -> Media.list(Media.game(), "all");
		};
	}

	private Path placeDir(int place) {
		return switch (place) {
			case 0 -> Media.screenshots();
			case 1 -> Media.phonePhotos();
			case 2 -> Media.videoDirs().isEmpty() ? Media.game().resolve("recordings") : Media.videoDirs().get(0);
			default -> Media.game();
		};
	}

	private void drawFinder(GuiGraphicsExtractor g, Win w, int x, int y, int cw, int ch) {
		int sw = 74;
		g.fill(x, y, x + sw, y + ch, cSide);
		txt(g, "Favorites", x + 6, y + 5, cSub);
		int[] colors = {0xFF0A84FF, 0xFF34C759, 0xFFFF9F0A, 0xFF8E8E93};
		for (int i = 0; i < PLACES.length; i++) {
			int ry = y + 17 + i * 13;
			if (finderPlace == i) {
				Ui.rr(g, x + 3, ry - 2, sw - 6, 12, 3, dark ? 0x33FFFFFF : 0x1F000000);
			}
			Ui.rr(g, x + 7, ry, 7, 7, 2, colors[i]);
			txt(g, fit(PLACES[i], sw - 22), x + 17, ry, cText);
			final int fi = i;
			hit("finder:" + PLACES[i], x + 3, ry - 2, sw - 6, 12, () -> {
				finderPlace = fi;
				finderSel = -1;
				w.scroll = 0;
			});
		}
		int mx0 = x + sw + 1, mw = cw - sw - 1;
		g.fill(x + sw, y, x + sw + 1, y + ch, cSep);
		List<Media.Item> items = placeItems(finderPlace);
		bold(g, PLACES[finderPlace], mx0 + 6, y + 5, cText);
		final Path dir = placeDir(finderPlace);
		button(g, "finder:reveal", "Show in Folder", mx0 + mw - 74, y + 3, 70, 11, false, () -> Media.open(dir));
		int hy = y + 18;
		g.fill(mx0, hy + 10, mx0 + mw, hy + 11, cSep);
		txt(g, "Name", mx0 + 18, hy + 1, cSub);
		rtxt(g, "Size", mx0 + mw - 64, hy + 1, cSub);
		rtxt(g, "Date", mx0 + mw - 6, hy + 1, cSub);
		int rowH = 11, top = hy + 12;
		int visible = (y + ch - top) / rowH;
		w.scroll = Math.max(0, Math.min(w.scroll, Math.max(0, items.size() - visible)));
		if (items.isEmpty()) {
			ctxt(g, finderPlace == 2 ? "No clips found yet" : "This folder is empty", mx0 + mw / 2, top + 20, cSub);
		}
		for (int i = w.scroll; i < items.size() && i < w.scroll + visible; i++) {
			Media.Item it = items.get(i);
			int ry = top + (i - w.scroll) * rowH;
			if (i == finderSel) {
				g.fill(mx0, ry, mx0 + mw, ry + rowH, accent);
			} else if ((i & 1) == 1) {
				g.fill(mx0, ry, mx0 + mw, ry + rowH, dark ? 0x0CFFFFFF : 0x08000000);
			}
			int fc = i == finderSel ? 0xFFFFFFFF : cText, sc = i == finderSel ? 0xDDFFFFFF : cSub;
			Ui.rr(g, mx0 + 6, ry + 2, 8, 7, 1, it.video() ? 0xFFBF5AF2 : Media.isImage(it.name()) ? 0xFF0A84FF : 0xFF9A9AA2);
			txt(g, fit(it.name(), mw - 130), mx0 + 18, ry + 2, fc);
			rtxt(g, Media.size(it.size()), mx0 + mw - 64, ry + 2, sc);
			rtxt(g, when(it.time()), mx0 + mw - 6, ry + 2, sc);
			final int fi = i;
			hit(mx0, ry, mw, rowH, () -> {
				long now = System.currentTimeMillis();
				if (lastClickIdx == fi && now - lastClick < 400) {
					openItem(items, fi);
				}
				finderSel = fi;
				lastClickIdx = fi;
				lastClick = now;
			});
		}
	}

	private void openItem(List<Media.Item> items, int i) {
		Media.Item it = items.get(i);
		if (Media.isImage(it.name())) {
			List<Path> imgs = new ArrayList<>();
			int idx = 0;
			for (Media.Item m : items) {
				if (Media.isImage(m.name())) {
					if (m == it) {
						idx = imgs.size();
					}
					imgs.add(m.path());
				}
			}
			viewList = imgs;
			viewIdx = idx;
			openApp(App.CLIPS);
		} else {
			Media.open(it.path());
		}
	}

	// ============================================================================================ Clips
	private void segmented(GuiGraphicsExtractor g, String id, String[] labels, int sel, int x, int y, int w, java.util.function.IntConsumer set) {
		Ui.rr(g, x, y, w, 12, 3, dark ? 0xFF3A3A40 : 0xFFE3E3E8);
		int sw = w / labels.length;
		for (int i = 0; i < labels.length; i++) {
			if (i == sel) {
				Ui.rr(g, x + i * sw + 1, y + 1, sw - 2, 10, 3, dark ? 0xFF636369 : 0xFFFFFFFF);
			}
			ctxt(g, labels[i], x + i * sw + sw / 2, y + 2, cText);
			final int fi = i;
			hit(id + ":" + labels[i], x + i * sw, y, sw, 12, () -> set.accept(fi));
		}
	}

	private void drawClips(GuiGraphicsExtractor g, Win w, int x, int y, int cw, int ch) {
		if (viewList != null && !viewList.isEmpty()) {
			drawViewer(g, x, y, cw, ch);
			return;
		}
		g.fill(x, y, x + cw, y + ch, cBg);
		segmented(g, "clips", new String[] {"Screenshots", "Phone", "Clips"}, clipsTab, x + cw / 2 - 90, y + 4, 180, i -> {
			clipsTab = i;
			w.scroll = 0;
		});
		int top = y + 21;
		if (clipsTab == 2) {
			drawClipList(g, w, x, top, cw, y + ch - top);
			return;
		}
		List<Media.Item> items = Media.list(clipsTab == 0 ? Media.screenshots() : Media.phonePhotos(), "img");
		if (items.isEmpty()) {
			ctxt(g, clipsTab == 0 ? "No screenshots yet (F2 takes one)" : "No phone photos yet", x + cw / 2, top + 30, cSub);
			if (clipsTab == 1 && !net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("phone")) {
				ctxt(g, "Photos from the Phone mod show up here", x + cw / 2, top + 42, cSub);
			}
			return;
		}
		int cols = 4, gap = 4;
		int tw = (cw - gap * (cols + 1)) / cols, th = tw * 9 / 16;
		int rowsVis = Math.max(1, (y + ch - top) / (th + gap)) + 1;
		int rowsAll = (items.size() + cols - 1) / cols;
		w.scroll = Math.max(0, Math.min(w.scroll, Math.max(0, rowsAll - rowsVis + 1)));
		for (int r = w.scroll; r < rowsAll && r < w.scroll + rowsVis; r++) {
			for (int c = 0; c < cols; c++) {
				int i = r * cols + c;
				if (i >= items.size()) {
					break;
				}
				int tx = x + gap + c * (tw + gap), ty = top + (r - w.scroll) * (th + gap);
				Ui.rr(g, tx, ty, tw, th, 2, dark ? 0xFF333338 : 0xFFE6E6EA);
				Ver.Img img = Media.thumb(items.get(i).path(), 192);
				if (img != null && img != Ver.NONE) {
					// cover-fit the 16:9 tile
					Ver.draw(g, img, tx, ty, tw, th);
				}
				if (over(tx, ty, tw, th)) {
					Ui.rrb(g, tx - 1, ty - 1, tw + 2, th + 2, 3, 0x00000000, accent);
				}
				final int fi = i;
				hit("tile:" + i, tx, ty, tw, th, () -> openItem(items, fi));
			}
		}
	}

	private void drawClipList(GuiGraphicsExtractor g, Win w, int x, int y, int cw, int ch) {
		String status;
		if (!Media.obsInstalled()) {
			status = "OBS Studio Control not installed - showing Movies / Videos";
		} else {
			String dir = Media.obsRecordDir();
			status = (Media.obsConnected() ? "OBS connected" : "OBS not connected") + (dir.isEmpty() ? "" : " - " + dir);
		}
		txt(g, fit(status, cw - 12), x + 6, y, cSub);
		List<Media.Item> clips = Media.clips();
		int top = y + 12, rowH = 30;
		if (clips.isEmpty()) {
			ctxt(g, "No clips yet", x + cw / 2, top + 24, cText);
			ctxt(g, "Save a replay with OBS Studio Control, or", x + cw / 2, top + 38, cSub);
			ctxt(g, "put videos in Movies, Videos or .minecraft/recordings", x + cw / 2, top + 49, cSub);
			return;
		}
		int vis = Math.max(1, (y + ch - top) / rowH);
		w.scroll = Math.max(0, Math.min(w.scroll, Math.max(0, clips.size() - vis)));
		for (int i = w.scroll; i < clips.size() && i < w.scroll + vis + 1; i++) {
			Media.Item c = clips.get(i);
			int ry = top + (i - w.scroll) * rowH;
			boolean hov = over(x + 4, ry, cw - 8, rowH - 3);
			Ui.rr(g, x + 4, ry, cw - 8, rowH - 3, 4, hov ? (dark ? 0xFF303036 : 0xFFF0F0F4) : (dark ? 0xFF2A2A2F : 0xFFF7F7F9));
			// poster: dark frame with a play button and the file type
			g.fillGradient(x + 8, ry + 3, x + 46, ry + rowH - 6, 0xFF2B2B3A, 0xFF101014);
			circle(g, x + 27, ry + rowH / 2 - 2, 7, 0xCCFFFFFF);
			play(g, x + 25, ry + rowH / 2 - 6, 8, 0xFF1C1C1E);
			txt(g, fit(c.name(), cw - 150), x + 52, ry + 5, cText);
			txt(g, Media.ext(c.name()).toUpperCase(Locale.ROOT) + "  " + Media.size(c.size()) + "  " + when(c.time()), x + 52, ry + 16, cSub);
			final Path p = c.path();
			button(g, "clip:play:" + i, "Play", x + cw - 92, ry + 8, 38, 12, true, () -> Media.open(p));
			button(g, "clip:show:" + i, "Show", x + cw - 50, ry + 8, 40, 12, false, () -> Media.open(p.getParent() == null ? p : p.getParent()));
		}
	}

	private void drawViewer(GuiGraphicsExtractor g, int x, int y, int cw, int ch) {
		List<Path> list = viewList;
		viewIdx = Math.floorMod(viewIdx, list.size());
		Path p = list.get(viewIdx);
		if (!p.equals(viewImgPath)) {
			if (viewImg != null) {
				Ver.release(viewImg);
			}
			viewImg = Media.load(p, 1024);
			viewImgPath = p;
		}
		g.fill(x, y, x + cw, y + ch, 0xFF0E0E10);
		int barH = 16;
		txt(g, fit(p.getFileName().toString(), cw - 160), x + 26, y + 4, 0xFFE8E8EE);
		button(g, "viewer:back", "<", x + 4, y + 2, 16, 12, false, () -> viewList = null);
		button(g, "viewer:prev", "Prev", x + cw - 128, y + 2, 32, 12, false, () -> viewIdx--);
		button(g, "viewer:next", "Next", x + cw - 92, y + 2, 32, 12, false, () -> viewIdx++);
		button(g, "viewer:show", "Folder", x + cw - 56, y + 2, 52, 12, false, () -> Media.open(p.getParent()));
		Ver.Img img = viewImg;
		if (img != null && img != Ver.NONE) {
			int aw = cw - 8, ah = ch - barH - 16;
			float k = Math.min(aw / (float) img.w(), ah / (float) img.h());
			int iw = Math.round(img.w() * k), ih = Math.round(img.h() * k);
			Ver.draw(g, img, x + (cw - iw) / 2, y + barH + 2 + (ah - ih) / 2, iw, ih);
		} else {
			ctxt(g, "Could not open this image", x + cw / 2, y + ch / 2, 0xFFAAAAAA);
		}
		ctxt(g, (viewIdx + 1) + " of " + list.size(), x + cw / 2, y + ch - 11, 0xFF8A8A92);
	}

	// ============================================================================================ Messages
	private void drawMessages(GuiGraphicsExtractor g, Win w, int x, int y, int cw, int ch) {
		Messenger m = Messenger.get();
		int sw = 96;
		g.fill(x, y, x + sw, y + ch, cSide);
		g.fill(x + sw, y, x + sw + 1, y + ch, cSep);
		// add friend field
		field(g, "add", "Add friend (name)", x + 4, y + 4, sw - 8, 12);
		int ry = y + 21;
		for (String r : m.requests()) {
			txt(g, fit(r, sw - 40), x + 6, ry + 2, cText);
			button(g, "req:ok:" + r, "+", x + sw - 30, ry, 12, 11, true, () -> m.accept(r));
			button(g, "req:no:" + r, "x", x + sw - 16, ry, 12, 11, false, () -> m.decline(r));
			ry += 14;
		}
		for (String r : m.pending()) {
			txt(g, fit(r + " (sent)", sw - 10), x + 6, ry + 2, cSub);
			ry += 12;
		}
		List<String> friends = m.friends();
		if (msgPeer == null && !friends.isEmpty()) {
			msgPeer = friends.get(0);
		}
		for (String f : friends) {
			int rh = 24;
			if (ry > y + ch - 12) {
				break;
			}
			boolean sel = f.equalsIgnoreCase(msgPeer);
			if (sel) {
				Ui.rr(g, x + 3, ry, sw - 6, rh, 4, accent);
			}
			face(g, f, x + 7, ry + 6, 12);
			if (LaptopNet.online(f)) {
				circle(g, x + 18, ry + 17, 2, 0xFF30D158);
			}
			List<Messenger.Line> th = m.thread(f);
			String last = th.isEmpty() ? "No messages yet" : th.get(th.size() - 1).text();
			txt(g, fit(f, sw - 36), x + 24, ry + 3, sel ? 0xFFFFFFFF : cText);
			txt(g, fit(last, sw - 30), x + 24, ry + 13, sel ? 0xDDFFFFFF : cSub);
			int un = m.unread(f);
			if (un > 0 && !sel) {
				circle(g, x + sw - 10, ry + 7, 3, accent);
			}
			hit("peer:" + f, x + 3, ry, sw - 6, rh, () -> {
				msgPeer = f;
				w.scroll = 0;
			});
			ry += rh + 1;
		}
		if (friends.isEmpty()) {
			txt(g, "No friends yet.", x + 6, ry + 4, cSub);
			txt(g, "Type a name above", x + 6, ry + 15, cSub);
			txt(g, "and press Enter.", x + 6, ry + 26, cSub);
		}
		txt(g, fit(Messenger.phoneLinked() ? "Shared with Phone" : "Laptop inbox", sw - 8), x + 5, y + ch - 10, cSub);
		// conversation
		int mx0 = x + sw + 1, mw = cw - sw - 1;
		g.fill(mx0, y, mx0 + mw, y + ch, cBg);
		String peer = msgPeer;
		if (peer == null) {
			ctxt(g, "Messages", mx0 + mw / 2, y + ch / 2 - 10, cText);
			ctxt(g, "Text friends who have the Phone or Laptop mod", mx0 + mw / 2, y + ch / 2 + 2, cSub);
			return;
		}
		m.markRead(peer);
		g.fill(mx0, y, mx0 + mw, y + 20, cTitle);
		g.fill(mx0, y + 20, mx0 + mw, y + 21, cSep);
		face(g, peer, mx0 + 6, y + 4, 12);
		txt(g, fit(peer, mw - 90), mx0 + 22, y + 3, cText);
		txt(g, LaptopNet.online(peer) ? "Online" : "Offline", mx0 + 22, y + 12, LaptopNet.online(peer) ? 0xFF30D158 : cSub);
		button(g, "msg:facetime", "FaceTime", mx0 + mw - 52, y + 4, 48, 12, false, () -> {
			m.call(peer);
			openApp(App.FACETIME);
		});
		int inputH = 20;
		int top = y + 23, bottom = y + ch - inputH - 2;
		List<Messenger.Line> lines = m.thread(peer);
		int maxB = (int) (mw * 0.66f);
		// build bubbles bottom-up
		int by = bottom - 2 + w.scroll;
		if (m.typing(peer)) {
			by -= 14;
			Ui.rr(g, mx0 + 6, by, 22, 11, 5, dark ? 0xFF3A3A3F : 0xFFE9E9EB);
			int ph = (int) (System.currentTimeMillis() / 300 % 3);
			for (int i = 0; i < 3; i++) {
				circle(g, mx0 + 11 + i * 6, by + 5, 1, i == ph ? cText : cSub);
			}
			by -= 3;
		}
		long nextTs = Long.MAX_VALUE;
		for (int i = lines.size() - 1; i >= 0 && by > top - 400; i--) {
			Messenger.Line l = lines.get(i);
			List<String> wl = wrap(l.text(), maxB - 10);
			int bh = wl.size() * 10 + 4;
			int bw = 0;
			for (String s : wl) {
				bw = Math.max(bw, font.width(s));
			}
			bw += 10;
			by -= bh;
			int bx = l.mine() ? mx0 + mw - 8 - bw : mx0 + 6;
			if (by + bh > top && by < bottom) {
				Ui.rr(g, bx, by, bw, bh, 5, l.mine() ? (l.ok() ? accent : 0xFF8E8E93) : (dark ? 0xFF3A3A3F : 0xFFE9E9EB));
				for (int k = 0; k < wl.size(); k++) {
					txt(g, wl.get(k), bx + 5, by + 3 + k * 10, l.mine() ? 0xFFFFFFFF : cText);
				}
				if (!l.ok()) {
					circle(g, bx - 6, by + bh / 2, 3, 0xFFFF3B30);
				}
			}
			by -= 3;
			if (nextTs - l.ts() > 10 * 60_000L || i == 0) {
				if (by - 10 > top && by < bottom) {
					ctxt(g, when(l.ts()), mx0 + mw / 2, by - 9, cSub);
				}
				by -= 12;
			}
			nextTs = l.ts();
		}
		if (lines.isEmpty()) {
			ctxt(g, "Say hi to " + peer, mx0 + mw / 2, (top + bottom) / 2, cSub);
		}
		g.fill(mx0, bottom + 1, mx0 + mw, y + ch, cBg);
		g.fill(mx0, bottom + 1, mx0 + mw, bottom + 2, cSep);
		field(g, "msg", "iMessage", mx0 + 6, bottom + 5, mw - 30, 12);
		circle(g, mx0 + mw - 12, bottom + 11, 6, accent);
		ctxt(g, "^", mx0 + mw - 12, bottom + 8, 0xFFFFFFFF);
		hit("msg:send", mx0 + mw - 19, bottom + 4, 14, 14, this::sendMsg);
	}

	private void field(GuiGraphicsExtractor g, String id, String hint, int x, int y, int w, int h) {
		boolean f = id.equals(focus);
		Ui.rr(g, x, y, w, h, h / 2, f ? (dark ? 0xFF2E2E34 : 0xFFFFFFFF) : cField);
		if (f) {
			Ui.rrb(g, x - 1, y - 1, w + 2, h + 2, h / 2 + 1, 0x00000000, accent & 0x00FFFFFF | 0xAA000000);
			Ui.rr(g, x, y, w, h, h / 2, dark ? 0xFF2E2E34 : 0xFFFFFFFF);
		}
		String s = fields.getOrDefault(id, new StringBuilder()).toString();
		String shown = s;
		while (font.width(shown) > w - 12 && shown.length() > 0) {
			shown = shown.substring(1);
		}
		txt(g, s.isEmpty() ? hint : shown, x + 6, y + (h - 8) / 2, s.isEmpty() ? cSub : cText);
		if (f && System.currentTimeMillis() / 500 % 2 == 0) {
			int cx = x + 6 + (s.isEmpty() ? 0 : font.width(shown));
			g.fill(cx, y + 2, cx + 1, y + h - 2, accent);
		}
		hit("field:" + id, x, y, w, h, () -> focus = id);
	}

	private void sendMsg() {
		StringBuilder b = fields.get("msg");
		if (b == null || msgPeer == null || b.toString().isBlank()) {
			return;
		}
		Messenger.get().send(msgPeer, b.toString());
		b.setLength(0);
		if (LaptopData.get().sounds) {
			Ver.ui(SoundEvents.NOTE_BLOCK_HAT, 1.6f);
		}
	}

	// ============================================================================================ Find My
	private @Nullable String fmSel;

	public void findMySelect(@Nullable String name) {
		fmSel = name;
	}

	private void drawFindMy(GuiGraphicsExtractor g, Win w, int x, int y, int cw, int ch) {
		g.fill(x, y, x + cw, y + ch, cBg);
		int sw = 150;
		g.fill(x, y, x + sw, y + ch, cSide);
		g.fill(x + sw, y, x + sw + 1, y + ch, cSep);
		bold(g, "People", x + 7, y + 5, cText);
		LaptopData d = LaptopData.get();
		int ry = y + 18;
		// requests for your location
		for (String k : new ArrayList<>(FindMy.ASKING.keySet())) {
			String who = FindMy.ASKING.get(k);
			Ui.rr(g, x + 4, ry, sw - 8, 32, 5, dark ? 0xFF3A2F12 : 0xFFFFF1C2);
			txt(g, fit(who + " asks where you are", sw - 16), x + 8, ry + 4, cText);
			final String fw = who;
			button(g, "fm:accept:" + who, "Share", x + 8, ry + 16, 44, 12, true, () -> FindMy.accept(fw));
			button(g, "fm:decline:" + who, "Not now", x + 56, ry + 16, 44, 12, false, () -> FindMy.decline(fw));
			ry += 36;
		}
		List<String> people = FindMy.friendsSorted();
		if (people.isEmpty()) {
			txt(g, "Add friends in Messages", x + 8, ry + 4, cSub);
		}
		long now = System.currentTimeMillis();
		for (String p : people) {
			if (ry > y + ch - 40) {
				break;
			}
			String k = LaptopData.key(p);
			FindMy.Loc l = FindMy.LOCS.get(k);
			boolean sel = p.equalsIgnoreCase(fmSel);
			if (sel) {
				Ui.rr(g, x + 3, ry, sw - 6, 30, 5, accent & 0x00FFFFFF | 0x55000000);
			}
			face(g, p, x + 7, ry + 4, 12);
			bold(g, fit(p, sw - 70), x + 23, ry + 3, cText);
			if (l != null) {
				txt(g, fit(l.x + ", " + l.y + ", " + l.z, sw - 30), x + 23, ry + 12, cText);
				txt(g, fit(FindMy.distance(l) + " - " + Feed.ago(l.time) + (Feed.ago(l.time).equals("now") ? "" : " ago"), sw - 30), x + 23, ry + 21, cSub);
			} else {
				Long asked = FindMy.ASKED.get(k), no = FindMy.DECLINED.get(k);
				txt(g, asked != null ? "Request sent..." : no != null ? "Did not share" : "Location not shared", x + 23, ry + 12, cSub);
			}
			final String fp = p;
			boolean waiting = FindMy.ASKED.containsKey(k) && now - FindMy.ASKED.get(k) < 10_000;
			button(g, "fm:req:" + p, l == null ? "Ask" : "Update", x + sw - 44, ry + 2, 38, 11, !waiting && l == null, () -> FindMy.request(fp));
			hit(x + 3, ry, sw - 50, 30, () -> fmSel = fp);
			ry += 32;
		}
		// bottom: your sharing switch
		g.fill(x, y + ch - 30, x + sw, y + ch - 29, cSep);
		txt(g, "Share automatically", x + 7, y + ch - 25, cText);
		int sharing = FindMy.SHARING.size();
		txt(g, fit(sharing > 0 ? "Sharing with " + sharing + (sharing == 1 ? " friend" : " friends") : d.shareLocation ? "Answering requests for you" : "You choose each time", sw - 70), x + 7, y + ch - 14, cSub);
		if (sharing > 0) {
			button(g, "fm:stop", "Stop", x + sw - 58, y + ch - 25, 28, 11, false, FindMy::stopAll);
		}
		toggle(g, "fm:auto", x + sw - 24, y + ch - 24, d.shareLocation, () -> {
			d.shareLocation = !d.shareLocation;
			if (!d.shareLocation) {
				FindMy.stopAll();
			}
			LaptopData.touch();
		});
		drawRadar(g, x + sw + 1, y, cw - sw - 1, ch);
		// tracker card for the selected friend
		FindMy.Loc sel = fmSel == null ? null : FindMy.LOCS.get(LaptopData.key(fmSel));
		if (sel != null) {
			int tx = x + sw + 7, tw = cw - sw - 14, th = 38, ty = y + ch - th - 26;
			Ui.rr(g, tx, ty, tw, th, 7, dark ? 0xEE1C1C1E : 0xEEFFFFFF);
			double a = FindMy.relAngle(sel);
			if (Double.isNaN(a)) {
				circle(g, tx + 19, ty + 19, 13, dark ? 0xFF3A3A40 : 0xFFE4E4EA);
				ctxt(g, "?", tx + 19, ty + 15, cSub);
				bold(g, fit(sel.name, tw - 46), tx + 38, ty + 7, cText);
				txt(g, fit("In the " + FindMy.dimName(sel.dim) + ", no arrow", tw - 46), tx + 38, ty + 19, cSub);
			} else {
				circle(g, tx + 19, ty + 19, 15, 0xFF1F7A35);
				Hud.arrow(g, tx + 19, ty + 19, 20, a, 0xFFFFFFFF, 0xFF1F7A35);
				bold(g, fit(sel.name, tw - 46), tx + 38, ty + 5, cText);
				txt(g, fit(FindMy.distance(sel), tw - 46), tx + 38, ty + 15, cText);
				txt(g, fit(sel.x + ", " + sel.y + ", " + sel.z, tw - 46), tx + 38, ty + 25, cSub);
			}
			boolean on = sel.name.equalsIgnoreCase(FindMy.tracking);
			final String fn = sel.name;
			button(g, "fm:track", on ? "Tracking" : "Track", tx + tw - 46, ty + 4, 42, 11, !on, () -> FindMy.tracking = fn.equalsIgnoreCase(FindMy.tracking) ? null : fn);
		}
	}

	private void drawRadar(GuiGraphicsExtractor g, int x, int y, int w, int h) {
		g.fill(x, y, x + w, y + h, dark ? 0xFF15181C : 0xFFE9ECEF);
		if (minecraft.player == null) {
			return;
		}
		double px = minecraft.player.getX(), pz = minecraft.player.getZ();
		List<FindMy.Loc> here = new ArrayList<>();
		double far = 48;
		for (FindMy.Loc l : FindMy.LOCS.values()) {
			if (FindMy.sameDim(l)) {
				here.add(l);
				far = Math.max(far, Math.max(Math.abs(l.x + 0.5 - px), Math.abs(l.z + 0.5 - pz)));
			}
		}
		int radius = (int) Math.min(6000, Math.ceil(far * 1.25 / 16.0) * 16);
		TerrainMap.view((int) Math.floor(px), (int) Math.floor(pz), radius);
		int ms = Math.min(w - 10, h - 40);
		int mx = x + (w - ms) / 2, my = y + 15;
		int bg = dark ? 0xFF22262B : 0xFFCFD6CC;
		Ver.Img tex = TerrainMap.texture(bg);
		Ui.rr(g, mx - 1, my - 1, ms + 2, ms + 2, 3, dark ? 0xFF3A3A40 : 0xFFB8BCC4);
		if (tex != null) {
			Ver.draw(g, tex, mx, my, ms, ms);
		}
		// header: scale and where the picture comes from
		Long seed = TerrainMap.seed();
		String src = !TerrainMap.seedStatus.isEmpty() ? TerrainMap.seedStatus
			: seed == null ? "Explored area" : TerrainMap.fromSeedMap() ? "Explored + seed (from Seed Map)" : "Explored + seed terrain";
		txt(g, fit(src, w - 50), x + 5, y + 4, cSub);
		rtxt(g, TerrainMap.span() + " m", x + w - 5, y + 4, cSub);
		g.enableScissor(mx, my, mx + ms, my + ms);
		ctxt(g, "N", mx + ms / 2, my + 2, 0xFFFFFFFF);
		for (FindMy.Loc l : here) {
			float[] s = TerrainMap.toScreen(l.x + 0.5, l.z + 0.5, mx, my, ms, ms);
			int sx = Math.round(s[0]), sy = Math.round(s[1]);
			boolean sel = l.name.equalsIgnoreCase(fmSel);
			Ui.rr(g, sx - 7, sy - 7, 14, 14, 7, sel ? accent : 0xFFFFFFFF);
			face(g, l.name, sx - 5, sy - 5, 10);
			int lw = font.width(l.name) + 6;
			Ui.rr(g, sx - lw / 2, sy + 9, lw, 11, 4, 0xCC1C1C1E);
			ctxt(g, l.name, sx, sy + 11, 0xFFFFFFFF);
			final String fn = l.name;
			hit(sx - 7, sy - 7, 14, 14, () -> fmSel = fn);
		}
		// you: blue dot with a heading wedge (north is up)
		float[] me = TerrainMap.toScreen(px, pz, mx, my, ms, ms);
		Hud.arrow(g, me[0], me[1], 13, minecraft.player.getYRot() + 180, 0xFF0A84FF, 0xFFFFFFFF);
		g.disableScissor();
		int others = FindMy.LOCS.size() - here.size();
		if (others > 0) {
			rtxt(g, others + " in another dimension", mx + ms - 2, my + ms - 10, 0xFFFFFFFF);
		}
		if (FindMy.LOCS.isEmpty()) {
			int bw = Math.min(ms - 16, 150);
			Ui.rr(g, mx + ms / 2 - bw / 2, my + ms - 32, bw, 24, 6, dark ? 0xCC1C1C1E : 0xCCFFFFFF);
			ctxt(g, "Ask a friend to see", mx + ms / 2, my + ms - 28, cText);
			ctxt(g, "them on the map", mx + ms / 2, my + ms - 19, cSub);
		}
		// seed row (multiplayer servers do not send the seed)
		int sy = y + h - 20;
		boolean sp = minecraft.getSingleplayerServer() != null;
		if (sp && !"seed".equals(focus) && (TerrainMap.savedSeedText() == null)) {
			txt(g, fit("Seed from this world" + (seed == null ? "" : ": " + seed), w - 10), x + 5, sy + 4, cSub);
		} else {
			if (!"seed".equals(focus) && !fields.containsKey("seed")) {
				String st = TerrainMap.savedSeedText();
				fields.put("seed", new StringBuilder(st == null ? "" : st));
			}
			field(g, "seed", "World seed (optional)", x + 5, sy, w - 44, 14);
			button(g, "fm:seed", "Set", x + w - 36, sy + 1, 31, 12, true, this::applySeed);
		}
	}

	private void applySeed() {
		StringBuilder b = fields.get("seed");
		TerrainMap.setSeed(b == null ? "" : b.toString());
		focus = null;
	}

	public void setSeedText(String s) {
		fields.put("seed", new StringBuilder(s));
		applySeed();
	}

	// ============================================================================================ Social
	private boolean socialCompose;
	private int socialPick = -1;
	private @Nullable String socialSel;
	private final java.util.Set<String> socialOpen = new java.util.HashSet<>();
	private String socialNote = "";
	private long socialNoteAt;

	private static final String[] HEART = {".XX.XX.", "XXXXXXX", "XXXXXXX", ".XXXXX.", "..XXX..", "...X..."};
	private static final String[] HEART_O = {".XX.XX.", "X..X..X", "X.....X", ".X...X.", "..X.X..", "...X..."};

	private void pixels(GuiGraphicsExtractor g, String[] rows, int x, int y, int c) {
		for (int j = 0; j < rows.length; j++) {
			for (int i = 0; i < rows[j].length(); i++) {
				if (rows[j].charAt(i) == 'X') {
					g.fill(x + i, y + j, x + i + 1, y + j + 1, c);
				}
			}
		}
	}


	// ============================================================================================ Market
	private int mktTab; // 0 Browse, 1 Sell, 2 Orders
	private int mktQty = 1;
	private String mktItemId = "";
	private @Nullable String mktOrderId;
	private int mktOrderQty = 1;
	private String mktNotice = "";
	private long mktNoticeAt;

	private void drawMarket(GuiGraphicsExtractor g, Win w, int x, int y, int cw, int ch) {
		Market.markSeen();
		g.fill(x, y, x + cw, y + ch, cBg);
		int bar = 18;
		g.fill(x, y, x + cw, y + bar, cSide);
		g.fill(x, y + bar, x + cw, y + bar + 1, cSep);
		String[] tabs = {"Browse", "Sell", "Orders"};
		for (int i = 0; i < 3; i++) {
			int idx = i;
			button(g, "mkt:tab" + i, tabs[i], x + 6 + i * 48, y + 3, 44, 12, mktTab == i, () -> {
				mktTab = idx;
				mktOrderId = null;
				w.scroll = 0;
			});
		}
		button(g, "mkt:sync", "Sync", x + cw - 42, y + 3, 36, 12, false, () -> {
			Market.requestSync(true);
			mktNotice = "Syncing listings...";
			mktNoticeAt = System.currentTimeMillis();
		});
		int top = y + bar + 1, bottom = y + ch;
		if (System.currentTimeMillis() - mktNoticeAt < 3000 && !mktNotice.isEmpty()) {
			Ui.rr(g, x + 6, top + 2, cw - 12, 12, 4, 0xE0202024);
			ctxt(g, fit(mktNotice, cw - 20), x + cw / 2, top + 4, 0xFF30D158);
			top += 16;
		}
		g.enableScissor(x, top, x + cw, bottom);
		if (mktTab == 0) {
			drawMarketBrowse(g, w, x, top, cw, bottom - top);
		} else if (mktTab == 1) {
			drawMarketSell(g, w, x, top, cw, bottom - top);
		} else {
			drawMarketOrders(g, w, x, top, cw, bottom - top);
		}
		g.disableScissor();
	}

	private void drawMarketBrowse(GuiGraphicsExtractor g, Win w, int x, int top, int cw, int ch) {
		field(g, "mktSearch", "Search items, sellers, prices...", x + 6, top + 4, cw - 12, 13);
		int y = top + 22 - w.scroll * 14;
		if (mktOrderId != null) {
			Market.Listing l = Market.findListing(mktOrderId);
			if (l == null || !l.active || l.qty <= 0) {
				mktOrderId = null;
			} else {
				int px = x + 6, pw = cw - 12;
				Ui.rr(g, px, top + 22, pw, 86, 5, cSide);
				bold(g, fit("Order: " + l.title, pw - 12), px + 6, top + 27, cText);
				txt(g, fit("Seller: " + l.seller + "  |  Price: " + l.price + "  |  Available: " + l.qty, pw - 12), px + 6, top + 39, cSub);
				txt(g, "Qty: " + mktOrderQty, px + 6, top + 53, cText);
				button(g, "mkt:oq-", "-", px + 54, top + 51, 14, 12, false, () -> mktOrderQty = Math.max(1, mktOrderQty - 1));
				button(g, "mkt:oq+", "+", px + 70, top + 51, 14, 12, false, () -> mktOrderQty = Math.min(l.qty, mktOrderQty + 1));
				field(g, "mktNote", "Delivery / meetup note...", px + 6, top + 67, pw - 62, 13);
				button(g, "mkt:coords", "My Coords", px + pw - 52, top + 67, 46, 13, false, () -> {
					var p = minecraft.player;
					if (p != null) {
						fields.put("mktNote", new StringBuilder("Meet at " + p.blockPosition().getX() + ", " + p.blockPosition().getY() + ", " + p.blockPosition().getZ()));
					}
				});
				button(g, "mkt:cancel", "Cancel", px + 6, top + 86, 52, 14, false, () -> mktOrderId = null);
				button(g, "mkt:buy", "Place Order", px + 64, top + 86, 72, 14, true, () -> {
					String note = fields.getOrDefault("mktNote", new StringBuilder()).toString();
					Market.Order o = Market.placeOrder(l.id, mktOrderQty, note);
					mktOrderId = null;
					fields.put("mktNote", new StringBuilder());
					if (o != null) {
						mktNotice = "Ordered " + o.qty + "x " + o.title;
						mktNoticeAt = System.currentTimeMillis();
						mktTab = 2;
					}
				});
				return;
			}
		}
		String q = fields.getOrDefault("mktSearch", new StringBuilder()).toString();
		List<Market.Listing> list = Market.activeListings(q);
		if (list.isEmpty()) {
			ctxt(g, "No listings yet - open Sell to post an item!", x + cw / 2, top + 50, cSub);
			return;
		}
		String me = LaptopNet.me();
		for (Market.Listing l : list) {
			if (y + 38 >= top + 20 && y <= top + ch) {
				Ui.rr(g, x + 6, y, cw - 12, 36, 5, cSide);
				bold(g, fit(l.title, cw - 110), x + 12, y + 4, cText);
				rtxt(g, fit(l.price, 70), x + cw - 12, y + 4, 0xFF30D158);
				txt(g, fit("Seller: " + l.seller + "  |  Qty: " + l.qty + (l.desc.isEmpty() ? "" : "  |  " + l.desc), cw - 72), x + 12, y + 16, cSub);
				if (l.seller.equalsIgnoreCase(me)) {
					button(g, "mkt:rm:" + l.id, "Remove", x + cw - 54, y + 18, 42, 13, false, () -> {
						Market.removeListing(l.id);
						mktNotice = "Removed listing";
						mktNoticeAt = System.currentTimeMillis();
					});
				} else {
					button(g, "mkt:ord:" + l.id, "Order", x + cw - 54, y + 18, 42, 13, true, () -> {
						mktOrderId = l.id;
						mktOrderQty = 1;
						fields.put("mktNote", new StringBuilder());
						focus = "mktNote";
					});
				}
			}
			y += 40;
		}
	}

	private void drawMarketSell(GuiGraphicsExtractor g, Win w, int x, int top, int cw, int ch) {
		int y = top + 6;
		txt(g, "Quick-pick from your inventory:", x + 8, y, cSub);
		y += 11;
		int shown = 0;
		if (minecraft.player != null) {
			var inv = minecraft.player.getInventory();
			int cols = 3, bw = (cw - 24) / cols;
			for (int i = 0; i < inv.getContainerSize() && shown < 6; i++) {
				var st = inv.getItem(i);
				if (st.isEmpty()) continue;
				String name = st.getHoverName().getString();
				String itemId = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(st.getItem()).toString();
				int cnt = st.getCount();
				int bx = x + 8 + (shown % cols) * (bw + 4);
				int by = y + (shown / cols) * 16;
				button(g, "mkt:inv" + i, fit(cnt + "x " + name, bw - 6), bx, by, bw, 13, false, () -> {
					fields.put("mktTitle", new StringBuilder(name));
					mktItemId = itemId;
					mktQty = cnt;
					focus = "mktPrice";
				});
				shown++;
			}
		}
		y += shown == 0 ? 12 : ((shown + 2) / 3) * 16 + 4;
		field(g, "mktTitle", "Item / Listing title", x + 8, y, cw - 16, 14);
		y += 18;
		field(g, "mktPrice", "Price (e.g. 16 Diamonds or $500)", x + 8, y, cw - 86, 14);
		txt(g, "Qty:", x + cw - 74, y + 3, cSub);
		button(g, "mkt:q-", "-", x + cw - 52, y, 13, 14, false, () -> mktQty = Math.max(1, mktQty - 1));
		ctxt(g, String.valueOf(mktQty), x + cw - 30, y + 3, cText);
		button(g, "mkt:q+", "+", x + cw - 21, y, 13, 14, false, () -> mktQty = Math.min(999, mktQty + 1));
		y += 18;
		field(g, "mktDesc", "Short description (optional)", x + 8, y, cw - 16, 14);
		y += 20;
		button(g, "mkt:pub", "Publish Listing", x + 8, y, 96, 16, true, this::publishMarket);
	}

	private void publishMarket() {
		String title = fields.getOrDefault("mktTitle", new StringBuilder()).toString();
		String price = fields.getOrDefault("mktPrice", new StringBuilder()).toString();
		String desc = fields.getOrDefault("mktDesc", new StringBuilder()).toString();
		Market.Listing l = Market.publish(title, mktItemId, mktQty, price, desc);
		if (l != null) {
			fields.put("mktTitle", new StringBuilder());
			fields.put("mktPrice", new StringBuilder());
			fields.put("mktDesc", new StringBuilder());
			mktItemId = "";
			mktQty = 1;
			mktNotice = "Published " + l.title + "!";
			mktNoticeAt = System.currentTimeMillis();
			mktTab = 0;
		} else {
			mktNotice = "Enter both item title and price";
			mktNoticeAt = System.currentTimeMillis();
		}
	}

	private void drawMarketOrders(GuiGraphicsExtractor g, Win w, int x, int top, int cw, int ch) {
		List<Market.Order> list = Market.orders();
		if (list.isEmpty()) {
			ctxt(g, "No orders yet", x + cw / 2, top + 40, cSub);
			return;
		}
		String me = LaptopNet.me();
		int y = top + 6 - w.scroll * 14;
		for (Market.Order o : list) {
			if (y + 44 >= top && y <= top + ch) {
				boolean amSeller = o.seller.equalsIgnoreCase(me);
				String other = amSeller ? o.buyer : o.seller;
				int stCol = Market.ST_COMPLETED.equals(o.status) ? 0xFF30D158 : Market.ST_DECLINED.equals(o.status) ? 0xFFFF453A : Market.ST_READY.equals(o.status) ? 0xFFFF9F0A : accent;
				Ui.rr(g, x + 6, y, cw - 12, 42, 5, cSide);
				bold(g, fit(o.qty + "x " + o.title, cw - 90), x + 12, y + 4, cText);
				rtxt(g, o.status, x + cw - 12, y + 4, stCol);
				txt(g, fit((amSeller ? "Buyer: " : "Seller: ") + other + " | " + o.price + (o.note.isEmpty() ? "" : " | " + o.note), cw - 24), x + 12, y + 15, cSub);
				int bx = x + 12, by = y + 26;
				if (amSeller) {
					if (Market.ST_PENDING.equals(o.status)) {
						button(g, "mkt:acc:" + o.id, "Accept", bx, by, 38, 12, true, () -> Market.updateOrderStatus(o.id, Market.ST_ACCEPTED));
						bx += 42;
						button(g, "mkt:dec:" + o.id, "Decline", bx, by, 40, 12, false, () -> Market.updateOrderStatus(o.id, Market.ST_DECLINED));
						bx += 44;
					} else if (Market.ST_ACCEPTED.equals(o.status)) {
						button(g, "mkt:rdy:" + o.id, "Ready", bx, by, 36, 12, false, () -> Market.updateOrderStatus(o.id, Market.ST_READY));
						bx += 40;
						button(g, "mkt:cmp:" + o.id, "Complete", bx, by, 48, 12, true, () -> Market.updateOrderStatus(o.id, Market.ST_COMPLETED));
						bx += 52;
					} else if (Market.ST_READY.equals(o.status)) {
						button(g, "mkt:cmp:" + o.id, "Complete", bx, by, 48, 12, true, () -> Market.updateOrderStatus(o.id, Market.ST_COMPLETED));
						bx += 52;
					}
				}
				if (!other.equalsIgnoreCase(me)) {
					button(g, "mkt:msg:" + o.id, "Message", x + cw - 92, by, 40, 12, false, () -> {
						msgPeer = other;
						openApp(App.MESSAGES);
						focus = "msg";
					});
					button(g, "mkt:trk:" + o.id, "Track", x + cw - 48, by, 36, 12, false, () -> {
						FindMy.request(other);
						openApp(App.FINDMY);
					});
				}
			}
			y += 46;
		}
	}

	private void drawSocial(GuiGraphicsExtractor g, Win w, int x, int y, int cw, int ch) {
		Feed.seen();
		g.fill(x, y, x + cw, y + ch, cBg);
		int bar = 18;
		g.fill(x, y, x + cw, y + bar, cSide);
		g.fill(x, y + bar, x + cw, y + bar + 1, cSep);
		icon(g, App.SOCIAL, x + 6, y + 3, 12);
		bold(g, socialCompose ? "New Post" : "Feed", x + 22, y + 5, cText);
		if (socialCompose) {
			button(g, "feed:cancel", "Cancel", x + cw - 46, y + 3, 40, 12, false, () -> {
				socialCompose = false;
				focus = null;
			});
		} else {
			button(g, "feed:new", "+ Post", x + cw - 46, y + 3, 40, 12, true, () -> {
				socialCompose(true);
				focus = "cap";
			});
			button(g, "feed:sync", "Sync", x + cw - 82, y + 3, 32, 12, false, () -> Feed.requestSync(true));
			int on = Feed.onlineFriends().size();
			rtxt(g, on + " online", x + cw - 88, y + 5, cSub);
		}
		int top = y + bar + 1, bottom = y + ch;
		g.enableScissor(x, top, x + cw, bottom);
		if (socialCompose) {
			drawSocialCompose(g, x, top, cw, bottom - top);
		} else {
			drawFeed(g, w, x, top, cw, bottom - top);
		}
		g.disableScissor();
		// fade the bottom edge so a card cut by the window edge reads as "scroll for more"
		if (!socialCompose) {
			g.fillGradient(x, bottom - 8, x + cw, bottom, cBg & 0x00FFFFFF, cBg);
		}
		String note = !Feed.status.isEmpty() ? Feed.status : System.currentTimeMillis() - socialNoteAt < 3500 ? socialNote : "";
		if (!note.isEmpty()) {
			int nw = font.width(note) + 14;
			Ui.rr(g, x + cw / 2 - nw / 2, top + 4, nw, 13, 6, 0xE0202024);
			ctxt(g, note, x + cw / 2, top + 7, 0xFFFFFFFF);
		}
	}

	private void drawFeed(GuiGraphicsExtractor g, Win w, int x, int top, int cw, int ch) {
		List<Feed.Post> posts = Feed.posts();
		if (posts.isEmpty()) {
			int cy = top + ch / 2 - 30;
			icon(g, App.SOCIAL, x + cw / 2 - 14, cy, 28);
			ctxt(g, "No posts yet", x + cw / 2, cy + 36, cText);
			ctxt(g, "Share a screenshot with your friends", x + cw / 2, cy + 47, cSub);
			button(g, "feed:first", "Share a photo", x + cw / 2 - 36, cy + 60, 72, 13, true, () -> {
				socialCompose(true);
				focus = "cap";
			});
			return;
		}
		int bottom = top + ch;
		int cardW = Math.min(cw - 16, 230);
		int x0 = x + (cw - cardW) / 2;
		int yy = top + 6 - w.scroll;
		String me = LaptopNet.me();
		for (Feed.Post p : posts) {
			int start = yy;
			// header
			if (yy + 14 > top && yy < bottom) {
				face(g, p.author, x0, yy + 1, 12);
				bold(g, fit(p.author, cardW - 60), x0 + 16, yy + 3, cText);
				rtxt(g, Feed.ago(p.time), x0 + cardW, yy + 3, cSub);
			}
			yy += 16;
			// photo
			Path f = Feed.image(p);
			Ver.Img img = f == null ? null : Media.thumb(f, 480);
			boolean has = img != null && img != Ver.NONE;
			int ih = has ? Math.max(60, Math.min(cardW, cardW * img.h() / Math.max(1, img.w()))) : cardW * 9 / 16;
			if (yy + ih > top && yy < bottom) {
				if (has) {
					Ver.draw(g, img, x0, yy, cardW, ih);
				} else {
					g.fillGradient(x0, yy, x0 + cardW, yy + ih, dark ? 0xFF2A2A30 : 0xFFE4E4EA, dark ? 0xFF1C1C20 : 0xFFD0D0D8);
					String l = p.total > 0 ? "Photo arriving " + p.got + "/" + p.total : f == null && !p.img.isEmpty() ? "Photo missing" : "Waiting for the photo...";
					ctxt(g, l, x0 + cardW / 2, yy + ih / 2 - 6, cSub);
					if (p.total > 0) {
						Ui.rr(g, x0 + cardW / 4, yy + ih / 2 + 6, cardW / 2, 3, 1, dark ? 0xFF3A3A40 : 0xFFC4C4CC);
						Ui.rr(g, x0 + cardW / 4, yy + ih / 2 + 6, Math.max(2, cardW / 2 * p.got / p.total), 3, 1, accent);
					}
				}
			}
			yy += ih + 4;
			// actions
			final Feed.Post fp = p;
			if (yy + 10 > top && yy < bottom) {
				boolean liked = p.liked();
				pixels(g, liked ? HEART : HEART_O, x0 + 1, yy + 2, liked ? 0xFFFF375F : cText);
				Ui.rrb(g, x0 + 14, yy + 1, 9, 7, 3, 0x00000000, cText);
				g.fill(x0 + 15, yy + 7, x0 + 17, yy + 9, cText);
				int n = p.likes.size();
				String likes = n == 0 ? "Be the first to like" : n == 1 && liked ? "You like this" : n + (n == 1 ? " like" : " likes");
				txt(g, likes, x0 + 29, yy + 1, n == 0 ? cSub : cText);
				if (!p.comments.isEmpty()) {
					rtxt(g, p.comments.size() + (p.comments.size() == 1 ? " comment" : " comments"), x0 + cardW, yy + 1, cSub);
				}
				if (yy >= top && yy + 10 <= bottom) {
					hit("feed:like:" + p.id, x0 - 1, yy - 1, 11, 11, () -> {
						Feed.toggleLike(fp);
						if (LaptopData.get().sounds) {
							Ver.ui(SoundEvents.NOTE_BLOCK_BELL, fp.liked() ? 1.8f : 1.2f);
						}
					});
					hit("feed:comment:" + p.id, x0 + 12, yy - 1, 13, 11, () -> socialSelect(fp.id.equals(socialSel) ? null : fp.id));
				}
			}
			yy += 12;
			// caption: author in bold, text wrapped under it if it does not fit
			if (!p.caption.isEmpty()) {
				int aw = boldW(p.author) + 4;
				List<Seg> segs = layout(p.caption, cardW);
				if (font.width(p.caption) <= cardW - aw) {
					if (yy + 9 > top && yy < bottom) {
						bold(g, p.author, x0, yy, cText);
						txt(g, p.caption, x0 + aw, yy, cText);
					}
					yy += 10;
				} else {
					if (yy + 9 > top && yy < bottom) {
						bold(g, p.author, x0, yy, cText);
					}
					yy += 10;
					for (int i = 0; i < Math.min(3, segs.size()); i++) {
						if (yy + 9 > top && yy < bottom) {
							String line = p.caption.substring(segs.get(i).start(), segs.get(i).end());
							txt(g, i == 2 && segs.size() > 3 ? fit(line + "...", cardW) : line, x0, yy, cText);
						}
						yy += 9;
					}
					yy += 1;
				}
			}
			// comments
			boolean open = socialOpen.contains(p.id) || p.id.equals(socialSel);
			int shown = open ? Math.min(8, p.comments.size()) : Math.min(2, p.comments.size());
			if (p.comments.size() > shown || p.comments.size() > 2 && !open) {
				if (yy + 9 > top && yy < bottom) {
					txt(g, "View all " + p.comments.size() + " comments", x0, yy, cSub);
					if (yy >= top && yy + 9 <= bottom) {
						hit("feed:more:" + p.id, x0, yy, cardW, 9, () -> socialOpen.add(fp.id));
					}
				}
				yy += 10;
			}
			for (int i = p.comments.size() - shown; i < p.comments.size(); i++) {
				Feed.Comment c = p.comments.get(i);
				if (yy + 9 > top && yy < bottom) {
					int aw = boldW(c.author) + 4;
					bold(g, c.author, x0, yy, c.author.equalsIgnoreCase(me) ? accent : cText);
					txt(g, fit(c.text, cardW - aw), x0 + aw, yy, cText);
				}
				yy += 10;
			}
			// comment box
			if (p.id.equals(socialSel)) {
				yy += 2;
				if (yy + 14 > top && yy < bottom) {
					if (yy >= top && yy + 14 <= bottom) {
						field(g, "fc", "Add a comment...", x0, yy, cardW - 34, 14);
						button(g, "feed:send", "Post", x0 + cardW - 30, yy + 1, 30, 12, true, this::sendComment);
					} else {
						Ui.rr(g, x0, yy, cardW - 34, 14, 7, cField);
					}
				}
				yy += 16;
			}
			yy += 6;
			if (yy > top && yy < bottom) {
				g.fill(x0, yy, x0 + cardW, yy + 1, cSep);
			}
			yy += 8;
			if (start > bottom + 400) {
				break;
			}
		}
		int contentH = yy + w.scroll - top;
		w.scroll = Math.max(0, Math.min(w.scroll, Math.max(0, contentH - ch)));
	}

	private void drawSocialCompose(GuiGraphicsExtractor g, int x, int top, int cw, int ch) {
		List<Media.Item> items = Media.list(Media.screenshots(), "img");
		int pad = 8;
		if (items.isEmpty()) {
			ctxt(g, "No screenshots yet", x + cw / 2, top + ch / 2 - 12, cText);
			ctxt(g, "Press F2 in game, then come back", x + cw / 2, top + ch / 2, cSub);
			return;
		}
		socialPick = Math.max(0, Math.min(socialPick, items.size() - 1));
		// big preview of the picked shot
		int pw = cw - pad * 2, ph = Math.min(pw * 9 / 16, ch - 70);
		pw = ph * 16 / 9;
		int px = x + (cw - pw) / 2, py = top + 6;
		Ui.rr(g, px, py, pw, ph, 2, dark ? 0xFF2A2A30 : 0xFFE4E4EA);
		Ver.Img big = Media.thumb(items.get(socialPick).path(), 480);
		if (big != null && big != Ver.NONE) {
			Ver.draw(g, big, px, py, pw, ph);
		}
		// strip of recent shots
		int n = Math.min(6, items.size()), gap = 3;
		int tw = (cw - pad * 2 - gap * (n - 1)) / Math.max(1, n), th = tw * 9 / 16;
		int sy = py + ph + 5;
		for (int i = 0; i < n; i++) {
			int tx = x + pad + i * (tw + gap);
			Ui.rr(g, tx, sy, tw, th, 2, dark ? 0xFF333338 : 0xFFE6E6EA);
			Ver.Img im = Media.thumb(items.get(i).path(), 192);
			if (im != null && im != Ver.NONE) {
				Ver.draw(g, im, tx, sy, tw, th);
			}
			if (i == socialPick) {
				g.fill(tx - 2, sy - 2, tx + tw + 2, sy, accent);
				g.fill(tx - 2, sy + th, tx + tw + 2, sy + th + 2, accent);
				g.fill(tx - 2, sy, tx, sy + th, accent);
				g.fill(tx + tw, sy, tx + tw + 2, sy + th, accent);
			}
			final int fi = i;
			hit("feed:pick:" + i, tx, sy, tw, th, () -> socialPick = fi);
		}
		int fy = sy + th + 6;
		field(g, "cap", "Write a caption...", x + pad, fy, cw - pad * 2 - 44, 14);
		button(g, "feed:share", "Share", x + cw - pad - 40, fy + 1, 40, 12, true, this::shareSocial);
		int on = Feed.onlineFriends().size();
		txt(g, fit("Friends only. " + (on == 0 ? "No friends online right now" : on == 1 ? "1 friend online gets it" : on + " friends online get it"), cw - pad * 2), x + pad, fy + 18, cSub);
	}

	private void shareSocial() {
		List<Media.Item> items = Media.list(Media.screenshots(), "img");
		if (socialPick < 0 || socialPick >= items.size()) {
			return;
		}
		StringBuilder b = fields.getOrDefault("cap", new StringBuilder());
		int on = Feed.onlineFriends().size();
		String err = Feed.post(items.get(socialPick).path(), b.toString());
		socialNoteAt = System.currentTimeMillis();
		if (err != null) {
			socialNote = err;
			return;
		}
		socialNote = on == 0 ? "Posted. No friends online to send it to" : "Shared with " + on + (on == 1 ? " friend" : " friends");
		b.setLength(0);
		socialCompose = false;
		focus = null;
		for (Win w : wins) {
			if (w.app == App.SOCIAL) {
				w.scroll = 0;
			}
		}
		if (LaptopData.get().sounds) {
			Ver.ui(SoundEvents.NOTE_BLOCK_CHIME, 1.6f);
		}
	}

	private void sendComment() {
		Feed.Post p = socialSel == null ? null : Feed.find(socialSel);
		StringBuilder b = fields.get("fc");
		if (p == null || b == null || b.toString().isBlank()) {
			return;
		}
		if (Feed.comment(p, b.toString())) {
			b.setLength(0);
			socialOpen.add(p.id);
			if (LaptopData.get().sounds) {
				Ver.ui(SoundEvents.NOTE_BLOCK_HAT, 1.6f);
			}
		}
	}

	// ============================================================================================ FaceTime
	private void drawFaceTime(GuiGraphicsExtractor g, Win w, int x, int y, int cw, int ch) {
		Messenger m = Messenger.get();
		String st = m.callState();
		String peer = m.callPeer();
		double gs = minecraft.getWindow().getGuiScale();
		g.fill(x, y, x + cw, y + ch, 0xFF101012);
		boolean inWorld = minecraft.level != null && minecraft.player != null;
		if (st.equals("ACTIVE") && peer != null) {
			Player other = null;
			if (minecraft.level != null) {
				for (Player p : minecraft.level.players()) {
					if (p.getName().getString().equalsIgnoreCase(peer)) {
						other = p;
					}
				}
			}
			if (other != null) {
				Cam.want(Cam.MAIN, other.getId(), (int) (cw * gs), (int) (ch * gs), 20);
				if (Cam.ready(Cam.MAIN)) {
					Cam.draw(g, Cam.MAIN, x, y, x + cw, y + ch, false);
				}
			} else {
				g.fillGradient(x, y, x + cw, y + ch, 0xFF2A2F45, 0xFF101015);
				face(g, peer, x + cw / 2 - 20, y + ch / 2 - 30, 40);
				ctxt(g, peer + " is not near you", x + cw / 2, y + ch / 2 + 16, 0xFFCFCFD6);
				ctxt(g, "Their camera shows when they are in view", x + cw / 2, y + ch / 2 + 27, 0xFF8A8A92);
			}
			// self PiP
			int pw = cw / 4, ph = pw * 4 / 3;
			int px = x + cw - pw - 6, py = y + ch - ph - 6;
			Ui.rr(g, px - 1, py - 1, pw + 2, ph + 2, 4, 0x88FFFFFF);
			if (inWorld) {
				Cam.want(Cam.PIP, -1, (int) (pw * gs), (int) (ph * gs), 15);
				if (Cam.ready(Cam.PIP)) {
					Cam.draw(g, Cam.PIP, px, py, px + pw, py + ph, true);
				}
			}
			Ui.rr(g, x + cw / 2 - 36, y + 6, 72, 14, 7, 0x88000000);
			ctxt(g, peer + "  " + String.format(Locale.ROOT, "%02d:%02d", m.callSeconds() / 60, m.callSeconds() % 60), x + cw / 2, y + 9, 0xFFFFFFFF);
			circle(g, x + cw / 2, y + ch - 18, 10, 0xFFFF3B30);
			g.fill(x + cw / 2 - 5, y + ch - 19, x + cw / 2 + 5, y + ch - 17, 0xFFFFFFFF);
			hit("ft:end", x + cw / 2 - 10, y + ch - 28, 20, 20, m::hangUp);
			return;
		}
		// self view behind everything (front camera, mirrored like a real FaceTime preview)
		if (inWorld) {
			Cam.want(Cam.MAIN, -1, (int) (cw * gs), (int) (ch * gs), 20);
			if (Cam.ready(Cam.MAIN)) {
				Cam.draw(g, Cam.MAIN, x, y, x + cw, y + ch, true);
			}
		} else {
			g.fillGradient(x, y, x + cw, y + ch, 0xFF20242E, 0xFF0C0C10);
		}
		if (st.equals("CALLING") || st.equals("RINGING")) {
			g.fill(x, y, x + cw, y + ch, 0x66000000);
			String who = peer == null ? "" : peer;
			face(g, who, x + cw / 2 - 16, y + 24, 32);
			ctxt(g, who, x + cw / 2, y + 62, 0xFFFFFFFF);
			long dots = System.currentTimeMillis() / 400 % 4;
			ctxt(g, (st.equals("CALLING") ? "Calling" : "FaceTime Video") + ".".repeat((int) dots), x + cw / 2, y + 74, 0xFFCFCFD6);
			if (st.equals("RINGING")) {
				circle(g, x + cw / 2 - 30, y + ch - 24, 11, 0xFFFF3B30);
				ctxt(g, "Decline", x + cw / 2 - 30, y + ch - 10, 0xFFFFFFFF);
				circle(g, x + cw / 2 + 30, y + ch - 24, 11, 0xFF30D158);
				ctxt(g, "Accept", x + cw / 2 + 30, y + ch - 10, 0xFFFFFFFF);
				hit("ft:decline", x + cw / 2 - 41, y + ch - 35, 22, 22, m::hangUp);
				hit("ft:accept", x + cw / 2 + 19, y + ch - 35, 22, 22, m::answer);
			} else {
				circle(g, x + cw / 2, y + ch - 22, 11, 0xFFFF3B30);
				g.fill(x + cw / 2 - 5, y + ch - 23, x + cw / 2 + 5, y + ch - 21, 0xFFFFFFFF);
				hit("ft:end", x + cw / 2 - 11, y + ch - 33, 22, 22, m::hangUp);
			}
			return;
		}
		// idle: contacts panel over the preview
		int pw = 110;
		Ui.rr(g, x + 6, y + 6, pw, ch - 12, 6, 0xC8202024);
		bold(g, "FaceTime", x + 13, y + 12, 0xFFFFFFFF);
		List<String> friends = m.friends();
		int ry = y + 28;
		if (friends.isEmpty()) {
			txt(g, "Add friends in", x + 13, ry, 0xFFAAAAB2);
			txt(g, "Messages first", x + 13, ry + 10, 0xFFAAAAB2);
		}
		for (String f : friends) {
			if (ry > y + ch - 24) {
				break;
			}
			boolean on = LaptopNet.online(f);
			face(g, f, x + 12, ry + 2, 10);
			txt(g, fit(f, pw - 46), x + 26, ry + 3, on ? 0xFFFFFFFF : 0xFF8A8A92);
			circle(g, x + pw - 6, ry + 6, 6, on ? 0xFF30D158 : 0xFF48484E);
			Ui.rr(g, x + pw - 10, ry + 4, 5, 4, 1, 0xFFFFFFFF);
			g.fill(x + pw - 5, ry + 5, x + pw - 3, ry + 7, 0xFFFFFFFF);
			hit("ft:call:" + f, x + pw - 12, ry, 12, 12, () -> m.call(f));
			ry += 15;
		}
		if (!inWorld || Cam.failed) {
			ctxt(g, "Camera preview needs a world", x + pw + (cw - pw) / 2, y + ch / 2, 0xFF8A8A92);
		}
	}

	// ============================================================================================ Notes
	private static String noteTitle(LaptopData.Note n) {
		String t = n.text.strip();
		int nl = t.indexOf('\n');
		t = nl >= 0 ? t.substring(0, nl) : t;
		return t.isEmpty() ? "New Note" : t;
	}

	private record Seg(int start, int end) {
	}

	private List<Seg> layout(String text, int w) {
		List<Seg> out = new ArrayList<>();
		int i = 0, n = text.length();
		int lineStart = 0, width = 0, lastSpace = -1;
		while (i <= n) {
			if (i == n || text.charAt(i) == '\n') {
				out.add(new Seg(lineStart, i));
				i++;
				lineStart = i;
				width = 0;
				lastSpace = -1;
				continue;
			}
			char c = text.charAt(i);
			int cwid = font.width(String.valueOf(c));
			if (width + cwid > w && i > lineStart) {
				int brk = lastSpace > lineStart ? lastSpace + 1 : i;
				out.add(new Seg(lineStart, brk));
				lineStart = brk;
				i = brk;
				width = 0;
				lastSpace = -1;
				continue;
			}
			if (c == ' ') {
				lastSpace = i;
			}
			width += cwid;
			i++;
		}
		return out;
	}

	private int noteX0, noteY0, noteW;

	private void drawNotes(GuiGraphicsExtractor g, Win w, int x, int y, int cw, int ch) {
		List<LaptopData.Note> notes = LaptopData.get().notes;
		if (notes.isEmpty()) {
			notes.add(new LaptopData.Note());
		}
		noteSel = Math.max(0, Math.min(noteSel, notes.size() - 1));
		int sw = 86;
		g.fill(x, y, x + sw, y + ch, cSide);
		g.fill(x + sw, y, x + sw + 1, y + ch, cSep);
		button(g, "notes:new", "+ New", x + 4, y + 4, 38, 12, true, () -> {
			LaptopData.Note n = new LaptopData.Note();
			n.text = "";
			notes.add(0, n);
			noteSel = 0;
			caret = 0;
			focus = "note";
			LaptopData.touch();
		});
		button(g, "notes:delete", "Delete", x + 45, y + 4, 37, 12, false, () -> {
			if (notes.size() > 0) {
				notes.remove(noteSel);
				noteSel = Math.max(0, noteSel - 1);
				caret = 0;
				LaptopData.touch();
			}
		});
		int ry = y + 21;
		for (int i = 0; i < notes.size() && ry < y + ch - 20; i++) {
			LaptopData.Note n = notes.get(i);
			boolean sel = i == noteSel;
			if (sel) {
				Ui.rr(g, x + 3, ry, sw - 6, 22, 4, dark ? 0xFF5A4A12 : 0xFFFFE58A);
			}
			txt(g, fit(noteTitle(n), sw - 12), x + 7, ry + 3, cText);
			txt(g, when(n.edited), x + 7, ry + 12, cSub);
			final int fi = i;
			hit("note:" + i, x + 3, ry, sw - 6, 22, () -> {
				noteSel = fi;
				caret = notes.get(fi).text.length();
				focus = "note";
			});
			ry += 24;
		}
		LaptopData.Note n = notes.get(noteSel);
		int ex = x + sw + 9, ey = y + 8, ew = cw - sw - 18;
		noteX0 = ex;
		noteY0 = ey;
		noteW = ew;
		caret = Math.max(0, Math.min(caret, n.text.length()));
		List<Seg> segs = layout(n.text, ew);
		int lineH = 10;
		int caretLine = 0;
		for (int i = 0; i < segs.size(); i++) {
			if (caret >= segs.get(i).start() && caret <= segs.get(i).end()) {
				caretLine = i;
				break;
			}
		}
		int vis = Math.max(1, (ch - 14) / lineH);
		w.scroll = Math.max(caretLine - vis + 1, Math.min(w.scroll, caretLine));
		w.scroll = Math.max(0, w.scroll);
		txt(g, LocalDateTime.ofInstant(Instant.ofEpochMilli(n.edited), ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("MMMM d, yyyy 'at' h:mm a", Locale.US)), ex, y + ch - 10, cSub);
		for (int i = w.scroll; i < segs.size() && i < w.scroll + vis; i++) {
			Seg s = segs.get(i);
			String line = n.text.substring(s.start(), s.end());
			int ly = ey + (i - w.scroll) * lineH;
			boolean firstPara = !n.text.substring(0, s.start()).contains("\n");
			if (firstPara) {
				bold(g, line, ex, ly, cText);
			} else {
				txt(g, line, ex, ly, cText);
			}
			if ("note".equals(focus) && i == caretLine && System.currentTimeMillis() / 500 % 2 == 0) {
				String pre = n.text.substring(s.start(), Math.min(caret, s.end()));
				int cx = ex + (firstPara ? boldW(pre) : font.width(pre));
				g.fill(cx, ly - 1, cx + 1, ly + 9, 0xFFE0A800);
			}
		}
		final int fx = ex, fy = ey, fs = w.scroll;
		hit("notes:editor", x + sw + 1, y, cw - sw - 1, ch, () -> {
			focus = "note";
			int li = fs + Math.max(0, (my - fy) / lineH);
			if (li >= segs.size()) {
				caret = n.text.length();
				return;
			}
			Seg s = segs.get(li);
			int c = s.start();
			int acc = fx;
			while (c < s.end()) {
				int cwid = font.width(String.valueOf(n.text.charAt(c)));
				if (acc + cwid / 2 > mx) {
					break;
				}
				acc += cwid;
				c++;
			}
			caret = c;
		});
	}

	private void noteKey(KeyEvent e) {
		List<LaptopData.Note> notes = LaptopData.get().notes;
		if (notes.isEmpty()) {
			return;
		}
		LaptopData.Note n = notes.get(Math.max(0, Math.min(noteSel, notes.size() - 1)));
		int k = e.key();
		String t = n.text;
		caret = Math.max(0, Math.min(caret, t.length()));
		if (k == InputConstants.KEY_BACKSPACE && caret > 0) {
			n.text = t.substring(0, caret - 1) + t.substring(caret);
			caret--;
		} else if (k == InputConstants.KEY_DELETE && caret < t.length()) {
			n.text = t.substring(0, caret) + t.substring(caret + 1);
		} else if (k == InputConstants.KEY_RETURN || k == InputConstants.KEY_NUMPADENTER) {
			insertNote("\n");
			return;
		} else if (k == InputConstants.KEY_LEFT) {
			caret = Math.max(0, caret - 1);
		} else if (k == InputConstants.KEY_RIGHT) {
			caret = Math.min(t.length(), caret + 1);
		} else if (k == InputConstants.KEY_UP || k == InputConstants.KEY_DOWN || k == InputConstants.KEY_HOME || k == InputConstants.KEY_END) {
			List<Seg> segs = layout(t, noteW);
			int li = 0;
			for (int i = 0; i < segs.size(); i++) {
				if (caret >= segs.get(i).start() && caret <= segs.get(i).end()) {
					li = i;
					break;
				}
			}
			Seg s = segs.get(li);
			if (k == InputConstants.KEY_HOME) {
				caret = s.start();
			} else if (k == InputConstants.KEY_END) {
				caret = s.end();
			} else {
				int col = caret - s.start();
				int ni = k == InputConstants.KEY_UP ? li - 1 : li + 1;
				if (ni >= 0 && ni < segs.size()) {
					Seg o = segs.get(ni);
					caret = Math.min(o.end(), o.start() + col);
				}
			}
			return;
		} else if (e.isPaste()) {
			insertNote(minecraft.keyboardHandler.getClipboard());
			return;
		} else {
			return;
		}
		n.edited = System.currentTimeMillis();
		LaptopData.touch();
	}

	private void insertNote(String s) {
		List<LaptopData.Note> notes = LaptopData.get().notes;
		if (notes.isEmpty()) {
			return;
		}
		LaptopData.Note n = notes.get(Math.max(0, Math.min(noteSel, notes.size() - 1)));
		s = s.replace("\r", "").replace("\u00a7", "");
		if (n.text.length() + s.length() > 6000) {
			return;
		}
		caret = Math.max(0, Math.min(caret, n.text.length()));
		n.text = n.text.substring(0, caret) + s + n.text.substring(caret);
		caret += s.length();
		n.edited = System.currentTimeMillis();
		LaptopData.touch();
	}

	// ============================================================================================ Calculator
	private static final String[][] CALC_KEYS = {
		{"AC", "+/-", "%", "/"},
		{"7", "8", "9", "x"},
		{"4", "5", "6", "-"},
		{"1", "2", "3", "+"},
		{"0", "", ".", "="},
	};

	private void drawCalc(GuiGraphicsExtractor g, Win w, int x, int y, int cw, int ch) {
		g.fill(x, y, x + cw, y + ch, 0xFF1C1C1E);
		String shown = calcIn;
		float k = 2.2f;
		while (font.width(shown) * k > cw - 10 && k > 1f) {
			k -= 0.2f;
		}
		stxt(g, shown, x + cw - 6 - font.width(shown) * k, y + 26 - 9 * k + 6, k, 0xFFFFFFFF);
		int top = y + 36, gap = 3;
		int bw = (cw - gap * 5) / 4, bh = (y + ch - top - gap * 6) / 5;
		for (int r = 0; r < 5; r++) {
			for (int c = 0; c < 4; c++) {
				String key = CALC_KEYS[r][c];
				if (key.isEmpty()) {
					continue;
				}
				int bx = x + gap + c * (bw + gap), by = top + gap + r * (bh + gap);
				int w2 = key.equals("0") ? bw * 2 + gap : bw;
				int col = c == 3 ? 0xFFFF9F0A : r == 0 ? 0xFFA5A5AA : 0xFF333336;
				if (c == 3 && key.charAt(0) == calcOp && calcFresh && !key.equals("=")) {
					col = 0xFFFFFFFF;
				}
				if (over(bx, by, w2, bh)) {
					col = Desktop.mix(col, 0xFFFFFFFF, 0.2f);
				}
				Ui.rr(g, bx, by, w2, bh, Math.min(bh, w2) / 2, col);
				int fg = r == 0 && c < 3 ? 0xFF000000 : (col == 0xFFFFFFFF ? 0xFFFF9F0A : 0xFFFFFFFF);
				ctxt(g, key, bx + w2 / 2, by + bh / 2 - 4, fg);
				hit("calc:" + key, bx, by, w2, bh, () -> calcKey(key));
			}
		}
	}

	private static String fmt(double v) {
		if (Double.isNaN(v) || Double.isInfinite(v)) {
			return "Error";
		}
		if (v == Math.rint(v) && Math.abs(v) < 1e15) {
			return String.valueOf((long) v);
		}
		String s = String.format(Locale.ROOT, "%.10g", v);
		if (s.contains(".") && !s.contains("e")) {
			s = s.replaceAll("0+$", "").replaceAll("\\.$", "");
		}
		return s;
	}

	public void calcKey(String k) {
		switch (k) {
			case "AC" -> {
				calcIn = "0";
				calcAcc = 0;
				calcOp = 0;
				calcFresh = true;
			}
			case "+/-" -> calcIn = calcIn.startsWith("-") ? calcIn.substring(1) : calcIn.equals("0") ? "0" : "-" + calcIn;
			case "%" -> calcIn = fmt(parse(calcIn) / 100.0);
			case "+", "-", "x", "/" -> {
				if (calcOp != 0 && !calcFresh) {
					calcAcc = apply(calcAcc, parse(calcIn), calcOp);
					calcIn = fmt(calcAcc);
				} else {
					calcAcc = parse(calcIn);
				}
				calcOp = k.charAt(0);
				calcFresh = true;
			}
			case "=" -> {
				if (calcOp != 0) {
					calcAcc = apply(calcAcc, parse(calcIn), calcOp);
					calcIn = fmt(calcAcc);
					calcOp = 0;
					calcFresh = true;
				}
			}
			case "." -> {
				if (calcFresh) {
					calcIn = "0.";
					calcFresh = false;
				} else if (!calcIn.contains(".")) {
					calcIn += ".";
				}
			}
			case "<" -> {
				if (!calcFresh) {
					calcIn = calcIn.length() > 1 ? calcIn.substring(0, calcIn.length() - 1) : "0";
				}
			}
			default -> {
				if (calcFresh || calcIn.equals("0") || calcIn.equals("Error")) {
					calcIn = k;
					calcFresh = false;
				} else if (calcIn.length() < 15) {
					calcIn += k;
				}
			}
		}
	}

	public String calcDisplay() {
		return calcIn;
	}

	private static double parse(String s) {
		try {
			return Double.parseDouble(s);
		} catch (NumberFormatException e) {
			return 0;
		}
	}

	private static double apply(double a, double b, char op) {
		return switch (op) {
			case '+' -> a + b;
			case '-' -> a - b;
			case 'x' -> a * b;
			case '/' -> b == 0 ? Double.NaN : a / b;
			default -> b;
		};
	}

	// ============================================================================================ 2048
	private static void newGame() {
		grid = new int[4][4];
		score = 0;
		over = false;
		spawn();
		spawn();
	}

	private static void spawn() {
		List<int[]> free = new ArrayList<>();
		for (int r = 0; r < 4; r++) {
			for (int c = 0; c < 4; c++) {
				if (grid[r][c] == 0) {
					free.add(new int[] {r, c});
				}
			}
		}
		if (!free.isEmpty()) {
			int[] p = free.get((int) (Math.random() * free.size()));
			grid[p[0]][p[1]] = Math.random() < 0.9 ? 2 : 4;
		}
	}

	/** dir 0 left, 1 right, 2 up, 3 down. */
	public static boolean move(int dir) {
		if (grid == null) {
			newGame();
		}
		boolean moved = false;
		for (int i = 0; i < 4; i++) {
			int[] line = new int[4];
			for (int j = 0; j < 4; j++) {
				line[j] = switch (dir) {
					case 0 -> grid[i][j];
					case 1 -> grid[i][3 - j];
					case 2 -> grid[j][i];
					default -> grid[3 - j][i];
				};
			}
			int[] out = new int[4];
			int o = 0;
			int last = 0;
			for (int v : line) {
				if (v == 0) {
					continue;
				}
				if (last == v) {
					out[o - 1] = v * 2;
					score += v * 2;
					last = 0;
				} else {
					out[o++] = v;
					last = v;
				}
			}
			for (int j = 0; j < 4; j++) {
				int v = out[j];
				int r = dir == 0 || dir == 1 ? i : (dir == 2 ? j : 3 - j);
				int c = dir == 0 ? j : dir == 1 ? 3 - j : i;
				if (grid[r][c] != v) {
					moved = true;
				}
				grid[r][c] = v;
			}
		}
		if (moved) {
			spawn();
			LaptopData d = LaptopData.get();
			if (score > d.best2048) {
				d.best2048 = score;
				LaptopData.touch();
			}
			over = true;
			for (int r = 0; r < 4 && over; r++) {
				for (int c = 0; c < 4; c++) {
					int v = grid[r][c];
					if (v == 0 || (c < 3 && grid[r][c + 1] == v) || (r < 3 && grid[r + 1][c] == v)) {
						over = false;
						break;
					}
				}
			}
		}
		return moved;
	}

	private static int tileColor(int v) {
		return switch (v) {
			case 2 -> 0xFFEEE4DA;
			case 4 -> 0xFFEDE0C8;
			case 8 -> 0xFFF2B179;
			case 16 -> 0xFFF59563;
			case 32 -> 0xFFF67C5F;
			case 64 -> 0xFFF65E3B;
			case 128 -> 0xFFEDCF72;
			case 256 -> 0xFFEDCC61;
			case 512 -> 0xFFEDC850;
			case 1024 -> 0xFFEDC53F;
			case 2048 -> 0xFFEDC22E;
			default -> 0xFF3C3A32;
		};
	}

	private void drawGame(GuiGraphicsExtractor g, Win w, int x, int y, int cw, int ch) {
		if (grid == null) {
			newGame();
		}
		g.fill(x, y, x + cw, y + ch, 0xFFFAF8EF);
		stxt(g, "2048", x + 7, y + 5, 1.6f, 0xFF776E65);
		int bx = x + cw - 80;
		Ui.rr(g, bx, y + 4, 36, 18, 3, 0xFFBBADA0);
		ctxt(g, "SCORE", bx + 18, y + 5, 0xFFEEE4DA);
		ctxt(g, String.valueOf(score), bx + 18, y + 13, 0xFFFFFFFF);
		Ui.rr(g, bx + 40, y + 4, 36, 18, 3, 0xFFBBADA0);
		ctxt(g, "BEST", bx + 58, y + 5, 0xFFEEE4DA);
		ctxt(g, String.valueOf(LaptopData.get().best2048), bx + 58, y + 13, 0xFFFFFFFF);
		int size = Math.min(cw - 14, ch - 44);
		int gx = x + (cw - size) / 2, gy = y + 27;
		Ui.rr(g, gx, gy, size, size, 4, 0xFFBBADA0);
		int gap = 4, ts = (size - gap * 5) / 4;
		for (int r = 0; r < 4; r++) {
			for (int c = 0; c < 4; c++) {
				int v = grid[r][c];
				int tx = gx + gap + c * (ts + gap), ty = gy + gap + r * (ts + gap);
				Ui.rr(g, tx, ty, ts, ts, 3, v == 0 ? 0xFFCDC1B4 : tileColor(v));
				if (v > 0) {
					String s = String.valueOf(v);
					float k = s.length() <= 2 ? 1.6f : s.length() == 3 ? 1.25f : 1f;
					stxt(g, s, tx + ts / 2f - font.width(s) * k / 2f, ty + ts / 2f - 4 * k, k, v <= 4 ? 0xFF776E65 : 0xFFF9F6F2);
				}
			}
		}
		if (over) {
			Ui.rr(g, gx, gy, size, size, 4, 0xAAEEE4DA);
			ctxt(g, "Game over!", gx + size / 2, gy + size / 2 - 10, 0xFF776E65);
		}
		button(g, "game:new", "New Game", x + cw / 2 - 30, y + ch - 14, 60, 11, false, LaptopScreen::newGame);
	}

	// ============================================================================================ Settings
	private static final String[] PANES = {"Appearance", "Wallpaper", "Laptop", "Messages", "About"};

	private void drawSettings(GuiGraphicsExtractor g, Win w, int x, int y, int cw, int ch) {
		LaptopData d = LaptopData.get();
		int sw = 78;
		g.fill(x, y, x + sw, y + ch, cSide);
		g.fill(x + sw, y, x + sw + 1, y + ch, cSep);
		int[] pc = {0xFF0A84FF, 0xFF34AADC, 0xFF8E8E93, 0xFF34C759, 0xFF636366};
		for (int i = 0; i < PANES.length; i++) {
			int ry = y + 6 + i * 14;
			if (settingsPane == i) {
				Ui.rr(g, x + 3, ry - 2, sw - 6, 13, 3, accent);
			}
			Ui.rr(g, x + 7, ry, 8, 8, 2, pc[i]);
			txt(g, PANES[i], x + 19, ry, settingsPane == i ? 0xFFFFFFFF : cText);
			final int fi = i;
			hit("settings:" + PANES[i], x + 3, ry - 2, sw - 6, 13, () -> settingsPane = fi);
		}
		int px = x + sw + 10, py = y + 7, pw = cw - sw - 20;
		bold(g, PANES[settingsPane], px, py, cText);
		py += 15;
		switch (settingsPane) {
			case 0 -> {
				String[] names = {"Light", "Dark", "Auto"};
				int cardW = Math.min(52, (pw - 12) / 3);
				for (int i = 0; i < 3; i++) {
					int cx = px + i * (cardW + 6);
					boolean sel = d.appearance == i;
					Ui.rr(g, cx - 1, py - 1, cardW + 2, 32, 4, sel ? accent : cSep);
					Ui.rr(g, cx, py, cardW, 30, 3, i == 0 ? 0xFFF2F2F7 : i == 1 ? 0xFF1C1C1E : 0xFF7A7A80);
					if (i == 2) {
						Ui.rr(g, cx, py, cardW / 2, 30, 3, 0xFFF2F2F7);
						g.fill(cx + cardW / 2, py, cx + cardW, py + 30, 0xFF1C1C1E);
					}
					Ui.rr(g, cx + 5, py + 5, cardW - 10, 6, 2, i == 1 ? 0xFF3A3A40 : 0xFFD8D8DE);
					Ui.rr(g, cx + 5, py + 14, cardW / 2, 10, 2, accent);
					ctxt(g, names[i], cx + cardW / 2, py + 34, cText);
					final int fi = i;
					hit("appearance:" + names[i], cx, py, cardW, 42, () -> {
						d.appearance = fi;
						LaptopData.touch();
					});
				}
				py += 50;
				txt(g, "Accent colour", px, py, cText);
				py += 11;
				for (int i = 0; i < Desktop.ACCENTS.length; i++) {
					int cx = px + 5 + i * 14;
					if (d.accent == i) {
						circle(g, cx, py + 5, 6, cText);
					}
					circle(g, cx, py + 5, 5, Desktop.ACCENTS[i]);
					final int fi = i;
					hit("accent:" + Desktop.ACCENT_NAMES[i], cx - 6, py - 1, 12, 12, () -> {
						d.accent = fi;
						LaptopData.touch();
					});
				}
				txt(g, Desktop.ACCENT_NAMES[Math.floorMod(d.accent, Desktop.ACCENT_NAMES.length)], px + 5 + Desktop.ACCENTS.length * 14, py + 1, cSub);
				py += 20;
				txt(g, "24-hour clock", px, py + 1, cText);
				toggle(g, "set:24h", px + pw - 20, py, d.use24h, () -> d.use24h = !d.use24h);
				py += 15;
				txt(g, "Desktop widgets", px, py + 1, cText);
				toggle(g, "set:widgets", px + pw - 20, py, d.widgets, () -> d.widgets = !d.widgets);
				py += 15;
				txt(g, "Share my location automatically", px, py + 1, cText);
				toggle(g, "set:shareloc", px + pw - 20, py, d.shareLocation, () -> d.shareLocation = !d.shareLocation);
			}
			case 1 -> {
				int cols = 4, gap = 5;
				int tw = (pw - gap * (cols - 1)) / cols, th = tw * 10 / 16;
				for (int i = 0; i < Desktop.WALLPAPERS.length; i++) {
					int tx = px + (i % cols) * (tw + gap), ty = py + (i / cols) * (th + 16);
					if (d.wallpaper == i) {
						Ui.rr(g, tx - 2, ty - 2, tw + 4, th + 4, 4, accent);
					}
					drawWallpaper(g, tx, ty, tw, th, Desktop.WALLPAPERS[i]);
					ctxt(g, fit(Desktop.WALLPAPERS[i].name(), tw), tx + tw / 2, ty + th + 3, cText);
					final int fi = i;
					hit("wallpaper:" + Desktop.WALLPAPERS[i].name(), tx, ty, tw, th + 12, () -> {
						d.wallpaper = fi;
						LaptopData.touch();
					});
				}
			}
			case 2 -> {
				txt(g, "Finish", px, py + 1, cText);
				for (int i = 0; i < LaptopRenderer.BODY.length; i++) {
					int cx = px + 50 + i * 16;
					if (d.body == i) {
						circle(g, cx, py + 5, 6, accent);
					}
					circle(g, cx, py + 5, 5, LaptopRenderer.BODY[i][0]);
					final int fi = i;
					hit("body:" + LaptopRenderer.BODY_NAMES[i], cx - 6, py - 1, 12, 12, () -> {
						d.body = fi;
						LaptopData.touch();
					});
				}
				txt(g, LaptopRenderer.BODY_NAMES[Math.floorMod(d.body, LaptopRenderer.BODY_NAMES.length)], px + 50 + LaptopRenderer.BODY.length * 16, py + 1, cSub);
				py += 16;
				String[][] rows = {{"Sit on cushions", "sit"}, {"Camera glides to the screen", "glide"}, {"Sounds", "sounds"}, {"Notifications", "banners"}};
				for (String[] r : rows) {
					txt(g, r[0], px, py + 1, cText);
					boolean on = switch (r[1]) {
						case "sit" -> d.sit;
						case "glide" -> d.glide;
						case "sounds" -> d.sounds;
						default -> d.banners;
					};
					toggle(g, "set:" + r[1], px + pw - 20, py, on, () -> {
						switch (r[1]) {
							case "sit" -> d.sit = !d.sit;
							case "glide" -> d.glide = !d.glide;
							case "sounds" -> d.sounds = !d.sounds;
							default -> d.banners = !d.banners;
						}
						LaptopData.touch();
					});
					py += 14;
				}
				py += 2;
				for (String line : wrap("Counter: the top of a full block, slab or stair at waist height. Cushion: carpet, stairs, a bottom slab or a bed under you.", pw)) {
					txt(g, line, px, py, cSub);
					py += 10;
				}
				if (!settingsOnly) {
					button(g, "laptop:pack", "Pack up laptop", px, py + 3, 76, 13, false, () -> {
						LaptopView.key(true);
						onClose();
					});
				}
			}
			case 3 -> {
				boolean linked = Messenger.phoneLinked();
				txt(g, linked ? "Linked with the Phone mod" : "Laptop inbox (Phone mod not installed)", px, py, linked ? 0xFF30D158 : cText);
				py += 11;
				for (String line : wrap(linked ? "Friends, chats and FaceTime are shared with your Phone. Phone carries the messages." : "Uses the same hidden /msg protocol as the Phone mod, so laptop and phone users can text and FaceTime each other. Your Phone friends list was copied in on first start.", pw)) {
					txt(g, line, px, py, cSub);
					py += 10;
				}
				py += 4;
				if (!linked) {
					txt(g, "Private message command", px, py + 2, cText);
					String[] cmds = {"/msg", "/w", "/tell", "/m"};
					segmented(g, "whisper", cmds, Math.floorMod(d.whisperCmd, 4), px + pw - 104, py, 104, i -> {
						d.whisperCmd = i;
						LaptopData.touch();
					});
					py += 17;
					txt(g, "Strict sender check", px, py + 1, cText);
					toggle(g, "set:strict", px + pw - 20, py, d.strictSender, () -> {
						d.strictSender = !d.strictSender;
						LaptopData.touch();
					});
					py += 15;
				}
				txt(g, "Friends: " + Messenger.get().friends().size(), px, py, cSub);
			}
			default -> {
				icon(g, App.FINDER, px, py, 0);
				Ui.rr(g, px, py, 44, 28, 3, 0xFF0A0A0C);
				g.fillGradient(px + 2, py + 2, px + 42, py + 26, Desktop.WALLPAPERS[Math.floorMod(d.wallpaper, Desktop.WALLPAPERS.length)].colors()[0], Desktop.WALLPAPERS[Math.floorMod(d.wallpaper, Desktop.WALLPAPERS.length)].colors()[2]);
				Ui.rr(g, px - 4, py + 28, 52, 3, 1, LaptopRenderer.BODY[Math.floorMod(d.body, LaptopRenderer.BODY.length)][0]);
				bold(g, "Laptop", px + 56, py + 2, cText);
				txt(g, "Version 1.0.0", px + 56, py + 13, cSub);
				txt(g, "by GLCHD", px + 56, py + 23, cSub);
				py += 40;
				String[] info = {
					"Open: look at a counter, press " + LaptopClient.keyName(),
					"Pack up: sneak + " + LaptopClient.keyName(),
					"Search: Ctrl+Space   Close window: Ctrl+W",
					"Client-only. Works on any server, nothing",
					"is placed and no custom packets are sent.",
				};
				for (String s : info) {
					txt(g, fit(s, pw), px, py, cSub);
					py += 10;
				}
			}
		}
	}

	// ============================================================================================ input
	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (!ready()) {
			return true;
		}
		mx = (int) event.x();
		my = (int) event.y();
		if (event.button() != InputConstants.MOUSE_BUTTON_LEFT) {
			return true;
		}
		String before = focus;
		for (int i = hits.size() - 1; i >= 0; i--) {
			Hit h = hits.get(i);
			if (mx >= h.x() && mx < h.x() + h.w() && my >= h.y() && my < h.y() + h.h()) {
				focus = null;
				h.run().run();
				if ("msg".equals(before) && focus == null && top() != null && top().app == App.MESSAGES && over(dx, dy, dw, dh) && hitIsSend(h)) {
					focus = "msg";
				}
				if (before != null && before.equals("spot") && !"spot".equals(focus) && spotlight) {
					focus = "spot";
				}
				return true;
			}
		}
		focus = null;
		return true;
	}

	private boolean hitIsSend(Hit h) {
		int[] r = RECTS.get("msg:send");
		return r != null && r[0] == h.x() && r[1] == h.y();
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent event, double ddx, double ddy) {
		if (dragging != null) {
			dragging.x = (int) event.x() - dragOX;
			dragging.y = (int) event.y() - dragOY;
			clampWin(dragging);
			return true;
		}
		return true;
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		dragging = null;
		return true;
	}

	@Override
	public boolean mouseScrolled(double x, double y, double sx, double sy) {
		for (int i = wins.size() - 1; i >= 0; i--) {
			Win w = wins.get(i);
			if (w.min) {
				continue;
			}
			int wx = w.max ? dx + 2 : w.x, wy = w.max ? dy + 13 : w.y, ww = w.max ? dw - 4 : w.w, wh = w.max ? dh - 46 : w.h;
			if (x >= wx && x < wx + ww && y >= wy && y < wy + wh) {
				if (w.app == App.MESSAGES) {
					w.scroll = Math.max(0, w.scroll + (int) (sy * 14));
				} else if (w.app == App.SOCIAL) {
					w.scroll = Math.max(0, w.scroll - (int) (sy * 18));
				} else {
					w.scroll = Math.max(0, w.scroll - (int) Math.signum(sy));
				}
				return true;
			}
		}
		return true;
	}

	private int maxLen(String id) {
		return switch (id) {
			case "msg" -> LaptopNet.MAX_TEXT;
			case "fc" -> Feed.MAX_COMMENT;
			case "cap" -> Feed.MAX_CAPTION;
			case "add" -> 16;
			case "mktTitle" -> 36;
			case "mktPrice" -> 24;
			case "mktDesc" -> 64;
			case "mktNote" -> 80;
			case "mktSearch" -> 40;
			default -> 40;
		};
	}

	/** Critical for Minecraft 26.3/26.4 SDL3 text input: tells Minecraft to activate text input when any Laptop field is focused. */
	@Override
	public boolean capturesInput() {
		return ready() && (focus != null || (top() != null && top().app == App.CALC));
	}

	@Override
	public boolean keyPressed(KeyEvent e) {
		int k = e.key();
		if (!ready()) {
			if (k == InputConstants.KEY_ESCAPE) {
				onClose();
			}
			return true;
		}
		if (k == InputConstants.KEY_SPACE && e.hasControlDown()) {
			toggleSpotlight();
			return true;
		}
		if (focus != null) {
			String f = focus;
			if (k == InputConstants.KEY_ESCAPE) {
				if (f.equals("spot")) {
					spotlight = false;
				}
				focus = null;
				return true;
			}
			if (f.equals("note")) {
				noteKey(e);
				return true;
			}
			StringBuilder b = fields.computeIfAbsent(f, q -> new StringBuilder());
			if (k == InputConstants.KEY_BACKSPACE) {
				if (b.length() > 0) {
					b.setLength(b.length() - 1);
				}
			} else if (k == InputConstants.KEY_RETURN || k == InputConstants.KEY_NUMPADENTER) {
				switch (f) {
					case "msg" -> sendMsg();
					case "fc" -> sendComment();
					case "cap" -> shareSocial();
					case "seed" -> applySeed();
					case "mktTitle", "mktPrice", "mktDesc" -> publishMarket();
					case "add" -> {
						String n = b.toString().strip();
						if (LaptopNet.validName(n)) {
							Messenger.get().request(n);
							b.setLength(0);
						}
					}
					case "spot" -> {
						if (spotFirst != null) {
							runResult(spotFirst);
						}
					}
					default -> {
					}
				}
			} else if (e.isPaste()) {
				String clip = LaptopNet.clean(minecraft.keyboardHandler.getClipboard());
				b.append(clip, 0, Math.max(0, Math.min(clip.length(), maxLen(f) - b.length())));
			}
			return true;
		}
		if (k == InputConstants.KEY_ESCAPE) {
			if (spotlight) {
				spotlight = false;
			} else if (viewList != null && top() != null && top().app == App.CLIPS) {
				viewList = null;
			} else {
				onClose();
			}
			return true;
		}
		Win t = top();
		if (k == InputConstants.KEY_W && e.hasControlDown() && t != null) {
			closeApp(t.app);
			return true;
		}
		if (t != null && t.app == App.GAME) {
			int dir = k == InputConstants.KEY_LEFT || k == InputConstants.KEY_A ? 0 : k == InputConstants.KEY_RIGHT || k == InputConstants.KEY_D ? 1
				: k == InputConstants.KEY_UP || k == InputConstants.KEY_W ? 2 : k == InputConstants.KEY_DOWN || k == InputConstants.KEY_S ? 3 : -1;
			if (dir >= 0) {
				move(dir);
				return true;
			}
		}
		if (t != null && t.app == App.CALC) {
			if (k == InputConstants.KEY_RETURN || k == InputConstants.KEY_NUMPADENTER) {
				calcKey("=");
			} else if (k == InputConstants.KEY_BACKSPACE) {
				calcKey("<");
			}
			return true;
		}
		if (t != null && t.app == App.CLIPS && viewList != null) {
			if (k == InputConstants.KEY_LEFT) {
				viewIdx--;
			} else if (k == InputConstants.KEY_RIGHT) {
				viewIdx++;
			}
			return true;
		}
		if (LaptopClient.OPEN != null && LaptopClient.OPEN.matches(e)) {
			onClose();
		}
		return true;
	}

	@Override
	public boolean charTyped(CharacterEvent e) {
		if (!ready()) {
			return true;
		}
		if (focus != null) {
			if (!e.isAllowedChatCharacter()) {
				return true;
			}
			String s = e.codepointAsString();
			if (focus.equals("note")) {
				insertNote(s);
				return true;
			}
			StringBuilder b = fields.computeIfAbsent(focus, q -> new StringBuilder());
			if (b.length() + s.length() <= maxLen(focus)) {
				b.append(s);
			}
			if (focus.equals("msg") && msgPeer != null && System.currentTimeMillis() - lastTyping > 6000) {
				lastTyping = System.currentTimeMillis();
				Messenger.get().sendTyping(msgPeer, true);
			}
			return true;
		}
		Win t = top();
		if (t != null && t.app == App.CALC) {
			int cp = e.codepoint();
			if (cp >= '0' && cp <= '9' || cp == '.' || cp == '+' || cp == '-' || cp == '/' || cp == '%' || cp == '=') {
				calcKey(String.valueOf((char) cp));
			} else if (cp == '*' || cp == 'x') {
				calcKey("x");
			}
		}
		return true;
	}
}
