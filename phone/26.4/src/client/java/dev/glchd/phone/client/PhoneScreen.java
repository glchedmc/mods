package dev.glchd.phone.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.glchd.phone.client.ui.Ui;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;
import net.fabricmc.loader.api.FabricLoader;
import com.mojang.blaze3d.Blaze3D;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.PlayerFaceExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.PlayerSkin;
import org.jspecify.annotations.Nullable;

/** The phone itself: lock screen, home screen and the apps. Everything is drawn by hand and hit-tested against regions recorded while drawing. */
public class PhoneScreen extends Screen {
	enum Page { LOCK, HOME, MESSAGES, THREAD, PICK, CHATPHOTO, GROUPNEW, GAMES, C4, FACETIME, CALL, CONTACTS, CONTACT, CAMERA, CAMSET, PHOTOS, PHOTO, CLOCK, CALC, SETTINGS, FEED, FEEDNEW, FEEDCAP, FINDMY, MARKET }

	enum App {
		MESSAGES("Messages", Page.MESSAGES), FACETIME("FaceTime", Page.FACETIME), CONTACTS("Contacts", Page.CONTACTS), SETTINGS("Settings", Page.SETTINGS),
		CAMERA("Camera", Page.CAMERA), PHOTOS("Photos", Page.PHOTOS), CLOCK("Clock", Page.CLOCK), CALC("Calc", Page.CALC),
		GAMES("Games", Page.GAMES), SOCIAL("Social", Page.FEED), FINDMY("Find My", Page.FINDMY), MARKET("Market", Page.MARKET);

		final String label;
		final Page page;

		App(String label, Page page) {
			this.label = label;
			this.page = page;
		}
	}

	// iOS dark palette
	static int BG = 0xFF000000, CARD = 0xFF1C1C1E, SEP = 0xFF38383A, BLUE = 0xFF0A84FF;
	static final int GREEN = 0xFF30D158, RED = 0xFFFF453A;
	static int GRAY = 0xFF8E8E93, WHITE = 0xFFFFFFFF, BUBBLE_IN = 0xFF2C2C2E;
	static final int ORANGE = 0xFFFF9F0A;
	static final int[] ACCENTS = {0xFF0A84FF, 0xFF30D158, 0xFFBF5AF2, 0xFFFF375F, 0xFFFF9F0A, 0xFF64D2FF};
	static final String[] ACCENT_NAMES = {"Blue", "Green", "Purple", "Pink", "Orange", "Teal"};

	/** Applies light/dark mode and the accent colour to the palette (called every frame before drawing). */
	static void applyTheme() {
		PhoneData d = PhoneData.get();
		BLUE = ACCENTS[Math.floorMod(d.accent, ACCENTS.length)];
		if (d.lightMode) {
			BG = 0xFFF2F2F7;
			CARD = 0xFFFFFFFF;
			SEP = 0xFFC6C6C8;
			WHITE = 0xFF000000;
			GRAY = 0xFF6C6C70;
			BUBBLE_IN = 0xFFE5E5EA;
		} else {
			BG = 0xFF000000;
			CARD = 0xFF1C1C1E;
			SEP = 0xFF38383A;
			WHITE = 0xFFFFFFFF;
			GRAY = 0xFF8E8E93;
			BUBBLE_IN = 0xFF2C2C2E;
		}
	}

	static float textK() {
		return switch (PhoneData.get().textSize) {
			case 0 -> 0.85f;
			case 2 -> 1.15f;
			default -> 1f;
		};
	}

	/** Text with the text-size setting, anchored at its left edge. */
	private void textK(GuiGraphicsExtractor g, String s, float tx, float ty, int c) {
		float k = textK();
		if (k == 1f) {
			g.text(font, s, Math.round(tx), Math.round(ty), c, false);
			return;
		}
		g.pose().pushMatrix();
		g.pose().translate(tx, ty + (1f - k) * 4f);
		g.pose().scale(k, k);
		g.text(font, s, 0, 0, c, false);
		g.pose().popMatrix();
	}
	static final int[][] WALLPAPERS = {{0xFF1B4DB8, 0xFF7A3FC9}, {0xFFFF8A3D, 0xFFB5307A}, {0xFF1E7A4A, 0xFF0B2E3A}, {0xFF0B0B1A, 0xFF2A1F5C}, {0xFFE0607E, 0xFFFFB38A}, {0xFF2A2A30, 0xFF0A0A0C}};

	/** Where the main controls were last drawn (GUI units), so tests can click them with the real mouse. */
	static final Map<String, int[]> RECTS = new HashMap<>();
	private static final long ANIM_MS = 220, CLOSE_MS = 170;
	/** Tests slow the animations down to take mid-transition screenshots. */
	static volatile int animScale = 1;
	private long openedAt = System.currentTimeMillis();
	private long closingAt;

	private static void reg(String id, int rx, int ry, int rw, int rh) {
		RECTS.put(id, new int[]{rx, ry, rw, rh});
	}

	static String pageName() {
		PhoneScreen s = current;
		return s == null ? "" : s.page.name();
	}

	static void testType(String text) {
		PhoneScreen s = current;
		if (s != null) {
			for (char c : text.toCharArray()) {
				s.charTyped(new net.minecraft.client.input.CharacterEvent(c));
			}
		}
	}

	static String testInput() {
		PhoneScreen s = current;
		return s == null || s.input == null ? "" : s.input.getValue();
	}

	private static @Nullable PhoneScreen current;
	private static int shotIn = -1;
	private static int reopenIn = -1;
	private static boolean hudRestore;
	private static long flashAt;
	private static final Map<String, PlayerSkin> SKINS = new HashMap<>();
	private static Page startPage = Page.LOCK;

	private record Hit(int x, int y, int w, int h, Runnable run) {
	}

	private interface RowDraw {
		void draw(GuiGraphicsExtractor g, int x, int y, int w);
	}

	private record Row(int h, RowDraw draw) {
	}

	private final List<Hit> hits = new ArrayList<>();
	private Page page = Page.LOCK;
	private Page back = Page.HOME;
	private String peer = "";
	private int scroll, threadScroll, clipT, clipB, mouseX, mouseY;
	int x, y, bw, bh, sx, sy, sw, sh, top, bot;
	/** True for the instance that is drawn by the HUD in the offhand corner (Held mode). */
	boolean held;
	private int homeSel = -1;
	static final App[] ORDER = {App.CAMERA, App.PHOTOS, App.CLOCK, App.CALC, App.GAMES, App.SOCIAL, App.FINDMY, App.MARKET, App.MESSAGES, App.FACETIME, App.CONTACTS, App.SETTINGS};
	/** iPhone 18 Pro colours: Black, Silver, Glacier, Burgundy (frame and back glass match). */
	static final int[] PHONE_COLORS = {0xFF3B3B40, 0xFFD3D4D8, 0xFF9DB7CB, 0xFF7A2C3E};
	static final String[] PHONE_COLOR_NAMES = {"Black", "Silver", "Glacier", "Burgundy"};
	EditBox input;
	private String notice = "";
	private long noticeUntil;
	private boolean confirmWipe;
	// calculator
	private String calcShown = "0";
	private double calcAcc;
	private char calcOp;
	private boolean calcFresh = true;
	// stopwatch
	private long swStart, swElapsed;
	private boolean swRunning;
	// photos
	private boolean photoSrc;
	private List<Path> photos = new ArrayList<>();
	private final java.util.LinkedHashMap<Path, Ver.Img> thumbs = new java.util.LinkedHashMap<>(16, 0.75f, true);
	private @Nullable Path viewing;
	private int viewIdx;
	private Ver.@Nullable Img viewImg;
	private @Nullable Path viewImgPath;
	private boolean confirmDel;
	// camera
	private long timerEnd;
	private int capture;

	public PhoneScreen() {
		super(Component.literal("Phone"));
		this.page = PhoneData.get().skipLock ? Page.HOME : startPage;
		if (Call.state != Call.State.IDLE) {
			this.page = Page.CALL;
		}
		startPage = Page.LOCK;
	}

	// ============================================================================================ hooks from the rest of the mod
	static void onMessage(String from) {
		PhoneScreen s = current;
		if (s != null && s.page == Page.THREAD && s.peer.equalsIgnoreCase(from)) {
			PhoneData.get().conv(from).unread = 0;
			s.threadScroll = 0;
		}
	}

	static void onCall() {
		if (!PhoneData.get().fullscreen) {
			Held.raise();
		}
		PhoneScreen s = current;
		if (s != null && s.page != Page.CALL) {
			s.go(Page.CALL);
		}
	}

	/** Back camera: the phone closes, a normal frame is captured, then the phone comes back on the Camera app. */
	static void tickShot(Minecraft mc) {
		if (shotIn >= 0 && mc.gui.screen() == null) {
			if (--shotIn < 0) {
				Photos.capture(mc, null, PhoneData.get().cam);
				flashAt = System.currentTimeMillis();
				if (hudRestore) {
					hudRestore = false;
					if (mc.gui.hud.isHidden()) {
						mc.gui.hud.toggle();
					}
				}
				if (PhoneData.get().fullscreen) {
					reopenIn = 5;
				}
				Held.suppress = false;
			}
		}
		if (reopenIn >= 0 && mc.gui.screen() == null) {
			if (--reopenIn < 0) {
				PhoneScreen s = new PhoneScreen();
				s.page = Page.CAMERA;
				mc.gui.setScreen(s);
			}
		}
	}

	// ============================================================================================ lifecycle
	@Override
	protected void init() {
		current = this;
		bh = Math.min(height - 8, 340);
		bw = bh * 9 / 19;
		x = (width - bw) / 2;
		y = (height - bh) / 2;
		sx = x + 3;
		sy = y + 3;
		sw = bw - 6;
		sh = bh - 6;
		top = sy + 28;
		bot = sy + sh - 12;
		input = new EditBox(font, 0, 0, 100, 10, Component.literal("input"));
		input.setBordered(false);
		input.setMaxLength(300);
		input.setVisible(false);
		addRenderableWidget(input);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public void removed() {
		if (current == this) {
			current = null;
		}
		Minecraft mc = Minecraft.getInstance();
		for (Ver.Img t : thumbs.values()) {
			Ver.release(t);
		}
		thumbs.clear();
		if (viewImg != null) {
			Ver.release(viewImg);
			viewImg = null;
			viewImgPath = null;
		}
		PhoneData.save();
	}

	private enum Kind { OPEN, CLOSE, PUSH, POP, UNLOCK }

	private record Trans(Page from, Page to, Kind kind, long at, int ms, int[] icon, int fromScroll, int fromThread) {
	}

	private @Nullable Trans trans;

	private static int depth(Page p) {
		return switch (p) {
			case LOCK -> 0;
			case HOME -> 1;
			case THREAD, CONTACT, CAMSET, PHOTO, CALL -> 3;
			default -> 2;
		};
	}

	private void startTrans(Page from, Page to) {
		if (from == to || closingAt > 0 || System.currentTimeMillis() - openedAt < 60) {
			return;
		}
		int[] icon = null;
		Kind k;
		if (from == Page.LOCK && to == Page.HOME) {
			k = Kind.UNLOCK;
		} else if (from == Page.HOME && iconFor(to) != null) {
			k = Kind.OPEN;
			icon = iconFor(to);
		} else if (to == Page.HOME && iconFor(from) != null) {
			k = Kind.CLOSE;
			icon = iconFor(from);
		} else {
			k = depth(to) >= depth(from) ? Kind.PUSH : Kind.POP;
		}
		trans = new Trans(from, to, k, System.currentTimeMillis(), animScale * (k == Kind.OPEN || k == Kind.CLOSE ? 300 : k == Kind.UNLOCK ? 340 : 250), icon, scroll, threadScroll);
	}

	private static int @Nullable [] iconFor(Page p) {
		for (App a : App.values()) {
			if (a.page == p) {
				return RECTS.get("app:" + a.label);
			}
		}
		return null;
	}

	static boolean transitioning() {
		PhoneScreen s = current;
		return s != null && s.trans != null;
	}

	void go(Page p) {
		notice = "";
		homeSel = -1;
		startTrans(this.page, p);
		this.page = p;
		scroll = 0;
		threadScroll = 0;
		confirmWipe = false;
		confirmDel = false;
		timerEnd = 0;
		if (input != null) {
			input.setValue("");
			input.setFocused(false);
			setFocused(null);
		}
		if (p == Page.PHOTOS) {
			loadPhotoList();
		}
		if (p == Page.CAMERA) {
			capture = 0;
		}
	}

	private void openThread(String name, Page from) {
		this.peer = name;
		this.back = from;
		go(Page.THREAD);
		if (input != null) {
			setFocused(input);
			input.setFocused(true);
		}
		PhoneData.get().conv(name).unread = 0;
	}

	private void openContact(String name) {
		this.peer = name;
		go(Page.CONTACT);
	}

	private void say(String s) {
		notice = s;
		noticeUntil = System.currentTimeMillis() + 3500;
	}

	// ============================================================================================ drawing helpers
	private void hit(int hx, int hy, int hw, int hh, Runnable r) {
		int y0 = Math.max(hy, clipT), y1 = Math.min(hy + hh, clipB);
		if (y1 > y0) {
			hits.add(new Hit(hx, y0, hw, y1 - y0, r));
		}
	}

	private boolean over(int hx, int hy, int hw, int hh) {
		return mouseX >= hx && mouseX < hx + hw && mouseY >= hy && mouseY < hy + hh && mouseY >= clipT && mouseY < clipB;
	}

	private void txt(GuiGraphicsExtractor g, String s, int tx, int ty, int c) {
		textK(g, s, tx, ty, c);
	}

	private void ctxt(GuiGraphicsExtractor g, String s, int cx, int ty, int c) {
		textK(g, s, cx - font.width(s) * textK() / 2f, ty, c);
	}

	private void rtxt(GuiGraphicsExtractor g, String s, int rx, int ty, int c) {
		textK(g, s, rx - font.width(s) * textK(), ty, c);
	}

	private String fit(String s, int w) {
		w = (int) (w / textK());
		if (font.width(s) <= w) {
			return s;
		}
		while (s.length() > 1 && font.width(s + "..") > w) {
			s = s.substring(0, s.length() - 1);
		}
		return s + "..";
	}

	private List<String> wrap(String s, int w) {
		List<String> out = new ArrayList<>();
		StringBuilder line = new StringBuilder();
		for (String word : s.split(" ")) {
			while (font.width(word) > w) {
				int n = 1;
				while (n < word.length() && font.width(word.substring(0, n + 1)) <= w) {
					n++;
				}
				if (line.length() > 0) {
					out.add(line.toString());
					line.setLength(0);
				}
				out.add(word.substring(0, n));
				word = word.substring(n);
			}
			String t = line.length() == 0 ? word : line + " " + word;
			if (font.width(t) > w && line.length() > 0) {
				out.add(line.toString());
				line.setLength(0);
				line.append(word);
			} else {
				line.setLength(0);
				line.append(t);
			}
		}
		out.add(line.toString());
		return out;
	}

	/** A pill button; returns after recording its hit region. */
	private void button(GuiGraphicsExtractor g, int bx, int by, int w, int h, String label, int color, Runnable r) {
		boolean hov = over(bx, by, w, h);
		Ui.rr(g, bx, by, w, h, Math.min(5, h / 2), hov ? Ui.mix(color, WHITE, 0.15f) : color);
		ctxt(g, label, bx + w / 2, by + (h - 8) / 2, WHITE);
		hit(bx, by, w, h, r);
	}

	private void face(GuiGraphicsExtractor g, String name, int fx, int fy, int size) {
		PlayerFaceExtractor.extractRenderState(g, skinOf(name), fx, fy, size);
	}

	private PlayerSkin skinOf(String name) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.getConnection() != null) {
			PlayerInfo i = mc.getConnection().getPlayerInfoIgnoreCase(name);
			if (i != null) {
				SKINS.put(PhoneData.key(name), i.getSkin());
				return i.getSkin();
			}
		}
		PlayerSkin s = SKINS.get(PhoneData.key(name));
		return s != null ? s : DefaultPlayerSkin.getDefaultSkin();
	}

	private String clock(LocalTime t) {
		return PhoneData.get().use24h ? t.format(DateTimeFormatter.ofPattern("HH:mm")) : t.format(DateTimeFormatter.ofPattern("h:mm"));
	}

	private void scaled(GuiGraphicsExtractor g, String s, int cx, int ty, float k, int color) {
		g.pose().pushMatrix();
		g.pose().scale(k, k);
		g.text(font, s, (int) ((cx - font.width(s) * k / 2f) / k), (int) (ty / k), color, false);
		g.pose().popMatrix();
	}

	// ============================================================================================ frame
	private float animK() {
		long now = System.currentTimeMillis();
		if (closingAt > 0) {
			float t = Math.min(1f, (now - closingAt) / (float) CLOSE_MS);
			return 1f - t * t;
		}
		float t = Math.min(1f, (now - openedAt) / (float) ANIM_MS);
		return 1f - (1f - t) * (1f - t) * (1f - t);
	}

	boolean isTyping() {
		return input != null && input.isFocused() && input.isVisible();
	}

	void focusInput() {
		if (input != null && (page == Page.THREAD || page == Page.CONTACTS)) {
			setFocused(input);
			input.setFocused(true);
		}
	}

	void blurInput() {
		if (input != null) {
			input.setFocused(false);
			setFocused(null);
		}
	}

	String pageId() {
		return page.name();
	}

	boolean hasSel() {
		return page == Page.HOME && homeSel >= 0;
	}

	void activateSel() {
		if (homeSel >= 0) {
			App a = ORDER[homeSel];
			homeSel = -1;
			openApp(a);
		}
	}

	/** Arrow keys without the cursor: move the highlight on Home, scroll in apps, left = back. */
	void navigate(int dx, int dy) {
		if (page == Page.LOCK) {
			if (dy < 0) {
				go(Page.HOME);
			}
			return;
		}
		if (page == Page.HOME) {
			if (homeSel < 0) {
				homeSel = 0;
				return;
			}
			int row = homeSel / 4, col = homeSel % 4;
			col = Math.max(0, Math.min(3, col + dx));
			row = Math.max(0, Math.min(1, row + dy));
			homeSel = row * 4 + col;
			return;
		}
		if (dx < 0) {
			keyPressed(Ver.escKey());
		} else if (dy != 0) {
			if (page == Page.THREAD) {
				threadScroll = Math.max(0, threadScroll - dy * 14);
			} else {
				scroll = Math.max(0, scroll + dy * 14);
			}
		}
	}

	void drawHeld(GuiGraphicsExtractor g, int mx, int my, float a) {
		drawPhone(g, mx, my, a);
		if (input != null && input.isVisible()) {
			input.extractWidgetRenderState(g);
		}
	}

	int frameColor() {
		return PHONE_COLORS[Math.floorMod(PhoneData.get().phoneColor, PHONE_COLORS.length)];
	}

	/** The back of the phone (shown while it is being raised): one-piece finish, wide camera plateau with three lenses. */
	void drawBack(GuiGraphicsExtractor g) {
		int c = frameColor();
		int dark = Ui.mix(c, 0xFF000000, 0.3f), lite = Ui.mix(c, 0xFFFFFFFF, 0.14f);
		Ui.rrb(g, x - 1, y - 1, bw + 2, bh + 2, 16, c, dark);
		g.fillGradient(x + 4, y + bh / 3, x + bw - 4, y + bh - 14, Ui.mix(c, 0xFFFFFFFF, 0.05f), Ui.mix(c, 0xFF000000, 0.08f));
		int px = x + 7, py = y + 7, pw = bw - 14, ph = bh * 17 / 100;
		Ui.rrb(g, px, py, pw, ph, 10, lite, dark);
		lens(g, px + 19, py + ph * 28 / 100, 10);
		lens(g, px + 19, py + ph * 72 / 100, 10);
		lens(g, px + 46, py + ph / 2, 10);
		Ui.rr(g, px + pw - 26, py + ph * 24 / 100 - 4, 8, 8, 4, 0xFFFFF3C4);
		Ui.rr(g, px + pw - 26, py + ph * 70 / 100 - 4, 8, 8, 4, 0xFF15151A);
		Ui.rr(g, px + pw - 44, py + ph / 2 - 2, 4, 4, 2, 0xFF2A2A30);
	}

	private void lens(GuiGraphicsExtractor g, int cx, int cy, int r) {
		Ui.rr(g, cx - r - 2, cy - r - 2, 2 * r + 4, 2 * r + 4, r + 2, 0xFF55555C);
		Ui.rr(g, cx - r, cy - r, 2 * r, 2 * r, r, 0xFF0A0A0F);
		Ui.rr(g, cx - r / 2, cy - r / 2, r, r, r / 2, 0xFF1C2338);
		Ui.rr(g, cx - r / 2 + 1, cy - r / 2 + 1, 3, 3, 1, 0xCCFFFFFF);
	}

	@Override
	public void onClose() {
		if (held) {
			Held.leaveFocus();
			return;
		}
		if (closingAt == 0) {
			closingAt = System.currentTimeMillis();
		}
	}

	@Override
	public void tick() {
		super.tick();
		if (closingAt > 0 && System.currentTimeMillis() - closingAt >= CLOSE_MS) {
			Minecraft.getInstance().gui.setScreen(null);
		}
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor g) { int mx = g.mouseX(); int my = g.mouseY(); float a = g.partialTicks();
		float k = animK();
		boolean anim = k < 0.999f;
		if (page != Page.CAMERA && !(trans != null && (trans.from() == Page.CAMERA || trans.to() == Page.CAMERA))) {
			g.fill(0, 0, width, height, ((int) (0x88 * Math.max(0f, k)) << 24));
		}
		if (anim) {
			float sc = 0.86f + 0.14f * k;
			g.pose().pushMatrix();
			g.pose().translate(width / 2f, height / 2f + (1f - k) * 36f);
			g.pose().scale(sc, sc);
			g.pose().translate(-width / 2f, -height / 2f);
		}
		drawPhone(g, mx, my, a);
		if (anim) {
			g.pose().popMatrix();
		}
		Banner.draw(g, font, width);
	}

	private void drawPhone(GuiGraphicsExtractor g, int mx, int my, float a) {
		applyTheme();
		mouseX = mx;
		mouseY = my;
		hits.clear();
		clipT = 0;
		clipB = height;
		Page target = page;
		Trans tr = trans;
		float prog = 1f;
		if (tr != null) {
			prog = Math.min(1f, (System.currentTimeMillis() - tr.at()) / (float) tr.ms());
			if (prog >= 1f) {
				trans = null;
				tr = null;
			}
		}
		if (tr != null && (tr.from() == Page.CAMERA || tr.to() == Page.CAMERA) || target != Page.CAMERA) {
			Ui.rrb(g, x - 1, y - 1, bw + 2, bh + 2, 16, 0xFF000000, frameColor());
		}
		input.setVisible(false);
		if (tr == null) {
			drawScreen(g, target);
		} else {
			drawTrans(g, tr, 1f - (1f - prog) * (1f - prog) * (1f - prog));
			input.setVisible(false);
		}
		page = target;
		clipT = 0;
		clipB = height;
		drawStatus(g);
		if (page != Page.LOCK) {
			// home indicator: tap or drag up to go home
			int bx = sx + sw / 2 - 24;
			Ui.rr(g, bx, sy + sh - 6, 48, 3, 1, lightPage() ? 0xCC000000 : barDrag ? WHITE : 0xCCFFFFFF);
			reg("home", bx - 8, sy + sh - 11, 64, 11);
		}
		if (!notice.isEmpty() && System.currentTimeMillis() < noticeUntil) {
			int w = Math.min(sw - 10, font.width(notice) + 14);
			Ui.rr(g, sx + (sw - w) / 2, sy + sh - 40, w, 16, 6, 0xEE3A3A3C);
			ctxt(g, fit(notice, w - 8), sx + sw / 2, sy + sh - 36, WHITE);
		}
	}

	private void drawTrans(GuiGraphicsExtractor g, Trans t, float e) {
		int pcx = sx + sw / 2, pcy = sy + sh / 2;
		switch (t.kind()) {
			case OPEN, CLOSE -> {
				float k = t.kind() == Kind.OPEN ? e : 1f - e;
				Page app = t.kind() == Kind.OPEN ? t.to() : t.from();
				drawScreen(g, Page.HOME);
				Ui.rr(g, sx, sy, sw, sh, 7, (int) (0x77 * k) << 24);
				float ax = t.icon()[0] + t.icon()[2] / 2f + (pcx - t.icon()[0] - t.icon()[2] / 2f) * k;
				float ay = t.icon()[1] + t.icon()[3] / 2f + (pcy - t.icon()[1] - t.icon()[3] / 2f) * k;
				float sc = 0.13f + 0.87f * k;
				g.pose().pushMatrix();
				g.pose().translate(ax, ay);
				g.pose().scale(sc, sc);
				g.pose().translate(-pcx, -pcy);
				int s0 = scroll;
				if (t.kind() == Kind.CLOSE) {
					scroll = t.fromScroll();
				}
				drawScreen(g, app);
				scroll = s0;
				g.pose().popMatrix();
			}
			case PUSH, POP -> {
				float k = t.kind() == Kind.PUSH ? e : 1f - e;
				g.enableScissor(sx, sy, sx + sw, sy + sh);
				int s0 = scroll, t0 = threadScroll;
				Page under = t.kind() == Kind.PUSH ? t.from() : t.to();
				Page over = t.kind() == Kind.PUSH ? t.to() : t.from();
				g.pose().pushMatrix();
				g.pose().translate(-sw * 0.28f * k, 0);
				if (under == t.from()) {
					scroll = t.fromScroll();
					threadScroll = t.fromThread();
				}
				drawScreen(g, under);
				scroll = s0;
				threadScroll = t0;
				g.pose().popMatrix();
				g.fill(sx, sy, sx + sw, sy + sh, (int) (0x55 * (1f - k)) << 24);
				g.pose().pushMatrix();
				g.pose().translate(sw * (1f - k), 0);
				g.fill(sx - 3, sy, sx, sy + sh, 0x55000000);
				if (over == t.from()) {
					scroll = t.fromScroll();
					threadScroll = t.fromThread();
				}
				drawScreen(g, over);
				scroll = s0;
				threadScroll = t0;
				g.pose().popMatrix();
				g.disableScissor();
			}
			case UNLOCK -> {
				drawScreen(g, Page.HOME);
				g.enableScissor(sx, sy, sx + sw, sy + sh);
				g.pose().pushMatrix();
				g.pose().translate(0, -sh * e);
				drawScreen(g, Page.LOCK);
				g.pose().popMatrix();
				g.disableScissor();
			}
		}
	}

	private void drawScreen(GuiGraphicsExtractor g, Page p) {
		page = p;
		boolean cam = p == Page.CAMERA;
		// body
		if (cam) {
			int camTop = sy + 34, camBot = sy + sh - 56;
			int c0 = 0xFF050507;
			Ui.rr(g, x, y, bw, 24, 8, c0);
			g.fill(x, y + 12, x + bw, camTop, c0);
			g.fill(x, camTop, sx, camBot, c0);
			g.fill(sx + sw, camTop, x + bw, camBot, c0);
			g.fill(x, camBot, x + bw, y + bh - 12, c0);
			Ui.rr(g, x, y + bh - 24, bw, 24, 8, c0);
		} else {
			drawScreenBg(g);
		}
		switch (page) {
			case LOCK -> drawLock(g);
			case HOME -> drawHome(g);
			case MESSAGES -> drawMessages(g);
			case THREAD -> drawThread(g);
			case PICK -> drawPicker(g);
			case CHATPHOTO -> drawChatPhoto(g);
			case GROUPNEW -> drawGroupNew(g);
			case GAMES -> drawGames(g);
			case C4 -> drawC4(g);
			case FACETIME -> drawFaceTime(g);
			case CALL -> drawCall(g);
			case CONTACTS -> drawContacts(g);
			case CONTACT -> drawContact(g);
			case CAMERA -> drawCamera(g);
			case CAMSET -> drawCamSet(g);
			case PHOTOS -> drawPhotos(g);
			case PHOTO -> drawPhoto(g);
			case CLOCK -> drawClock(g);
			case CALC -> drawCalc(g);
			case SETTINGS -> drawSettings(g);
			case FEED -> drawFeed(g);
			case FEEDNEW -> drawFeedNew(g);
			case FEEDCAP -> drawFeedCap(g);
			case FINDMY -> drawFindMy(g);
			case MARKET -> drawMarket(g);
		}
		clipT = 0;
		clipB = height;
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g) { int mx = g.mouseX(); int my = g.mouseY(); float a = g.partialTicks();
		super.extractRenderState(g);
	}

	private void drawScreenBg(GuiGraphicsExtractor g) {
		if (page == Page.LOCK || page == Page.HOME) {
			Ver.Img wp = wallPhotoImg();
			if (wp != null && wp.id() != null) {
				Ui.rr(g, sx, sy, sw, sh, 13, 0xFF000000);
				float kk = Math.max(sw / (float) wp.w(), sh / (float) wp.h());
				int dw = Math.max(1, Math.round(wp.w() * kk)), dh = Math.max(1, Math.round(wp.h() * kk));
				g.enableScissor(sx + 1, sy + 1, sx + sw - 1, sy + sh - 1);
				Ver.draw(g, wp, sx + (sw - dw) / 2, sy + (sh - dh) / 2, dw, dh);
				g.disableScissor();
				return;
			}
			int[] w = WALLPAPERS[Math.floorMod(PhoneData.get().wallpaper, WALLPAPERS.length)];
			Ui.rr(g, sx, sy, sw, sh, 13, w[1]);
			Ui.rr(g, sx, sy, sw, 26, 13, w[0]);
			g.fillGradient(sx, sy + 13, sx + sw, sy + sh - 13, w[0], w[1]);
		} else if (lightPage()) {
			Ui.rr(g, sx, sy, sw, sh, 13, 0xFFFFFFFF);
		} else {
			Ui.rr(g, sx, sy, sw, sh, 13, BG);
		}
	}



	private boolean wallShotSrc;

	private void cycleWallPhoto(boolean screens, int dir) {
		wallShotSrc = screens;
		java.util.List<java.nio.file.Path> l = Photos.list(screens);
		PhoneData pd = PhoneData.get();
		if (l.isEmpty()) {
			say(screens ? "No screenshots yet" : "No phone photos yet");
			return;
		}
		int idx = -1;
		for (int i = 0; i < l.size(); i++) {
			if (l.get(i).getFileName().toString().equals(pd.wallPhoto)) {
				idx = i;
			}
		}
		idx = idx < 0 ? (dir > 0 ? 0 : l.size() - 1) : Math.floorMod(idx + dir, l.size());
		pd.wallPhoto = l.get(idx).getFileName().toString();
		pd.touch();
	}

	private String wallImgKey = "";
	private Ver.Img wallImg;

	/** The chosen wallpaper photo, loaded once. */
	private Ver.Img wallPhotoImg() {
		String name = PhoneData.get().wallPhoto;
		if (name == null || name.isEmpty()) {
			return null;
		}
		if (!name.equals(wallImgKey)) {
			if (wallImg != null) {
				Ver.release(wallImg);
			}
			wallImgKey = name;
			java.nio.file.Path f = Photos.dir().resolve(name);
			wallImg = java.nio.file.Files.exists(f) ? Photos.load(f, 512) : null;
			if (wallImg == null) {
				f = Photos.shots().resolve(name);
				wallImg = java.nio.file.Files.exists(f) ? Photos.load(f, 512) : null;
			}
		}
		return wallImg;
	}

	private boolean lightPage() {
		return (PhoneData.get().lightMode || PhoneData.get().msgLight) && (page == Page.MESSAGES || page == Page.THREAD || page == Page.PICK || page == Page.GROUPNEW);
	}

	private void drawStatus(GuiGraphicsExtractor g) {
		boolean dark = lightPage() || (PhoneData.get().lightMode && page != Page.LOCK && page != Page.HOME);
		int fg = dark ? 0xFF000000 : WHITE;
		// dynamic island
		Ui.rr(g, sx + sw / 2 - 13, sy + 4, 26, 8, 4, 0xFF000000);
		txt(g, clock(LocalTime.now()), sx + 9, sy + 4, fg);
		int bx = sx + sw - 9;
		// battery
		Ui.rrb(g, bx - 15, sy + 4, 15, 8, 2, dark ? 0xFFFFFFFF : 0xFF000000, dark ? 0xAA000000 : 0xAAFFFFFF);
		Ui.rr(g, bx - 13, sy + 6, 11, 4, 1, fg);
		// signal bars
		for (int i = 0; i < 4; i++) {
			g.fill(bx - 34 + i * 3, sy + 11 - (i + 1) * 2, bx - 32 + i * 3, sy + 12, PhoneNet.connected() ? fg : dark ? 0x66000000 : 0x66FFFFFF);
		}
	}

	private void header(GuiGraphicsExtractor g, String title, @Nullable Page backTo, @Nullable String backLabel) {
		clipT = 0;
		clipB = height;
		ctxt(g, fit(title, sw - 64), sx + sw / 2, sy + 15, WHITE);
		if (backTo != null) {
			boolean hov = over(sx + 4, sy + 12, 46, 14);
			txt(g, "< " + (backLabel == null ? "Back" : fit(backLabel, 34)), sx + 7, sy + 15, hov ? 0xFF7DB9FF : BLUE);
			hit(sx + 4, sy + 12, 46, 14, () -> back(backTo));
		}
	}

	private void back(Page p) {
		go(p);
	}

	private void homeButton() {
		go(Page.HOME);
	}

	// ============================================================================================ generic scroll list
	private int listHeight(List<Row> rows) {
		int h = 0;
		for (Row r : rows) {
			h += r.h();
		}
		return h;
	}

	private void list(GuiGraphicsExtractor g, int t, int b, List<Row> rows) {
		int total = listHeight(rows);
		int max = Math.max(0, total - (b - t));
		scroll = Math.max(0, Math.min(scroll, max));
		g.enableScissor(sx, t, sx + sw, b);
		clipT = t;
		clipB = b;
		int cy = t - scroll;
		for (Row r : rows) {
			if (cy + r.h() > t && cy < b) {
				r.draw().draw(g, sx + 6, cy, sw - 12);
			}
			cy += r.h();
		}
		g.disableScissor();
		clipT = 0;
		clipB = height;
		if (max > 0) {
			int th = Math.max(12, (b - t) * (b - t) / total);
			int ty = t + (int) ((long) (b - t - th) * scroll / max);
			g.fill(sx + sw - 3, ty, sx + sw - 2, ty + th, 0x66FFFFFF);
		}
	}

	private Row section(String title) {
		return new Row(14, (g, rx, ry, rw) -> txt(g, title, rx + 4, ry + 5, GRAY));
	}

	private Row note(String text) {
		List<String> lines = wrap(text, sw - 28);
		return new Row(lines.size() * 10 + 8, (g, rx, ry, rw) -> {
			for (int i = 0; i < lines.size(); i++) {
				txt(g, lines.get(i), rx + 4, ry + 4 + i * 10, GRAY);
			}
		});
	}

	private Row person(String name, String sub, int subColor, @Nullable Runnable onClick, @Nullable String b1, int c1, @Nullable Runnable r1, @Nullable String b2, int c2, @Nullable Runnable r2) {
		return new Row(28, (g, rx, ry, rw) -> {
			Ui.rr(g, rx, ry + 1, rw, 26, 5, over(rx, ry + 1, rw, 26) && onClick != null ? 0xFF2C2C2E : CARD);
			face(g, name, rx + 4, ry + 5, 18);
			int right = rx + rw - 4;
			int bw2 = 0;
			if (b2 != null) {
				bw2 = font.width(b2) + 10;
				button(g, right - bw2, ry + 6, bw2, 16, b2, c2, r2);
				right -= bw2 + 3;
			}
			if (b1 != null) {
				int w1 = font.width(b1) + 10;
				button(g, right - w1, ry + 6, w1, 16, b1, c1, r1);
				right -= w1 + 3;
			}
			int textW = right - (rx + 28);
			txt(g, fit(name, textW), rx + 28, ry + 6, WHITE);
			if (!sub.isEmpty()) {
				txt(g, fit(sub, textW), rx + 28, ry + 16, subColor);
			}
			if (onClick != null) {
				hit(rx, ry + 1, Math.max(10, right - rx), 26, onClick);
			}
		});
	}

	private Row switchRow(String label, boolean on, Runnable toggle) {
		return new Row(22, (g, rx, ry, rw) -> {
			Ui.rr(g, rx, ry + 1, rw, 20, 5, CARD);
			txt(g, fit(label, rw - 40), rx + 6, ry + 7, WHITE);
			int tx = rx + rw - 28;
			Ui.rr(g, tx, ry + 5, 22, 12, 6, on ? GREEN : 0xFF39393D);
			Ui.rr(g, on ? tx + 11 : tx + 1, ry + 6, 10, 10, 5, WHITE);
			hit(rx, ry + 1, rw, 20, toggle);
		});
	}

	private Row actionRow(String label, int color, Runnable r) {
		return new Row(24, (g, rx, ry, rw) -> button(g, rx, ry + 2, rw, 20, label, color, r));
	}

	private Row choiceRow(String label, String[] opts, int sel, java.util.function.IntConsumer set) {
		return new Row(34, (g, rx, ry, rw) -> {
			Ui.rr(g, rx, ry + 1, rw, 32, 5, CARD);
			txt(g, fit(label, rw - 12), rx + 6, ry + 5, WHITE);
			int n = opts.length;
			int bw0 = (rw - 12 - (n - 1) * 3) / n;
			for (int i = 0; i < n; i++) {
				int idx = i;
				button(g, rx + 6 + i * (bw0 + 3), ry + 16, bw0, 14, opts[i], i == sel ? BLUE : 0xFF2C2C2E, () -> {
					set.accept(idx);
					PhoneData.get().touch();
				});
			}
		});
	}


	private interface SliderSet {
		void set(float v);
	}

	private SliderSet sliderDrag;
	private int sliderX, sliderW;
	private float sliderMin, sliderMax;

	private void sliderTo(double mx) {
		if (sliderDrag == null) {
			return;
		}
		double t = Math.max(0, Math.min(1, (mx - sliderX) / sliderW));
		sliderDrag.set((float) (sliderMin + t * (sliderMax - sliderMin)));
		PhoneData.get().touch();
		SelfieCam.applySettings();
	}

	/** A slider row: label and value on top, a draggable track below. */
	private Row sliderRow(String label, float value, float min, float max, String shown, SliderSet set) {
		return new Row(34, (g, rx, ry, rw) -> {
			Ui.rr(g, rx, ry + 1, rw, 32, 5, CARD);
			txt(g, fit(label, rw - 50), rx + 6, ry + 5, WHITE);
			rtxt(g, shown, rx + rw - 6, ry + 5, GRAY);
			int tx = rx + 8, tw = rw - 16, ty = ry + 23;
			Ui.rr(g, tx, ty - 2, tw, 4, 2, SEP);
			float t = Math.max(0f, Math.min(1f, (value - min) / (max - min)));
			int kx = tx + Math.round(t * tw);
			Ui.rr(g, tx, ty - 2, Math.max(2, kx - tx), 4, 2, BLUE);
			Ui.rr(g, kx - 5, ty - 5, 10, 10, 5, 0xFFFFFFFF);
			hit(tx - 4, ty - 8, tw + 8, 16, () -> {
				sliderDrag = set;
				sliderX = tx;
				sliderW = tw;
				sliderMin = min;
				sliderMax = max;
				sliderTo(mouseX);
			});
		});
	}

	private static String f2(float v) {
		return String.format(Locale.ROOT, "%.2f", v);
	}

	private Row stepRow(String label, String value, Runnable minus, Runnable plus) {
		return new Row(34, (g, rx, ry, rw) -> {
			Ui.rr(g, rx, ry + 1, rw, 32, 5, CARD);
			txt(g, fit(label, rw - 12), rx + 6, ry + 5, WHITE);
			button(g, rx + 6, ry + 16, 18, 14, "-", 0xFF48484A, () -> {
				minus.run();
				PhoneData.get().touch();
			});
			ctxt(g, value, rx + rw / 2, ry + 19, 0xFFDDDDDD);
			button(g, rx + rw - 24, ry + 16, 18, 14, "+", 0xFF48484A, () -> {
				plus.run();
				PhoneData.get().touch();
			});
		});
	}

	// ============================================================================================ icons
	private void icon(GuiGraphicsExtractor g, App app, int ix, int iy, int s) {
		int r = Math.max(3, s / 4);
		switch (app) {
			case MESSAGES -> {
				Ui.rr(g, ix, iy, s, s, r, GREEN);
				Ui.rr(g, ix + s * 18 / 100, iy + s * 24 / 100, s * 64 / 100, s * 44 / 100, s / 6, WHITE);
				g.fill(ix + s * 26 / 100, iy + s * 62 / 100, ix + s * 38 / 100, iy + s * 76 / 100, WHITE);
			}
			case FACETIME -> {
				Ui.rr(g, ix, iy, s, s, r, GREEN);
				Ui.rr(g, ix + s * 15 / 100, iy + s * 32 / 100, s * 48 / 100, s * 36 / 100, 3, WHITE);
				g.fill(ix + s * 66 / 100, iy + s * 40 / 100, ix + s * 84 / 100, iy + s * 60 / 100, WHITE);
			}
			case CONTACTS -> {
				Ui.rr(g, ix, iy, s, s, r, 0xFFC7C7CC);
				Ui.rr(g, ix + s * 34 / 100, iy + s * 18 / 100, s * 32 / 100, s * 32 / 100, s / 6, WHITE);
				Ui.rr(g, ix + s * 20 / 100, iy + s * 54 / 100, s * 60 / 100, s * 30 / 100, s / 8, WHITE);
			}
			case SETTINGS -> {
				Ui.rr(g, ix, iy, s, s, r, GRAY);
				Ui.rr(g, ix + s * 22 / 100, iy + s * 22 / 100, s * 56 / 100, s * 56 / 100, s * 28 / 100, 0xFFD1D1D6);
				g.fill(ix + s * 44 / 100, iy + s * 12 / 100, ix + s * 56 / 100, iy + s * 88 / 100, 0xFFD1D1D6);
				g.fill(ix + s * 12 / 100, iy + s * 44 / 100, ix + s * 88 / 100, iy + s * 56 / 100, 0xFFD1D1D6);
				Ui.rr(g, ix + s * 38 / 100, iy + s * 38 / 100, s * 24 / 100, s * 24 / 100, s * 12 / 100, GRAY);
			}
			case GAMES -> {
				Ui.rr(g, ix, iy, s, s, r, 0xFF1C4FD8);
				for (int k = 0; k < 3; k++) {
					Ui.rr(g, ix + s * (18 + k * 24) / 100, iy + s * 30 / 100, s * 16 / 100, s * 16 / 100, s * 8 / 100, k == 1 ? 0xFFFFD60A : 0xFFFF3B30);
					Ui.rr(g, ix + s * (18 + k * 24) / 100, iy + s * 54 / 100, s * 16 / 100, s * 16 / 100, s * 8 / 100, k == 0 ? 0xFFFFD60A : 0xFFFF3B30);
				}
			}
			case CAMERA -> {
				Ui.rr(g, ix, iy, s, s, r, 0xFF6E6E73);
				Ui.rr(g, ix + s * 32 / 100, iy + s * 22 / 100, s * 36 / 100, s * 12 / 100, 2, 0xFF1C1C1E);
				Ui.rr(g, ix + s * 14 / 100, iy + s * 30 / 100, s * 72 / 100, s * 48 / 100, 4, 0xFF1C1C1E);
				Ui.rr(g, ix + s * 36 / 100, iy + s * 38 / 100, s * 28 / 100, s * 28 / 100, s * 14 / 100, 0xFFD1D1D6);
				Ui.rr(g, ix + s * 43 / 100, iy + s * 45 / 100, s * 14 / 100, s * 14 / 100, s * 7 / 100, 0xFF1C1C1E);
			}
			case PHOTOS -> {
				Ui.rr(g, ix, iy, s, s, r, WHITE);
				int p = s * 30 / 100;
				Ui.rr(g, ix + s * 20 / 100, iy + s * 20 / 100, p, p, p / 2, 0xFFFF9F0A);
				Ui.rr(g, ix + s * 50 / 100, iy + s * 20 / 100, p, p, p / 2, 0xFFFF375F);
				Ui.rr(g, ix + s * 20 / 100, iy + s * 50 / 100, p, p, p / 2, 0xFF30D158);
				Ui.rr(g, ix + s * 50 / 100, iy + s * 50 / 100, p, p, p / 2, 0xFF0A84FF);
			}
			case CLOCK -> {
				Ui.rr(g, ix, iy, s, s, r, 0xFF000000);
				Ui.rr(g, ix + s * 12 / 100, iy + s * 12 / 100, s * 76 / 100, s * 76 / 100, s * 38 / 100, WHITE);
				g.fill(ix + s * 48 / 100, iy + s * 26 / 100, ix + s * 53 / 100, iy + s * 52 / 100, 0xFF000000);
				g.fill(ix + s * 48 / 100, iy + s * 48 / 100, ix + s * 68 / 100, iy + s * 53 / 100, 0xFFFF453A);
			}
			case SOCIAL -> {
				Ui.rr(g, ix, iy, s, s, r, 0xFFFF2D55);
				Ui.rr(g, ix + s * 22 / 100, iy + s * 22 / 100, s * 56 / 100, s * 56 / 100, s * 14 / 100, WHITE);
				Ui.rr(g, ix + s * 36 / 100, iy + s * 36 / 100, s * 28 / 100, s * 28 / 100, s * 14 / 100, 0xFFFF2D55);
				Ui.rr(g, ix + s * 64 / 100, iy + s * 28 / 100, s * 8 / 100, s * 8 / 100, s * 4 / 100, 0xFFFF2D55);
			}
			case MARKET -> {
				Ui.rr(g, ix, iy, s, s, r, 0xFFFF9500);
				Ui.rr(g, ix + s * 20 / 100, iy + s * 36 / 100, s * 60 / 100, s * 46 / 100, 3, 0xFFFFFFFF);
				Ui.rr(g, ix + s * 32 / 100, iy + s * 20 / 100, s * 36 / 100, s * 20 / 100, 4, 0xFFFFFFFF);
				Ui.rr(g, ix + s * 38 / 100, iy + s * 26 / 100, s * 24 / 100, s * 14 / 100, 2, 0xFFFF9500);
			}
			case FINDMY -> {
				Ui.rr(g, ix, iy, s, s, r, 0xFF30D158);
				Ui.rr(g, ix + s * 24 / 100, iy + s * 16 / 100, s * 52 / 100, s * 52 / 100, s * 26 / 100, WHITE);
				Ui.rr(g, ix + s * 40 / 100, iy + s * 32 / 100, s * 20 / 100, s * 20 / 100, s * 10 / 100, 0xFF30D158);
				g.fill(ix + s * 46 / 100, iy + s * 62 / 100, ix + s * 54 / 100, iy + s * 84 / 100, WHITE);
			}
			case CALC -> {
				Ui.rr(g, ix, iy, s, s, r, 0xFF1C1C1E);
				int c = s * 26 / 100;
				Ui.rr(g, ix + s * 16 / 100, iy + s * 16 / 100, c, c, 2, 0xFF636366);
				Ui.rr(g, ix + s * 58 / 100, iy + s * 16 / 100, c, c, 2, ORANGE);
				Ui.rr(g, ix + s * 16 / 100, iy + s * 58 / 100, c, c, 2, 0xFF636366);
				Ui.rr(g, ix + s * 58 / 100, iy + s * 58 / 100, c, c, 2, ORANGE);
			}
		}
	}

	private void badge(GuiGraphicsExtractor g, int n, int bx, int by) {
		if (n <= 0) {
			return;
		}
		String t = n > 99 ? "99+" : String.valueOf(n);
		int w = Math.max(10, font.width(t) + 6);
		Ui.rr(g, bx - w / 2, by, w, 10, 5, RED);
		ctxt(g, t, bx, by + 1, WHITE);
	}

	// ============================================================================================ lock + home
	private void drawLock(GuiGraphicsExtractor g) {
		hit(sx, sy, sw, sh, () -> go(Page.HOME));
		LocalDateTime now = LocalDateTime.now();
		LocalDate d = now.toLocalDate();
		ctxt(g, d.getDayOfWeek().getDisplayName(TextStyle.FULL, Locale.ENGLISH) + ", " + d.getMonth().getDisplayName(TextStyle.FULL, Locale.ENGLISH) + " " + d.getDayOfMonth(), sx + sw / 2, sy + 38, 0xFFEEEEEE);
		scaled(g, clock(now.toLocalTime()), sx + sw / 2, sy + 50, 3.5f, 0xFFFFFFFF);
		int cy = sy + 100;
		PhoneData pd = PhoneData.get();
		int shown = 0;
		if (Call.state == Call.State.RINGING && Call.peer != null) {
			String who = Call.peer;
			Ui.rr(g, sx + 6, cy, sw - 12, 26, 6, 0xCC1C1C1E);
			face(g, who, sx + 10, cy + 4, 18);
			txt(g, "FaceTime", sx + 32, cy + 4, GRAY);
			txt(g, fit(who + " is calling", sw - 50), sx + 32, cy + 14, 0xFFFFFFFF);
			hit(sx + 6, cy, sw - 12, 26, () -> go(Page.CALL));
			cy += 30;
			shown++;
		}
		for (Map.Entry<String, PhoneData.Conv> e : pd.convs.entrySet()) {
			PhoneData.Conv c = e.getValue();
			if (c.unread > 0 && !c.msgs.isEmpty() && shown < 3) {
				String who = pd.friendName(e.getKey());
				String last = c.msgs.get(c.msgs.size() - 1).t;
				Ui.rr(g, sx + 6, cy, sw - 12, 26, 6, 0xCC1C1C1E);
				face(g, who, sx + 10, cy + 4, 18);
				txt(g, fit(who, sw - 50), sx + 32, cy + 4, 0xFFFFFFFF);
				txt(g, fit(last, sw - 50), sx + 32, cy + 14, GRAY);
				hit(sx + 6, cy, sw - 12, 26, () -> {
					go(Page.HOME);
					openThread(who, Page.MESSAGES);
				});
				cy += 30;
				shown++;
			}
		}
		ctxt(g, "Click to unlock", sx + sw / 2, sy + sh - 24, 0xAAFFFFFF);
		Ui.rr(g, sx + sw - 34, sy + sh - 44, 24, 24, 12, 0x55FFFFFF);
		Ui.rr(g, sx + sw - 29, sy + sh - 36, 14, 9, 2, 0xFFFFFFFF);
		Ui.rr(g, sx + sw - 25, sy + sh - 33, 6, 6, 3, 0xFF3A3A3C);
		reg("lockcam", sx + sw - 34, sy + sh - 44, 24, 24);
		hit(sx + sw - 34, sy + sh - 44, 24, 24, () -> go(Page.CAMERA));
		Ui.rr(g, sx + sw / 2 - 24, sy + sh - 8, 48, 3, 1, 0xCCFFFFFF);
	}

	private void drawHome(GuiGraphicsExtractor g) {
		PhoneData pd = PhoneData.get();
		// widget
		int wy = sy + 22;
		Ui.rr(g, sx + 6, wy, sw - 12, 44, 8, 0x55000000);
		LocalDateTime now = LocalDateTime.now();
		txt(g, now.toLocalDate().getDayOfWeek().getDisplayName(TextStyle.FULL, Locale.ENGLISH).toUpperCase(Locale.ROOT), sx + 12, wy + 6, 0xFFFF6B6B);
		scaled(g, clock(now.toLocalTime()), sx + 40, wy + 16, 2.2f, 0xFFFFFFFF);
		int friendsOnline = 0;
		for (String n : pd.friends.values()) {
			if (PhoneNet.online(n)) {
				friendsOnline++;
			}
		}
		rtxt(g, friendsOnline + " friend" + (friendsOnline == 1 ? "" : "s") + " here", sx + sw - 12, wy + 6, 0xFFEEEEEE);
		rtxt(g, pd.friends.size() + " in contacts", sx + sw - 12, wy + 18, 0xAAEEEEEE);
		if (!PhoneNet.connected()) {
			rtxt(g, "no server", sx + sw - 12, wy + 30, 0xFFFFD24A);
		}
		// grid
		int is = 28;
		int gap = (sw - 4 * is) / 5;
		App[] grid = {App.CAMERA, App.PHOTOS, App.CLOCK, App.CALC};
		for (int i = 0; i < grid.length; i++) {
			int ix = sx + gap + i * (is + gap);
			int iy = wy + 56;
			drawApp(g, grid[i], ix, iy, is, true);
		}
		App[] row2 = {App.GAMES, App.SOCIAL, App.FINDMY, App.MARKET};
		for (int i = 0; i < row2.length; i++) {
			drawApp(g, row2[i], sx + gap + i * (is + gap), wy + 56 + is + 20, is, true);
		}
		// dock
		int dy = sy + sh - 48;
		Ui.rr(g, sx + 4, dy, sw - 8, 34, 13, 0x4DFFFFFF);
		Ui.rr(g, sx + 5, dy + 1, sw - 10, 32, 12, 0x33FFFFFF);
		g.fill(sx + 16, dy, sx + sw - 16, dy + 1, 0x99FFFFFF);
		App[] dock = {App.MESSAGES, App.FACETIME, App.CONTACTS, App.SETTINGS};
		for (int i = 0; i < dock.length; i++) {
			drawApp(g, dock[i], sx + gap + i * (is + gap), dy + 3, is, false);
		}
	}

	private void drawApp(GuiGraphicsExtractor g, App app, int ix, int iy, int is, boolean label) {
		boolean hov = over(ix, iy, is, is);
		reg("app:" + app.label, ix, iy, is, is);
		icon(g, app, ix, iy, is);
		// glass sheen
		g.fillGradient(ix + 3, iy + 1, ix + is - 3, iy + is * 45 / 100, 0x50FFFFFF, 0x00FFFFFF);
		g.fill(ix + 4, iy, ix + is - 4, iy + 1, 0x66FFFFFF);
		g.fillGradient(ix + 3, iy + is - is / 5, ix + is - 3, iy + is - 1, 0x00000000, 0x26000000);
		if (homeSel >= 0 && ORDER[homeSel] == app) {
			Ui.rr(g, ix - 2, iy - 2, is + 4, is + 4, is / 4 + 2, 0x88FFFFFF);
			icon(g, app, ix, iy, is);
		}
		if (hov) {
			Ui.rr(g, ix, iy, is, is, 7, 0x33FFFFFF);
		}
		if (label) {
			scaled(g, app.label, ix + is / 2, iy + is + 3, 0.75f, 0xFFFFFFFF);
		}
		if (app == App.MESSAGES) {
			badge(g, PhoneData.get().totalUnread(), ix + is - 2, iy - 3);
		}
		if (app == App.FACETIME && Call.state == Call.State.RINGING) {
			badge(g, 1, ix + is - 2, iy - 3);
		}
		if (app == App.MARKET) {
			badge(g, Market.unseen(), ix + is - 2, iy - 3);
		}
		hit(ix, iy, is, label ? is + 12 : is, () -> openApp(app));
	}

	private void openApp(App app) {
		if (app == App.FACETIME && Call.state != Call.State.IDLE) {
			go(Page.CALL);
			return;
		}
		go(app.page);
	}

	// ============================================================================================ Messages
	// ---- 1.3.0 Messages state
	private static final Map<String, Long> TYPING = new HashMap<>();
	private static final String[] REACTS = {"heart", "like", "dislike", "haha", "!!", "?"};
	private static final String[] REACT_GLYPH = {"\u2665", "\uD83D\uDC4D", "\uD83D\uDC4E", "ha", "!!", "?"};
	private PhoneData.@Nullable Msg selectedMsg;
	private String replyToId = "";
	private String replyToText = "";
	private boolean emojiOpen;
	private long lastTypingSent;
	private String lastTypingText = "";
	private PhoneData.@Nullable Msg viewChatMsg;
	private @Nullable Path viewChatPath;
	private Ver.@Nullable Img viewChatImg;
	private boolean confirmReport;
	private final java.util.LinkedHashMap<Path, Ver.Img> chatImgs = new java.util.LinkedHashMap<>(16, 0.75f, true);
	private final List<String> groupPick = new ArrayList<>();

	static void onTyping(String from, boolean on) {
		if (on) {
			TYPING.put(PhoneData.key(from), System.currentTimeMillis() + 5000);
		} else {
			TYPING.remove(PhoneData.key(from));
		}
	}

	static boolean isTyping(String from) {
		Long t = TYPING.get(PhoneData.key(from));
		return t != null && t > System.currentTimeMillis();
	}

	static void onPhotoReceived(String from) {
		PhotoShare.recvToastAt = System.currentTimeMillis();
	}

	static void onGameInvite(String from) {
		PhoneScreen s = current;
		if (s != null && Held.isUp() || s != null && PhoneData.get().fullscreen) {
			s.peer = from;
			s.go(Page.C4);
		}
	}

	private boolean lightMsg() {
		return PhoneData.get().msgLight;
	}

	private boolean isGroup() {
		return peer.startsWith("#");
	}

	private String peerTitle() {
		if (isGroup()) {
			PhoneData.Group g = PhoneData.get().groups.get(peer.substring(1));
			return g == null ? "Group" : g.name;
		}
		return peer;
	}

	private PhoneData.Conv peerConv() {
		return PhoneData.get().conv(peer);
	}

	private Ver.@Nullable Img chatImg(Path p) {
		Ver.Img t = chatImgs.get(p);
		if (t != null) {
			return t;
		}
		if (chatImgs.size() > 24) {
			var it = chatImgs.entrySet().iterator();
			var e = it.next();
			Ver.release(e.getValue());
			it.remove();
		}
		t = Photos.load(p, 240);
		chatImgs.put(p, t);
		return t;
	}

	private void drawMessages(GuiGraphicsExtractor g) {
		PhoneData pd = PhoneData.get();
		boolean light = lightMsg();
		if (light) {
			Ui.rr(g, sx, sy, sw, sh, 13, 0xFFFFFFFF);
		}
		int fg = light ? 0xFF000000 : WHITE;
		ctxt(g, "Messages", sx + sw / 2, sy + 15, fg);
		txt(g, "< Home", sx + 7, sy + 15, BLUE);
		hit(sx + 4, sy + 12, 46, 14, () -> go(Page.HOME));
		rtxt(g, "+", sx + sw - 10, sy + 14, BLUE);
		reg("newgroup", sx + sw - 20, sy + 11, 18, 16);
		hit(sx + sw - 22, sy + 11, 20, 16, () -> {
			groupPick.clear();
			go(Page.GROUPNEW);
		});
		List<Row> rows = new ArrayList<>();
		if (!PhoneNet.connected()) {
			rows.add(note("You are not on a multiplayer server, so messages can't be delivered. Join one with a friend who has Phone."));
		}
		if (pd.friends.isEmpty() && pd.groups.isEmpty()) {
			rows.add(note("No friends yet. Open Contacts and add a friend by their Minecraft name. They need the Phone mod too."));
		}
		List<String> names = new ArrayList<>(pd.friends.keySet());
		for (String gid : pd.groups.keySet()) {
			names.add(Social.convKey(gid));
		}
		names.sort((a, b) -> Long.compare(lastTs(pd, b), lastTs(pd, a)));
		for (String k : names) {
			boolean grp = k.startsWith("#");
			String name = grp ? (pd.groups.get(k.substring(1)) == null ? "Group" : pd.groups.get(k.substring(1)).name) : pd.friendName(k);
			PhoneData.Conv c = pd.convs.get(k);
			String last = "No messages yet";
			if (c != null && !c.msgs.isEmpty()) {
				PhoneData.Msg lm = c.msgs.get(c.msgs.size() - 1);
				last = lm.img != null && !lm.img.isEmpty() ? "Photo" : lm.t;
				if (grp && !lm.from.isEmpty()) {
					last = (lm.mine ? "You" : lm.from) + ": " + last;
				}
			}
			int unread = c == null ? 0 : c.unread;
			String shown = last;
			String target = grp ? k : name;
			rows.add(new Row(30, (gg, rx, ry, rw) -> {
				if (grp) {
					Ui.rr(gg, rx + 4, ry + 5, 20, 20, 10, 0xFF8E8E93);
					ctxt(gg, "#", rx + 14, ry + 11, WHITE);
				} else {
					face(gg, name, rx + 4, ry + 5, 20);
				}
				txt(gg, fit(name, rw - 52), rx + 30, ry + 6, fg);
				txt(gg, fit(!grp && isTyping(name) ? "typing..." : shown, rw - 44), rx + 30, ry + 17, light ? 0xFF8E8E93 : unread > 0 ? 0xFFDDDDDD : GRAY);
				if (!grp && PhoneNet.online(name)) {
					Ui.rr(gg, rx + rw - 9, ry + 4, 5, 5, 2, GREEN);
				}
				if (unread > 0) {
					badge(gg, unread, rx + rw - 12, ry + 15);
				}
				gg.fill(rx + 28, ry + 29, rx + rw, ry + 30, light ? 0xFFD1D1D6 : SEP);
				reg("thread:" + name, rx, ry + 1, rw, 28);
				hit(rx, ry + 1, rw, 28, () -> openThread(target, Page.MESSAGES));
			}));
		}
		list(g, top + 2, bot, rows);
	}

	private static long lastTs(PhoneData pd, String k) {
		PhoneData.Conv c = pd.convs.get(k);
		return c == null || c.msgs.isEmpty() ? 0 : c.msgs.get(c.msgs.size() - 1).ts;
	}

	private String receiptTime(long ts) {
		return clock(java.time.Instant.ofEpochMilli(ts).atZone(java.time.ZoneId.systemDefault()).toLocalTime());
	}

	private static String reactGlyph(String r) {
		for (int i = 0; i < REACTS.length; i++) {
			if (REACTS[i].equals(r)) {
				return i == 0 ? "\u2665" : i == 1 ? "+1" : i == 2 ? "-1" : i == 3 ? "ha" : REACTS[i];
			}
		}
		return r;
	}

	private void drawThread(GuiGraphicsExtractor g) {
		PhoneData pd = PhoneData.get();
		boolean light = lightMsg();
		boolean grp = isGroup();
		boolean on = grp || PhoneNet.online(peer);
		if (light) {
			Ui.rr(g, sx, sy, sw, sh, 13, 0xFFFFFFFF);
			g.fill(sx, sy + 13, sx + sw, sy + 50, 0xF2F9F9F9);
		} else {
			g.fill(sx, sy + 13, sx + sw, sy + 50, 0xF21C1C1E);
		}
		int fg = light ? 0xFF000000 : WHITE;
		// header: back chevron, avatar + name, camera + call icons
		txt(g, "<", sx + 7, sy + 20, BLUE);
		hit(sx + 2, sy + 12, 18, 30, () -> go(back));
		reg("threadback", sx + 2, sy + 12, 18, 30);
		int cx = sx + sw / 2;
		if (grp) {
			Ui.rr(g, cx - 10, sy + 13, 20, 20, 10, 0xFF8E8E93);
			ctxt(g, "#", cx, sy + 19, WHITE);
		} else {
			face(g, peer, cx - 10, sy + 13, 20);
		}
		String title = fit(peerTitle(), sw - 80);
		ctxt(g, title, cx - 2, sy + 36, fg);
		txt(g, ">", cx + font.width(title) / 2 + 1, sy + 36, GRAY);
		hit(cx - 24, sy + 13, 48, 32, () -> {
			if (grp) {
				Social.leave(peer.substring(1));
				go(Page.MESSAGES);
			} else {
				openContact(peer);
			}
		});
		if (!grp) {
			// camera icon -> send a photo
			int camx = sx + sw - 36;
			Ui.rrb(g, camx, sy + 21, 12, 9, 2, 0, BLUE);
			Ui.rr(g, camx + 4, sy + 23, 4, 4, 2, BLUE);
			hit(camx - 3, sy + 16, 17, 20, this::openPicker);
			reg("threadcam", camx - 3, sy + 16, 17, 20);
			// phone icon -> FaceTime
			int phx = sx + sw - 17;
			g.fill(phx, sy + 21, phx + 4, sy + 24, BLUE);
			g.fill(phx + 5, sy + 27, phx + 9, sy + 30, BLUE);
			g.fill(phx + 2, sy + 23, phx + 7, sy + 28, BLUE);
			hit(phx - 3, sy + 16, 16, 20, () -> {
				if (Call.state == Call.State.IDLE) {
					startCall(peer);
				}
			});
			reg("threadcall", phx - 3, sy + 16, 16, 20);
		}
		g.fill(sx, sy + 50, sx + sw, sy + 51, light ? 0xFFD1D1D6 : SEP);

		int inTop = bot - 22 - (emojiOpen ? 18 : 0) - (selectedMsg != null ? 18 : 0) - (replyToId.isEmpty() ? 0 : 14);
		PhoneData.Conv c = peerConv();
		c.unread = 0;
		if (!grp && c.msgs.stream().anyMatch(m -> !m.mine)) {
			// tell the friend we read the thread (once per new message)
			PhoneData.Msg lastIn = null;
			for (PhoneData.Msg m : c.msgs) {
				if (!m.mine) {
					lastIn = m;
				}
			}
			if (lastIn != null && lastIn.state < 2) {
				lastIn.state = 2;
				PhoneNet.sendSignal(peer, "rd", "");
			}
		}
		int maxW = sw * 70 / 100 - 10;
		int pw = sw * 40 / 100, ph = pw * 5 / 4;
		List<List<String>> wrapped = new ArrayList<>();
		int total = 6;
		boolean typing = !grp && isTyping(peer);
		for (PhoneData.Msg m : c.msgs) {
			boolean photo = m.img != null && !m.img.isEmpty();
			List<String> w = photo ? List.of() : wrap(m.t, maxW);
			wrapped.add(w);
			total += (photo ? ph : w.size() * 10 + 8) + 4 + (m.ok ? 0 : 10) + (m.reply != null && !m.reply.isEmpty() ? 11 : 0)
				+ (grp && !m.mine ? 9 : 0) + (m.react != null && !m.react.isEmpty() ? 4 : 0);
		}
		// receipts under the last sent message
		int lastMine = -1;
		for (int i = 0; i < c.msgs.size(); i++) {
			if (c.msgs.get(i).mine) {
				lastMine = i;
			}
		}
		if (lastMine >= 0) {
			total += 10;
		}
		if (typing) {
			total += 22;
		}
		int areaT = sy + 52, areaB = inTop - 2;
		int max = Math.max(0, total - (areaB - areaT));
		threadScroll = Math.max(0, Math.min(threadScroll, max));
		g.enableScissor(sx, areaT, sx + sw, areaB);
		clipT = areaT;
		clipB = areaB;
		int yb = areaB - 2 + threadScroll;
		if (typing) {
			int bx = sx + 6;
			Ui.rr(g, bx, yb - 18, 34, 18, 9, light ? 0xFFE9E9EB : BUBBLE_IN);
			for (int i = 0; i < 3; i++) {
				int dy = (int) (Math.sin(System.currentTimeMillis() / 180.0 + i) * 1.5);
				Ui.rr(g, bx + 7 + i * 8, yb - 11 + dy, 5, 5, 2, 0xFF8E8E93);
			}
			yb -= 22;
		}
		for (int i = c.msgs.size() - 1; i >= 0; i--) {
			PhoneData.Msg m = c.msgs.get(i);
			boolean photo = m.img != null && !m.img.isEmpty();
			List<String> w = wrapped.get(i);
			int h = photo ? ph : w.size() * 10 + 8;
			int bwid = photo ? pw : 10;
			for (String l : w) {
				bwid = Math.max(bwid, font.width(l));
			}
			if (!photo) {
				bwid += 0;
			}
			int extra = (m.ok ? 0 : 10) + (i == lastMine ? 10 : 0);
			int yt = yb - h - extra;
			int bx = m.mine ? sx + sw - 6 - bwid : sx + 6;
			if (yt + h + extra > areaT && yt < areaB + 12) {
				if (grp && !m.mine && !m.from.isEmpty()) {
					txt(g, m.from, bx + 4, yt - 9, GRAY);
				}
				if (m.reply != null && !m.reply.isEmpty()) {
					String q = fit(m.reply, maxW);
					int qx = m.mine ? sx + sw - 8 - font.width(q) : bx + 2;
					txt(g, q, qx, yt - 10, GRAY);
					yt += 0;
				}
				if (photo) {
					Path p = PhotoShare.fileOf(m, peer);
					Ui.rr(g, bx, yt, bwid, h, 8, light ? 0xFFE9E9EB : BUBBLE_IN);
					if (p != null) {
						Ver.Img t = chatImg(p);
						if (t != null && t.id() != null) {
							// cover-fit inside rounded bubble
							float k = Math.max(bwid / (float) t.w(), h / (float) t.h());
							int dw = Math.round(t.w() * k), dh = Math.round(t.h() * k);
							g.enableScissor(bx, yt, bx + bwid, yt + h);
							Ver.draw(g, t, bx + (bwid - dw) / 2, yt + (h - dh) / 2, dw, dh);
							// pop the photo scissor again (enableScissor pushes onto a stack, it does not replace)
							g.disableScissor();
						}
					} else {
						ctxt(g, "Photo unavailable", bx + bwid / 2, yt + h / 2 - 4, GRAY);
					}
					PhoneData.Msg mm = m;
					hit(bx, yt, bwid, h, () -> openChatPhoto(mm));
				} else {
					Ui.rr(g, bx, yt, bwid, h, 9, m.mine ? (m.ok ? 0xFF0A84FF : 0xFF8A2F2A) : light ? 0xFFE9E9EB : BUBBLE_IN);
					for (int j = 0; j < w.size(); j++) {
						txt(g, w.get(j), bx + 5, yt + 4 + j * 10, m.mine || !light ? WHITE : 0xFF000000);
					}
				}
				if (selectedMsg == m) {
					Ui.rrb(g, bx - 1, yt - 1, bwid + 2, h + 2, 9, 0, 0xFF0A84FF);
				}
				// inline reply / actions marker: the small "+" beside the bubble
				int px = m.mine ? bx - 11 : bx + bwid + 3;
				boolean hov = over(px - 2, yt + h / 2 - 6, 12, 12);
				if (hov || selectedMsg == m) {
					ctxt(g, "+", px + 4, yt + h / 2 - 4, GRAY);
				} else {
					ctxt(g, "+", px + 4, yt + h / 2 - 4, light ? 0xFFC7C7CC : 0xFF48484A);
				}
				PhoneData.Msg mm = m;
				hit(px - 2, yt + h / 2 - 6, 12, 12, () -> selectedMsg = selectedMsg == mm ? null : mm);
				if (!photo && !m.mine) {
					hit(bx, yt, bwid, h, () -> selectedMsg = selectedMsg == mm ? null : mm);
				}
				if (m.react != null && !m.react.isEmpty()) {
					int rxp = m.mine ? bx - 4 : bx + bwid - 8;
					Ui.rrb(g, rxp - 2, yt - 6, 16, 11, 5, light ? 0xFFFFFFFF : CARD, 0xFFD1D1D6);
					ctxt(g, reactGlyph(m.react), rxp + 6, yt - 4, m.react.equals("heart") ? RED : light ? 0xFF000000 : WHITE);
				}
				if (!m.ok) {
					rtxt(g, "Not delivered", sx + sw - 6, yt + h + 1, RED);
				} else if (i == lastMine) {
							String rc = m.state >= 2 ? "Read " + receiptTime(m.stateTs > 0 ? m.stateTs : m.ts) : m.state == 1 ? "Delivered" : "Sent";
					if (photo && PhotoShare.busy() && i == c.msgs.size() - 1 && !PhotoShare.status.isEmpty()) {
						rc = PhotoShare.status;
					}
					rtxt(g, rc, sx + sw - 8, yt + h + 1, GRAY);
				}
			}
			int above = (m.reply != null && !m.reply.isEmpty() ? 11 : 0) + (grp && !m.mine ? 9 : 0);
			yb = yt - 4 - above;
		}
		g.disableScissor();
		clipT = 0;
		clipB = height;
		if (c.msgs.isEmpty() && !typing) {
			ctxt(g, "No messages yet", sx + sw / 2, (areaT + areaB) / 2 - 4, GRAY);
		}
		// "Photo sent" toast
		long sinceSent = System.currentTimeMillis() - PhotoShare.sentToastAt;
		if (PhotoShare.sentToastAt > 0 && sinceSent < 2200) {
			int tw = font.width("Photo sent") + 14;
			Ui.rr(g, sx + (sw - tw) / 2, areaB - 22, tw, 15, 7, 0xCC636366);
			ctxt(g, "Photo sent", sx + sw / 2, areaB - 18, WHITE);
		}
		// action bar for the selected message: reactions + reply
		int ay = inTop;
		if (selectedMsg != null) {
			if (!c.msgs.contains(selectedMsg)) {
				selectedMsg = null;
			} else {
				int bw2 = (sw - 12) / (REACTS.length + 1);
				for (int i = 0; i < REACTS.length; i++) {
					String r = REACTS[i];
					int bxx = sx + 6 + i * bw2;
					Ui.rr(g, bxx, ay, bw2 - 2, 16, 8, selectedMsg.react.equals(r) ? 0xFF0A84FF : light ? 0xFFE9E9EB : CARD);
					ctxt(g, reactGlyph(r), bxx + (bw2 - 2) / 2, ay + 4, r.equals("heart") ? RED : light ? 0xFF000000 : WHITE);
					PhoneData.Msg sm = selectedMsg;
					hit(bxx, ay, bw2 - 2, 16, () -> {
						Social.react(peer, sm, r);
						selectedMsg = null;
					});
				}
				int bxx = sx + 6 + REACTS.length * bw2;
				Ui.rr(g, bxx, ay, bw2 - 2, 16, 8, light ? 0xFFE9E9EB : CARD);
				ctxt(g, "Reply", bxx + (bw2 - 2) / 2, ay + 4, BLUE);
				PhoneData.Msg sm = selectedMsg;
				hit(bxx, ay, bw2 - 2, 16, () -> {
					replyToId = sm.id;
					replyToText = sm.img != null && !sm.img.isEmpty() ? "Photo" : sm.t;
					selectedMsg = null;
				});
				ay += 18;
			}
		}
		if (!replyToId.isEmpty()) {
			txt(g, fit("Replying to: " + replyToText, sw - 30), sx + 8, ay + 3, GRAY);
			rtxt(g, "x", sx + sw - 10, ay + 3, BLUE);
			hit(sx + sw - 20, ay, 18, 12, () -> {
				replyToId = "";
				replyToText = "";
			});
			ay += 14;
		}
		if (emojiOpen) {
			String[] em = {":)", ":D", "<3", ":P", ":("};
			int ew = (sw - 12) / em.length;
			for (int i = 0; i < em.length; i++) {
				String e = em[i];
				Ui.rr(g, sx + 6 + i * ew, ay, ew - 2, 16, 6, light ? 0xFFE9E9EB : CARD);
				ctxt(g, e, sx + 6 + i * ew + (ew - 2) / 2, ay + 4, light ? 0xFF000000 : WHITE);
				hit(sx + 6 + i * ew, ay, ew - 2, 16, () -> input.setValue(input.getValue() + e));
			}
			ay += 18;
		}
		// input bar: smiley, rounded "Text Message" field, image icon, mic / blue send arrow
		int iy = inTop + (ay - inTop) + 1;
		boolean canSend = !input.getValue().isBlank();
		Ui.rrb(g, sx + 17, iy, sw - 40, 18, 9, 0, light ? 0xFFC7C7CC : 0xFF3A3A3C);
		// smiley
		Ui.rrb(g, sx + 3, iy + 3, 12, 12, 6, 0, light ? 0xFF8E8E93 : GRAY);
		g.fill(sx + 6, iy + 7, sx + 7, iy + 9, light ? 0xFF8E8E93 : GRAY);
		g.fill(sx + 11, iy + 7, sx + 12, iy + 9, light ? 0xFF8E8E93 : GRAY);
		hit(sx + 1, iy, 15, 18, () -> emojiOpen = !emojiOpen);
		reg("emoji", sx + 1, iy, 15, 18);
		input.setVisible(true);
		input.setTextColor(light ? 0xFF000000 : WHITE);
		try {
			input.setTextColorUneditable(light ? 0xFF000000 : WHITE);
		} catch (RuntimeException ignored) {
		}
		input.setX(sx + 22);
		input.setY(iy + 5);
		input.setWidth(sw - 66);
		if (input.getValue().isEmpty() && !input.isFocused()) {
			txt(g, on ? "Text Message" : "Friend is offline", sx + 22, iy + 5, 0xFF8E8E93);
		}
		if (!canSend) {
			// image icon
			int imx = sx + sw - 38;
			Ui.rrb(g, imx, iy + 5, 10, 8, 1, 0, GRAY);
			g.fill(imx + 2, iy + 9, imx + 5, iy + 12, GRAY);
			hit(imx - 2, iy, 13, 18, this::openPicker);
			reg("photo", imx - 2, iy, 13, 18);
			// mic
			int micx = sx + sw - 20;
			Ui.rr(g, micx + 2, iy + 4, 4, 7, 2, GRAY);
			g.fill(micx + 3, iy + 12, micx + 5, iy + 15, GRAY);
			hit(micx, iy, 14, 18, () -> say("Voice messages are not supported"));
		} else {
			Ui.rr(g, sx + sw - 21, iy + 1, 16, 16, 8, 0xFF0A84FF);
			ctxt(g, "\u2191", sx + sw - 13, iy + 5, WHITE);
		}
		int typed = input.getValue().length();
		if (typed > PhoneNet.MAX_TEXT / 2) {
			rtxt(g, typed + "/" + PhoneNet.MAX_TEXT, sx + sw - 24, iy - 9, typed > PhoneNet.MAX_TEXT ? RED : GRAY);
		}
		reg("send", sx + sw - 21, iy + 1, 16, 16);
		if (canSend) {
			hit(sx + sw - 21, iy + 1, 16, 16, this::sendMessage);
		}
		hit(sx + 17, iy, sw - 40, 18, () -> {
			setFocused(input);
			input.setFocused(true);
		});
		// typing signal (throttled)
		String v = input.getValue();
		long now = System.currentTimeMillis();
		if (!grp && !v.equals(lastTypingText)) {
			lastTypingText = v;
			if (!v.isBlank() && now - lastTypingSent > 3000) {
				lastTypingSent = now;
				PhoneNet.sendSignal(peer, "ty", "1");
			} else if (v.isBlank() && lastTypingSent > 0) {
				lastTypingSent = 0;
				PhoneNet.sendSignal(peer, "ty", "0");
			}
		}
	}

	private void openPicker() {
		photoSrc = false;
		go(Page.PICK);
	}

	private void openChatPhoto(PhoneData.Msg m) {
		Path p = PhotoShare.fileOf(m, peer);
		if (p == null) {
			say("That photo is no longer on this phone");
			return;
		}
		viewChatMsg = m;
		viewChatPath = p;
		if (viewChatImg != null) {
			Ver.release(viewChatImg);
		}
		viewChatImg = Photos.load(p, 480);
		confirmReport = false;
		go(Page.CHATPHOTO);
	}

	/** Full-screen viewer for a photo in a chat: name on top, Close / Save / Report at the bottom. */
	private void drawChatPhoto(GuiGraphicsExtractor g) {
		g.fill(sx, sy, sx + sw, sy + sh, 0xFF000000);
		PhoneData.Msg m = viewChatMsg;
		String who = m == null ? peer : m.mine ? "You" : isGroup() && !m.from.isEmpty() ? m.from : peerTitle();
		ctxt(g, who, sx + sw / 2, sy + 18, WHITE);
		int top0 = sy + 36, bot0 = sy + sh - 44;
		if (viewChatImg != null && viewChatImg.id() != null) {
			Ver.Img t = viewChatImg;
			float k = Math.min(sw / (float) t.w(), (bot0 - top0) / (float) t.h());
			int dw = Math.round(t.w() * k), dh = Math.round(t.h() * k);
			Ver.draw(g, t, sx + (sw - dw) / 2, top0 + (bot0 - top0 - dh) / 2, dw, dh);
		}
		int by = sy + sh - 36, bwid = (sw - 24) / 3;
		Ui.rr(g, sx + 6, by, bwid - 4, 18, 9, 0xFF3A3A3C);
		ctxt(g, "Close", sx + 6 + (bwid - 4) / 2, by + 5, WHITE);
		hit(sx + 6, by, bwid - 4, 18, () -> go(Page.THREAD));
		reg("cpclose", sx + 6, by, bwid - 4, 18);
		Ui.rr(g, sx + 6 + bwid, by, bwid - 4, 18, 9, BLUE);
		ctxt(g, "Save", sx + 6 + bwid + (bwid - 4) / 2, by + 5, WHITE);
		hit(sx + 6 + bwid, by, bwid - 4, 18, () -> {
			try {
				if (viewChatPath != null) {
					java.nio.file.Files.createDirectories(Photos.dir());
					String n = "saved_" + viewChatPath.getFileName();
					java.nio.file.Files.copy(viewChatPath, Photos.dir().resolve(n), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
					Photos.dirty = true;
					say("Saved to Photos");
				}
			} catch (Exception e) {
				say("Could not save");
			}
		});
		reg("cpsave", sx + 6 + bwid, by, bwid - 4, 18);
		Ui.rr(g, sx + 6 + 2 * bwid, by, bwid - 4, 18, 9, 0xFF5A1A1A);
		ctxt(g, confirmReport ? "Sure?" : "Report", sx + 6 + 2 * bwid + (bwid - 4) / 2, by + 5, 0xFFFF6961);
		hit(sx + 6 + 2 * bwid, by, bwid - 4, 18, () -> {
			if (confirmReport) {
				say("Reported on this phone only");
				confirmReport = false;
				go(Page.THREAD);
			} else {
				confirmReport = true;
			}
		});
		reg("cpreport", sx + 6 + 2 * bwid, by, bwid - 4, 18);
	}

	/** Pick a photo from the phone's Photos to send in the thread. */
	private void drawPicker(GuiGraphicsExtractor g) {
		boolean light = lightMsg();
		if (light) {
			Ui.rr(g, sx, sy, sw, sh, 13, 0xFFFFFFFF);
		}
		ctxt(g, "Send a photo", sx + sw / 2, sy + 15, light ? 0xFF000000 : WHITE);
		txt(g, "< Back", sx + 7, sy + 15, BLUE);
		hit(sx + 4, sy + 12, 46, 14, () -> go(Page.THREAD));
		if (Photos.dirty) {
			loadPhotoList();
		}
		int gt = top + 2;
		if (photos.isEmpty()) {
			ctxt(g, "No photos yet", sx + sw / 2, gt + 30, GRAY);
			ctxt(g, "Take one with Camera", sx + sw / 2, gt + 42, GRAY);
			return;
		}
		int cols = 3, gap = 2;
		int cw = (sw - 8 - gap * (cols - 1)) / cols;
		int rowsN = (photos.size() + cols - 1) / cols;
		int max = Math.max(0, rowsN * (cw + gap) - (bot - gt));
		scroll = Math.max(0, Math.min(scroll, max));
		g.enableScissor(sx, gt, sx + sw, bot);
		clipT = gt;
		clipB = bot;
		boolean loaded = false;
		for (int i = 0; i < photos.size(); i++) {
			int ix = sx + 4 + (i % cols) * (cw + gap);
			int iy = gt + (i / cols) * (cw + gap) - scroll;
			if (iy + cw < gt || iy > bot) {
				continue;
			}
			Path p = photos.get(i);
			Ver.Img t = thumb(p, !loaded && !thumbs.containsKey(p));
			Ui.rr(g, ix, iy, cw, cw, 2, 0xFF111114);
			if (t != null) {
				drawFit(g, t, p, ix, iy, cw, cw);
			} else {
				loaded = true;
			}
			reg("pick:" + i, ix, iy, cw, cw);
			hit(ix, iy, cw, cw, () -> {
				String err = isGroup() ? PhotoShare.sendGroup(peer.substring(1), p) : PhotoShare.send(peer, p);
				go(Page.THREAD);
				if (err != null) {
					say(err);
				}
			});
		}
		g.disableScissor();
		clipT = 0;
		clipB = height;
	}

	private void drawGroupNew(GuiGraphicsExtractor g) {
		header(g, "New Group", Page.MESSAGES, "Back");
		PhoneData pd = PhoneData.get();
		List<Row> rows = new ArrayList<>();
		rows.add(note("Pick friends for the group, then tap Create. Groups are named after their members."));
		for (String name : pd.friends.values()) {
			boolean sel = groupPick.contains(name);
			rows.add(new Row(22, (gg, rx, ry, rw) -> {
				Ui.rr(gg, rx, ry + 1, rw, 20, 5, CARD);
				face(gg, name, rx + 4, ry + 3, 16);
				txt(gg, fit(name, rw - 44), rx + 26, ry + 7, WHITE);
				Ui.rrb(gg, rx + rw - 16, ry + 6, 10, 10, 5, sel ? BLUE : 0, sel ? BLUE : GRAY);
				hit(rx, ry + 1, rw, 20, () -> {
					if (!groupPick.remove(name)) {
						groupPick.add(name);
					}
				});
			}));
		}
		rows.add(new Row(24, (gg, rx, ry, rw) -> {
			boolean ok = groupPick.size() >= 1;
			Ui.rr(gg, rx, ry + 2, rw, 20, 6, ok ? BLUE : 0xFF2C2C2E);
			ctxt(gg, "Create group (" + groupPick.size() + ")", rx + rw / 2, ry + 8, WHITE);
			reg("creategroup", rx, ry + 2, rw, 20);
			hit(rx, ry + 2, rw, 20, () -> {
				if (groupPick.isEmpty()) {
					return;
				}
				String nm = String.join(", ", groupPick);
				if (nm.length() > 24) {
					nm = nm.substring(0, 24);
				}
				String gid = Social.create(nm, new ArrayList<>(groupPick));
				openThread(Social.convKey(gid), Page.MESSAGES);
			});
		}));
		list(g, top, bot, rows);
	}

	private void sendMessage() {
		PhoneData pd = PhoneData.get();
		String text = PhoneNet.clean(input.getValue()).replace("|", "/");
		if (text.isEmpty() || peer.isEmpty()) {
			return;
		}
		if (text.length() > PhoneNet.MAX_TEXT) {
			text = text.substring(0, PhoneNet.MAX_TEXT);
		}
		String reply = replyToId;
		if (isGroup()) {
			Social.sendGroup(peer.substring(1), text, reply);
		} else {
			boolean on = PhoneNet.online(peer);
			String id = PhoneData.newId();
			String wire = "#" + id + "|" + reply + "|" + text;
			// plain text for older phones; the id and reply target go in a separate "mi" packet sent just before it
			if (on) {
				PhoneNet.send(peer, "mi", id + "|" + reply);
			}
			boolean ok = on && PhoneNet.send(peer, "m", text);
			pd.addMessage(peer, text, true, ok);
			PhoneData.Conv c = pd.conv(peer);
			PhoneData.Msg m = c.msgs.get(c.msgs.size() - 1);
			m.id = id;
			PhoneData.Msg rp = pd.byId(peer, reply);
			if (rp != null) {
				m.reply = rp.img != null && !rp.img.isEmpty() ? "Photo" : rp.t;
			}
			if (!ok) {
				say(on ? "Too fast, slow down" : peer + " is not online here");
			}
			if (lastTypingSent > 0) {
				lastTypingSent = 0;
				PhoneNet.sendSignal(peer, "ty", "0");
			}
		}
		replyToId = "";
		replyToText = "";
		input.setValue("");
		lastTypingText = "";
		threadScroll = 0;
	}

	// ============================================================================================ FaceTime
	private void startCall(String name) {
		if (!PhoneNet.online(name)) {
			say(name + " is not online here");
			return;
		}
		Call.start(name);
		go(Page.CALL);
	}

	private void drawFaceTime(GuiGraphicsExtractor g) {
		header(g, "FaceTime", Page.HOME, "Home");
		PhoneData pd = PhoneData.get();
		List<Row> rows = new ArrayList<>();
		rows.add(note("Calls ring friends who have Phone and are on the same server. There is no video: you see each other's face and a call timer."));
		if (pd.friends.isEmpty()) {
			rows.add(note("Add friends in Contacts first."));
		}
		for (String name : pd.friends.values()) {
			boolean on = PhoneNet.online(name);
			rows.add(person(name, on ? "online" : "not on this server", on ? GREEN : GRAY, () -> openContact(name),
				on ? "Call" : null, GREEN, () -> startCall(name), null, 0, null));
		}
		list(g, top, bot, rows);
	}

	private boolean svc() {
		return FabricLoader.getInstance().isModLoaded("voicechat");
	}

	private boolean callMuted, callSpeaker = true, callCam = true;

	private void drawCall(GuiGraphicsExtractor g) {
		Minecraft mc = Minecraft.getInstance();
		PhoneData.Cam cam = PhoneData.get().cam;
		Call.State st = Call.state;
		String who = Call.peer;
		if (st == Call.State.IDLE || who == null) {
			g.fill(sx, sy, sx + sw, sy + sh, 0xFF000000);
			ctxt(g, "Call ended", sx + sw / 2, sy + sh / 2 - 10, WHITE);
			button(g, sx + sw / 2 - 30, sy + sh / 2 + 4, 60, 18, "Done", BLUE, () -> go(Page.FACETIME));
			return;
		}
		// FaceTime look: full-screen live view, name + duration top centre, time top left, self PiP top right
		g.fill(sx, sy, sx + sw, sy + sh, 0xFF101014);
		int tx0 = sx, tx1 = sx + sw, ty0 = sy, ty1 = sy + sh;
		int fps = PhoneData.FPS[Math.floorMod(cam.fps, PhoneData.FPS.length)];
		var live = testLive >= 0 && mc.level != null && mc.level.getEntity(testLive) instanceof net.minecraft.world.entity.LivingEntity tl ? tl : Selfie.find(who, cam.liveDist);
		boolean ring = st == Call.State.RINGING;
		boolean active = st == Call.State.ACTIVE;
		if (live != null && active) {
			int th = new int[]{360, 540, 810}[Math.max(0, Math.min(2, cam.quality))];
			SelfieCam.want(SelfieCam.MAIN, live.getId(), Math.round(th * (tx1 - tx0) / (float) (ty1 - ty0)), th, cam.dist, 0f, 70f, fps);
			if (SelfieCam.ready(SelfieCam.MAIN)) {
				SelfieCam.draw(g, SelfieCam.MAIN, tx0, ty0, tx1, ty1, false);
			} else {
				Backdrop.draw(g, mc, tx0, ty0, tx1, ty1);
				Selfie.draw(g, live, tx0, ty0, tx1, ty1, false, cam.dist, 0f, cam.fov, fps);
			}
		} else {
			g.fillGradient(tx0, ty0, tx1, ty1, 0xFF30343C, 0xFF14151A);
			int fs = 56;
			face(g, who, (tx0 + tx1) / 2 - fs / 2, (ty0 + ty1) / 2 - fs / 2 - 6, fs);
			if (live == null && active) {
				ctxt(g, "Not within " + cam.liveDist + " chunks", (tx0 + tx1) / 2, ty1 / 2 + sy / 2 + 40, 0xFFBBBBBB);
			}
		}
		// top shading for readability
		g.fillGradient(sx, sy, sx + sw, sy + 44, 0x99000000, 0x00000000);
		g.fillGradient(sx, sy + sh - 110, sx + sw, sy + sh, 0x00000000, 0xAA000000);
		ctxt(g, who, sx + sw / 2, sy + 18, WHITE);
		String status = switch (st) {
			case CALLING -> "Calling...";
			case RINGING -> "FaceTime video";
			case ACTIVE -> Call.timer();
			default -> "";
		};
		ctxt(g, status, sx + sw / 2, sy + 29, 0xFFDDDDDD);
		if (!ring && callCam && mc.player != null) {
			int pw2 = 36, ph2 = 54;
			int px2 = sx + sw - pw2 - 6, py2 = sy + 18;
			Ui.rr(g, px2 - 1, py2 - 1, pw2 + 2, ph2 + 2, 5, 0x66FFFFFF);
			SelfieCam.want(SelfieCam.PIP, -1, 240, 360, cam.dist, cam.height, 70f, Math.min(fps, 15));
			if (SelfieCam.ready(SelfieCam.PIP)) {
				SelfieCam.draw(g, SelfieCam.PIP, px2, py2, px2 + pw2, py2 + ph2, cam.mirror);
			} else {
				Backdrop.draw(g, mc, px2, py2, px2 + pw2, py2 + ph2);
				Selfie.draw(g, mc.player, px2, py2, px2 + pw2, py2 + ph2, cam.mirror, cam.dist, cam.height, cam.fov, fps);
			}
		}
		int by = sy + sh - 62;
		if (st == Call.State.RINGING) {
			button(g, sx + 12, by + 14, (sw - 30) / 2, 22, "Decline", RED, () -> {
				Call.end(true);
				go(Page.FACETIME);
			});
			button(g, sx + sw / 2 + 3, by + 14, (sw - 30) / 2, 22, "Accept", GREEN, Call::accept);
			return;
		}
		if (active && svc()) {
			button(g, sx + sw - 62, sy + sh - 112, 56, 14, "message", 0xCC3A3A44, () -> {
				if (mc.getConnection() != null) {
					mc.getConnection().sendCommand("voicechat invite " + who);
					say("Sent a Simple Voice Chat invite");
				}
			});
		}
		// bottom controls: mute, camera, speaker, end
		int cy = sy + sh - 44;
		String[] labels = {callMuted ? "unmute" : "mute", callCam ? "camera" : "cam off", callSpeaker ? "speaker" : "earpiece"};
		int step = sw / 4;
		for (int i = 0; i < 3; i++) {
			int ccx = sx + step / 2 + i * step;
			boolean off = i == 0 ? callMuted : i == 1 ? !callCam : !callSpeaker;
			Ui.rr(g, ccx - 12, cy - 12, 24, 24, 12, off ? 0xEEFFFFFF : 0x993A3A44);
			int ic = off ? 0xFF000000 : WHITE;
			if (i == 0) {
				Ui.rr(g, ccx - 2, cy - 7, 4, 8, 2, ic);
				if (callMuted) {
					g.fill(ccx - 7, cy - 8, ccx + 7, cy - 7, RED);
				}
			} else if (i == 1) {
				Ui.rr(g, ccx - 6, cy - 4, 9, 7, 1, ic);
				g.fill(ccx + 3, cy - 2, ccx + 7, cy + 2, ic);
			} else {
				g.fill(ccx - 6, cy - 2, ccx - 3, cy + 2, ic);
				g.fill(ccx - 3, cy - 5, ccx, cy + 5, ic);
				g.fill(ccx + 2, cy - 3, ccx + 3, cy + 3, ic);
				g.fill(ccx + 5, cy - 5, ccx + 6, cy + 5, ic);
			}
			ctxt(g, labels[i], ccx, cy + 15, WHITE);
			int idx = i;
			hit(ccx - 14, cy - 14, 28, 38, () -> {
				if (idx == 0) {
					callMuted = !callMuted;
				} else if (idx == 1) {
					callCam = !callCam;
				} else {
					callSpeaker = !callSpeaker;
				}
			});
		}
		int ecx = sx + step / 2 + 3 * step;
		Ui.rr(g, ecx - 12, cy - 12, 24, 24, 12, RED);
		g.fill(ecx - 7, cy - 1, ecx + 7, cy + 1, WHITE);
		ctxt(g, st == Call.State.CALLING ? "cancel" : "end", ecx, cy + 15, WHITE);
		reg("endcall", ecx - 12, cy - 12, 24, 24);
		hit(ecx - 14, cy - 14, 28, 38, () -> {
			Call.end(true);
			go(Page.FACETIME);
		});
	}

	// ============================================================================================ Games (Connect Four)
	private String gamePeer = "";

	private void drawGames(GuiGraphicsExtractor g) {
		header(g, "Games", Page.HOME, "Home");
		PhoneData pd = PhoneData.get();
		List<Row> rows = new ArrayList<>();
		rows.add(note("Connect Four against a friend who has Phone and is on the same server."));
		if (!Games.invite.isEmpty()) {
			rows.add(note(Games.invite + " challenged you to Connect Four."));
		}
		for (String name : pd.friends.values()) {
			boolean on = PhoneNet.online(name);
			rows.add(person(name, on ? "online" : "not on this server", on ? GREEN : GRAY, () -> {
			}, on ? "Play" : null, BLUE, () -> {
				gamePeer = name;
				Games.start(name);
				go(Page.C4);
			}, null, 0, null));
		}
		list(g, top, bot, rows);
	}

	private void drawC4(GuiGraphicsExtractor g) {
		header(g, "Connect Four", Page.GAMES, "Games");
		String who = gamePeer.isEmpty() ? peer : gamePeer;
		Games.C4 gm = Games.get(who);
		if (gm == null) {
			if (who.isEmpty()) {
				ctxt(g, "Pick a friend in Games", sx + sw / 2, top + 30, GRAY);
				return;
			}
			gm = Games.get(who);
			if (gm == null) {
				ctxt(g, "No game running", sx + sw / 2, top + 30, GRAY);
				button(g, sx + 20, top + 46, sw - 40, 18, "New game with " + fit(who, 50), BLUE, () -> Games.start(who));
				return;
			}
		}
		Games.C4 gg = gm;
		String st = !gg.note.isEmpty() ? gg.note : gg.over ? (gg.winner == 1 ? "You win!" : gg.winner == 2 ? who + " wins" : "Draw")
			: gg.myTurn ? "Your turn" : who + "'s turn";
		ctxt(g, fit(st, sw - 8), sx + sw / 2, top + 2, gg.over ? ORANGE : WHITE);
		int cell = (sw - 12) / 7;
		int bx = sx + (sw - cell * 7) / 2, by = top + 16;
		Ui.rr(g, bx - 2, by - 2, cell * 7 + 4, cell * 6 + 4, 4, 0xFF1C4FD8);
		int meCol = gg.meRed ? 0xFFFF3B30 : 0xFFFFD60A, themCol = gg.meRed ? 0xFFFFD60A : 0xFFFF3B30;
		for (int c = 0; c < 7; c++) {
			for (int r = 0; r < 6; r++) {
				int v = gg.board[c][5 - r];
				int px = bx + c * cell, py = by + r * cell;
				Ui.rr(g, px + 1, py + 1, cell - 2, cell - 2, (cell - 2) / 2, v == 0 ? 0xFF0B0B0F : v == 1 ? meCol : themCol);
			}
			int col = c;
			hit(bx + c * cell, by - 10, cell, cell * 6 + 10, () -> Games.myMove(gg, col));
		}
		reg("c4", bx, by, cell * 7, cell * 6);
		int qy = by + cell * 6 + 10;
		if (gg.over) {
			button(g, sx + 6, qy, (sw - 16) / 2, 18, "Rematch", BLUE, () -> Games.start(who));
			button(g, sx + 10 + (sw - 16) / 2, qy, (sw - 16) / 2, 18, "Leave", 0xFF3A3A44, () -> {
				Games.quit(gg);
				go(Page.GAMES);
			});
		} else {
			button(g, sx + 20, qy, sw - 40, 18, "Leave game", 0xFF3A3A44, () -> {
				Games.quit(gg);
				go(Page.GAMES);
			});
		}
	}

	// ============================================================================================ Contacts
	private void addFriend() {
		PhoneData pd = PhoneData.get();
		String name = PhoneNet.clean(input.getValue());
		input.setValue("");
		if (!name.matches("[A-Za-z0-9_.]{1,17}")) {
			say("That is not a Minecraft name");
			return;
		}
		String k = PhoneData.key(name);
		if (name.equalsIgnoreCase(PhoneNet.me())) {
			say("That is you");
		} else if (pd.isFriend(name)) {
			say(name + " is already a friend");
		} else if (pd.incoming.containsKey(k)) {
			acceptRequest(k);
		} else if (pd.outgoing.containsKey(k)) {
			say("Request already sent");
		} else if (!PhoneNet.online(name)) {
			say(name + " must be online here to get the request");
		} else {
			pd.blocked.remove(k);
			pd.outgoing.put(k, name);
			pd.touch();
			PhoneNet.send(name, "fr", "");
			say("Request sent to " + name);
		}
	}

	private void acceptRequest(String k) {
		PhoneData pd = PhoneData.get();
		String name = pd.incoming.remove(k);
		if (name != null) {
			pd.friends.put(k, name);
			pd.touch();
			PhoneNet.send(name, "ok", "");
			say(name + " added");
		}
	}

	private void drawContacts(GuiGraphicsExtractor g) {
		header(g, "Contacts", Page.HOME, "Home");
		PhoneData pd = PhoneData.get();
		// add bar
		int ay = top + 1;
		Ui.rr(g, sx + 6, ay, sw - 46, 18, 9, 0xFF1C1C1E);
		input.setVisible(true);
		input.setX(sx + 14);
		input.setY(ay + 5);
		input.setWidth(sw - 62);
		if (input.getValue().isEmpty() && !input.isFocused()) {
			txt(g, "Add by Minecraft name", sx + 14, ay + 5, 0xFF636366);
		}
		hit(sx + 6, ay, sw - 46, 18, () -> {
			setFocused(input);
			input.setFocused(true);
		});
		button(g, sx + sw - 36, ay, 30, 18, "Add", BLUE, this::addFriend);
		List<Row> rows = new ArrayList<>();
		if (!pd.incoming.isEmpty()) {
			rows.add(section("REQUESTS"));
			for (Map.Entry<String, String> e : new ArrayList<>(pd.incoming.entrySet())) {
				String k = e.getKey();
				rows.add(person(e.getValue(), "wants to be friends", GRAY, null, "Yes", GREEN, () -> acceptRequest(k), "No", 0xFF48484A, () -> {
					String n = pd.incoming.remove(k);
					if (n != null) {
						PhoneNet.send(n, "no", "");
					}
					pd.touch();
				}));
			}
		}
		if (!pd.outgoing.isEmpty()) {
			rows.add(section("WAITING FOR THEM"));
			for (Map.Entry<String, String> e : new ArrayList<>(pd.outgoing.entrySet())) {
				String k = e.getKey();
				rows.add(person(e.getValue(), "request sent", GRAY, null, "Cancel", 0xFF48484A, () -> {
					pd.outgoing.remove(k);
					pd.touch();
				}, null, 0, null));
			}
		}
		rows.add(section("FRIENDS (" + pd.friends.size() + ")"));
		if (pd.friends.isEmpty()) {
			rows.add(note("Type a friend's Minecraft name above and press Add. They must be on this server with Phone installed, and they have to accept."));
		}
		for (String name : new ArrayList<>(pd.friends.values())) {
			boolean on = PhoneNet.online(name);
			rows.add(person(name, on ? "online" : "offline", on ? GREEN : GRAY, () -> openContact(name), null, 0, null, null, 0, null));
		}
		List<String> here = new ArrayList<>();
		for (String n : PhoneNet.onlineNames()) {
			if (!pd.isFriend(n) && !pd.outgoing.containsKey(PhoneData.key(n)) && !pd.blocked.containsKey(PhoneData.key(n))) {
				here.add(n);
			}
		}
		if (!here.isEmpty()) {
			rows.add(section("PLAYERS HERE (tap Add to send a request)"));
			for (int i = 0; i < Math.min(8, here.size()); i++) {
				String n = here.get(i);
				rows.add(person(n, "", GRAY, null, "Add", BLUE, () -> {
					PhoneData p = PhoneData.get();
					p.outgoing.put(PhoneData.key(n), n);
					p.touch();
					PhoneNet.send(n, "fr", "");
					say("Request sent to " + n);
				}, null, 0, null));
			}
		}
		list(g, top + 24, bot, rows);
	}

	private void drawContact(GuiGraphicsExtractor g) {
		header(g, "Contact", Page.CONTACTS, "Contacts");
		PhoneData pd = PhoneData.get();
		int fs = 44;
		face(g, peer, sx + (sw - fs) / 2, top + 6, fs);
		ctxt(g, peer, sx + sw / 2, top + fs + 12, WHITE);
		boolean on = PhoneNet.online(peer);
		ctxt(g, on ? "online" : "not on this server", sx + sw / 2, top + fs + 24, on ? GREEN : GRAY);
		List<Row> rows = new ArrayList<>();
		rows.add(actionRow("Message", BLUE, () -> openThread(peer, Page.CONTACT)));
		rows.add(actionRow(on ? "FaceTime" : "FaceTime (offline)", on ? GREEN : 0xFF48484A, () -> startCall(peer)));
		rows.add(actionRow("Remove friend", 0xFF48484A, () -> {
			String n = peer;
			PhoneNet.send(n, "no", "");
			pd.friends.remove(PhoneData.key(n));
			pd.convs.remove(PhoneData.key(n));
			pd.touch();
			go(Page.CONTACTS);
		}));
		rows.add(actionRow("Block", RED, () -> {
			String n = peer;
			PhoneNet.send(n, "no", "");
			pd.friends.remove(PhoneData.key(n));
			pd.blocked.put(PhoneData.key(n), n);
			pd.touch();
			go(Page.CONTACTS);
		}));
		list(g, top + fs + 38, bot, rows);
	}

	// ============================================================================================ Camera + Photos
	// ============================================================================================ Camera
	private void shutter() {
		PhoneData.Cam c = PhoneData.get().cam;
		if (timerEnd > 0) {
			timerEnd = 0;
			return;
		}
		if (capture > 0) {
			return;
		}
		if (c.timer > 0) {
			timerEnd = System.currentTimeMillis() + (c.timer == 1 ? 3000 : 10000);
		} else {
			fire();
		}
	}

	private void fire() {
		PhoneData.Cam c = PhoneData.get().cam;
		if (c.sound) {
			Ver.ui(net.minecraft.sounds.SoundEvents.UI_BUTTON_CLICK, 1.9f);
		}
		if (c.front) {
			capture = 2;
		} else {
			Minecraft mc = Minecraft.getInstance();
			if (c.hideHud && !mc.gui.hud.isHidden()) {
				mc.gui.hud.toggle();
				hudRestore = true;
			}
			shotIn = 3;
			if (held) {
				Held.suppress = true;
			}
			mc.gui.setScreen(null);
		}
	}

	private void chip(GuiGraphicsExtractor g, int cx, int cy, String label, boolean on, Runnable r) {
		int w = font.width(label) + 8;
		boolean hov = over(cx, cy, w, 13);
		Ui.rr(g, cx, cy, w, 13, 6, hov ? 0xFF3A3A3C : 0xFF222224);
		txt(g, label, cx + 4, cy + 3, on ? 0xFFFFD60A : GRAY);
		hit(cx, cy, w, 13, r);
	}

	private int chipW(String label) {
		return font.width(label) + 8;
	}

	private void drawCamera(GuiGraphicsExtractor g) {
		Minecraft mc = Minecraft.getInstance();
		PhoneData pd = PhoneData.get();
		PhoneData.Cam c = pd.cam;
		int vx0 = sx, vx1 = sx + sw, vy0 = sy + 34, vy1 = sy + sh - 56;
		long now = System.currentTimeMillis();
		boolean clean = capture > 0;
		if (capture == 1) {
			capture = 0;
			var live0 = c.front ? SelfieCam.target(SelfieCam.MAIN) : null;
			if (live0 != null) {
				Photos.captureTarget(mc, live0, c);
			} else {
				Photos.capture(mc, new int[]{vx0, vy0, vx1 - vx0, vy1 - vy0}, c);
			}
			flashAt = now;
		} else if (capture == 2) {
			capture = 1;
		}
		if (timerEnd > 0 && now >= timerEnd) {
			timerEnd = 0;
			fire();
		}
		if (c.front && mc.player != null) {
			int fps0 = PhoneData.FPS[Math.floorMod(c.fps, PhoneData.FPS.length)];
			int th = new int[]{360, 540, 810}[Math.max(0, Math.min(2, c.quality))];
			int tw = Math.round(th * (vx1 - vx0) / (float) (vy1 - vy0));
			SelfieCam.want(SelfieCam.MAIN, -1, tw, th, c.dist, c.height, c.fov, fps0);
			if (SelfieCam.ready(SelfieCam.MAIN)) {
				SelfieCam.draw(g, SelfieCam.MAIN, vx0, vy0, vx1, vy1, c.mirror);
			} else {
				Backdrop.draw(g, mc, vx0, vy0, vx1, vy1);
				Selfie.draw(g, mc.player, vx0, vy0, vx1, vy1, c.mirror, c.dist, c.height, c.fov, fps0);
			}
		}
		if (!clean) {
			if (c.filter == 1) {
				g.fill(vx0, vy0, vx1, vy1, 0x66808080);
			} else if (c.filter == 2) {
				g.fill(vx0, vy0, vx1, vy1, 0x28FF9A30);
			} else if (c.filter == 3) {
				g.fill(vx0, vy0, vx1, vy1, 0x2830A0FF);
			}
			if (c.grid) {
				int w3 = (vx1 - vx0) / 3, h3 = (vy1 - vy0) / 3;
				g.fill(vx0 + w3, vy0, vx0 + w3 + 1, vy1, 0x55FFFFFF);
				g.fill(vx0 + 2 * w3, vy0, vx0 + 2 * w3 + 1, vy1, 0x55FFFFFF);
				g.fill(vx0, vy0 + h3, vx1, vy0 + h3 + 1, 0x55FFFFFF);
				g.fill(vx0, vy0 + 2 * h3, vx1, vy0 + 2 * h3 + 1, 0x55FFFFFF);
			}
			if (timerEnd > 0) {
				int left = (int) Math.ceil((timerEnd - now) / 1000.0);
				scaled(g, String.valueOf(Math.max(1, left)), sx + sw / 2, (vy0 + vy1) / 2 - 16, 5f, 0xFFFFFFFF);
			}
		}
		long dt = now - flashAt;
		if (c.flash && dt >= 0 && dt < 350) {
			g.fill(vx0, vy0, vx1, vy1, ((int) (0xDD * (1f - dt / 350f)) << 24) | 0xFFFFFF);
		}
		// iOS Camera look: flash / timer / flip icons on top
		int cy0 = sy + 19;
		// flash bolt
		int fx0 = sx + 10;
		int fc = c.flash ? 0xFFFFD60A : WHITE;
		g.fill(fx0 + 2, cy0, fx0 + 5, cy0 + 4, fc);
		g.fill(fx0, cy0 + 4, fx0 + 4, cy0 + 5, fc);
		g.fill(fx0 + 1, cy0 + 5, fx0 + 3, cy0 + 9, fc);
		if (!c.flash) {
			g.fill(fx0 - 1, cy0 + 8, fx0 + 7, cy0 + 9, RED);
		}
		hit(fx0 - 4, cy0 - 3, 14, 15, () -> c.flash = !c.flash);
		reg("flash", fx0 - 4, cy0 - 3, 14, 15);
		// timer
		int tx0 = sx + sw / 2 - 4;
		Ui.rrb(g, tx0, cy0, 9, 9, 4, 0, c.timer != 0 ? 0xFFFFD60A : WHITE);
		g.fill(tx0 + 4, cy0 + 2, tx0 + 5, cy0 + 5, c.timer != 0 ? 0xFFFFD60A : WHITE);
		if (c.timer != 0) {
			txt(g, c.timer == 1 ? "3" : "10", tx0 + 11, cy0 + 1, 0xFFFFD60A);
		}
		hit(tx0 - 3, cy0 - 3, 18, 15, () -> {
			c.timer = (c.timer + 1) % 3;
			pd.touch();
		});
		reg("timer", tx0 - 3, cy0 - 3, 18, 15);
		// settings
		chip(g, sx + sw - 26, cy0 - 2, "Set", false, () -> go(Page.CAMSET));
		// zoom buttons 0.5x / 1x / 2 / 3
		String[] zl = {"0.5x", "1x", "2", "3"};
		float[] zf = {35f, 70f, 140f, 210f};
		int zw = 16, zgap = 4;
		int zx = sx + sw / 2 - (zw * 4 + zgap * 3) / 2;
		int zy = vy1 - 20;
		Ui.rr(g, zx - 3, zy - 3, zw * 4 + zgap * 3 + 6, 18, 9, 0x77000000);
		for (int i = 0; i < 4; i++) {
			boolean sel = Math.abs(c.fov - zf[i]) < 1f;
			int bx = zx + i * (zw + zgap);
			if (sel) {
				Ui.rr(g, bx - 1, zy - 1, zw + 2, 14, 7, 0xAA000000);
			}
			ctxt(g, zl[i], bx + zw / 2, zy + 2, sel ? 0xFFFFD60A : WHITE);
			int idx = i;
			hit(bx - 1, zy - 2, zw + 2, 16, () -> {
				c.fov = (int) zf[idx];
				pd.touch();
			});
			reg("zoom" + i, bx - 1, zy - 2, zw + 2, 16);
		}
		// bottom: mode strip, shutter, last photo thumbnail, flip camera
		String[] modes = {"MOMENTS", "PHOTO", "SELFIE", "PORTRAIT", "PHOTO STRIP"};
		int mode = camMode >= 0 ? camMode : c.front ? 2 : 1;
		int my0 = vy1 + 3;
		int[] mw = new int[modes.length];
		int mtot = 0;
		for (int i = 0; i < modes.length; i++) {
			mw[i] = (int) Math.ceil(font.width(modes[i]) * 0.5f) + 4;
			mtot += mw[i];
		}
		float mk = Math.min(1f, (sw - 4) / (float) mtot);
		modeScale = 0.5f * mk;
		int mx0 = sx + sw / 2 - Math.round(mtot * mk) / 2;
		for (int i = 0; i < modes.length; i++) {
			int wpx = Math.round(mw[i] * mk);
			boolean sel = i == mode;
			small(g, modes[i], mx0 + wpx / 2, my0 + 1, sel ? 0xFFFFD60A : 0xFFBBBBBB, modeScale);
			int idx = i;
			hit(mx0, my0 - 2, wpx, 12, () -> setCamMode(idx));
			reg("mode" + i, mx0, my0 - 2, wpx, 12);
			mx0 += wpx;
		}
		int sc = sx + sw / 2, sy2 = sy + sh - 28;
		boolean hov = over(sc - 15, sy2 - 15, 30, 30);
		Ui.rr(g, sc - 15, sy2 - 15, 30, 30, 15, WHITE);
		Ui.rr(g, sc - 12, sy2 - 12, 24, 24, 12, 0xFF050507);
		Ui.rr(g, sc - 11, sy2 - 11, 22, 22, 11, timerEnd > 0 ? RED : hov ? 0xFFDDDDDD : WHITE);
		reg("shutter", sc - 15, sy2 - 15, 30, 30);
		hit(sc - 15, sy2 - 15, 30, 30, this::shutter);
		// last photo thumbnail
		if (Photos.dirty || camThumbList == null) {
			camThumbList = Photos.list(false);
		}
		int thx = sx + 8, thy = sy2 - 12;
		Ui.rr(g, thx, thy, 24, 24, 4, 0xFF2C2C2E);
		if (camThumbList != null && !camThumbList.isEmpty()) {
			Ver.Img t = thumb(camThumbList.get(0), true);
			if (t != null) {
				drawFit(g, t, camThumbList.get(0), thx + 1, thy + 1, 22, 22);
			}
		}
		hit(thx, thy, 24, 24, () -> {
			photoSrc = false;
			go(Page.PHOTOS);
		});
		reg("camthumb", thx, thy, 24, 24);
		// flip camera
		int flx = sx + sw - 32, fly = sy2 - 12;
		Ui.rr(g, flx, fly, 24, 24, 12, 0xFF2C2C2E);
		Ui.rrb(g, flx + 6, fly + 7, 12, 10, 5, 0, WHITE);
		ctxt(g, "\u21bb", flx + 12, fly + 8, WHITE);
		hit(flx, fly, 24, 24, () -> setCamMode(c.front ? 1 : 2));
		reg("flip", flx, fly, 24, 24);
	}

	private int camMode = -1;
	private @Nullable List<Path> camThumbList;
	private int stripLeft;
	private long stripNext;

	private void setCamMode(int m) {
		PhoneData.Cam c = PhoneData.get().cam;
		camMode = m;
		c.front = m == 2 || m == 3;
		if (m == 3) {
			c.fov = 140;
		}
		PhoneData.get().touch();
	}

	private float modeScale = 0.5f;

	private void small(GuiGraphicsExtractor g, String s, int cx, int ty, int color, float k) {
		g.pose().pushMatrix();
		g.pose().scale(k, k);
		g.text(font, s, (int) ((cx - font.width(s) * k / 2f) / k), (int) (ty / k), color, false);
		g.pose().popMatrix();
	}


	private void drawCamSet(GuiGraphicsExtractor g) {
		header(g, "Camera settings", Page.CAMERA, "Camera");
		PhoneData pd = PhoneData.get();
		PhoneData.Cam c = pd.cam;
		List<Row> rows = new ArrayList<>();
		rows.add(section("CAMERA"));
		rows.add(choiceRow("Camera", new String[]{"Selfie", "Back"}, c.front ? 0 : 1, v -> c.front = v == 0));
		rows.add(choiceRow("Photo quality (size)", new String[]{"Low", "Medium", "High"}, c.quality, v -> c.quality = v));
		rows.add(stepRow("Live preview FPS", PhoneData.FPS[Math.floorMod(c.fps, PhoneData.FPS.length)] + " fps",
			() -> c.fps = Math.max(0, c.fps - 1), () -> c.fps = Math.min(PhoneData.FPS.length - 1, c.fps + 1)));
		rows.add(stepRow("Selfie camera distance", String.format(Locale.ROOT, "%.1f blocks", c.dist),
			() -> c.dist = Math.max(0.8f, Math.round((c.dist - 0.1f) * 10f) / 10f), () -> c.dist = Math.min(4f, Math.round((c.dist + 0.1f) * 10f) / 10f)));
		rows.add(stepRow("Selfie camera height", String.format(Locale.ROOT, "%+.1f", c.height),
			() -> c.height = Math.max(-1f, Math.round((c.height - 0.1f) * 10f) / 10f), () -> c.height = Math.min(1f, Math.round((c.height + 0.1f) * 10f) / 10f)));
		rows.add(stepRow("Field of view", c.fov + "",
			() -> c.fov = Math.max(30, c.fov - 5), () -> c.fov = Math.min(110, c.fov + 5)));
		rows.add(switchRow("Mirror selfie", c.mirror, () -> {
			c.mirror = !c.mirror;
			pd.touch();
		}));
		rows.add(switchRow("Grid lines", c.grid, () -> {
			c.grid = !c.grid;
			pd.touch();
		}));
		rows.add(section("SHOT"));
		rows.add(switchRow("Shutter sound", c.sound, () -> {
			c.sound = !c.sound;
			pd.touch();
		}));
		rows.add(choiceRow("Timer", new String[]{"Off", "3s", "10s"}, c.timer, v -> c.timer = v));
		rows.add(switchRow("Flash", c.flash, () -> {
			c.flash = !c.flash;
			pd.touch();
		}));
		rows.add(choiceRow("Filter", new String[]{"None", "B&W", "Warm", "Cool"}, c.filter, v -> c.filter = v));
		rows.add(switchRow("Hide HUD and hand in photos", c.hideHud, () -> {
			c.hideHud = !c.hideHud;
			pd.touch();
		}));
		rows.add(section("FACETIME"));
		rows.add(stepRow("Live view distance", c.liveDist + " chunks",
			() -> c.liveDist = Math.max(2, c.liveDist - 1), () -> c.liveDist = Math.min(16, c.liveDist + 1)));
		rows.add(note("The selfie is a live 3D render of your player from the front, not a second world render. Distance, height and field of view change the framing. Quality sets the saved size. Flash and the filter are applied to the saved photo (the preview only approximates them). Photos go to phone_photos and screenshots."));
		list(g, top, bot, rows);
	}

	// ============================================================================================ Photos
	private void loadPhotoList() {
		photos = Photos.list(photoSrc);
		Photos.dirty = false;
	}

	private Ver.@Nullable Img thumb(Path p, boolean allowLoad) {
		Ver.Img t = thumbs.get(p);
		if (t != null || !allowLoad) {
			return t;
		}
		t = Photos.load(p, 112);
		thumbs.put(p, t);
		while (thumbs.size() > 30) {
			var it = thumbs.entrySet().iterator();
			var e = it.next();
			Ver.release(e.getValue());
			it.remove();
		}
		return t;
	}

	private void drawFit(GuiGraphicsExtractor g, Ver.Img t, Path p, int ix, int iy, int w, int h) {
		if (t.id() == null) {
			Ui.rr(g, ix, iy, w, h, 2, CARD);
			ctxt(g, "?", ix + w / 2, iy + h / 2 - 4, GRAY);
			return;
		}
		float k = Math.min(w / (float) t.w(), h / (float) t.h());
		int dw = Math.max(1, (int) (t.w() * k)), dh = Math.max(1, (int) (t.h() * k));
		Ver.draw(g, t, ix + (w - dw) / 2, iy + (h - dh) / 2, dw, dh);
	}

	private void drawPhotos(GuiGraphicsExtractor g) {
		header(g, "Photos", Page.HOME, "Home");
		if (Photos.dirty) {
			loadPhotoList();
		}
		int segW = (sw - 16) / 2;
		button(g, sx + 6, top, segW, 14, "Phone", !photoSrc ? BLUE : 0xFF2C2C2E, () -> {
			photoSrc = false;
			scroll = 0;
			loadPhotoList();
		});
		button(g, sx + 10 + segW, top, segW, 14, "Screens", photoSrc ? BLUE : 0xFF2C2C2E, () -> {
			photoSrc = true;
			scroll = 0;
			loadPhotoList();
		});
		int gt = top + 20;
		if (photos.isEmpty()) {
			ctxt(g, "No photos yet", sx + sw / 2, gt + 30, GRAY);
			ctxt(g, photoSrc ? "Screenshots appear here" : "Take one with Camera", sx + sw / 2, gt + 42, GRAY);
			return;
		}
		int cols = 3, gap = 2;
		int cw = (sw - 8 - gap * (cols - 1)) / cols;
		int ch = cw;
		int rowsN = (photos.size() + cols - 1) / cols;
		int total = rowsN * (ch + gap);
		int max = Math.max(0, total - (bot - gt));
		scroll = Math.max(0, Math.min(scroll, max));
		g.enableScissor(sx, gt, sx + sw, bot);
		clipT = gt;
		clipB = bot;
		boolean loaded = false;
		for (int i = 0; i < photos.size(); i++) {
			int ix = sx + 4 + (i % cols) * (cw + gap);
			int iy = gt + (i / cols) * (ch + gap) - scroll;
			if (iy + ch < gt || iy > bot) {
				continue;
			}
			Path p = photos.get(i);
			Ver.Img t = thumb(p, !loaded && !thumbs.containsKey(p));
			Ui.rr(g, ix, iy, cw, ch, 2, 0xFF111114);
			if (t != null) {
				drawFit(g, t, p, ix, iy, cw, ch);
			} else {
				loaded = true;
			}
			int idx = i;
			hit(ix, iy, cw, ch, () -> {
				viewing = p;
				viewIdx = idx;
				go(Page.PHOTO);
			});
		}
		g.disableScissor();
		clipT = 0;
		clipB = height;
	}

	private void showPhoto(int i) {
		if (photos.isEmpty()) {
			go(Page.PHOTOS);
			return;
		}
		viewIdx = Math.floorMod(i, photos.size());
		viewing = photos.get(viewIdx);
		confirmDel = false;
	}

	private void deletePhoto(Path p) {
		try {
			Files.deleteIfExists(p);
			if (!photoSrc) {
				Files.deleteIfExists(Photos.shots().resolve(p.getFileName().toString()));
			}
		} catch (Exception e) {
			say("Could not delete");
			return;
		}
		Ver.Img old = thumbs.remove(p);
		if (old != null) {
			Ver.release(old);
		}
		if (viewImg != null) {
			Ver.release(viewImg);
			viewImg = null;
			viewImgPath = null;
		}
		photos.remove(p);
		Photos.dirty = true;
		say("Photo deleted");
		if (photos.isEmpty()) {
			go(Page.PHOTOS);
		} else {
			showPhoto(Math.min(viewIdx, photos.size() - 1));
		}
	}

	private void drawPhoto(GuiGraphicsExtractor g) {
		header(g, "Photo " + (viewIdx + 1) + "/" + photos.size(), Page.PHOTOS, "Photos");
		Path p = viewing;
		if (p == null) {
			return;
		}
		if (viewImg == null || viewImgPath == null || !viewImgPath.equals(p)) {
			if (viewImg != null) {
				Ver.release(viewImg);
			}
			viewImg = Photos.load(p, 360);
			viewImgPath = p;
		}
		int areaH = bot - top - 58;
		Ui.rr(g, sx + 4, top + 2, sw - 8, areaH, 4, 0xFF111114);
		drawFit(g, viewImg, p, sx + 4, top + 2, sw - 8, areaH);
		int by = top + areaH + 6;
		ctxt(g, fit(p.getFileName().toString(), sw - 8), sx + sw / 2, by, GRAY);
		button(g, sx + 6, by + 12, 22, 16, "<", 0xFF2C2C2E, () -> showPhoto(viewIdx - 1));
		button(g, sx + 31, by + 12, sw - 62, 16, "Open in viewer", BLUE, () -> Blaze3D.openPath(p));
		button(g, sx + sw - 28, by + 12, 22, 16, ">", 0xFF2C2C2E, () -> showPhoto(viewIdx + 1));
		button(g, sx + 6, by + 31, sw - 12, 16, confirmDel ? "Tap again to delete" : "Delete", confirmDel ? RED : 0xFF48484A, () -> {
			if (confirmDel) {
				deletePhoto(p);
			} else {
				confirmDel = true;
			}
		});
	}

	// ============================================================================================ Clock + Calculator
	private void drawClock(GuiGraphicsExtractor g) {
		header(g, "Clock", Page.HOME, "Home");
		Minecraft mc = Minecraft.getInstance();
		LocalDateTime now = LocalDateTime.now();
		scaled(g, PhoneData.get().use24h ? now.format(DateTimeFormatter.ofPattern("HH:mm:ss")) : now.format(DateTimeFormatter.ofPattern("h:mm:ss")), sx + sw / 2, top + 10, 2.4f, WHITE);
		ctxt(g, now.format(DateTimeFormatter.ofPattern("EEEE, MMM d")), sx + sw / 2, top + 34, GRAY);
		Ui.rr(g, sx + 6, top + 50, sw - 12, 34, 6, CARD);
		txt(g, "In the game", sx + 12, top + 55, GRAY);
		String mt = "-";
		if (mc.level != null) {
			long dt = mc.level.getOverworldClockTime();
			long tod = dt % 24000;
			int hh = (int) ((tod / 1000 + 6) % 24);
			int mm = (int) ((tod % 1000) * 60 / 1000);
			mt = String.format("%02d:%02d   day %d", hh, mm, dt / 24000 + 1);
		}
		txt(g, mt, sx + 12, top + 68, WHITE);
		// stopwatch
		long el = swElapsed + (swRunning ? System.currentTimeMillis() - swStart : 0);
		Ui.rr(g, sx + 6, top + 92, sw - 12, 62, 6, CARD);
		txt(g, "Stopwatch", sx + 12, top + 97, GRAY);
		String sws = String.format("%02d:%02d.%d", el / 60000, el / 1000 % 60, el / 100 % 10);
		scaled(g, sws, sx + sw / 2, top + 110, 2f, WHITE);
		int bwid = (sw - 30) / 2;
		button(g, sx + 12, top + 132, bwid, 16, swRunning ? "Stop" : "Start", swRunning ? RED : GREEN, () -> {
			if (swRunning) {
				swElapsed += System.currentTimeMillis() - swStart;
				swRunning = false;
			} else {
				swStart = System.currentTimeMillis();
				swRunning = true;
			}
		});
		button(g, sx + 18 + bwid, top + 132, bwid, 16, "Reset", 0xFF48484A, () -> {
			swElapsed = 0;
			swRunning = false;
		});
	}

	private void drawCalc(GuiGraphicsExtractor g) {
		header(g, "Calculator", Page.HOME, "Home");
		int ry = top + 4;
		scaledRight(g, fit(calcShown, (int) ((sw - 14) / 2.2f)), sx + sw - 8, ry + 4, 2.2f);
		String[] keys = {"C", "+/-", "%", "/", "7", "8", "9", "x", "4", "5", "6", "-", "1", "2", "3", "+", "0", ".", "=", ""};
		int gap = 3;
		int kw = (sw - 12 - gap * 3) / 4;
		int kh = Math.min(26, (bot - ry - 34 - gap * 4) / 5);
		for (int i = 0; i < 20; i++) {
			String k = keys[i];
			if (k.isEmpty()) {
				continue;
			}
			int c = i % 4;
			int r = i / 4;
			int bx = sx + 6 + c * (kw + gap);
			int by = ry + 30 + r * (kh + gap);
			boolean op = c == 3 || k.equals("=");
			int col = op ? ORANGE : r == 0 ? 0xFFA5A5A5 : 0xFF333336;
			boolean zero = k.equals("0");
			int w = zero ? kw : kw;
			button(g, bx, by, w, kh, k, col, () -> calcKey(k));
		}
	}

	private void scaledRight(GuiGraphicsExtractor g, String s, int rx, int ty, float k) {
		// the big number overdraws the small one above, so draw a cover first
		Ui.rr(g, sx + 4, ty, sw - 8, 22, 4, BG);
		g.pose().pushMatrix();
		g.pose().scale(k, k);
		g.text(font, s, (int) ((rx - font.width(s) * k) / k), (int) ((ty + 4) / k), WHITE, false);
		g.pose().popMatrix();
	}

	private void calcKey(String k) {
		if (k.length() == 1 && Character.isDigit(k.charAt(0))) {
			if (calcFresh || calcShown.equals("0")) {
				calcShown = k;
			} else if (calcShown.length() < 12) {
				calcShown += k;
			}
			calcFresh = false;
			return;
		}
		switch (k) {
			case "." -> {
				if (calcFresh) {
					calcShown = "0.";
					calcFresh = false;
				} else if (!calcShown.contains(".")) {
					calcShown += ".";
				}
			}
			case "C" -> {
				calcShown = "0";
				calcAcc = 0;
				calcOp = 0;
				calcFresh = true;
			}
			case "+/-" -> {
				if (!calcShown.equals("0")) {
					calcShown = calcShown.startsWith("-") ? calcShown.substring(1) : "-" + calcShown;
				}
			}
			case "%" -> calcShown = fmt(parse() / 100.0);
			case "=" -> {
				calcApply();
				calcOp = 0;
				calcFresh = true;
			}
			default -> {
				calcApply();
				calcOp = k.charAt(0);
				calcFresh = true;
			}
		}
	}

	private double parse() {
		try {
			return Double.parseDouble(calcShown);
		} catch (NumberFormatException e) {
			return 0;
		}
	}

	private void calcApply() {
		double v = parse();
		if (calcOp == 0) {
			calcAcc = v;
		} else {
			calcAcc = switch (calcOp) {
				case '+' -> calcAcc + v;
				case '-' -> calcAcc - v;
				case 'x' -> calcAcc * v;
				case '/' -> v == 0 ? Double.NaN : calcAcc / v;
				default -> v;
			};
		}
		calcShown = fmt(calcAcc);
	}

	private static String fmt(double v) {
		if (Double.isNaN(v) || Double.isInfinite(v)) {
			return "Error";
		}
		if (v == Math.rint(v) && Math.abs(v) < 1e11) {
			return String.valueOf((long) v);
		}
		String s = String.format(Locale.ROOT, "%.8f", v);
		s = s.replaceAll("0+$", "").replaceAll("\\.$", "");
		return s.length() > 12 ? s.substring(0, 12) : s;
	}


	// ============================================================================================ Social (feed)
	private @Nullable Path feedPhoto;
	private Feed.Post feedComment;
	private final Map<Path, Ver.Img> feedImgs = new HashMap<>();

	private Ver.Img feedImg(Path p) {
		Ver.Img t = feedImgs.get(p);
		if (t == null) {
			t = Photos.load(p, 256);
			feedImgs.put(p, t);
		}
		return t;
	}


	// ============================================================================================ Market
	private int marketTab; // 0 Browse, 1 Sell, 2 Orders
	private String marketQuery = "";
	private String marketTitle = "", marketItemId = "", marketPrice = "", marketDesc = "";
	private int marketQty = 1;
	private @Nullable String marketOrderListingId;
	private int marketOrderQty = 1;
	private String marketOrderNote = "";
	private @Nullable String marketEditField; // "search", "title", "price", "desc", "note"
	private String marketNotice = "";
	private long marketNoticeAt;

	private void beginMarketEdit(String field, String currentVal) {
		marketEditField = field;
		if (input != null) {
			input.setValue(currentVal);
			input.setVisible(true);
			input.setFocused(true);
			setFocused(input);
		}
	}

	private void commitMarketField() {
		if (marketEditField == null || input == null) {
			return;
		}
		String v = input.getValue();
		switch (marketEditField) {
			case "search" -> marketQuery = v.strip();
			case "title" -> marketTitle = v.strip();
			case "price" -> marketPrice = v.strip();
			case "desc" -> marketDesc = v.strip();
			case "note" -> marketOrderNote = v.strip();
			default -> {}
		}
		marketEditField = null;
		input.setFocused(false);
		input.setVisible(false);
		setFocused(null);
	}

	private void drawMarket(GuiGraphicsExtractor g) {
		Market.markSeen();
		header(g, "Market", Page.HOME, "Home");
		button(g, sx + sw - 36, sy + 12, 30, 14, "Sync", 0xFF3A3A3C, () -> {
			Market.requestSync(true);
			marketNotice = "Syncing listings...";
			marketNoticeAt = System.currentTimeMillis();
		});
		// Tabs: Browse | Sell | Orders
		int ty = top + 2;
		String[] tabs = {"Browse", "Sell", "Orders"};
		int tw = (sw - 16) / 3;
		for (int i = 0; i < 3; i++) {
			int tx = sx + 6 + i * (tw + 2);
			int idx = i;
			Ui.rr(g, tx, ty, tw, 14, 4, marketTab == i ? BLUE : CARD);
			ctxt(g, tabs[i], tx + tw / 2, ty + 3, marketTab == i ? 0xFFFFFFFF : WHITE);
			hit(tx, ty, tw, 14, () -> {
				commitMarketField();
				marketTab = idx;
				marketOrderListingId = null;
				scroll = 0;
			});
		}
		int areaT = ty + 18;
		int areaB = marketEditField != null ? bot - 24 : bot;
		if (System.currentTimeMillis() - marketNoticeAt < 3000 && !marketNotice.isEmpty()) {
			Ui.rr(g, sx + 6, areaT, sw - 12, 13, 4, 0xFF2C2C2E);
			ctxt(g, fit(marketNotice, sw - 20), sx + sw / 2, areaT + 3, GREEN);
			areaT += 15;
		}
		g.enableScissor(sx, areaT, sx + sw, areaB);
		clipT = areaT;
		clipB = areaB;
		if (marketTab == 0) {
			drawMarketBrowse(g, areaT, areaB);
		} else if (marketTab == 1) {
			drawMarketSell(g, areaT, areaB);
		} else {
			drawMarketOrders(g, areaT, areaB);
		}
		g.disableScissor();
		clipT = 0;
		clipB = height;
		if (marketEditField != null && input != null) {
			int iy = bot - 22;
			Ui.rr(g, sx + 6, iy, sw - 42, 18, 9, 0xFF2C2C2E);
			input.setPosition(sx + 12, iy + 5);
			input.setWidth(sw - 54);
			input.setVisible(true);
			button(g, sx + sw - 33, iy + 1, 27, 16, "OK", BLUE, this::commitMarketField);
		}
	}

	private void drawMarketBrowse(GuiGraphicsExtractor g, int areaT, int areaB) {
		int y = areaT - scroll;
		int rw = sw - 12;
		// Search bar
		Ui.rr(g, sx + 6, y, rw, 16, 6, CARD);
		txt(g, fit(marketQuery.isEmpty() ? "Search items or sellers..." : marketQuery, rw - 14), sx + 11, y + 4, marketQuery.isEmpty() ? GRAY : WHITE);
		hit(sx + 6, y, rw, 16, () -> beginMarketEdit("search", marketQuery));
		y += 20;

		if (marketOrderListingId != null) {
			Market.Listing l = Market.findListing(marketOrderListingId);
			if (l == null || !l.active || l.qty <= 0) {
				marketOrderListingId = null;
			} else {
				Ui.rr(g, sx + 6, y, rw, 94, 6, CARD);
				txt(g, fit("Order: " + l.title, rw - 12), sx + 11, y + 5, WHITE);
				txt(g, fit("Seller: " + l.seller + " | " + l.price, rw - 12), sx + 11, y + 16, GRAY);
				txt(g, "Qty: " + marketOrderQty + "/" + l.qty, sx + 11, y + 30, WHITE);
				button(g, sx + rw - 42, y + 27, 18, 13, "-", 0xFF3A3A3C, () -> marketOrderQty = Math.max(1, marketOrderQty - 1));
				button(g, sx + rw - 20, y + 27, 18, 13, "+", 0xFF3A3A3C, () -> marketOrderQty = Math.min(l.qty, marketOrderQty + 1));
				Ui.rr(g, sx + 11, y + 44, rw - 54, 15, 4, BUBBLE_IN);
				txt(g, fit(marketOrderNote.isEmpty() ? "Delivery note..." : marketOrderNote, rw - 60), sx + 15, y + 48, marketOrderNote.isEmpty() ? GRAY : WHITE);
				hit(sx + 11, y + 44, rw - 54, 15, () -> beginMarketEdit("note", marketOrderNote));
				button(g, sx + rw - 39, y + 44, 37, 15, "Coords", 0xFF3A3A3C, () -> {
					var p = Minecraft.getInstance().player;
					if (p != null) {
						marketOrderNote = "Meet at " + p.blockPosition().getX() + ", " + p.blockPosition().getY() + ", " + p.blockPosition().getZ();
					}
				});
				button(g, sx + 11, y + 66, (rw - 16) / 2, 16, "Cancel", 0xFF3A3A3C, () -> marketOrderListingId = null);
				button(g, sx + 11 + (rw - 16) / 2 + 4, y + 66, (rw - 16) / 2, 16, "Place Order", GREEN, () -> {
					Market.Order o = Market.placeOrder(l.id, marketOrderQty, marketOrderNote);
					marketOrderListingId = null;
					marketOrderNote = "";
					if (o != null) {
						marketNotice = "Ordered " + o.qty + "x " + o.title;
						marketNoticeAt = System.currentTimeMillis();
						marketTab = 2;
					}
				});
				return;
			}
		}

		List<Market.Listing> list = Market.activeListings(marketQuery);
		if (list.isEmpty()) {
			ctxt(g, "No listings yet", sx + sw / 2, y + 26, GRAY);
			ctxt(g, "Tap Sell to post an item!", sx + sw / 2, y + 38, GRAY);
			return;
		}
		String me = PhoneNet.me();
		int totalH = 20 + list.size() * 54;
		scroll = Math.max(0, Math.min(scroll, Math.max(0, totalH - (areaB - areaT))));
		for (Market.Listing l : list) {
			if (y + 50 >= areaT && y <= areaB) {
				Ui.rr(g, sx + 6, y, rw, 50, 6, CARD);
				txt(g, fit(l.title, rw - 54), sx + 11, y + 5, WHITE);
				rtxt(g, fit(l.price, 50), sx + 6 + rw - 6, y + 5, GREEN);
				txt(g, fit("By " + l.seller + " | Qty: " + l.qty, rw - 12), sx + 11, y + 16, GRAY);
				if (!l.desc.isEmpty()) {
					txt(g, fit(l.desc, rw - 54), sx + 11, y + 28, GRAY);
				}
				if (l.seller.equalsIgnoreCase(me)) {
					button(g, sx + 6 + rw - 44, y + 31, 38, 14, "Remove", RED, () -> {
						Market.removeListing(l.id);
						marketNotice = "Listing removed";
						marketNoticeAt = System.currentTimeMillis();
					});
				} else {
					button(g, sx + 6 + rw - 44, y + 31, 38, 14, "Order", BLUE, () -> {
						marketOrderListingId = l.id;
						marketOrderQty = 1;
						marketOrderNote = "";
					});
				}
			}
			y += 54;
		}
	}

	private void drawMarketSell(GuiGraphicsExtractor g, int areaT, int areaB) {
		int rw = sw - 12;
		int y = areaT - scroll;
		// Pick from inventory
		txt(g, "Pick from inventory:", sx + 8, y + 2, GRAY);
		y += 12;
		var player = Minecraft.getInstance().player;
		int shown = 0;
		if (player != null) {
			var inv = player.getInventory();
			for (int i = 0; i < inv.getContainerSize() && shown < 6; i++) {
				var st = inv.getItem(i);
				if (st.isEmpty()) {
					continue;
				}
				String name = st.getHoverName().getString();
				String itemId = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(st.getItem()).toString();
				int count = st.getCount();
				int bx = sx + 6 + (shown % 2) * ((rw - 4) / 2 + 4);
				int by = y + (shown / 2) * 17;
				int bw2 = (rw - 4) / 2;
				Ui.rr(g, bx, by, bw2, 15, 4, CARD);
				txt(g, fit(count + "x " + name, bw2 - 8), bx + 4, by + 4, WHITE);
				hit(bx, by, bw2, 15, () -> {
					marketTitle = name;
					marketItemId = itemId;
					marketQty = count;
				});
				shown++;
			}
		}
		if (shown == 0) {
			txt(g, "(Inventory empty - type below)", sx + 8, y + 2, GRAY);
			y += 14;
		} else {
			y += ((shown + 1) / 2) * 17 + 4;
		}
		// Fields
		Ui.rr(g, sx + 6, y, rw, 16, 5, CARD);
		txt(g, fit(marketTitle.isEmpty() ? "Item / Title (tap)" : marketTitle, rw - 10), sx + 10, y + 4, marketTitle.isEmpty() ? GRAY : WHITE);
		hit(sx + 6, y, rw, 16, () -> beginMarketEdit("title", marketTitle));
		y += 20;

		Ui.rr(g, sx + 6, y, rw - 54, 16, 5, CARD);
		txt(g, fit(marketPrice.isEmpty() ? "Price (e.g. 16 Diamonds)" : marketPrice, rw - 62), sx + 10, y + 4, marketPrice.isEmpty() ? GRAY : GREEN);
		hit(sx + 6, y, rw - 54, 16, () -> beginMarketEdit("price", marketPrice));
		button(g, sx + 6 + rw - 50, y, 15, 16, "-", 0xFF3A3A3C, () -> marketQty = Math.max(1, marketQty - 1));
		ctxt(g, String.valueOf(marketQty), sx + 6 + rw - 25, y + 4, WHITE);
		button(g, sx + 6 + rw - 15, y, 15, 16, "+", 0xFF3A3A3C, () -> marketQty = Math.min(999, marketQty + 1));
		y += 20;

		Ui.rr(g, sx + 6, y, rw, 16, 5, CARD);
		txt(g, fit(marketDesc.isEmpty() ? "Short description (optional)" : marketDesc, rw - 10), sx + 10, y + 4, marketDesc.isEmpty() ? GRAY : WHITE);
		hit(sx + 6, y, rw, 16, () -> beginMarketEdit("desc", marketDesc));
		y += 22;

		button(g, sx + 6, y, rw, 18, "Publish Listing", GREEN, () -> {
			commitMarketField();
			Market.Listing l = Market.publish(marketTitle, marketItemId, marketQty, marketPrice, marketDesc);
			if (l != null) {
				marketTitle = "";
				marketItemId = "";
				marketPrice = "";
				marketDesc = "";
				marketQty = 1;
				marketNotice = "Published " + l.title + "!";
				marketNoticeAt = System.currentTimeMillis();
				marketTab = 0;
			} else {
				marketNotice = "Enter item title & price";
				marketNoticeAt = System.currentTimeMillis();
			}
		});
		int totalH = (y + 26) - (areaT - scroll);
		scroll = Math.max(0, Math.min(scroll, Math.max(0, totalH - (areaB - areaT))));
	}

	private void drawMarketOrders(GuiGraphicsExtractor g, int areaT, int areaB) {
		List<Market.Order> list = Market.orders();
		if (list.isEmpty()) {
			ctxt(g, "No orders yet", sx + sw / 2, areaT + 30, GRAY);
			return;
		}
		int rw = sw - 12;
		int totalH = list.size() * 64;
		scroll = Math.max(0, Math.min(scroll, Math.max(0, totalH - (areaB - areaT))));
		int y = areaT - scroll;
		String me = PhoneNet.me();
		for (Market.Order o : list) {
			if (y + 60 >= areaT && y <= areaB) {
				boolean amSeller = o.seller.equalsIgnoreCase(me);
				String other = amSeller ? o.buyer : o.seller;
				int stCol = Market.ST_COMPLETED.equals(o.status) ? GREEN : Market.ST_DECLINED.equals(o.status) ? RED : Market.ST_READY.equals(o.status) ? ORANGE : BLUE;
				Ui.rr(g, sx + 6, y, rw, 60, 6, CARD);
				txt(g, fit(o.qty + "x " + o.title, rw - 54), sx + 11, y + 4, WHITE);
				rtxt(g, o.status, sx + 6 + rw - 6, y + 4, stCol);
				txt(g, fit((amSeller ? "Buyer: " : "Seller: ") + other + " | " + o.price, rw - 12), sx + 11, y + 15, GRAY);
				if (!o.note.isEmpty()) {
					txt(g, fit("Note: " + o.note, rw - 12), sx + 11, y + 26, GRAY);
				}
				int bx = sx + 10;
				int by = y + 41;
				if (amSeller) {
					if (Market.ST_PENDING.equals(o.status)) {
						button(g, bx, by, 34, 14, "Accept", GREEN, () -> Market.updateOrderStatus(o.id, Market.ST_ACCEPTED));
						bx += 36;
						button(g, bx, by, 34, 14, "Decline", RED, () -> Market.updateOrderStatus(o.id, Market.ST_DECLINED));
						bx += 36;
					} else if (Market.ST_ACCEPTED.equals(o.status)) {
						button(g, bx, by, 32, 14, "Ready", ORANGE, () -> Market.updateOrderStatus(o.id, Market.ST_READY));
						bx += 34;
						button(g, bx, by, 32, 14, "Done", GREEN, () -> Market.updateOrderStatus(o.id, Market.ST_COMPLETED));
						bx += 34;
					} else if (Market.ST_READY.equals(o.status)) {
						button(g, bx, by, 40, 14, "Complete", GREEN, () -> Market.updateOrderStatus(o.id, Market.ST_COMPLETED));
						bx += 42;
					}
				}
				if (!other.equalsIgnoreCase(me)) {
					button(g, sx + 6 + rw - 58, by, 26, 14, "Msg", BLUE, () -> {
						peer = other;
						back = Page.MARKET;
						go(Page.THREAD);
					});
					button(g, sx + 6 + rw - 30, by, 26, 14, "Map", 0xFF30D158, () -> {
						FindMy.request(other);
						go(Page.FINDMY);
					});
				}
			}
			y += 64;
		}
	}

	private void drawFeed(GuiGraphicsExtractor g) {
		header(g, "Social", Page.HOME, "Home");
		button(g, sx + sw - 74, sy + 12, 30, 14, "Sync", 0xFF3A3A3C, () -> Feed.requestSync(true));
		button(g, sx + sw - 40, sy + 12, 34, 14, "+ Post", BLUE, () -> {
			photoSrc = false;
			loadPhotoList();
			go(Page.FEEDNEW);
		});
		int gt = top + 2;
		int areaB = feedComment != null ? bot - 24 : bot;
		List<Feed.Post> posts = Feed.feed();
		if (posts.isEmpty()) {
			ctxt(g, "No posts yet", sx + sw / 2, gt + 40, GRAY);
			ctxt(g, "Tap + Post to share a photo", sx + sw / 2, gt + 52, GRAY);
		}
		int iw = sw - 12;
		// heights
		int total = 0;
		for (Feed.Post p : posts) {
			total += postHeight(p, iw);
		}
		int max = Math.max(0, total - (areaB - gt));
		scroll = Math.max(0, Math.min(scroll, max));
		g.enableScissor(sx, gt, sx + sw, areaB);
		clipT = gt;
		clipB = areaB;
		int y = gt - scroll;
		for (Feed.Post p : posts) {
			int h = postHeight(p, iw);
			if (y + h >= gt && y <= areaB) {
				drawPost(g, p, sx + 6, y, iw);
			}
			y += h;
		}
		g.disableScissor();
		clipT = 0;
		clipB = height;
		if (feedComment != null) {
			int iy = bot - 22;
			Ui.rr(g, sx + 6, iy, sw - 40, 18, 9, 0xFF2C2C2E);
			input.setVisible(true);
			input.setTextColor(WHITE);
			input.setX(sx + 12);
			input.setY(iy + 5);
			input.setWidth(sw - 52);
			button(g, sx + sw - 32, iy, 26, 18, "Send", BLUE, this::sendFeedComment);
		}
	}

	private int postHeight(Feed.Post p, int iw) {
		int h = 16 + iw + 6;
		if (p.caption != null && !p.caption.isEmpty()) {
			h += 11 * wrapLines(p.caption, iw - 4);
		}
		h += 16;
		h += 10 * Math.min(3, p.comments.size());
		return h + 8;
	}

	private int wrapLines(String s, int w) {
		Font f = Minecraft.getInstance().font;
		return Math.max(1, Math.min(3, f.split(Component.literal(s), w).size()));
	}

	private void drawPost(GuiGraphicsExtractor g, Feed.Post p, int x, int y, int iw) {
		Font f = Minecraft.getInstance().font;
		face(g, p.author, x, y, 12);
		txt(g, p.mine ? "You" : p.author, x + 16, y + 2, WHITE);
		rtxt(g, FindMy.ago(p.time), x + iw, y + 2, GRAY);
		int iy = y + 16;
		Ui.rr(g, x, iy, iw, iw, 4, 0xFF111114);
		Path img = Feed.imageOf(p);
		if (img != null) {
			Ver.Img t = feedImg(img);
			if (t.id() != null) {
				float k = Math.max(iw / (float) t.w(), iw / (float) t.h());
				int dw = Math.max(1, (int) (t.w() * k)), dh = Math.max(1, (int) (t.h() * k));
				g.enableScissor(x, iy, x + iw, iy + iw);
				Ver.draw(g, t, x + (iw - dw) / 2, iy + (iw - dh) / 2, dw, dh);
				g.disableScissor();
			}
		} else {
			ctxt(g, "Loading photo...", x + iw / 2, iy + iw / 2 - 4, GRAY);
		}
		int ty = iy + iw + 6;
		boolean liked = p.liked();
		txt(g, (liked ? "Liked " : "Like ") + p.likes.size(), x, ty, liked ? 0xFFFF375F : WHITE);
		hit(x, ty - 2, 46, 13, () -> Feed.toggleLike(p));
		txt(g, "Comment" + (p.comments.isEmpty() ? "" : " (" + p.comments.size() + ")"), x + 54, ty, BLUE);
		hit(x + 54, ty - 2, 70, 13, () -> {
			feedComment = p;
			if (input != null) {
				input.setValue("");
				setFocused(input);
				input.setFocused(true);
			}
		});
		ty += 16;
		if (p.caption != null && !p.caption.isEmpty()) {
			int n = 0;
			for (var line : f.split(Component.literal((p.mine ? "You" : p.author) + " " + p.caption), iw - 4)) {
				if (n++ >= 3) {
					break;
				}
				g.text(f, line, x, ty, WHITE, false);
				ty += 11;
			}
		}
		int shown = 0;
		for (Feed.Comment c : p.comments) {
			if (shown >= 3) {
				break;
			}
			if (shown == 0 && p.comments.size() > 3) {
				continue;
			}
			txt(g, fit(c.author + ": " + c.text, iw - 2), x, ty, 0xFFD1D1D6);
			ty += 10;
			shown++;
		}
	}

	private void sendFeedComment() {
		if (feedComment != null && input != null) {
			Feed.comment(feedComment, input.getValue());
			input.setValue("");
		}
		feedComment = null;
		if (input != null) {
			input.setFocused(false);
		}
	}

	private void drawFeedNew(GuiGraphicsExtractor g) {
		header(g, "New post", Page.FEED, "Social");
		if (Photos.dirty) {
			loadPhotoList();
		}
		int segW = (sw - 16) / 2;
		button(g, sx + 6, top, segW, 14, "Phone", !photoSrc ? BLUE : 0xFF2C2C2E, () -> {
			photoSrc = false;
			scroll = 0;
			loadPhotoList();
		});
		button(g, sx + 10 + segW, top, segW, 14, "Screens", photoSrc ? BLUE : 0xFF2C2C2E, () -> {
			photoSrc = true;
			scroll = 0;
			loadPhotoList();
		});
		int gt = top + 20;
		if (photos.isEmpty()) {
			ctxt(g, "No photos yet", sx + sw / 2, gt + 30, GRAY);
			ctxt(g, "Take one with Camera", sx + sw / 2, gt + 42, GRAY);
			return;
		}
		int cols = 3, gap = 2;
		int cw = (sw - 8 - gap * (cols - 1)) / cols;
		int rowsN = (photos.size() + cols - 1) / cols;
		int max = Math.max(0, rowsN * (cw + gap) - (bot - gt));
		scroll = Math.max(0, Math.min(scroll, max));
		g.enableScissor(sx, gt, sx + sw, bot);
		clipT = gt;
		clipB = bot;
		boolean loaded = false;
		for (int i = 0; i < photos.size(); i++) {
			int ix = sx + 4 + (i % cols) * (cw + gap);
			int iy = gt + (i / cols) * (cw + gap) - scroll;
			if (iy + cw < gt || iy > bot) {
				continue;
			}
			Path p = photos.get(i);
			Ver.Img t = thumb(p, !loaded && !thumbs.containsKey(p));
			Ui.rr(g, ix, iy, cw, cw, 2, 0xFF111114);
			if (t != null) {
				drawFit(g, t, p, ix, iy, cw, cw);
			} else {
				loaded = true;
			}
			hit(ix, iy, cw, cw, () -> {
				feedPhoto = p;
				go(Page.FEEDCAP);
				if (input != null) {
					setFocused(input);
					input.setFocused(true);
				}
			});
		}
		g.disableScissor();
		clipT = 0;
		clipB = height;
	}

	private void drawFeedCap(GuiGraphicsExtractor g) {
		header(g, "New post", Page.FEEDNEW, "Photos");
		int iw = sw - 40;
		int iy = top + 4;
		if (feedPhoto != null) {
			Ver.Img t = feedImg(feedPhoto);
			Ui.rr(g, sx + 20, iy, iw, iw, 6, 0xFF111114);
			drawFit(g, t, feedPhoto, sx + 20, iy, iw, iw);
		}
		int cy = iy + iw + 8;
		Ui.rr(g, sx + 8, cy, sw - 16, 18, 6, 0xFF2C2C2E);
		if (input != null && input.getValue().isEmpty() && !input.isFocused()) {
			txt(g, "Write a caption...", sx + 14, cy + 5, GRAY);
		}
		input.setVisible(true);
		input.setTextColor(WHITE);
		input.setX(sx + 14);
			input.setY(cy + 5);
		input.setWidth(sw - 28);
		hit(sx + 8, cy, sw - 16, 18, () -> {
			setFocused(input);
			input.setFocused(true);
		});
		button(g, sx + 20, cy + 26, sw - 40, 18, "Share", BLUE, () -> {
			if (feedPhoto != null) {
				String err = Feed.post(feedPhoto, input == null ? "" : input.getValue());
				if (err != null) {
					say(err);
					return;
				}
			}
			go(Page.FEED);
		});
	}

	// ============================================================================================ Find My
	private void drawFindMy(GuiGraphicsExtractor g) {
		header(g, "Find My", Page.HOME, "Home");
		PhoneData pd = PhoneData.get();
		int y = top;
		// incoming requests
		for (FindMy.Req r : new ArrayList<>(FindMy.INCOMING)) {
			Ui.rr(g, sx + 6, y, sw - 12, 30, 6, 0xFF2C2C2E);
			txt(g, fit(r.from + " wants your location", sw - 20), sx + 10, y + 3, WHITE);
			button(g, sx + 10, y + 14, 44, 13, "Accept", 0xFF30D158, () -> FindMy.answer(r, true));
			button(g, sx + 58, y + 14, 44, 13, "Decline", 0xFF48484A, () -> FindMy.answer(r, false));
			y += 34;
		}
		// tracker for the selected friend
		FindMy.Loc sel = FindMy.selectedLoc();
		if (sel != null) {
			int h = 62;
			Ui.rr(g, sx + 6, y, sw - 12, h, 8, 0xFF1C1C1E);
			FindMy.arrow(g, sx + 34, y + h / 2, FindMy.relativeAngle(sel), 30f, 0xFF30D158);
			txt(g, sel.name, sx + 60, y + 6, WHITE);
			txt(g, (int) Math.round(FindMy.distance(sel)) + " m " + FindMy.compass(sel), sx + 60, y + 18, 0xFF30D158);
			txt(g, FindMy.dimName(sel.dim), sx + 60, y + 30, GRAY);
			txt(g, "Updated " + FindMy.ago(sel.received), sx + 60, y + 42, GRAY);
			y += h + 4;
		}
		// toggle: arrow on screen while the phone is down
		Ui.rr(g, sx + 6, y, sw - 12, 16, 6, 0xFF2C2C2E);
		txt(g, "Arrow when phone is down", sx + 10, y + 4, WHITE);
		boolean on = pd.findArrowHud;
		Ui.rr(g, sx + sw - 32, y + 3, 22, 10, 5, on ? 0xFF30D158 : 0xFF48484A);
		Ui.rr(g, on ? sx + sw - 20 : sx + sw - 31, y + 4, 8, 8, 4, WHITE);
		hit(sx + 6, y, sw - 12, 16, () -> {
			pd.findArrowHud = !pd.findArrowHud;
			pd.touch();
		});
		y += 20;
		if (!FindMy.SHARING_WITH.isEmpty()) {
			button(g, sx + 6, y, sw - 12, 14, "Stop sharing my location", 0xFFFF453A, FindMy::stopSharing);
			y += 18;
		}
		txt(g, "FRIENDS", sx + 10, y + 2, GRAY);
		y += 13;
		int gt = y;
		List<String> friends = new ArrayList<>(pd.friends.values());
		if (friends.isEmpty()) {
			ctxt(g, "No friends yet", sx + sw / 2, gt + 16, GRAY);
			return;
		}
		int rh = 30;
		int max = Math.max(0, friends.size() * rh - (bot - gt));
		scroll = Math.max(0, Math.min(scroll, max));
		g.enableScissor(sx, gt, sx + sw, bot);
		clipT = gt;
		clipB = bot;
		for (int i = 0; i < friends.size(); i++) {
			String n = friends.get(i);
			String k = PhoneData.key(n);
			int ry = gt + i * rh - scroll;
			if (ry + rh < gt || ry > bot) {
				continue;
			}
			boolean isSel = k.equals(FindMy.selected);
			Ui.rr(g, sx + 6, ry, sw - 12, rh - 3, 6, isSel ? 0xFF1E3A2A : 0xFF2C2C2E);
			face(g, n, sx + 9, ry + 5, 16);
			txt(g, n, sx + 29, ry + 3, WHITE);
			FindMy.Loc l = FindMy.LOCS.get(k);
			if (l != null) {
				String line = (int) l.x + ", " + (int) l.y + ", " + (int) l.z + "  " + FindMy.dimName(l.dim);
				txt(g, fit(line, sw - 80), sx + 29, ry + 14, 0xFFD1D1D6);
				rtxt(g, FindMy.ago(l.received), sx + sw - 10, ry + 3, GRAY);
				hit(sx + 6, ry, sw - 12, rh - 3, () -> FindMy.selected = isSel ? null : k);
			} else {
				String st = FindMy.PENDING.containsKey(k) ? "Waiting..." : FindMy.DECLINED.containsKey(k) ? "Declined" : "";
				txt(g, st.isEmpty() ? (PhoneNet.online(n) ? "Online" : "Offline") : st, sx + 29, ry + 14, GRAY);
				button(g, sx + sw - 58, ry + 7, 48, 13, "Request", BLUE, () -> FindMy.request(n));
			}
		}
		g.disableScissor();
		clipT = 0;
		clipB = height;
	}

	// ============================================================================================ Settings
	private void drawSettings(GuiGraphicsExtractor g) {
		header(g, "Settings", Page.HOME, "Home");
		PhoneData pd = PhoneData.get();
		List<Row> rows = new ArrayList<>();
		rows.add(section("ALERTS"));
		rows.add(switchRow("Notifications", pd.toasts, () -> {
			pd.toasts = !pd.toasts;
			pd.touch();
		}));
		rows.add(switchRow("Sounds", pd.sounds, () -> {
			pd.sounds = !pd.sounds;
			pd.touch();
		}));
		rows.add(section("DISPLAY"));
		rows.add(switchRow("24-hour time", pd.use24h, () -> {
			pd.use24h = !pd.use24h;
			pd.touch();
		}));
		rows.add(switchRow("Light Messages", pd.msgLight, () -> {
			pd.msgLight = !pd.msgLight;
			pd.touch();
		}));
		rows.add(switchRow("Skip lock screen", pd.skipLock, () -> {
			pd.skipLock = !pd.skipLock;
			pd.touch();
		}));
		rows.add(new Row(34, (gg, rx, ry, rw) -> {
			Ui.rr(gg, rx, ry + 1, rw, 32, 5, CARD);
			txt(gg, "Wallpaper", rx + 6, ry + 5, WHITE);
			int sz = 14;
			for (int i = 0; i < WALLPAPERS.length; i++) {
				int wx = rx + 6 + i * (sz + 6);
				int wy = ry + 16;
				Ui.rr(gg, wx - 1, wy - 1, sz + 2, sz + 2, 4, pd.wallpaper == i ? WHITE : CARD);
				Ui.rr(gg, wx, wy, sz, sz, 3, WALLPAPERS[i][0]);
				gg.fillGradient(wx + 1, wy + sz / 2, wx + sz - 1, wy + sz - 1, WALLPAPERS[i][0], WALLPAPERS[i][1]);
				int idx = i;
				hit(wx, wy, sz, sz, () -> {
					pd.wallpaper = idx;
					pd.touch();
				});
			}
		}));
		rows.add(switchRow("Full-screen phone", pd.fullscreen, () -> {
			pd.fullscreen = !pd.fullscreen;
			pd.touch();
			if (pd.fullscreen) {
				Held.lower();
			}
		}));
		rows.add(new Row(34, (gg, rx, ry, rw) -> {
			Ui.rr(gg, rx, ry + 1, rw, 32, 5, CARD);
			txt(gg, "Colour: " + PHONE_COLOR_NAMES[Math.floorMod(pd.phoneColor, 4)], rx + 6, ry + 5, WHITE);
			for (int i = 0; i < 4; i++) {
				int wx = rx + 6 + i * 20, wy = ry + 16;
				Ui.rr(gg, wx - 1, wy - 1, 16, 16, 8, pd.phoneColor == i ? WHITE : CARD);
				Ui.rr(gg, wx, wy, 14, 14, 7, PHONE_COLORS[i]);
				int idx = i;
				hit(wx, wy, 14, 14, () -> {
					pd.phoneColor = idx;
					pd.touch();
				});
			}
		}));
		rows.add(section("APPEARANCE"));
		rows.add(switchRow("Light mode (whole phone)", pd.lightMode, () -> {
			pd.lightMode = !pd.lightMode;
			pd.touch();
		}));
		rows.add(new Row(34, (gg, rx, ry, rw) -> {
			Ui.rr(gg, rx, ry + 1, rw, 32, 5, CARD);
			txt(gg, "Accent: " + ACCENT_NAMES[Math.floorMod(pd.accent, ACCENTS.length)], rx + 6, ry + 5, WHITE);
			for (int i = 0; i < ACCENTS.length; i++) {
				int wx = rx + 6 + i * 20, wy = ry + 16;
				Ui.rr(gg, wx - 1, wy - 1, 16, 16, 8, pd.accent == i ? WHITE : CARD);
				Ui.rr(gg, wx, wy, 14, 14, 7, ACCENTS[i]);
				int idx = i;
				hit(wx, wy, 14, 14, () -> {
					pd.accent = idx;
					pd.touch();
				});
			}
		}));
		rows.add(choiceRow("Text size", new String[] {"Small", "Normal", "Large"}, Math.floorMod(pd.textSize, 3), v -> pd.textSize = v));
		rows.add(new Row(40, (gg, rx, ry, rw) -> {
			Ui.rr(gg, rx, ry + 1, rw, 38, 5, CARD);
			String wp = pd.wallPhoto == null ? "" : pd.wallPhoto;
			txt(gg, fit(wp.isEmpty() ? "Wallpaper photo: none" : "Wallpaper photo: " + wp, rw - 12), rx + 6, ry + 5, WHITE);
			int bw3 = (rw - 12 - 9) / 4;
			button(gg, rx + 6, ry + 20, bw3, 14, "Photos", BLUE, () -> cycleWallPhoto(false, 1));
			button(gg, rx + 6 + (bw3 + 3), ry + 20, bw3, 14, "Shots", BLUE, () -> cycleWallPhoto(true, 1));
			button(gg, rx + 6 + 2 * (bw3 + 3), ry + 20, bw3, 14, "Prev", 0xFF48484A, () -> cycleWallPhoto(wallShotSrc, -1));
			button(gg, rx + 6 + 3 * (bw3 + 3), ry + 20, bw3, 14, "None", 0xFF48484A, () -> {
				pd.wallPhoto = "";
				pd.touch();
			});
		}));
		rows.add(section("SELFIE POSE"));
		rows.add(sliderRow("Left arm swing", pd.poseX, -3.0f, 0.5f, f2(pd.poseX), v -> pd.poseX = v));
		rows.add(sliderRow("Left arm turn", pd.poseY, -1.5f, 1.5f, f2(pd.poseY), v -> pd.poseY = v));
		rows.add(sliderRow("Left arm tilt", pd.poseZ, -1.5f, 1.5f, f2(pd.poseZ), v -> pd.poseZ = v));
		rows.add(section("SELFIE CAMERA"));
		rows.add(sliderRow("Distance in front", pd.camFwd, 0.5f, 2.5f, f2(pd.camFwd), v -> pd.camFwd = v));
		rows.add(sliderRow("Side offset", pd.camLeft, -1.0f, 1.0f, f2(pd.camLeft), v -> pd.camLeft = v));
		rows.add(sliderRow("Height", pd.camUp, -0.6f, 0.8f, f2(pd.camUp), v -> pd.camUp = v));
		rows.add(sliderRow("Look drop", pd.camDrop, -0.3f, 0.8f, f2(pd.camDrop), v -> pd.camDrop = v));
		rows.add(section("HELD PHONE"));
		rows.add(sliderRow("Left / right", pd.heldX, PhoneData.MIN_HELD_X, PhoneData.MAX_HELD_X, f2(pd.heldX), v -> {
			pd.heldX = v;
			pd.clampHeld();
		}));
		rows.add(sliderRow("Up / down", pd.heldUp, PhoneData.MIN_HELD_UP, PhoneData.MAX_HELD_UP, f2(pd.heldUp), v -> {
			pd.heldUp = v;
			pd.clampHeld();
		}));
		rows.add(sliderRow("Size", pd.heldSize, PhoneData.MIN_HELD_SIZE, PhoneData.MAX_HELD_SIZE, f2(pd.heldSize), v -> {
			pd.heldSize = v;
			pd.clampHeld();
		}));
		rows.add(actionRow("Reset Phone Position", BLUE, () -> {
			pd.resetHeldPosition();
			PhoneData.save();
		}));
		rows.add(actionRow("Reset pose, camera and held phone", 0xFF48484A, () -> {
			pd.poseX = -1.35f;
			pd.poseY = 0f;
			pd.poseZ = -0.25f;
			pd.camFwd = 1.05f;
			pd.camLeft = 0.32f;
			pd.camUp = 0.08f;
			pd.camDrop = 0.15f;
			pd.heldX = 21f;
			pd.heldUp = 8f;
			pd.heldSize = 0.68f;
			pd.touch();
			SelfieCam.applySettings();
		}));
		rows.add(actionRow("Reset appearance", 0xFF48484A, () -> {
			pd.wallpaper = 0;
			pd.phoneColor = 2;
			pd.msgLight = true;
			pd.use24h = false;
			pd.lightMode = false;
			pd.accent = 0;
			pd.textSize = 1;
			pd.wallPhoto = "";
			pd.touch();
			say("Appearance reset");
		}));
		rows.add(section("MESSAGES"));
		rows.add(actionRow("Message command: /" + PhoneData.WHISPER_CMDS[Math.floorMod(pd.whisperCmd, PhoneData.WHISPER_CMDS.length)], 0xFF48484A, () -> {
			pd.whisperCmd = (pd.whisperCmd + 1) % PhoneData.WHISPER_CMDS.length;
			pd.touch();
		}));
		rows.add(note("Texts travel as private messages with a hidden code. If your server uses another command, tap to change it."));
		rows.add(switchRow("Strict sender check", pd.strictSender, () -> {
			pd.strictSender = !pd.strictSender;
			pd.touch();
		}));
		rows.add(actionRow(confirmWipe ? "Tap again: delete all messages" : "Delete all messages", RED, () -> {
			if (confirmWipe) {
				pd.convs.clear();
				pd.touch();
				confirmWipe = false;
				say("Messages deleted");
			} else {
				confirmWipe = true;
			}
		}));
		rows.add(section("ABOUT"));
		rows.add(actionRow("More options...", 0xFF48484A, () -> Minecraft.getInstance().gui.setScreen(new PhoneSettingsScreen(this))));
		rows.add(note("Phone 1.0.0 by GLCHD and Grok. Friends only. No server mod needed. Blocked: " + pd.blocked.size()));
		if (!pd.blocked.isEmpty()) {
			for (Map.Entry<String, String> e : new ArrayList<>(pd.blocked.entrySet())) {
				String k = e.getKey();
				rows.add(person(e.getValue(), "blocked", GRAY, null, "Unblock", 0xFF48484A, () -> {
					pd.blocked.remove(k);
					pd.touch();
				}, null, 0, null));
			}
		}
		list(g, top, bot, rows);
	}

	// ============================================================================================ input
	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		double mx = event.x(), my = event.y();
		if (closingAt > 0 || trans != null) {
			return true;
		}
		if (event.button() == InputConstants.MOUSE_BUTTON_LEFT && page != Page.LOCK) {
			int bx = sx + sw / 2 - 24 - 8;
			if (mx >= bx && mx < bx + 64 && my >= sy + sh - 11 && my < sy + sh) {
				barDrag = true;
				barY = my;
				return true;
			}
		}
		if (event.button() != InputConstants.MOUSE_BUTTON_LEFT) {
			return super.mouseClicked(event, doubleClick);
		}
		// buttons and rows first (a text box region is also a hit that focuses it)
		for (int i = hits.size() - 1; i >= 0; i--) {
			Hit h = hits.get(i);
			if (mx >= h.x() && mx < h.x() + h.w() && my >= h.y() && my < h.y() + h.h()) {
				boolean inInput = input.isVisible() && mx >= input.getX() - 8 && mx < input.getX() + input.getWidth() + 8 && my >= input.getY() - 5 && my < input.getY() + 14;
				if (!inInput && input.isFocused()) {
					input.setFocused(false);
					setFocused(null);
				}
				h.run().run();
				return true;
			}
		}
		if (input.isFocused()) {
			input.setFocused(false);
			setFocused(null);
		}
		return true;
	}

	private boolean barDrag;
	private double barY;

	@Override
	public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
		if (sliderDrag != null) {
			sliderTo(event.x());
			return true;
		}
		if (barDrag && barY - event.y() > 14) {
			barDrag = false;
			homeButton();
			return true;
		}
		return super.mouseDragged(event, dx, dy);
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		if (sliderDrag != null) {
			sliderDrag = null;
			PhoneData.save();
			return true;
		}
		if (barDrag) {
			barDrag = false;
			homeButton();
			return true;
		}
		return super.mouseReleased(event);
	}

	@Override
	public boolean mouseScrolled(double mx, double my, double sxx, double syy) {
		int d = (int) Math.signum(syy) * 14;
		if (page == Page.THREAD) {
			threadScroll += d;
			threadScroll = Math.max(0, threadScroll);
		} else {
			scroll = Math.max(0, scroll - d);
		}
		return true;
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		int key = event.key();
		boolean typing = input != null && input.isFocused() && input.isVisible();
		if (typing) {
			if (key == InputConstants.KEY_ESCAPE) {
				input.setFocused(false);
				setFocused(null);
				return true;
			}
			if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER) {
				if (page == Page.THREAD) {
					sendMessage();
				} else if (page == Page.CONTACTS) {
					addFriend();
				} else if (page == Page.FEED) {
					sendFeedComment();
				} else if (page == Page.MARKET) {
					commitMarketField();
				}
				return true;
			}
			return super.keyPressed(event);
		}
		if (key == InputConstants.KEY_ESCAPE) {
			switch (page) {
				case LOCK, HOME -> onClose();
				case THREAD -> go(back);
				case PICK, CHATPHOTO -> go(Page.THREAD);
				case GROUPNEW -> go(Page.MESSAGES);
				case C4 -> go(Page.GAMES);
				case CONTACT -> go(Page.CONTACTS);
				case PHOTO -> go(Page.PHOTOS);
				case FEEDNEW, FINDMY -> go(Page.HOME);
				case FEEDCAP -> go(Page.FEEDNEW);
				case CAMSET -> go(Page.CAMERA);
				default -> go(Page.HOME);
			}
			return true;
		}
		if (PhoneClient.OPEN.matches(event)) {
			onClose();
			return true;
		}
		if (page == Page.LOCK && (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_SPACE)) {
			go(Page.HOME);
			return true;
		}
		if (page == Page.CALC) {
			if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER) {
				calcKey("=");
				return true;
			}
			if (key == InputConstants.KEY_BACKSPACE) {
				calcKey("C");
				return true;
			}
		}
		return super.keyPressed(event);
	}

	@Override
	public boolean charTyped(CharacterEvent event) {
		boolean typing = input != null && input.isFocused() && input.isVisible();
		if (!typing && page == Page.CALC) {
			int cp = event.codepoint();
			if (cp >= '0' && cp <= '9') {
				calcKey(String.valueOf((char) cp));
			} else if (cp == '+' || cp == '-' || cp == '/' || cp == '.') {
				calcKey(String.valueOf((char) cp));
			} else if (cp == '*' || cp == 'x') {
				calcKey("x");
			} else if (cp == '=') {
				calcKey("=");
			}
			return true;
		}
		return super.charTyped(event);
	}


	// ---- look-check hooks (client gametest only)
	void scrollByTest(int dy) {
		scroll += dy;
	}
	static int testLive = -1;
	static void testOpen(String pg, String who) {
		PhoneScreen s = current;
		if (s == null) {
			return;
		}
		if (who != null) {
			s.peer = who;
			s.back = Page.MESSAGES;
			s.gamePeer = who;
		}
		s.go(Page.valueOf(pg));
	}

	static void testOpenChatPhoto(int idx) {
		PhoneScreen s = current;
		if (s == null) {
			return;
		}
		PhoneData.Conv c = s.peerConv();
		int n = 0;
		for (PhoneData.Msg m : c.msgs) {
			if (m.img != null && !m.img.isEmpty() && n++ == idx) {
				s.openChatPhoto(m);
				return;
			}
		}
	}

	static void testCamMode(int m) {
		PhoneScreen s = current;
		if (s != null) {
			s.setCamMode(m);
		}
	}
}
