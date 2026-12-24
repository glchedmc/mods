package dev.glchd.redstonepinball.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.glchd.redstonepinball.client.ui.Ui;
import dev.glchd.redstonepinball.core.PinballConfig;
import dev.glchd.redstonepinball.core.PinballMatch;
import dev.glchd.redstonepinball.core.PinballTable;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import org.jspecify.annotations.Nullable;

/**
 * Arcade Redstone Pinball cabinet: renders the full PinballTable (playfield, glowing redstone pop bumpers, slingshots,
 * drop targets, spinner, Kickback, flippers, steel balls with motion trail, spring plunger) beside an LED scoreboard.
 * Also hosts the Online 1v1 Score Battle with the opponent's live score.
 */
public class PinballScreen extends Screen {
	static final int LED = 0xFFFF3B30;
	static final int LED_DIM = 0xFF5A1410;
	static final int GOLD = 0xFFF2C14E;
	static final int REDSTONE = 0xFFE0241B;

	static final class Hit {
		final int x, y, w, h;
		final Runnable action;
		Hit(int x, int y, int w, int h, Runnable action) { this.x = x; this.y = y; this.w = w; this.h = h; this.action = action; }
		boolean contains(double mx, double my) { return mx >= x && mx < x + w && my >= y && my < y + h; }
	}

	static final class Popup {
		final String text;
		final double x, y;
		double age;
		final int color;
		Popup(String text, double x, double y, int color) { this.text = text; this.x = x; this.y = y; this.color = color; }
	}

	final @Nullable Screen parent;
	final boolean onlineMode;
	final List<Hit> hits = new ArrayList<>();
	final List<Popup> popups = new ArrayList<>();
	int mouseX, mouseY;
	double scale = 1, ox, oy;
	long lastFrame = System.nanoTime();
	boolean paused;
	boolean recorded;
	boolean newBest;
	boolean leftHeld, rightHeld, plungerHeld;
	boolean nudgeWasDown;
	int combo, maxCombo;
	double comboTimer;
	int maxBalls = 1;
	int maxMultiplier = 1;
	long lastSentScore = -1;
	int lastSentBall = -1;
	long lastSyncMs;
	double attract;
	String banner = "";
	double bannerTimer;
	int bannerColor = GOLD;

	public PinballScreen(@Nullable Screen parent) {
		this(parent, false);
	}

	public PinballScreen(@Nullable Screen parent, boolean onlineMode) {
		super(Component.literal("Redstone Pinball"));
		this.parent = parent;
		this.onlineMode = onlineMode;
	}

	static PinballConfig cfg() { return RedstonePinballClient.config(); }

	@Nullable PinballTable table() {
		if (onlineMode) {
			PinballMatch m = PinballOnline.match;
			return m == null ? null : m.mine;
		}
		return RedstonePinballClient.game();
	}

	static void sound(net.minecraft.sounds.SoundEvent s, float pitch, float vol) {
		if (!cfg().soundEffects) return;
		try { Ver.ui(s, pitch, vol); } catch (Exception ignored) { }
	}

	static void click(float pitch) { sound(SoundEvents.UI_BUTTON_CLICK.value(), pitch, 0.35f); }

	// ------------------------------------------------------------------ flow
	void newGame() {
		if (onlineMode) return;
		RedstonePinballClient.newGame();
		resetCounters();
		click(1.2f);
	}

	void resetCounters() {
		recorded = false;
		newBest = false;
		combo = maxCombo = 0;
		comboTimer = 0;
		maxBalls = 1;
		maxMultiplier = 1;
		paused = false;
		popups.clear();
	}

	void advance() {
		long now = System.nanoTime();
		double dt = Math.min(0.1, (now - lastFrame) / 1e9);
		lastFrame = now;
		attract += dt;
		if (onlineMode && PinballOnline.match == null) {
			Minecraft.getInstance().gui.setScreen(new PinballOnlineScreen(parent));
			return;
		}
		PinballTable t = table();
		if (t == null) return;

		boolean l = down(InputConstants.KEY_A) || down(InputConstants.KEY_LEFT) || down(InputConstants.KEY_LSHIFT);
		boolean r = down(InputConstants.KEY_D) || down(InputConstants.KEY_RIGHT) || down(InputConstants.KEY_RSHIFT);
		boolean p = down(InputConstants.KEY_SPACE) || down(InputConstants.KEY_DOWN);
		boolean n = down(InputConstants.KEY_W) || down(InputConstants.KEY_UP);
		if (paused || t.phase == PinballTable.Phase.GAME_OVER) { l = r = p = false; n = false; }
		t.setLeft(l);
		t.setRight(r);
		t.setPlunger(p);
		if (n && !nudgeWasDown && !paused && cfg().nudgeEnabled) t.nudge(0);
		nudgeWasDown = n;
		leftHeld = l;
		rightHeld = r;
		plungerHeld = p;

		if (!paused) {
			t.update(dt);
			for (PinballTable.Event e : t.drainEvents()) onEvent(t, e);
			comboTimer = Math.max(0, comboTimer - dt);
			if (comboTimer == 0) combo = 0;
			for (int i = popups.size() - 1; i >= 0; i--) {
				Popup q = popups.get(i);
				q.age += dt;
				if (q.age > 1.1) popups.remove(i);
			}
			bannerTimer = Math.max(0, bannerTimer - dt);
		}
		maxBalls = Math.max(maxBalls, t.balls.size());
		maxMultiplier = Math.max(maxMultiplier, t.multiplier());

		if (t.phase == PinballTable.Phase.GAME_OVER && !recorded) recordEnd(t);
		if (onlineMode) onlineTick(t);
	}

	void recordEnd(PinballTable t) {
		recorded = true;
		if (onlineMode) {
			PinballOnline.reportFinish();
			return;
		}
		PinballConfig c = cfg();
		newBest = c.recordGame(t.score, maxCombo, maxBalls > 1 ? maxBalls : 0, maxMultiplier);
		RedstonePinballClient.saveConfig();
		sound(SoundEvents.PLAYER_LEVELUP, newBest ? 1.2f : 0.8f, 0.6f);
	}

	void onlineTick(PinballTable t) {
		PinballMatch m = PinballOnline.match;
		if (m == null) return;
		long now = System.currentTimeMillis();
		if (!m.meDone() && now - lastSyncMs > 700 && (t.score != lastSentScore || t.ballNumber != lastSentBall)) {
			lastSyncMs = now;
			lastSentScore = t.score;
			lastSentBall = t.ballNumber;
			PinballOnline.sendProgress();
		}
		if (m.meDone()) PinballOnline.reportFinish();
		if (m.oppLeft && !m.meDone() && bannerTimer <= 0 && !banner.endsWith("left the battle")) showBanner(m.opponent + " left the battle", Ui.C_WARN, 3);
		if (m.bothDone() && !m.recorded) {
			m.recorded = true;
			int r = m.decide();
			PinballConfig c = cfg();
			c.recordOnline(r, t.score, maxCombo, maxBalls > 1 ? maxBalls : 0);
			RedstonePinballClient.saveConfig();
			if (r > 0) sound(SoundEvents.PLAYER_LEVELUP, 1.0f, 0.7f);
		}
	}

	void showBanner(String text, int color, double seconds) {
		banner = text;
		bannerColor = color;
		bannerTimer = seconds;
	}

	void onEvent(PinballTable t, PinballTable.Event e) {
		switch (e.type) {
			case LAUNCH -> sound(SoundEvents.PISTON_EXTEND, 1.4f, 0.6f);
			case FLIPPER -> sound(SoundEvents.UI_BUTTON_CLICK.value(), 0.7f, 0.3f);
			case BUMPER -> { sound(SoundEvents.NOTE_BLOCK_BELL.value(), 1.3f + 0.1f * t.multiplierIndex, 0.7f); hit(e); }
			case SLING -> { sound(SoundEvents.PISTON_CONTRACT, 1.8f, 0.45f); hit(e); }
			case TARGET -> { sound(SoundEvents.NOTE_BLOCK_HAT.value(), 1.2f, 0.6f); hit(e); }
			case LANE -> { sound(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.4f, 0.6f); hit(e); }
			case SPINNER -> { sound(SoundEvents.NOTE_BLOCK_HAT.value(), 1.9f, 0.4f); hit(e); }
			case MULTIPLIER -> { sound(SoundEvents.PLAYER_LEVELUP, 1.5f, 0.5f); showBanner(e.text, GOLD, 2); }
			case TARGETS_DONE -> sound(SoundEvents.NOTE_BLOCK_CHIME.value(), 1.0f, 0.7f);
			case MULTIBALL -> { sound(SoundEvents.PLAYER_LEVELUP, 0.9f, 0.7f); showBanner(e.text, 0xFFB06BFF, 2.5); }
			case KICKBACK -> { sound(SoundEvents.FIREWORK_ROCKET_LAUNCH, 1.2f, 0.6f); showBanner("KICKBACK!", REDSTONE, 1.5); }
			case SAVE -> { sound(SoundEvents.EXPERIENCE_ORB_PICKUP, 0.8f, 0.7f); showBanner("BALL SAVED!", Ui.C_GOOD, 1.6); }
			case DRAIN -> { sound(SoundEvents.VILLAGER_NO, 0.7f, 0.6f); combo = 0; }
			case BALL_START -> { if (t.ballNumber > 1) showBanner("Ball " + t.ballNumber, Ui.C_TEXT, 1.4); }
			case TILT_WARN -> { sound(SoundEvents.NOTE_BLOCK_BASS.value(), 0.6f, 0.8f); showBanner(e.text, Ui.C_WARN, 1.2); }
			case TILT -> { sound(SoundEvents.NOTE_BLOCK_BASS.value(), 0.5f, 1.0f); showBanner("TILT!", Ui.C_BAD, 2.5); }
			case GAME_OVER -> showBanner("GAME OVER", LED, 3);
			case POST -> sound(SoundEvents.UI_BUTTON_CLICK.value(), 1.6f, 0.2f);
			case GATE -> sound(SoundEvents.UI_BUTTON_CLICK.value(), 1.3f, 0.2f);
			default -> { }
		}
	}

	/** Scoring event: bump the combo and add a floating popup. */
	void hit(PinballTable.Event e) {
		combo = comboTimer > 0 ? combo + 1 : 1;
		comboTimer = 2.5;
		maxCombo = Math.max(maxCombo, combo);
		if (e.text != null) popups.add(new Popup(e.text, e.x, e.y, combo >= 5 ? GOLD : 0xFFFFFFFF));
	}

	static boolean down(int key) {
		try { return InputConstants.isKeyDown(key); } catch (Throwable t) { return false; }
	}

	// ------------------------------------------------------------------ input
	@Override
	public boolean isPauseScreen() { return false; }

	@Override
	public void onClose() {
		releaseAll();
		RedstonePinballClient.saveConfig();
		if (onlineMode) Minecraft.getInstance().gui.setScreen(new PinballOnlineScreen(parent));
		else Minecraft.getInstance().gui.setScreen(parent);
	}

	void releaseAll() {
		PinballTable t = table();
		if (t != null) { t.setLeft(false); t.setRight(false); t.setPlunger(false); }
	}

	@Override
	public void removed() {
		releaseAll();
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		int k = event.key();
		PinballTable t = table();
		if (k == InputConstants.KEY_ESCAPE) {
			if (paused) { paused = false; return true; }
			onClose();
			return true;
		}
		if (k == InputConstants.KEY_P) {
			if (t != null && t.phase != PinballTable.Phase.GAME_OVER) { paused = !paused; releaseAll(); click(paused ? 0.8f : 1.2f); }
			return true;
		}
		if (k == InputConstants.KEY_RETURN || k == InputConstants.KEY_NUMPADENTER) {
			if (t != null && t.phase == PinballTable.Phase.GAME_OVER && !onlineMode) newGame();
			return true;
		}
		if (k == InputConstants.KEY_SPACE || k == InputConstants.KEY_DOWN || k == InputConstants.KEY_A || k == InputConstants.KEY_D
			|| k == InputConstants.KEY_LEFT || k == InputConstants.KEY_RIGHT || k == InputConstants.KEY_LSHIFT || k == InputConstants.KEY_RSHIFT
			|| k == InputConstants.KEY_W || k == InputConstants.KEY_UP) {
			return true;
		}
		return super.keyPressed(event);
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
			for (int i = hits.size() - 1; i >= 0; i--) {
				Hit h = hits.get(i);
				if (h.contains(event.x(), event.y())) { h.action.run(); return true; }
			}
			// click on the plunger lane pulls the plunger while held is not possible; treat a click as a medium launch
			PinballTable t = table();
			if (t != null && t.waitingForPlunger() && !paused) {
				t.setPlunger(true);
				t.plungerPull = Math.max(t.plungerPull, 0.7);
				t.setPlunger(false);
				return true;
			}
		}
		return super.mouseClicked(event, doubleClick);
	}

	// ------------------------------------------------------------------ drawing helpers
	double sx(double x) { return ox + x * scale; }
	double sy(double y) { return oy + y * scale; }

	static void disc(GuiGraphicsExtractor g, double cx, double cy, double r, int color) {
		int ri = (int) Math.ceil(r);
		for (int dy = -ri; dy < ri; dy++) {
			double yy = dy + 0.5;
			double hw = r * r - yy * yy;
			if (hw <= 0) continue;
			hw = Math.sqrt(hw);
			int x0 = (int) Math.round(cx - hw), x1 = (int) Math.round(cx + hw);
			if (x1 > x0) g.fill(x0, (int) Math.floor(cy + dy), x1, (int) Math.floor(cy + dy) + 1, color);
		}
	}

	static void ring(GuiGraphicsExtractor g, double cx, double cy, double r, double thick, int color) {
		int ri = (int) Math.ceil(r);
		double inner = Math.max(0, r - thick);
		for (int dy = -ri; dy < ri; dy++) {
			double yy = dy + 0.5;
			double hw = r * r - yy * yy;
			if (hw <= 0) continue;
			hw = Math.sqrt(hw);
			double ih = inner * inner - yy * yy;
			int y = (int) Math.floor(cy + dy);
			if (ih <= 0) {
				g.fill((int) Math.round(cx - hw), y, (int) Math.round(cx + hw), y + 1, color);
			} else {
				ih = Math.sqrt(ih);
				g.fill((int) Math.round(cx - hw), y, (int) Math.round(cx - ih), y + 1, color);
				g.fill((int) Math.round(cx + ih), y, (int) Math.round(cx + hw), y + 1, color);
			}
		}
	}

	/** Thick line from (x1,y1) to (x2,y2) with rounded caps, in screen pixels. */
	static void line(GuiGraphicsExtractor g, double x1, double y1, double x2, double y2, double width, int color) {
		double dx = x2 - x1, dy = y2 - y1;
		double len = Math.hypot(dx, dy);
		if (len < 0.01) { disc(g, x1, y1, width / 2, color); return; }
		g.pose().pushMatrix();
		g.pose().translate((float) x1, (float) y1);
		g.pose().rotate((float) Math.atan2(dy, dx));
		int hw = Math.max(1, (int) Math.round(width / 2));
		g.fill(0, -hw, (int) Math.round(len) + 1, hw, color);
		g.pose().popMatrix();
		disc(g, x1, y1, width / 2, color);
		disc(g, x2, y2, width / 2, color);
	}

	void wall(GuiGraphicsExtractor g, double x1, double y1, double x2, double y2, double width, int color) {
		line(g, sx(x1), sy(y1), sx(x2), sy(y2), Math.max(1, width * scale), color);
	}

	void centered(GuiGraphicsExtractor g, String s, int cx, int y, int color) {
		g.text(font, s, cx - font.width(s) / 2, y, color, false);
	}

	String trim(String s, int w) {
		return font.width(s) <= w ? s : font.plainSubstrByWidth(s, w - 6) + "..";
	}

	int button(GuiGraphicsExtractor g, int x, int y, int w, int h, String label, @Nullable Runnable action, int style) {
		boolean enabled = action != null;
		boolean hov = enabled && mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + h;
		int fill = style == 1 ? Ui.C_ACCENT : style == 2 ? 0xFF2F6B3A : style == 3 ? 0xFF6B2F35 : 0xFF22222E;
		if (hov) fill = Ui.mix(fill, 0xFFFFFFFF, 0.15f);
		if (!enabled) fill = 0xFF1A1A22;
		Ui.rrb(g, x, y, w, h, 4, fill, Ui.C_CARD_BORDER);
		String lab = trim(label, w - 4);
		g.text(font, lab, x + (w - font.width(lab)) / 2, y + (h - 8) / 2, enabled ? Ui.C_TEXT : 0xFF5A5A6C, false);
		if (enabled) hits.add(new Hit(x, y, w, h, action));
		return x + w;
	}

	static String fmt(long v) {
		return String.format(java.util.Locale.ROOT, "%,d", v);
	}

	// ------------------------------------------------------------------ main render
	@Override
	public void extractBackground(GuiGraphicsExtractor g) { int mx = g.mouseX(); int my = g.mouseY(); float a = g.partialTicks();
		mouseX = mx;
		mouseY = my;
		hits.clear();
		advance();
		g.fill(0, 0, width, height, 0xC0050509);
		PinballTable t = table();
		if (t == null) return;

		int margin = 4;
		int top = margin;
		double availH = height - 2 * margin;
		int sideW = Math.max(118, Math.min(170, width / 3));
		double sc = Math.min(availH / (PinballTable.H + 6), (width - sideW - 3 * margin - 6) / (PinballTable.W + 6));
		scale = Math.max(0.2, sc);
		int cabW = (int) Math.round((PinballTable.W + 6) * scale);
		int cabH = (int) Math.round((PinballTable.H + 6) * scale);
		int totalW = cabW + margin + sideW;
		int cx0 = Math.max(margin, (width - totalW) / 2);
		int cy0 = (int) ((height - cabH) / 2.0);
		ox = cx0 + 3 * scale;
		oy = cy0 + 3 * scale;

		// cabinet frame
		Ui.rrb(g, cx0 - 2, cy0 - 2, cabW + 4, cabH + 4, 6, 0xFF1A0E12, 0xFF5A1A1A);
		drawPlayfield(g, t);
		drawSide(g, t, cx0 + cabW + margin, cy0, sideW, cabH);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g) {
		super.extractRenderState(g);
	}

	void drawPlayfield(GuiGraphicsExtractor g, PinballTable t) {
		int x0 = (int) Math.floor(sx(0)), y0 = (int) Math.floor(sy(0));
		int x1 = (int) Math.ceil(sx(PinballTable.W)), y1 = (int) Math.ceil(sy(PinballTable.H));
		g.enableScissor(x0 - 1, y0 - 1, x1 + 1, y1 + 1);
		// deepslate-dark playfield with faint redstone dust grid
		g.fill(x0 - 1, y0 - 1, x1 + 1, y1 + 1, 0xFF12101A);
		int step = Math.max(6, (int) Math.round(24 * scale));
		for (int yy = y0; yy < y1; yy += step) {
			for (int xx = x0 + ((yy / step) % 2) * step / 2; xx < x1; xx += step) {
				g.fill(xx, yy, xx + 1, yy + 1, 0xFF2A1620);
			}
		}

		// inlanes / outlanes tint
		drawZones(g, t);

		// walls and guides
		for (PinballTable.Seg s : t.segs) {
			switch (s.kind) {
				case 0 -> {
					wall(g, s.ax, s.ay, s.bx, s.by, 5.0, 0xFF3A3A48);
					wall(g, s.ax, s.ay, s.bx, s.by, 2.6, 0xFFB8B8C8);
				}
				case 3 -> {
					wall(g, s.ax, s.ay, s.bx, s.by, 3.6, 0xFF2C2C3A);
					wall(g, s.ax, s.ay, s.bx, s.by, 1.8, 0xFF8A8AA0);
				}
				case 1 -> {
					double fl = s.id == 0 ? t.slingFlashL : t.slingFlashR;
					int c = Ui.mix(0xFFE8E8F0, 0xFFFF5A3C, (float) fl);
					wall(g, s.ax, s.ay, s.bx, s.by, 4.5 + 2 * fl, Ui.withAlpha(REDSTONE, (int) (90 + 150 * fl)));
					wall(g, s.ax, s.ay, s.bx, s.by, 2.6, c);
				}
				case 2 -> {
					if (t.targets[s.id]) {
						wall(g, s.ax, s.ay, s.bx, s.by, 1.5, 0xFF3A2A2A);
					} else {
						double fl = t.targetFlash[s.id];
						wall(g, s.ax, s.ay, s.bx, s.by, 6.0, 0xFF2A2A2A);
						wall(g, s.ax, s.ay, s.bx, s.by, 4.0, Ui.mix(0xFF3FA34D, 0xFFFFFFFF, (float) fl));
						// creeper face dots
						double mx = (s.ax + s.bx) / 2, my = (s.ay + s.by) / 2;
						disc(g, sx(mx + 2.5), sy(my - 3), Math.max(0.8, 1.3 * scale), 0xFF0E2A12);
						disc(g, sx(mx + 2.5), sy(my + 3), Math.max(0.8, 1.3 * scale), 0xFF0E2A12);
					}
				}
				default -> { }
			}
		}
		// shooter lane gate (one-way)
		wall(g, PinballTable.LANE_SPLIT, 44, PinballTable.LANE_SPLIT, 118, 1.6, 0xFFD8A030);

		// posts and pop bumpers
		for (PinballTable.Circle c : t.circles) {
			double px = sx(c.x), py = sy(c.y), r = c.r * scale;
			if (c.kind == 0) {
				disc(g, px, py, r + Math.max(0.6, scale), 0xFF202028);
				disc(g, px, py, r, 0xFFC8C8D8);
			} else {
				double fl = t.bumperFlash[c.id];
				double pulse = 0.5 + 0.5 * Math.sin(attract * 3 + c.id);
				// glow
				disc(g, px, py, r * (1.45 + 0.35 * fl), Ui.withAlpha(REDSTONE, (int) (40 + 30 * pulse + 120 * fl)));
				disc(g, px, py, r * 1.15, 0xFF2A0A0A);
				ring(g, px, py, r * 1.12, Math.max(1, 2.2 * scale), Ui.mix(0xFFB01A14, 0xFFFFE0D0, (float) fl));
				disc(g, px, py, r * 0.8, Ui.mix(0xFFD8261C, 0xFFFFF0E8, (float) (0.15 + 0.85 * fl)));
				disc(g, px - r * 0.25, py - r * 0.28, r * 0.22, Ui.withAlpha(0xFFFFFFFF, 150));
				// redstone cross
				line(g, px - r * 0.45, py, px + r * 0.45, py, Math.max(1, 1.2 * scale), Ui.withAlpha(0xFF5A0806, 170));
				line(g, px, py - r * 0.45, px, py + r * 0.45, Math.max(1, 1.2 * scale), Ui.withAlpha(0xFF5A0806, 170));
			}
		}

		// rollover lane lamps
		for (int i = 0; i < 3; i++) {
			double lx = sx(PinballTable.LANE_XS[i]), ly = sy(58);
			boolean lit = t.lanes[i];
			double rr = Math.max(2, 6 * scale);
			if (lit) disc(g, lx, ly, rr * 1.8, Ui.withAlpha(0xFFFF4030, 90));
			disc(g, lx, ly, rr, lit ? 0xFFFF5040 : 0xFF3A1A1A);
			ring(g, lx, ly, rr + 1, 1, 0xFF70707E);
		}

		// Nether Portal spinner
		drawSpinner(g, t);

		// Kickback indicator in the left outlane
		double kx = sx(19), ky = sy(PinballTable.KICKBACK_Y + 22);
		int kc = t.kickbackLit ? Ui.mix(0xFFFF3020, 0xFFFFFFFF, (float) (0.5 * t.kickbackFlash)) : 0xFF3A2020;
		if (t.kickbackLit) disc(g, kx, ky, Math.max(3, 9 * scale), Ui.withAlpha(REDSTONE, 70));
		line(g, kx - 4 * scale, ky + 3 * scale, kx, ky - 3 * scale, Math.max(1, 2 * scale), kc);
		line(g, kx, ky - 3 * scale, kx + 4 * scale, ky + 3 * scale, Math.max(1, 2 * scale), kc);

		drawFlipper(g, t.left);
		drawFlipper(g, t.right);
		drawPlunger(g, t);

		// balls with motion trail
		for (PinballTable.Ball b : t.balls) {
			int n = b.trail.size();
			for (int i = 0; i < n; i++) {
				double[] p = b.trail.get(i);
				float f = (i + 1f) / (n + 1f);
				disc(g, sx(p[0]), sy(p[1]), PinballTable.R * scale * (0.45 + 0.5 * f), Ui.withAlpha(0xFFBFD4FF, (int) (70 * f)));
			}
			double bx = sx(b.x), by = sy(b.y), br = Math.max(2.5, PinballTable.R * scale);
			disc(g, bx + br * 0.12, by + br * 0.18, br * 1.02, 0xFF303038);
			disc(g, bx, by, br, 0xFFC9CDD6);
			disc(g, bx + br * 0.18, by + br * 0.22, br * 0.78, 0xFF9AA0AC);
			disc(g, bx - br * 0.32, by - br * 0.36, br * 0.34, 0xFFFFFFFF);
			disc(g, bx + br * 0.35, by + br * 0.3, br * 0.14, 0xFFE8ECF4);
		}

		// floating score popups
		for (Popup p : popups) {
			float f = (float) (p.age / 1.1);
			int col = Ui.withAlpha(p.color, (int) (255 * (1 - f * f)));
			String s = p.text;
			g.text(font, s, (int) Math.round(sx(p.x)) - font.width(s) / 2, (int) Math.round(sy(p.y) - 14 - 16 * f), col, true);
		}

		drawOverlay(g, t);
		g.disableScissor();
	}

	void drawZones(GuiGraphicsExtractor g, PinballTable t) {
		// subtle lane shading: left outlane / right outlane
		g.fill((int) sx(8), (int) sy(432), (int) sx(30), (int) sy(612), 0xFF18121C);
		g.fill((int) sx(272), (int) sy(432), (int) sx(291), (int) sy(612), 0xFF18121C);
		// shooter lane
		g.fill((int) sx(PinballTable.LANE_SPLIT), (int) sy(118), (int) sx(332), (int) sy(604), 0xFF161420);
		// drain glow
		g.fill((int) sx(30), (int) sy(604), (int) sx(272), (int) sy(614), 0xFF0A080C);
	}

	void drawSpinner(GuiGraphicsExtractor g, PinballTable t) {
		double cx = sx((PinballTable.SPINNER_X1 + PinballTable.SPINNER_X2) / 2), cy = sy(PinballTable.SPINNER_Y);
		double half = (PinballTable.SPINNER_X2 - PinballTable.SPINNER_X1) / 2 * scale;
		double ang = Math.toRadians(t.spinnerAngle);
		double w = Math.abs(Math.cos(ang));
		int col = Ui.mix(0xFF7A2BD6, 0xFFE0B0FF, (float) w * 0.6f);
		g.pose().pushMatrix();
		g.pose().translate((float) cx, (float) cy);
		int hw = Math.max(1, (int) Math.round(half * Math.max(0.15, w)));
		int hh = Math.max(2, (int) Math.round(7 * scale));
		g.fill(-hw, -hh, hw + 1, hh, col);
		g.fill(-hw, -1, hw + 1, 1, 0xFF2A0A40);
		g.pose().popMatrix();
		disc(g, sx(PinballTable.SPINNER_X1), cy, Math.max(1, 1.8 * scale), 0xFFB0B0C0);
		disc(g, sx(PinballTable.SPINNER_X2), cy, Math.max(1, 1.8 * scale), 0xFFB0B0C0);
	}

	void drawFlipper(GuiGraphicsExtractor g, PinballTable.Flipper f) {
		double px = sx(f.px), py = sy(f.py);
		double tx = sx(f.tx()), ty = sy(f.ty());
		double ang = Math.atan2(ty - py, tx - px);
		double len = Math.hypot(tx - px, ty - py);
		double rb = Math.max(2, f.rBase * scale), rt = Math.max(1.5, f.rTip * scale);
		int body = f.pressed ? 0xFFFFF0F0 : 0xFFE6E6EE;
		int edge = f.pressed ? 0xFFE0241B : 0xFF8A1A16;
		// tapered body: a few discs along the axis
		int steps = 8;
		for (int pass = 0; pass < 2; pass++) {
			for (int i = 0; i <= steps; i++) {
				double u = i / (double) steps;
				double rr = rb + (rt - rb) * u;
				disc(g, px + Math.cos(ang) * len * u, py + Math.sin(ang) * len * u, pass == 0 ? rr + Math.max(0.8, 1.4 * scale) : rr, pass == 0 ? edge : body);
			}
		}
		disc(g, px, py, rb * 0.45, 0xFF40404C);
		disc(g, tx, ty, rt * 0.4, 0xFFB0B0BC);
	}

	void drawPlunger(GuiGraphicsExtractor g, PinballTable t) {
		double lx = PinballTable.LANE_X;
		double top = PinballTable.PLUNGER_TOP + t.plungerPull * PinballTable.PLUNGER_TRAVEL;
		// spring coils
		int coils = 7;
		double bottom = 602;
		for (int i = 0; i < coils; i++) {
			double y1 = top + 3 + (bottom - top - 3) * i / coils;
			double y2 = top + 3 + (bottom - top - 3) * (i + 1) / coils;
			double xa = lx + (i % 2 == 0 ? -6 : 6), xb = lx + (i % 2 == 0 ? 6 : -6);
			line(g, sx(xa), sy(y1), sx(xb), sy(y2), Math.max(1, 1.6 * scale), 0xFF9A9AAA);
		}
		// plunger head
		g.fill((int) sx(lx - 9), (int) sy(top), (int) sx(lx + 9) + 1, (int) sy(top + 3) + 1, 0xFFD0402A);
		// power gauge beside the lane
		double gx = 326;
		double gy0 = 470, gy1 = 540;
		g.fill((int) sx(gx - 3), (int) sy(gy0), (int) sx(gx + 3) + 1, (int) sy(gy1) + 1, 0xFF20202A);
		double fillTop = gy1 - (gy1 - gy0) * t.plungerPull;
		if (t.plungerPull > 0) {
			int col = Ui.mix(0xFF3FD68A, 0xFFFF3B30, (float) t.plungerPull);
			g.fill((int) sx(gx - 3) + 1, (int) sy(fillTop), (int) sx(gx + 3), (int) sy(gy1), col);
		}
	}

	void drawOverlay(GuiGraphicsExtractor g, PinballTable t) {
		int cx = (int) Math.round(sx(150));
		int cy = (int) Math.round(sy(380));
		String msg = null;
		int col = 0xFFFFFFFF;
		if (paused) {
			msg = "PAUSED";
			col = GOLD;
		} else if (t.tilted && t.phase == PinballTable.Phase.PLAY) {
			msg = "TILT";
			col = Ui.C_BAD;
		} else if (bannerTimer > 0 && !banner.isEmpty()) {
			msg = banner;
			col = bannerColor;
		} else if (t.waitingForPlunger()) {
			msg = ((int) (attract * 2) % 2 == 0) ? "HOLD SPACE TO LAUNCH" : null;
			col = 0xFFE8E8F0;
		}
		if (msg != null) {
			int w = font.width(msg);
			float sc = w > 130 * scale ? 1f : 1.4f;
			var pose = g.pose();
			pose.pushMatrix();
			pose.translate(cx, cy);
			pose.scale(sc, sc);
			Ui.rr(g, -w / 2 - 6, -4, w + 12, 16, 3, 0xB0000000);
			g.text(font, msg, -w / 2, 0, col, true);
			pose.popMatrix();
		}
		if (t.phase == PinballTable.Phase.GAME_OVER) drawGameOver(g, t);
	}

	void drawGameOver(GuiGraphicsExtractor g, PinballTable t) {
		int x0 = (int) sx(22), x1 = (int) sx(278);
		int y0 = (int) sy(330), y1 = (int) sy(500);
		Ui.rrb(g, x0, y0, x1 - x0, y1 - y0, 5, 0xE60C0A12, 0xFF6A1A1A);
		int cx = (x0 + x1) / 2;
		int y = y0 + 8;
		centered(g, "GAME OVER", cx, y, LED);
		y += 14;
		centered(g, "Score " + fmt(t.score), cx, y, 0xFFFFFFFF);
		y += 12;
		if (onlineMode) {
			PinballMatch m = PinballOnline.match;
			if (m != null) {
				if (!m.bothDone()) {
					centered(g, trim("Waiting for " + m.opponent + "...", x1 - x0 - 8), cx, y, Ui.C_SUB);
				} else {
					int r = m.decide();
					String s = m.oppLeft ? m.opponent + " left - you win!" : r > 0 ? "YOU WIN!" : r < 0 ? "YOU LOSE" : "DRAW!";
					centered(g, trim(s, x1 - x0 - 8), cx, y, r > 0 ? Ui.C_GOOD : r < 0 ? Ui.C_BAD : GOLD);
					y += 12;
					centered(g, trim(m.opponent + ": " + fmt(m.oppScore), x1 - x0 - 8), cx, y, Ui.C_SUB);
				}
			}
		} else {
			centered(g, newBest ? "NEW HIGH SCORE!" : "High score " + fmt(cfg().highScore), cx, y, newBest ? GOLD : Ui.C_SUB);
			y += 12;
			centered(g, "Best combo x" + maxCombo, cx, y, Ui.C_SUB);
		}
		int bw = Math.min(90, (x1 - x0 - 18) / 2);
		int by = y1 - 24;
		if (onlineMode) {
			PinballMatch m = PinballOnline.match;
			boolean can = m != null && m.bothDone() && !m.oppLeft && GameNet.online();
			button(g, cx - bw - 3, by, bw, 16, "Rematch", can ? () -> { String opp = m.opponent; PinballOnline.leave(); Online.challenge(opp, true); click(1.1f); Minecraft.getInstance().gui.setScreen(new PinballOnlineScreen(parent)); } : null, 2);
			button(g, cx + 3, by, bw, 16, "Lobby", () -> { PinballOnline.leave(); click(1.0f); Minecraft.getInstance().gui.setScreen(new PinballOnlineScreen(parent)); }, 0);
		} else {
			button(g, cx - bw - 3, by, bw, 16, "Play Again", this::newGame, 2);
			button(g, cx + 3, by, bw, 16, "Close", this::onClose, 0);
		}
		centered(g, onlineMode ? "" : "Enter = Play Again", cx, by - 12, 0xFF7A7A8C);
	}

	// ------------------------------------------------------------------ side panel / LED scoreboard
	void drawSide(GuiGraphicsExtractor g, PinballTable t, int x, int y, int w, int h) {
		Ui.rrb(g, x, y, w, h, 6, Ui.C_PANEL, Ui.C_CARD_BORDER);
		int ix = x + 6, iw = w - 12;
		int cy = y + 6;
		// title
		centered(g, "REDSTONE", x + w / 2, cy, REDSTONE);
		cy += 10;
		centered(g, "PINBALL", x + w / 2, cy, 0xFFE8E8F0);
		cy += 13;

		// LED scoreboard
		int ledH = onlineMode ? 62 : 50;
		Ui.rrb(g, ix, cy, iw, ledH, 4, 0xFF0A0404, 0xFF3A1A1A);
		String label = onlineMode ? "YOUR SCORE" : "SCORE";
		g.text(font, label, ix + 5, cy + 4, LED_DIM | 0xFF602018, false);
		String sc = fmt(t.score);
		float s = iw - 10 < font.width(sc) * 2 ? 1f : 2f;
		var pose = g.pose();
		pose.pushMatrix();
		pose.translate(ix + iw - 5, cy + 13);
		pose.scale(s, s);
		g.text(font, sc, -font.width(sc), 0, LED, false);
		pose.popMatrix();
		int ly = cy + 13 + (int) (9 * s) + 2;
		String ball = "BALL " + Math.min(t.ballNumber, PinballTable.BALLS_PER_GAME) + "/" + PinballTable.BALLS_PER_GAME;
		g.text(font, ball, ix + 5, ly, 0xFFFF8A70, false);
		String mult = t.multiplier() + "X";
		g.text(font, mult, ix + iw - 5 - font.width(mult), ly, t.multiplier() > 1 ? GOLD : 0xFFFF8A70, false);
		ly += 11;
		String comboS = combo > 1 ? "COMBO x" + combo : "COMBO -";
		g.text(font, comboS, ix + 5, ly, combo > 1 ? GOLD : 0xFF80402A, false);
		String tilt = t.tilted ? "TILT" : t.tiltWarnings > 0 ? "TILT " + t.tiltWarnings + "/3" : "";
		if (!tilt.isEmpty()) g.text(font, tilt, ix + iw - 5 - font.width(tilt), ly, t.tilted ? Ui.C_BAD : Ui.C_WARN, false);
		if (onlineMode) {
			PinballMatch m = PinballOnline.match;
			ly += 11;
			if (m != null) {
				String o = trim(m.opponent, iw / 2) + ": " + fmt(m.oppScore);
				g.text(font, o, ix + 5, ly, 0xFF7FD0FF, false);
			}
		}
		cy += ledH + 5;

		// online opponent HUD card
		if (onlineMode) {
			PinballMatch m = PinballOnline.match;
			if (m != null) {
				int ch = 40;
				Ui.rrb(g, ix, cy, iw, ch, 4, Ui.C_CARD, m.oppDone ? GOLD : Ui.C_CARD_BORDER);
				g.text(font, trim("VS " + m.opponent, iw - 8), ix + 4, cy + 4, 0xFF7FD0FF, false);
				g.text(font, fmt(m.oppScore), ix + 4, cy + 15, 0xFFFFFFFF, false);
				String st = m.oppLeft ? "left" : m.oppDone ? "finished" : "ball " + m.oppBall + (m.oppMultiball ? " - MULTIBALL" : "");
				g.text(font, trim(st, iw - 8), ix + 4, cy + 27, Ui.C_SUB, false);
				cy += ch + 5;
			}
		}

		// status lamps
		int lampH = 34;
		if (cy + lampH < y + h - 110) {
			Ui.rrb(g, ix, cy, iw, lampH, 4, Ui.C_CARD, Ui.C_CARD_BORDER);
			g.text(font, "TARGETS", ix + 4, cy + 4, Ui.C_SUB, false);
			for (int i = 0; i < 4; i++) {
				Ui.rr(g, ix + iw - 6 - (4 - i) * 8, cy + 4, 6, 7, 1, t.targets[i] ? 0xFF3FA34D : 0xFF2A3A2A);
			}
			g.text(font, "KICKBACK", ix + 4, cy + 14, Ui.C_SUB, false);
			disc(g, ix + iw - 9, cy + 18, 3.5, t.kickbackLit ? 0xFFFF4030 : 0xFF3A2020);
			g.text(font, "MULTIBALL", ix + 4, cy + 24, Ui.C_SUB, false);
			disc(g, ix + iw - 9, cy + 28, 3.5, t.isMultiball() ? 0xFFB06BFF : 0xFF2A2030);
			cy += lampH + 5;
		}

		// high score
		if (!onlineMode && cy + 22 < y + h - 100) {
			Ui.rrb(g, ix, cy, iw, 22, 4, Ui.C_CARD, Ui.C_CARD_BORDER);
			g.text(font, "HIGH SCORE", ix + 4, cy + 3, Ui.C_SUB, false);
			String hs = fmt(Math.max(cfg().highScore, t.score));
			g.text(font, hs, ix + iw - 4 - font.width(hs), cy + 12, GOLD, false);
			cy += 27;
		}

		// buttons at the bottom
		int bh = 15, gap = 3;
		int by = y + h - 6 - 4 * bh - 3 * gap;
		if (!onlineMode) {
			button(g, ix, by, iw, bh, "New Game", this::newGame, 2);
		} else {
			button(g, ix, by, iw, bh, "Leave Battle", () -> { PinballOnline.leave(); click(0.9f); Minecraft.getInstance().gui.setScreen(new PinballOnlineScreen(parent)); }, 3);
		}
		by += bh + gap;
		int half = (iw - gap) / 2;
		button(g, ix, by, half, bh, paused ? "Resume" : "Pause (P)", t.phase == PinballTable.Phase.GAME_OVER ? null : () -> { paused = !paused; releaseAll(); click(1.0f); }, 0);
		button(g, ix + half + gap, by, iw - half - gap, bh, "Online", onlineMode ? null : () -> { click(1.0f); Minecraft.getInstance().gui.setScreen(new PinballOnlineScreen(this)); }, 1);
		// the Online button sits in the right half
		by += bh + gap;
		button(g, ix, by, half, bh, "Settings", () -> { click(1.0f); Minecraft.getInstance().gui.setScreen(new SettingsScreen(this)); }, 0);
		button(g, ix + half + gap, by, iw - half - gap, bh, "Close", this::onClose, 0);
		by += bh + gap;
		// controls hint (small)
		String[] hints = {"Space/Down: plunger", "A/Left, Shift: flip", "W/Up: nudge"};
		int hy = y + h - 6 - bh + 3;
		// place hints above buttons if room
		int hintTop = by - 2;
		int avail = hintTop; // unused
		int buttonsTop = y + h - 6 - 4 * bh - 3 * gap;
		if (cy + 31 <= buttonsTop) {
			int yy = buttonsTop - 31;
			for (String hint : hints) {
				if (font.width(hint) <= iw) g.text(font, hint, ix + (iw - font.width(hint)) / 2, yy, 0xFF7A7A8C, false);
				yy += 10;
			}
		}
		if (hy < 0 || avail < 0) return;
	}
}
