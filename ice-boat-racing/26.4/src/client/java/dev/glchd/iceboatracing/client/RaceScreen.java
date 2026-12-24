package dev.glchd.iceboatracing.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.glchd.iceboatracing.client.ui.Ui;
import dev.glchd.iceboatracing.core.BoatPhysics;
import dev.glchd.iceboatracing.core.Ghost;
import dev.glchd.iceboatracing.core.Race;
import dev.glchd.iceboatracing.core.RaceConfig;
import dev.glchd.iceboatracing.core.RaceNet;
import dev.glchd.iceboatracing.core.Track;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import org.jspecify.annotations.Nullable;

/**
 * Ice Boat Racing screen: track select menu, online lobby (queue / challenges), and the top-down race view with
 * drift physics, HUD, ghost boat, particles and results.
 */
public final class RaceScreen extends Screen {
	private enum View { MENU, RACE }

	private static final class Hit {
		final int x, y, w, h;
		final Runnable action;
		Hit(int x, int y, int w, int h, Runnable action) { this.x = x; this.y = y; this.w = w; this.h = h; this.action = action; }
		boolean contains(double mx, double my) { return mx >= x && mx < x + w && my >= y && my < y + h; }
	}

	private static final class Particle {
		double x, y, vx, vy, life, maxLife, size;
		int color;
	}

	private static @Nullable RaceScreen activeOnline;
	/** Called when a rematch starts a new online match. */
	public static void onOnlineMatchChanged() {
		if (activeOnline != null) {
			activeOnline.beginOnlineRace();
		}
	}

	private final @Nullable Screen parent;
	private final boolean onlineMode;
	private final List<Hit> hits = new ArrayList<>();
	private int mouseX, mouseY;
	private View view = View.MENU;
	private int trackIndex;
	private boolean timeTrial;
	private int playerScroll;

	// race state
	private @Nullable Race race;
	private @Nullable Ghost ghost;
	private double acc;
	private long lastFrame = System.nanoTime();
	private boolean paused;
	private boolean recorded;
	private boolean newBest;
	private int lastCountdownShown = 4;
	private int lastLap = 1;
	private int lastBumps;
	private boolean wasBoosting;
	private final List<Particle> particles = new ArrayList<>();
	private final Random rng = new Random();
	private double camX, camY;
	private double shake;
	private double bannerTime;
	private String banner = "";
	private int bannerColor = Ui.C_TEXT;
	private double finishShownAt = -1;
	private boolean onlineStarted;
	private RaceOnline.@Nullable Match startedMatch;
	private long readySentFor;
	private double goFlash;

	// previous-step pose for render interpolation
	private double pvx, pvy, pvh;

	public RaceScreen(@Nullable Screen parent, boolean onlineMode) {
		super(Component.literal("Ice Boat Racing"));
		this.parent = parent;
		this.onlineMode = onlineMode;
		this.trackIndex = IceBoatRacingClient.config().lastTrack;
		if (onlineMode) {
			activeOnline = this;
		}
	}

	private RaceConfig cfg() { return IceBoatRacingClient.config(); }

	private void sound(net.minecraft.sounds.SoundEvent s, float pitch, float vol) {
		if (!cfg().sounds) return;
		try { Ver.ui(s, pitch, vol); } catch (Exception ignored) {}
	}

	private void click() { sound(SoundEvents.UI_BUTTON_CLICK.value(), 1.1f, 0.35f); }

	// ------------------------------------------------------------------ race setup
	private void startRace(int track, boolean trial) {
		trackIndex = Math.floorMod(track, Track.COUNT);
		timeTrial = trial;
		cfg().lastTrack = trackIndex;
		race = new Race(Track.get(trackIndex), Track.LAPS, true);
		race.boat.steerSensitivity = cfg().steeringSensitivity;
		Ghost g = cfg().ghost(trackIndex);
		ghost = g.isEmpty() ? null : g;
		resetRaceView();
		view = View.RACE;
		click();
	}

	private void beginOnlineRace() {
		RaceOnline.Match m = RaceOnline.match;
		if (m == null) return;
		startedMatch = m;
		trackIndex = m.track;
		timeTrial = false;
		race = new Race(Track.get(trackIndex), Track.LAPS, false);
		race.boat.steerSensitivity = cfg().steeringSensitivity;
		ghost = null;
		resetRaceView();
		view = View.RACE;
		onlineStarted = true;
		RaceOnline.sendReady();
	}

	private void resetRaceView() {
		acc = 0;
		paused = false;
		recorded = false;
		newBest = false;
		lastCountdownShown = 4;
		lastLap = 1;
		lastBumps = 0;
		wasBoosting = false;
		particles.clear();
		banner = "";
		finishShownAt = -1;
		shake = 0;
		if (race != null) {
			camX = race.boat.x;
			camY = race.boat.y;
			pvx = race.boat.x;
			pvy = race.boat.y;
			pvh = race.boat.heading;
		}
		lastFrame = System.nanoTime();
	}

	private void restart() {
		if (race == null) return;
		if (onlineMode && startedMatch != null) {
			return; // no restarts in online races
		}
		startRace(trackIndex, timeTrial);
	}

	private void toMenu() {
		view = View.MENU;
		paused = false;
		race = null;
		IceBoatRacingClient.saveConfig();
	}

	// ------------------------------------------------------------------ input
	@Override
	public boolean isPauseScreen() { return false; }

	@Override
	public void onClose() {
		if (view == View.RACE && !paused && race != null && !race.finished()) {
			paused = true;
			return;
		}
		if (view == View.RACE && paused) {
			return;
		}
		if (onlineMode && RaceOnline.match != null && startedMatch == RaceOnline.match && !RaceOnline.match.over()) {
			RaceOnline.leave();
		}
		if (activeOnline == this) activeOnline = null;
		IceBoatRacingClient.saveConfig();
		Minecraft.getInstance().gui.setScreen(parent);
	}

	private void quitRace() {
		if (onlineMode && RaceOnline.match != null && startedMatch == RaceOnline.match) {
			RaceOnline.leave();
			startedMatch = null;
		}
		toMenu();
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		int k = event.key();
		if (view == View.RACE) {
			if (k == InputConstants.KEY_ESCAPE) {
				if (race != null && race.finished() && finishShownAt > 0.6) {
					quitRace();
				} else if (paused) {
					quitRace();
				} else {
					paused = true;
				}
				return true;
			}
			if (k == InputConstants.KEY_R) {
				restart();
				return true;
			}
			if (k == InputConstants.KEY_P) {
				paused = !paused && race != null && !race.finished();
				return true;
			}
			return true;
		}
		if (k == InputConstants.KEY_ESCAPE) {
			if (onlineMode && RaceOnline.match != null) {
				Minecraft.getInstance().gui.setScreen(parent);
				return true;
			}
			onClose();
			return true;
		}
		return super.keyPressed(event);
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
			for (int i = hits.size() - 1; i >= 0; i--) {
				Hit h = hits.get(i);
				if (h.contains(event.x(), event.y())) {
					h.action.run();
					return true;
				}
			}
		}
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean mouseScrolled(double mx, double my, double sx, double sy) {
		playerScroll = Math.max(0, playerScroll - (int) Math.signum(sy));
		return true;
	}

	private static boolean down(int key) {
		try {
			return InputConstants.isKeyDown(key);
		} catch (Throwable t) {
			return false;
		}
	}

	private BoatPhysics.Input readInput() {
		boolean up = down(InputConstants.KEY_W) || down(InputConstants.KEY_UP);
		boolean dn = down(InputConstants.KEY_S) || down(InputConstants.KEY_DOWN);
		boolean left = down(InputConstants.KEY_A) || down(InputConstants.KEY_LEFT);
		boolean right = down(InputConstants.KEY_D) || down(InputConstants.KEY_RIGHT);
		boolean space = down(InputConstants.KEY_SPACE);
		double thr = (up ? 1 : 0) - (dn ? 1 : 0);
		double steer = (right ? 1 : 0) - (left ? 1 : 0); // screen y points down: +heading turns right
		return new BoatPhysics.Input(thr, steer, space);
	}

	// ------------------------------------------------------------------ simulation
	private void advance() {
		long now = System.nanoTime();
		double dt = Math.min(0.1, (now - lastFrame) / 1e9);
		lastFrame = now;
		if (onlineMode && RaceOnline.match != null && startedMatch != RaceOnline.match && view != View.MENU) {
			beginOnlineRace();
		}
		if (onlineMode && view == View.MENU && RaceOnline.match != null && startedMatch != RaceOnline.match) {
			beginOnlineRace();
		}
		Race r = race;
		if (view != View.RACE || r == null) {
			return;
		}
		RaceOnline.Match m = onlineMode ? startedMatch : null;
		if (m != null) {
			m.remote.advance(dt, System.currentTimeMillis());
		}
		if (paused) {
			return;
		}
		BoatPhysics.Input in = readInput();
		acc += dt;
		int steps = 0;
		while (acc >= BoatPhysics.DT && steps < 8) {
			pvx = r.boat.x;
			pvy = r.boat.y;
			pvh = r.boat.heading;
			Race.Phase before = r.phase;
			r.step(in);
			acc -= BoatPhysics.DT;
			steps++;
			if (before == Race.Phase.COUNTDOWN && r.countdownShown != lastCountdownShown) {
				lastCountdownShown = r.countdownShown;
				if (r.countdownShown > 0) {
					sound(SoundEvents.NOTE_BLOCK_HAT.value(), 0.8f + (3 - r.countdownShown) * 0.2f, 0.9f);
				}
			}
			if (before == Race.Phase.COUNTDOWN && r.phase == Race.Phase.RACING) {
				sound(SoundEvents.NOTE_BLOCK_PLING.value(), 1.6f, 1.0f);
				goFlash = 0.9;
			}
			stepFeedback(r);
		}
		if (steps == 8) acc = 0;

		// camera follows the boat with a little look-ahead
		double tx = r.boat.x + r.boat.vx * 0.35, ty = r.boat.y + r.boat.vy * 0.35;
		double k = 1 - Math.exp(-5.0 * dt);
		camX += (tx - camX) * k;
		camY += (ty - camY) * k;
		shake = Math.max(0, shake - dt * 3);
		bannerTime = Math.max(0, bannerTime - dt);
		goFlash = Math.max(0, goFlash - dt);
		updateParticles(dt);

		if (m != null) {
			int flags = (r.finished() ? RaceNet.FLAG_FINISHED : 0) | (r.boat.boosting() ? RaceNet.FLAG_BOOST : 0) | (r.boat.drifting ? RaceNet.FLAG_DRIFT : 0);
			RaceOnline.sendPos(r.boat.x, r.boat.y, r.boat.heading, r.lap, r.boat.vx, r.boat.vy, flags);
			if (r.finished() && !m.iFinished) {
				RaceOnline.sendFinish(r.finishTime);
			}
			RaceOnline.recordResult();
		}

		if (r.finished()) {
			if (finishShownAt < 0) {
				finishShownAt = 0;
				sound(SoundEvents.NOTE_BLOCK_BELL.value(), 1.0f, 0.8f);
			}
			finishShownAt += dt;
			if (!recorded && m == null) {
				recorded = true;
				newBest = cfg().recordFinish(trackIndex, r.finishTime, r.lapTimes, r.rec);
				IceBoatRacingClient.saveConfig();
			}
		}
	}

	private void stepFeedback(Race r) {
		if (r.lap != lastLap) {
			lastLap = r.lap;
			double lt = r.lapTimes.isEmpty() ? 0 : r.lapTimes.get(r.lapTimes.size() - 1);
			showBanner("Lap " + r.lap + "/" + r.laps + "   " + Race.formatTime(lt), Ui.C_TEXT);
			sound(SoundEvents.NOTE_BLOCK_BELL.value(), 1.2f, 0.7f);
		}
		if (r.boat.wallBumps != lastBumps) {
			lastBumps = r.boat.wallBumps;
			shake = Math.min(1.0, 0.35 + r.boat.lastBumpStrength / 20.0);
			sound(SoundEvents.NOTE_BLOCK_BASEDRUM.value(), 0.8f, 0.8f);
			if (cfg().particles) burst(r.boat.x, r.boat.y, 10, 0xFFE8F4FF, 14);
		}
		boolean b = r.boat.boosting();
		if (b && !wasBoosting) {
			sound(SoundEvents.NOTE_BLOCK_BIT.value(), 1.1f, 0.7f);
		}
		wasBoosting = b;
		if (cfg().particles && r.phase != Race.Phase.COUNTDOWN) {
			BoatPhysics bo = r.boat;
			double sp = bo.speed();
			if (bo.drifting && particles.size() < 400) {
				for (int i = 0; i < 2; i++) {
					double side = i == 0 ? 1 : -1;
					double bx = bo.x - Math.cos(bo.heading) * 1.6 - Math.sin(bo.heading) * side * 0.9;
					double by = bo.y - Math.sin(bo.heading) * 1.6 + Math.cos(bo.heading) * side * 0.9;
					Particle p = new Particle();
					p.x = bx;
					p.y = by;
					p.vx = -bo.vx * 0.1 + (rng.nextDouble() - 0.5) * 3;
					p.vy = -bo.vy * 0.1 + (rng.nextDouble() - 0.5) * 3;
					p.maxLife = p.life = 0.45 + rng.nextDouble() * 0.35;
					p.size = 0.5 + rng.nextDouble() * 0.6;
					p.color = 0xFFEAF6FF;
					particles.add(p);
				}
			} else if (sp > 6 && bo.surface == Track.Surface.ICE && particles.size() < 400 && rng.nextInt(3) == 0) {
				// wake trail
				Particle p = new Particle();
				p.x = bo.x - Math.cos(bo.heading) * 2.0;
				p.y = bo.y - Math.sin(bo.heading) * 2.0;
				p.vx = (rng.nextDouble() - 0.5) * 1.2;
				p.vy = (rng.nextDouble() - 0.5) * 1.2;
				p.maxLife = p.life = 0.5;
				p.size = 0.45;
				p.color = 0xFFBFE8FF;
				particles.add(p);
			}
			if (bo.surface == Track.Surface.SNOW && sp > 2 && particles.size() < 400) {
				Particle p = new Particle();
				p.x = bo.x - Math.cos(bo.heading) * 1.8;
				p.y = bo.y - Math.sin(bo.heading) * 1.8;
				p.vx = (rng.nextDouble() - 0.5) * 4;
				p.vy = (rng.nextDouble() - 0.5) * 4;
				p.maxLife = p.life = 0.6;
				p.size = 0.7;
				p.color = 0xFFF4F8FC;
				particles.add(p);
			}
			if (b && particles.size() < 400) {
				Particle p = new Particle();
				p.x = bo.x - Math.cos(bo.heading) * 2.2;
				p.y = bo.y - Math.sin(bo.heading) * 2.2;
				p.vx = -Math.cos(bo.heading) * 6 + (rng.nextDouble() - 0.5) * 2;
				p.vy = -Math.sin(bo.heading) * 6 + (rng.nextDouble() - 0.5) * 2;
				p.maxLife = p.life = 0.3;
				p.size = 0.6;
				p.color = rng.nextBoolean() ? 0xFF5CFF8A : 0xFFFF5A4A;
				particles.add(p);
			}
		}
	}

	private void burst(double x, double y, int n, int color, double speed) {
		if (!cfg().particles) return;
		for (int i = 0; i < n; i++) {
			Particle p = new Particle();
			p.x = x;
			p.y = y;
			double a = rng.nextDouble() * Math.PI * 2;
			double s = speed * (0.3 + rng.nextDouble() * 0.7);
			p.vx = Math.cos(a) * s;
			p.vy = Math.sin(a) * s;
			p.maxLife = p.life = 0.4 + rng.nextDouble() * 0.3;
			p.size = 0.5 + rng.nextDouble() * 0.6;
			p.color = color;
			particles.add(p);
		}
	}

	private void updateParticles(double dt) {
		for (int i = particles.size() - 1; i >= 0; i--) {
			Particle p = particles.get(i);
			p.life -= dt;
			if (p.life <= 0) {
				particles.remove(i);
				continue;
			}
			p.x += p.vx * dt;
			p.y += p.vy * dt;
			p.vx *= Math.exp(-2.5 * dt);
			p.vy *= Math.exp(-2.5 * dt);
		}
	}

	private void showBanner(String s, int color) {
		banner = s;
		bannerColor = color;
		bannerTime = 2.2;
	}

	// ------------------------------------------------------------------ drawing helpers
	private double scale() {
		return Math.max(2.2, Math.min(width, height) / 95.0);
	}

	private double sx(double wx) { return width / 2.0 + (wx - camX) * scale() + shakeOff(1); }
	private double sy(double wy) { return height / 2.0 + (wy - camY) * scale() + shakeOff(2); }

	private double shakeOff(int k) {
		if (shake <= 0) return 0;
		return Math.sin(System.nanoTime() / 1e7 * k * 1.7) * shake * 4;
	}

	private int button(GuiGraphicsExtractor g, int x, int y, int w, int h, String label, @Nullable Runnable action, int style) {
		boolean enabled = action != null;
		boolean hov = enabled && mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + h;
		int fill = style == 1 ? Ui.C_ACCENT : style == 2 ? 0xFF2F6B3A : style == 3 ? 0xFF6B2F35 : 0xFF22222E;
		if (hov) fill = Ui.mix(fill, 0xFFFFFFFF, 0.15f);
		if (!enabled) fill = 0xFF1A1A22;
		Ui.rrb(g, x, y, w, h, 4, fill, style == 1 || style == 2 ? Ui.mix(fill, 0xFFFFFFFF, 0.25f) : 0xFF34344A);
		int col = enabled ? Ui.C_TEXT : 0xFF5A5A6C;
		g.text(font, label, x + (w - font.width(label)) / 2, y + (h - 8) / 2, col, false);
		if (enabled) hits.add(new Hit(x, y, w, h, action));
		return x + w;
	}

	private String trim(String s, int w) {
		return font.width(s) <= w ? s : font.plainSubstrByWidth(s, w - 6) + "..";
	}

	private void centered(GuiGraphicsExtractor g, String s, int cx, int y, int color) {
		g.text(font, s, cx - font.width(s) / 2, y, color, false);
	}

	// ------------------------------------------------------------------ main draw
	@Override
	public void extractBackground(GuiGraphicsExtractor g) { int mx = g.mouseX(); int my = g.mouseY(); float a = g.partialTicks();
		mouseX = mx;
		mouseY = my;
		hits.clear();
		advance();
		if (view == View.RACE && race != null) {
			drawRace(g, race);
		} else {
			drawMenu(g);
		}
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g) {
		super.extractRenderState(g);
	}

	// ------------------------------------------------------------------ menu
	private int px, py, pw, ph;

	private void drawMenu(GuiGraphicsExtractor g) {
		g.fill(0, 0, width, height, 0xFF0A1220);
		// icy backdrop stripes
		for (int i = 0; i < height; i += 6) {
			g.fill(0, i, width, i + 1, 0x08FFFFFF);
		}
		pw = Math.min(500, width - 8);
		ph = Math.min(330, height - 6);
		px = (width - pw) / 2;
		py = (height - ph) / 2;
		Ui.rrb(g, px, py, pw, ph, 7, Ui.C_PANEL, Ui.C_PANEL_BORDER);
		g.text(font, "Ice Boat Racing", px + 10, py + 8, Ui.C_TEXT, false);
		g.text(font, onlineMode ? "Online Races" : "Top-down blue-ice drift racing", px + 16 + font.width("Ice Boat Racing"), py + 8, Ui.C_ACCENT, false);
		int rx = px + pw - 8;
		rx -= 16;
		button(g, rx, py + 5, 16, 15, "X", () -> { if (activeOnline == this) activeOnline = null; IceBoatRacingClient.saveConfig(); Minecraft.getInstance().gui.setScreen(parent); }, 0);
		int bw = font.width("Settings") + 10;
		rx -= bw + 4;
		button(g, rx, py + 5, bw, 15, "Settings", () -> { click(); Minecraft.getInstance().gui.setScreen(new SettingsScreen(this)); }, 0);
		bw = font.width(onlineMode ? "Solo" : "Online") + 10;
		rx -= bw + 4;
		button(g, rx, py + 5, bw, 15, onlineMode ? "Solo" : "Online", () -> { click(); if (activeOnline == this) activeOnline = null; Minecraft.getInstance().gui.setScreen(new RaceScreen(parent, !onlineMode)); }, 1);
		g.fill(px + 8, py + 23, px + pw - 8, py + 24, 0xFF23232F);
		if (onlineMode) {
			drawOnlineLobby(g);
		} else {
			drawTrackSelect(g);
		}
		String foot = "W/A/S/D or Arrows drive  -  Space handbrake  -  R restart  -  Esc pause";
		centered(g, foot, px + pw / 2, py + ph - 12, Ui.C_SUB);
	}

	private void drawTrackSelect(GuiGraphicsExtractor g) {
		int y = py + 30;
		int cardW = (pw - 20 - 12) / 3;
		int cardH = Math.min(190, ph - 80);
		for (int i = 0; i < Track.COUNT; i++) {
			int cx = px + 10 + i * (cardW + 6);
			boolean sel = i == trackIndex;
			Ui.rrb(g, cx, y, cardW, cardH, 5, sel ? 0xFF1B2436 : Ui.C_CARD, sel ? Ui.C_ACCENT : Ui.C_CARD_BORDER);
			centered(g, Track.NAMES[i], cx + cardW / 2, y + 6, sel ? Ui.C_ACCENT : Ui.C_TEXT);
			drawMiniTrack(g, Track.get(i), cx + 6, y + 18, cardW - 12, cardH - 70, true);
			double best = cfg().bestRace(i);
			centered(g, "Best " + (best > 0 ? Race.formatTime(best) : "--:--.---"), cx + cardW / 2, y + cardH - 46, best > 0 ? Ui.C_GOOD : Ui.C_SUB);
			double bl = cfg().bestLap(i);
			centered(g, "Lap " + (bl > 0 ? Race.formatTime(bl) : "--:--.---"), cx + cardW / 2, y + cardH - 36, Ui.C_SUB);
			final int t = i;
			hits.add(new Hit(cx, y, cardW, cardH - 22, () -> { trackIndex = t; click(); }));
			int bwid = (cardW - 14) / 2;
			button(g, cx + 5, y + cardH - 22, bwid, 16, "Race", () -> startRace(t, false), 2, false);
			button(g, cx + 9 + bwid, y + cardH - 22, bwid, 16, "Time Trial", () -> startRace(t, true), 1, false);
		}
		List<String> desc = wrap(Track.DESCRIPTIONS[trackIndex], pw - 24);
		int dy = y + cardH + 5;
		for (int i = 0; i < desc.size() && i < 2; i++) {
			centered(g, desc.get(i), px + pw / 2, dy + i * 10, Ui.C_SUB);
		}
	}

	private int button(GuiGraphicsExtractor g, int x, int y, int w, int h, String label, @Nullable Runnable action, int style, boolean unused) {
		return button(g, x, y, w, h, label, action, style);
	}

	private List<String> wrap(String text, int maxW) {
		List<String> out = new ArrayList<>();
		StringBuilder line = new StringBuilder();
		for (String word : text.split(" ")) {
			String cand = line.length() == 0 ? word : line + " " + word;
			if (font.width(cand) > maxW && line.length() > 0) {
				out.add(line.toString());
				line = new StringBuilder(word);
			} else {
				line = new StringBuilder(cand);
			}
		}
		if (line.length() > 0) out.add(line.toString());
		return out;
	}

	private void drawOnlineLobby(GuiGraphicsExtractor g) {
		int y = py + 30;
		if (!GameNet.online()) {
			g.text(font, "Join a multiplayer server to race other players.", px + 10, y, Ui.C_WARN, false);
		} else {
			g.text(font, "Race another player with the mod: same track, synced 3-2-1-GO, live opponent boat.", px + 10, y, Ui.C_SUB, false);
		}
		y += 13;
		// track choice for hosted races
		g.text(font, "Track:", px + 10, y + 4, Ui.C_TEXT, false);
		int tx = px + 12 + font.width("Track:");
		for (int i = 0; i < Track.COUNT; i++) {
			final int t = i;
			int w = font.width(Track.NAMES[i]) + 12;
			boolean sel = RaceOnline.lobbyTrack == i;
			int fill = sel ? Ui.C_ACCENT : 0xFF22222E;
			Ui.rrb(g, tx, y, w, 15, 4, fill, 0xFF34344A);
			g.text(font, Track.NAMES[i], tx + 6, y + 4, Ui.C_TEXT, false);
			hits.add(new Hit(tx, y, w, 15, () -> { RaceOnline.lobbyTrack = t; click(); }));
			tx += w + 4;
		}
		y += 20;
		int bw = (pw - 28) / 2;
		if (Online.queued) {
			String dots = ".".repeat((int) ((System.currentTimeMillis() / 400) % 4));
			button(g, px + 10, y, bw, 18, "Searching Queue" + dots + " (" + Online.queueSeconds() + "s)", () -> { }, 1);
			button(g, px + 18 + bw, y, bw, 18, "Cancel", () -> { Online.cancelQueue(); click(); }, 3);
		} else {
			button(g, px + 10, y, bw, 18, "Join Queue", GameNet.online() ? () -> { Online.joinQueue(); click(); } : null, 2);
			button(g, px + 18 + bw, y, bw, 18, "Find Mod Users", GameNet.online() ? () -> { Online.pingAll(); click(); } : null, 0);
		}
		y += 23;
		if (!Online.status.isEmpty()) {
			g.text(font, trim(Online.status, pw - 20), px + 10, y, Ui.C_SUB, false);
		}
		y += 12;
		for (Online.Invite inv : new ArrayList<>(Online.incoming)) {
			Ui.rrb(g, px + 10, y, pw - 20, 20, 4, 0xFF1E2A1E, Ui.C_GOOD);
			g.text(font, trim(inv.player + (inv.rematch ? " wants a rematch" : " challenges you to a race!"), pw - 130), px + 16, y + 6, Ui.C_TEXT, false);
			button(g, px + pw - 112, y + 2, 48, 16, "Accept", () -> { Online.accept(inv); click(); }, 2);
			button(g, px + pw - 60, y + 2, 48, 16, "Decline", () -> { Online.decline(inv); click(); }, 3);
			y += 24;
		}
		for (Online.Invite inv : new ArrayList<>(Online.outgoing)) {
			Ui.rrb(g, px + 10, y, pw - 20, 20, 4, Ui.C_CARD, Ui.C_CARD_BORDER);
			g.text(font, trim("Waiting for " + inv.player + " to accept...", pw - 90), px + 16, y + 6, Ui.C_SUB, false);
			button(g, px + pw - 64, y + 2, 52, 16, "Cancel", () -> { Online.cancelChallenge(inv); click(); }, 3);
			y += 24;
		}
		g.text(font, "Players online (Challenge Player)", px + 10, y, Ui.C_TEXT, false);
		y += 12;
		List<String> names = GameNet.online() ? GameNet.onlineNames() : List.of();
		int bottom = py + ph - 18;
		int rows = Math.max(1, (bottom - y) / 18);
		if (names.isEmpty()) {
			g.text(font, GameNet.online() ? "No other players online." : "Not on a server.", px + 10, y + 2, Ui.C_SUB, false);
		}
		playerScroll = Math.min(playerScroll, Math.max(0, names.size() - rows));
		for (int i = playerScroll; i < names.size() && i < playerScroll + rows; i++) {
			String n = names.get(i);
			Ui.rrb(g, px + 10, y, pw - 20, 16, 3, Ui.C_CARD, Ui.C_CARD_BORDER);
			g.text(font, n, px + 16, y + 4, Ui.C_TEXT, false);
			boolean known = Online.knows(n);
			String badge = known ? "has mod" : "?";
			g.text(font, badge, px + pw - 100 - font.width(badge), y + 4, known ? Ui.C_GOOD : Ui.C_SUB, false);
			button(g, px + pw - 92, y + 1, 70, 14, "Challenge", Online.queued ? null : () -> { Online.challenge(n, false); click(); }, 1);
			y += 18;
		}
	}

	// ------------------------------------------------------------------ mini map
	private void drawMiniTrack(GuiGraphicsExtractor g, Track t, int x, int y, int w, int h, boolean preview) {
		double[] b = t.bounds();
		double sc = Math.min(w / (b[2] - b[0]), h / (b[3] - b[1]));
		double ox = x + (w - (b[2] - b[0]) * sc) / 2 - b[0] * sc;
		double oy = y + (h - (b[3] - b[1]) * sc) / 2 - b[1] * sc;
		int step = Math.max(1, (int) (2.0 / Math.max(0.01, sc * 2)));
		int snow = t.id == Track.NETHER_HIGHWAY ? 0xFF3A2A2A : 0xFFDDE8F0;
		int ice = switch (t.id) { case Track.NETHER_HIGHWAY -> 0xFF4A6A8A; case Track.GLACIER_CIRCUIT -> 0xFF6FC8F0; default -> 0xFF5AB8EE; };
		for (int pass = 0; pass < 2; pass++) {
			for (int i = 0; i < t.sampleCount; i += step) {
				int j = (i + step) % t.sampleCount;
				double mx = (t.xs[i] + t.xs[j]) / 2, my = (t.ys[i] + t.ys[j]) / 2;
				double ang = Math.atan2(t.ys[j] - t.ys[i], t.xs[j] - t.xs[i]);
				double len = Math.hypot(t.xs[j] - t.xs[i], t.ys[j] - t.ys[i]) + 1.0 / Math.max(sc, 0.01) * 0.5;
				double half = pass == 0 ? t.halfWidth + Track.SHOULDER : t.halfWidth;
				rect(g, ox + mx * sc, oy + my * sc, ang, len * sc, half * 2 * sc, pass == 0 ? snow : ice);
			}
			if (t.hasShortcut()) {
				for (int i = 0; i < t.cutXs.length - 1; i += step) {
					int j = Math.min(t.cutXs.length - 1, i + step);
					double mx = (t.cutXs[i] + t.cutXs[j]) / 2, my = (t.cutYs[i] + t.cutYs[j]) / 2;
					double ang = Math.atan2(t.cutYs[j] - t.cutYs[i], t.cutXs[j] - t.cutXs[i]);
					double len = Math.hypot(t.cutXs[j] - t.cutXs[i], t.cutYs[j] - t.cutYs[i]) + 0.5;
					double half = pass == 0 ? t.cutHalfWidth + Track.SHOULDER : t.cutHalfWidth;
					rect(g, ox + mx * sc, oy + my * sc, ang, len * sc, half * 2 * sc, pass == 0 ? snow : ice);
				}
			}
		}
		double[] sp = t.pointAt(t.startS);
		int fx = (int) Math.round(ox + sp[0] * sc), fy = (int) Math.round(oy + sp[1] * sc);
		g.fill(fx - 1, fy - 1, fx + 2, fy + 2, 0xFFFFFFFF);
		if (!preview && race != null) {
			int bx = (int) Math.round(ox + race.boat.x * sc), by = (int) Math.round(oy + race.boat.y * sc);
			g.fill(bx - 2, by - 2, bx + 2, by + 2, 0xFFFFD24A);
			if (ghostPose != null) {
				int gx = (int) Math.round(ox + ghostPose[0] * sc), gy = (int) Math.round(oy + ghostPose[1] * sc);
				g.fill(gx - 1, gy - 1, gx + 2, gy + 2, 0xFF7FF0FF);
			}
			RaceOnline.Match m = onlineMode ? startedMatch : null;
			if (m != null && m.remote.seen) {
				int ox2 = (int) Math.round(ox + m.remote.x * sc), oy2 = (int) Math.round(oy + m.remote.y * sc);
				g.fill(ox2 - 2, oy2 - 2, ox2 + 2, oy2 + 2, 0xFFFF6B6B);
			}
		}
	}

	/** Rotated filled rectangle centred at (cx, cy). */
	private static void rect(GuiGraphicsExtractor g, double cx, double cy, double ang, double len, double wid, int color) {
		if (len <= 0 || wid <= 0) return;
		g.pose().pushMatrix();
		g.pose().translate((float) cx, (float) cy);
		g.pose().rotate((float) ang);
		int hl = (int) Math.ceil(len / 2), hw = Math.max(1, (int) Math.round(wid / 2));
		g.fill(-hl, -hw, hl + 1, hw, color);
		g.pose().popMatrix();
	}

	// ------------------------------------------------------------------ race view
	private double @Nullable [] ghostPose;

	private void drawRace(GuiGraphicsExtractor g, Race r) {
		Track t = r.track;
		double alpha = Math.max(0, Math.min(1, acc / BoatPhysics.DT));
		double bx = pvx + (r.boat.x - pvx) * alpha;
		double by = pvy + (r.boat.y - pvy) * alpha;
		double bh = lerpAngle(pvh, r.boat.heading, alpha);
		ghostPose = (ghost != null && cfg().ghost && r.phase != Race.Phase.COUNTDOWN) ? ghost.poseAt(r.time) : null;

		int bg = t.id == Track.NETHER_HIGHWAY ? 0xFF1A0E0E : 0xFFBFD6E6;
		g.fill(0, 0, width, height, bg);
		drawScenery(g, t);
		drawTrackSurface(g, t);
		drawPads(g, t, r);
		drawParticles(g);

		RaceOnline.Match m = onlineMode ? startedMatch : null;
		if (ghostPose != null) {
			drawBoat(g, ghostPose[0], ghostPose[1], ghostPose[2], 0, true, false, 0xFF7FF0FF);
		}
		if (m != null && m.remote.seen) {
			drawBoat(g, m.remote.x, m.remote.y, m.remote.heading, 1, false, (m.remote.flags & RaceNet.FLAG_BOOST) != 0, 0);
			String nm = m.opponent;
			int nx = (int) Math.round(sx(m.remote.x)), ny = (int) Math.round(sy(m.remote.y) - 5 * scale());
			centered(g, nm, nx, ny, 0xFFFFC0C0);
		}
		int wood = cfg().woodIndex();
		drawBoat(g, bx, by, bh, wood, false, r.boat.boosting(), 0);
		if (r.boat.drifting) {
			// small drift indicator
		}
		drawHud(g, r, m);
		if (r.phase == Race.Phase.COUNTDOWN || goFlash > 0) {
			drawCountdown(g, r);
		}
		if (bannerTime > 0 && !banner.isEmpty()) {
			int w = font.width(banner) + 20;
			int x = width / 2 - w / 2;
			Ui.rrb(g, x, 40, w, 18, 4, 0xCC101018, Ui.C_ACCENT);
			centered(g, banner, width / 2, 45, bannerColor);
		}
		if (paused) {
			drawPause(g);
		}
		if (r.finished() && finishShownAt > 0.6) {
			drawResults(g, r, m);
		}
	}

	private static double lerpAngle(double a, double b, double t) {
		double d = b - a;
		while (d > Math.PI) d -= 2 * Math.PI;
		while (d < -Math.PI) d += 2 * Math.PI;
		return a + d * t;
	}

	private void drawScenery(GuiGraphicsExtractor g, Track t) {
		// subtle snow / netherrack texture speckle fixed in world space
		double sc = scale();
		double cell = 6.0;
		int x0 = (int) Math.floor((camX - width / 2.0 / sc) / cell) - 1, x1 = (int) Math.ceil((camX + width / 2.0 / sc) / cell) + 1;
		int y0 = (int) Math.floor((camY - height / 2.0 / sc) / cell) - 1, y1 = (int) Math.ceil((camY + height / 2.0 / sc) / cell) + 1;
		if ((x1 - x0) * (y1 - y0) > 6000) return;
		for (int gx = x0; gx <= x1; gx++) {
			for (int gy = y0; gy <= y1; gy++) {
				int hsh = gx * 734287 ^ gy * 912271;
				hsh ^= hsh >>> 13;
				hsh *= 0x5bd1e995;
				int px = (int) Math.round(sx(gx * cell + ((hsh >>> 4) & 7) * 0.7));
				int py = (int) Math.round(sy(gy * cell + ((hsh >>> 9) & 7) * 0.7));
				int c = t.id == Track.NETHER_HIGHWAY ? (((hsh & 31) == 0) ? 0xFF5A2A1A : 0xFF241414) : (((hsh & 15) == 0) ? 0xFFD2E6F2 : 0xFFCCDFEC);
				int s = (hsh & 3) == 0 ? 3 : 2;
				g.fill(px, py, px + s, py + s, c);
			}
		}
	}

	private void drawTrackSurface(GuiGraphicsExtractor g, Track t) {
		double sc = scale();
		double margin = 30;
		int wall, shoulder, ice, iceAlt, curb1, curb2;
		switch (t.id) {
			case Track.NETHER_HIGHWAY -> { wall = 0xFF2B2326; shoulder = 0xFF4A3B3F; ice = 0xFF3F6E99; iceAlt = 0xFF467AA8; curb1 = 0xFFFF7A2A; curb2 = 0xFF5A1E12; }
			case Track.GLACIER_CIRCUIT -> { wall = 0xFFEAF4FB; shoulder = 0xFFC9DCE8; ice = 0xFF62C4F2; iceAlt = 0xFF6ECCF6; curb1 = 0xFFE03A3A; curb2 = 0xFFF4F8FC; }
			default -> { wall = 0xFFF2F7FB; shoulder = 0xFFD3E1EA; ice = 0xFF55B4EE; iceAlt = 0xFF5FBEF4; curb1 = 0xFFE03A3A; curb2 = 0xFFF4F8FC; }
		}
		int step = 2;
		// passes: wall, shoulder, curb, ice
		for (int pass = 0; pass < 4; pass++) {
			for (int i = 0; i < t.sampleCount; i += step) {
				int j = (i + step) % t.sampleCount;
				double mx = (t.xs[i] + t.xs[j]) / 2, my = (t.ys[i] + t.ys[j]) / 2;
				if (Math.abs(mx - camX) * sc > width / 2.0 + margin * sc || Math.abs(my - camY) * sc > height / 2.0 + margin * sc) continue;
				double ang = Math.atan2(t.ys[j] - t.ys[i], t.xs[j] - t.xs[i]);
				double len = Math.hypot(t.xs[j] - t.xs[i], t.ys[j] - t.ys[i]) + 0.6;
				double half;
				int col;
				switch (pass) {
					case 0 -> { half = t.halfWidth + Track.SHOULDER + Track.WALL; col = wall; }
					case 1 -> { half = t.halfWidth + Track.SHOULDER; col = shoulder; }
					case 2 -> { half = t.halfWidth + 0.9; col = ((i / 6) % 2 == 0) ? curb1 : curb2; }
					default -> {
						half = t.halfWidth;
						col = ((i / 8) % 2 == 0) ? ice : iceAlt;
					}
				}
				rect(g, sx(mx), sy(my), ang, len * sc, half * 2 * sc, col);
			}
		}
		// ice cracks / texture lines
		for (int i = 0; i < t.sampleCount; i += 14) {
			int j = (i + 1) % t.sampleCount;
			double mx = t.xs[i], my = t.ys[i];
			if (Math.abs(mx - camX) * sc > width / 2.0 + margin * sc || Math.abs(my - camY) * sc > height / 2.0 + margin * sc) continue;
			double ang = Math.atan2(t.ys[j] - t.ys[i], t.xs[j] - t.xs[i]);
			double off = (((i * 7919) % 100) / 100.0 - 0.5) * t.halfWidth * 1.4;
			rect(g, sx(mx - Math.sin(ang) * off), sy(my + Math.cos(ang) * off), ang + 0.5, 3.0 * sc, 0.25 * sc, 0x33FFFFFF);
		}
		if (t.hasShortcut()) {
			for (int pass = 0; pass < 3; pass++) {
				for (int i = 0; i < t.cutXs.length - 1; i++) {
					double mx = (t.cutXs[i] + t.cutXs[i + 1]) / 2, my = (t.cutYs[i] + t.cutYs[i + 1]) / 2;
					if (Math.abs(mx - camX) * sc > width / 2.0 + margin * sc || Math.abs(my - camY) * sc > height / 2.0 + margin * sc) continue;
					double ang = Math.atan2(t.cutYs[i + 1] - t.cutYs[i], t.cutXs[i + 1] - t.cutXs[i]);
					double len = Math.hypot(t.cutXs[i + 1] - t.cutXs[i], t.cutYs[i + 1] - t.cutYs[i]) + 0.6;
					double half = pass == 0 ? t.cutHalfWidth + Track.SHOULDER + Track.WALL : pass == 1 ? t.cutHalfWidth + 0.8 : t.cutHalfWidth;
					int col = pass == 0 ? wall : pass == 1 ? (((i / 6) % 2 == 0) ? 0xFF3AD0E0 : curb2) : 0xFF7AD8F8;
					rect(g, sx(mx), sy(my), ang, len * sc, half * 2 * sc, col);
				}
			}
		}
		drawFinishLine(g, t);
	}

	private void drawFinishLine(GuiGraphicsExtractor g, Track t) {
		double[] p = t.pointAt(t.startS);
		double[] tg = t.tangentAt(t.startS);
		double ang = Math.atan2(tg[1], tg[0]);
		double sc = scale();
		int rows = 2;
		int cols = (int) Math.round(t.halfWidth * 2 / 1.5);
		double cw = t.halfWidth * 2 / cols;
		g.pose().pushMatrix();
		g.pose().translate((float) sx(p[0]), (float) sy(p[1]));
		g.pose().rotate((float) ang);
		for (int r = 0; r < rows; r++) {
			for (int c = 0; c < cols; c++) {
				int x0 = (int) Math.round((r - 1) * 1.2 * sc), x1 = (int) Math.round(r * 1.2 * sc);
				int y0 = (int) Math.round((-t.halfWidth + c * cw) * sc), y1 = (int) Math.round((-t.halfWidth + (c + 1) * cw) * sc);
				g.fill(x0, y0, x1, y1, ((r + c) % 2 == 0) ? 0xFFF8F8F8 : 0xFF15151A);
			}
		}
		g.pose().popMatrix();
	}

	private void drawPads(GuiGraphicsExtractor g, Track t, Race r) {
		double sc = scale();
		double pulse = 0.5 + 0.5 * Math.sin(System.nanoTime() / 1.5e8);
		for (Track.Pad p : t.pads) {
			double ang = Math.atan2(p.ty, p.tx);
			int glow = Ui.withAlpha(0x5CFF8A, (int) (50 + 60 * pulse));
			rect(g, sx(p.x), sy(p.y), ang, (p.halfLen * 2 + 1.6) * sc, (p.halfWid * 2 + 1.6) * sc, glow);
			rect(g, sx(p.x), sy(p.y), ang, p.halfLen * 2 * sc, p.halfWid * 2 * sc, 0xFF1E7A3A);
			// chevrons
			for (int k = -1; k <= 1; k++) {
				double cx = p.x + p.tx * k * 1.8, cy = p.y + p.ty * k * 1.8;
				rect(g, sx(cx - p.ty * 0.8), sy(cy + p.tx * 0.8), ang + 0.7, 2.2 * sc, 0.5 * sc, 0xFFB8FFD0);
				rect(g, sx(cx + p.ty * 0.8), sy(cy - p.tx * 0.8), ang - 0.7, 2.2 * sc, 0.5 * sc, 0xFFB8FFD0);
			}
			// redstone dust dots along edges
			for (int k = -2; k <= 2; k++) {
				double cx = p.x + p.tx * k * 1.1, cy = p.y + p.ty * k * 1.1;
				int dx = (int) Math.round(sx(cx - p.ty * (p.halfWid - 0.4))), dy = (int) Math.round(sy(cy + p.tx * (p.halfWid - 0.4)));
				g.fill(dx - 1, dy - 1, dx + 1, dy + 1, 0xFFFF4030);
				dx = (int) Math.round(sx(cx + p.ty * (p.halfWid - 0.4)));
				dy = (int) Math.round(sy(cy - p.tx * (p.halfWid - 0.4)));
				g.fill(dx - 1, dy - 1, dx + 1, dy + 1, 0xFFFF4030);
			}
		}
	}

	private void drawParticles(GuiGraphicsExtractor g) {
		double sc = scale();
		for (Particle p : particles) {
			int a = (int) (220 * Math.max(0, p.life / p.maxLife));
			int x = (int) Math.round(sx(p.x)), y = (int) Math.round(sy(p.y));
			int s = Math.max(1, (int) Math.round(p.size * sc * (0.6 + 0.4 * p.life / p.maxLife)));
			g.fill(x - s / 2, y - s / 2, x - s / 2 + s, y - s / 2 + s, Ui.withAlpha(p.color, a));
		}
	}

	/**
	 * Top-down wooden boat: shadow, hull with pointed bow, plank lines, inner floor, two seats and animated oars.
	 * ghostTint != 0 draws a translucent ghost.
	 */
	private void drawBoat(GuiGraphicsExtractor g, double wx, double wy, double heading, int wood, boolean ghostBoat, boolean boost, int ghostTint) {
		double sc = scale();
		int base = ghostBoat ? ghostTint : RaceConfig.WOOD_COLORS[wood];
		int dark = ghostBoat ? Ui.mix(ghostTint, 0xFF000000, 0.35f) : RaceConfig.WOOD_DARK[wood];
		int alpha = ghostBoat ? 0x70 : 0xFF;
		g.pose().pushMatrix();
		g.pose().translate((float) sx(wx), (float) sy(wy));
		g.pose().rotate((float) heading);
		double L = 2.3 * sc, W = 1.05 * sc; // half length, half width
		int o = (int) Math.round(0.35 * sc);
		// shadow
		if (!ghostBoat) hull(g, L, W, o, o, 0x40000000);
		if (boost) hull(g, L + 0.6 * sc, W + 0.6 * sc, 0, 0, 0x805CFF8A);
		// oars (animated rowing)
		double row = Math.sin(System.nanoTime() / 1.2e8) * 0.45;
		int oar = Ui.withAlpha(ghostBoat ? ghostTint : 0xFF8A6236, alpha);
		for (int side = -1; side <= 1; side += 2) {
			g.pose().pushMatrix();
			g.pose().translate((float) (-0.2 * sc), (float) (side * W * 0.8));
			g.pose().rotate((float) (side * (1.25 + row)));
			int len = (int) Math.round(2.0 * sc);
			g.fill(0, -1, len, 1, oar);
			g.fill((int) (len * 0.75), -2, len + 1, 2, oar);
			g.pose().popMatrix();
		}
		hull(g, L, W, 0, 0, Ui.withAlpha(dark, alpha));
		hull(g, L - 0.25 * sc, W - 0.22 * sc, 0, 0, Ui.withAlpha(base, alpha));
		// inner floor
		int floor = Ui.withAlpha(Ui.mix(base, 0xFF000000, 0.25f), alpha);
		g.fill((int) (-L * 0.62), (int) (-W * 0.55), (int) (L * 0.45), (int) (W * 0.55), floor);
		// plank lines
		int plank = Ui.withAlpha(dark, ghostBoat ? 0x60 : 0xB0);
		for (int k = -1; k <= 1; k++) {
			int xx = (int) Math.round(k * L * 0.38);
			g.fill(xx, (int) (-W * 0.55), xx + 1, (int) (W * 0.55), plank);
		}
		// seats
		int seat = Ui.withAlpha(Ui.mix(base, 0xFFFFFFFF, 0.2f), alpha);
		g.fill((int) (-L * 0.35), (int) (-W * 0.6), (int) (-L * 0.18), (int) (W * 0.6), seat);
		g.fill((int) (L * 0.12), (int) (-W * 0.6), (int) (L * 0.28), (int) (W * 0.6), seat);
		g.pose().popMatrix();
	}

	/** Hull shape pointing +x: rectangular stern, tapered bow, drawn as vertical slices. */
	private static void hull(GuiGraphicsExtractor g, double L, double W, int ox, int oy, int color) {
		int slices = Math.max(6, (int) (L * 2));
		for (int i = 0; i < slices; i++) {
			double x0 = -L + 2 * L * i / slices, x1 = -L + 2 * L * (i + 1) / slices;
			double xm = (x0 + x1) / 2;
			double f = xm / L; // -1..1
			double w = f < 0.35 ? W : W * Math.max(0.12, 1 - (f - 0.35) / 0.65 * 0.9);
			if (f < -0.9) w *= 0.85;
			g.fill((int) Math.round(x0) + ox, (int) Math.round(-w) + oy, (int) Math.round(x1) + 1 + ox, (int) Math.round(w) + oy, color);
		}
	}

	// ------------------------------------------------------------------ HUD
	private void drawHud(GuiGraphicsExtractor g, Race r, RaceOnline.@Nullable Match m) {
		BoatPhysics b = r.boat;
		// top-left: lap & timers
		int x = 6, y = 6;
		Ui.rrb(g, x, y, 128, 58, 5, 0xD0101016, Ui.C_PANEL_BORDER);
		String lapTxt = timeTrial ? "Time Trial  Lap " + r.lap + "/" + r.laps : "Lap " + r.lap + "/" + r.laps;
		g.text(font, lapTxt, x + 6, y + 5, Ui.C_TEXT, false);
		g.text(font, "Time", x + 6, y + 18, Ui.C_SUB, false);
		String tt = Race.formatTime(r.finished() ? r.finishTime : r.time);
		g.text(font, tt, x + 122 - font.width(tt), y + 18, Ui.C_TEXT, false);
		double curLap = r.time - r.lastLapStart;
		g.text(font, "Lap time", x + 6, y + 30, Ui.C_SUB, false);
		String lt = Race.formatTime(r.finished() && !r.lapTimes.isEmpty() ? r.lapTimes.get(r.lapTimes.size() - 1) : curLap);
		g.text(font, lt, x + 122 - font.width(lt), y + 30, Ui.C_TEXT, false);
		double best = cfg().bestRace(trackIndex);
		g.text(font, "Best", x + 6, y + 42, Ui.C_SUB, false);
		String bs = best > 0 ? Race.formatTime(best) : "--:--.---";
		g.text(font, bs, x + 122 - font.width(bs), y + 42, best > 0 ? Ui.C_GOOD : Ui.C_SUB, false);

		// ghost delta
		if (ghost != null && cfg().ghost && r.phase != Race.Phase.COUNTDOWN && !r.lapTimes.isEmpty() || (ghost != null && cfg().ghost && r.time > 1 && r.phase == Race.Phase.RACING)) {
			double[] gp = ghost.poseAt(r.time);
			if (gp != null) {
				Track.Hit gh = r.track.nearest(gp[0], gp[1]);
				Track.Hit mh = r.track.nearest(b.x, b.y);
				double d = r.track.forwardDelta(gh.s, mh.s);
				double secs = d / Math.max(6, b.speed());
				String ds = (secs >= 0 ? "+" : "-") + String.format("%.2f", Math.abs(secs)) + " vs ghost";
				int col = secs >= 0 ? Ui.C_GOOD : Ui.C_BAD;
				// sign: ahead means negative time
				ds = (secs >= 0 ? "-" : "+") + String.format("%.2f", Math.abs(secs)) + "s vs ghost";
				col = secs >= 0 ? Ui.C_GOOD : Ui.C_BAD;
				Ui.rrb(g, x, y + 62, 128, 14, 4, 0xD0101016, Ui.C_PANEL_BORDER);
				centered(g, ds, x + 64, y + 65, col);
			}
		}

		// top-right: minimap + leaderboard
		Track t = r.track;
		int mw = 96, mh = 80;
		int mx0 = width - mw - 6;
		Ui.rrb(g, mx0, 6, mw, mh, 5, 0xD0101016, Ui.C_PANEL_BORDER);
		drawMiniTrack(g, t, mx0 + 4, 10, mw - 8, mh - 8, false);

		// leaderboard
		List<String[]> rows = new ArrayList<>();
		if (m != null) {
			double myProg = r.progress();
			Track.Hit oh = t.nearest(m.remote.x, m.remote.y);
			rows.add(new String[]{"You", r.finished() ? Race.formatTime(r.finishTime) : "Lap " + r.lap, "me"});
			rows.add(new String[]{m.opponent, m.opponentFinished ? Race.formatTime(m.opponentTime) : (m.remote.seen ? "Lap " + m.remote.lap : "..."), "opp"});
			if (m.remote.seen && !r.finished() && !m.opponentFinished) {
				double op = oh.s;
			}
		} else {
			rows.add(new String[]{"You", "Lap " + r.lap, "me"});
			if (ghost != null && cfg().ghost) {
				rows.add(new String[]{"Best Ghost", ghost.finishTime > 0 ? Race.formatTime(ghost.finishTime) : "", "ghost"});
			}
			List<Double> recent = new ArrayList<>(cfg().recent(trackIndex));
			recent.sort(Double::compare);
			int n = 0;
			for (double d : recent) {
				if (n >= 3) break;
				rows.add(new String[]{"Run " + (n + 1), Race.formatTime(d), ""});
				n++;
			}
		}
		int lh = 12 + rows.size() * 11;
		int ly = 6 + mh + 4;
		Ui.rrb(g, mx0, ly, mw, lh, 5, 0xD0101016, Ui.C_PANEL_BORDER);
		g.text(font, m != null ? "Race" : "Leaderboard", mx0 + 5, ly + 3, Ui.C_SUB, false);
		for (int i = 0; i < rows.size(); i++) {
			String[] row = rows.get(i);
			int col = row[2].equals("me") ? Ui.C_WARN : row[2].equals("ghost") ? 0xFF7FF0FF : row[2].equals("opp") ? 0xFFFF9A9A : Ui.C_TEXT;
			g.text(font, trim(row[0], 48), mx0 + 5, ly + 13 + i * 11, col, false);
			g.text(font, row[1], mx0 + mw - 5 - font.width(row[1]), ly + 13 + i * 11, col, false);
		}

		// speedometer bottom-left
		int sw = 104, sh = 46;
		int sy0 = height - sh - 6;
		Ui.rrb(g, 6, sy0, sw, sh, 5, 0xD0101016, Ui.C_PANEL_BORDER);
		double sp = b.speed();
		String spd = String.format("%.1f", sp);
		g.text(font, spd, 12, sy0 + 6, b.boosting() ? Ui.C_GOOD : Ui.C_TEXT, false);
		g.text(font, "blocks/s", 16 + font.width(spd), sy0 + 6, Ui.C_SUB, false);
		// gauge
		int gx = 12, gy = sy0 + 20, gw = sw - 12, gh = 6;
		g.fill(gx, gy, gx + gw, gy + gh, Ui.C_TRACK);
		double frac = Math.min(1, sp / BoatPhysics.BOOST_MAX_SPEED);
		int gc = b.boosting() ? 0xFF5CFF8A : sp > BoatPhysics.MAX_SPEED * 0.85 ? Ui.C_WARN : Ui.C_ACCENT;
		g.fill(gx, gy, gx + (int) (gw * frac), gy + gh, gc);
		int capX = gx + (int) (gw * BoatPhysics.MAX_SPEED / BoatPhysics.BOOST_MAX_SPEED);
		g.fill(capX, gy - 1, capX + 1, gy + gh + 1, 0xFFFFFFFF);
		String st = b.boosting() ? "BOOST!" : b.drifting ? "DRIFT" : b.surface == Track.Surface.SNOW ? "PACKED SNOW" : "";
		g.text(font, st, 12, sy0 + 31, b.boosting() ? Ui.C_GOOD : b.drifting ? 0xFF7FF0FF : Ui.C_WARN, false);
		if (b.bumpedThisStep || shake > 0.2) {
			// wall bump feedback flash at edges
		}

		// track name bottom-right
		String tn = t.name;
		g.text(font, tn, width - 8 - font.width(tn), height - 14, 0xCCFFFFFF, true);

		// checkpoint hint
		if (r.skippedGates > 0 && r.phase == Race.Phase.RACING && bannerTime <= 0) {
			// nothing persistent
		}
		// pause button
		button(g, width / 2 - 18, 6, 36, 14, "Pause", () -> paused = true, 0);
	}

	private void drawCountdown(GuiGraphicsExtractor g, Race r) {
		int cx = width / 2, cy = height / 2 - 40;
		// starting lights: 3 lamps
		int lw = 22, gap = 8;
		int total = 3 * lw + 2 * gap;
		int x0 = cx - total / 2;
		Ui.rrb(g, x0 - 8, cy - 14, total + 16, lw + 16, 5, 0xE0101016, Ui.C_PANEL_BORDER);
		int lit = r.phase == Race.Phase.COUNTDOWN ? 4 - r.countdownShown : 3;
		for (int i = 0; i < 3; i++) {
			int lx = x0 + i * (lw + gap);
			boolean on = r.phase == Race.Phase.COUNTDOWN && i < lit;
			int col = r.phase != Race.Phase.COUNTDOWN ? 0xFF30D050 : on ? 0xFFE03030 : 0xFF3A1A1A;
			Ui.rr(g, lx, cy - 6, lw, lw, 4, 0xFF050508);
			Ui.rr(g, lx + 2, cy - 4, lw - 4, lw - 4, 4, col);
		}
		String txt = r.phase == Race.Phase.COUNTDOWN ? String.valueOf(Math.max(1, r.countdownShown)) : "GO!";
		int col = r.phase == Race.Phase.COUNTDOWN ? Ui.C_TEXT : Ui.C_GOOD;
		g.pose().pushMatrix();
		g.pose().translate(cx, cy + lw + 14);
		g.pose().scale(3f, 3f);
		centered(g, txt, 0, 0, col);
		g.pose().popMatrix();
		RaceOnline.Match m = onlineMode ? startedMatch : null;
		if (m != null && r.phase == Race.Phase.COUNTDOWN) {
			centered(g, "vs " + m.opponent + (m.opponentReady ? "" : " (connecting...)"), cx, cy + lw + 46, Ui.C_SUB);
		}
	}

	private void drawPause(GuiGraphicsExtractor g) {
		g.fill(0, 0, width, height, 0x99000000);
		int w = 180, h = 118;
		int x = width / 2 - w / 2, y = height / 2 - h / 2;
		Ui.rrb(g, x, y, w, h, 6, Ui.C_PANEL, Ui.C_PANEL_BORDER);
		centered(g, "Paused", width / 2, y + 8, Ui.C_TEXT);
		button(g, x + 14, y + 26, w - 28, 18, "Resume", () -> { paused = false; lastFrame = System.nanoTime(); click(); }, 2);
		boolean online = onlineMode && startedMatch != null;
		button(g, x + 14, y + 48, w - 28, 18, "Restart (R)", online ? null : () -> restart(), 1);
		button(g, x + 14, y + 70, w - 28, 18, "Settings", () -> Minecraft.getInstance().gui.setScreen(new SettingsScreen(this)), 0);
		button(g, x + 14, y + 92, w - 28, 18, online ? "Leave Race" : "Quit to Tracks", () -> quitRace(), 3);
	}

	private void drawResults(GuiGraphicsExtractor g, Race r, RaceOnline.@Nullable Match m) {
		g.fill(0, 0, width, height, 0x88000000);
		int w = 230, h = m != null ? 150 : 160;
		int x = width / 2 - w / 2, y = height / 2 - h / 2;
		Ui.rrb(g, x, y, w, h, 6, Ui.C_PANEL, Ui.C_PANEL_BORDER);
		String title = m != null ? (m.opponentFinished || m.opponentLeft ? (m.opponentLeft ? "Opponent left" : (r.finishTime <= m.opponentTime ? "You won!" : "You lost")) : "Finished - waiting for " + m.opponent) : (timeTrial ? "Time Trial Complete" : "Race Complete");
		centered(g, title, width / 2, y + 8, m != null && m.opponentFinished && r.finishTime > m.opponentTime ? Ui.C_BAD : Ui.C_GOOD);
		int ly = y + 24;
		centered(g, "Total  " + Race.formatTime(r.finishTime), width / 2, ly, Ui.C_TEXT);
		ly += 12;
		for (int i = 0; i < r.lapTimes.size(); i++) {
			String s = "Lap " + (i + 1) + "  " + Race.formatTime(r.lapTimes.get(i));
			centered(g, s, width / 2, ly, Ui.C_SUB);
			ly += 10;
		}
		if (m != null) {
			centered(g, m.opponent + "  " + (m.opponentFinished ? Race.formatTime(m.opponentTime) : m.opponentLeft ? "left" : "still racing..."), width / 2, ly + 2, 0xFFFF9A9A);
			ly += 14;
			int bw = (w - 36) / 2;
			boolean canRematch = !m.opponentLeft && m.iFinished;
			button(g, x + 12, y + h - 26, bw, 18, m.rematchAskedByMe ? "Rematch sent" : m.rematchAskedByThem ? "Accept Rematch" : "Rematch", canRematch && !m.rematchAskedByMe ? () -> { RaceOnline.rematch(); click(); } : null, 2);
			button(g, x + 24 + bw, y + h - 26, bw, 18, "Back", () -> quitRace(), 0);
		} else {
			if (newBest) {
				centered(g, "New Personal Best!", width / 2, ly + 2, Ui.C_WARN);
			} else {
				double best = cfg().bestRace(trackIndex);
				centered(g, "Best  " + (best > 0 ? Race.formatTime(best) : "-"), width / 2, ly + 2, Ui.C_SUB);
			}
			int bw = (w - 36) / 2;
			button(g, x + 12, y + h - 26, bw, 18, "Race Again (R)", () -> restart(), 2);
			button(g, x + 24 + bw, y + h - 26, bw, 18, "Tracks", () -> toMenu(), 0);
		}
	}
}
