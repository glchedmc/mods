package dev.glchd.wrapped.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.NativeImage;
import dev.glchd.wrapped.client.ui.Ui;
import dev.glchd.wrapped.core.DataAggregator;
import dev.glchd.wrapped.core.MinecraftScanner;
import dev.glchd.wrapped.core.WrappedData;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.function.DoubleFunction;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

/**
 * The Spotify Wrapped / Apple Music Replay-style story slideshow: segmented progress bar, animated gradients with
 * floating blocks, count-up numbers, animated bar charts and a poster-style summary card that can be saved as a PNG.
 * Everything is drawn by hand; clicks are hit-tested against regions recorded while drawing.
 */
public class WrappedScreen extends Screen {
	private final @Nullable Screen parent;

	private record Slide(String id, int top, int bottom, int accent, Draw draw) {
	}

	private interface Draw {
		void draw(GuiGraphicsExtractor g, float t);
	}

	private record Hit(int x, int y, int w, int h, Runnable run) {
		boolean contains(double mx, double my) {
			return mx >= x && mx < x + w && my >= y && my < y + h;
		}
	}

	private record Particle(float x, float speed, float size, float phase, boolean light) {
	}

	private record ShotTex(Identifier id, int w, int h) {
	}

	private final List<Slide> slides = new ArrayList<>();
	private final List<Hit> hits = new ArrayList<>();
	private final List<Particle> particles = new ArrayList<>();
	private @Nullable WrappedData data;
	private int index;
	private int prevIndex = -1;
	private int dir = 1;
	private long slideStart = System.currentTimeMillis();
	private long pausedAt;
	private boolean paused;
	private int builtVersion = -1;
	private int year;
	private float alpha = 1f;
	private int mouseX, mouseY;
	private int @Nullable [] musicRect;
	private String status = "";
	private long statusUntil;
	// Save Card: hide the controls for a couple of frames, then grab the screen
	private int captureState;
	private int captureFrames;
	// screenshot thumbnails for the Memories slide
	private final List<ShotTex> shotTex = new ArrayList<>();
	private volatile List<NativeImage> pendingShots;
	private boolean shotsRequested;

	public WrappedScreen(@Nullable Screen parent) {
		super(Component.literal("Minecraft Wrapped"));
		this.parent = parent;
		this.year = WrappedManager.selectedYear();
		Random r = new Random(1337);
		for (int i = 0; i < 46; i++) {
			particles.add(new Particle(r.nextFloat(), 0.012f + r.nextFloat() * 0.03f, 2 + r.nextFloat() * 6, r.nextFloat(), r.nextBoolean()));
		}
	}

	@Override
	protected void init() {
		WrappedMusic.start(); // also when coming back from Settings & Scan
		WrappedManager.ensureScanned();
		rebuild(false);
	}

	@Override
	public boolean isPauseScreen() {
		return true;
	}

	@Override
	public void onClose() {
		Minecraft.getInstance().gui.setScreen(parent);
	}

	@Override
	public void removed() {
		releaseShots();
		WrappedMusic.stop();
	}

	// ============================================================================================ data -> slides
	private void rebuild(boolean resetIndex) {
		builtVersion = WrappedManager.version();
		data = WrappedManager.get(year);
		slides.clear();
		if (data == null) {
			return;
		}
		WrappedData d = data;
		slides.add(new Slide("welcome", 0xFF2A0D4F, 0xFF0B0814, 0xFFB27CFF, this::slideWelcome));
		if (d.empty()) {
			slides.add(new Slide("empty", 0xFF1E1E2A, 0xFF08080C, 0xFF8D8DA3, this::slideEmpty));
		} else {
			if (d.hours > 0 || d.sessions > 0) {
				slides.add(new Slide("time", 0xFF0F3D2E, 0xFF04100B, 0xFF4ADE80, this::slideTime));
			}
			slides.add(new Slide("style", 0xFF4A1238, 0xFF12060F, 0xFFFF5FA2, this::slideStyle));
			if (d.blocksMined > 0) {
				slides.add(new Slide("blocks", 0xFF3B2A12, 0xFF110B05, 0xFFFFB547, this::slideBlocks));
			}
			if (d.mobKills > 0 || d.deaths > 0) {
				slides.add(new Slide("combat", 0xFF4A0F12, 0xFF120405, 0xFFFF5A5A, this::slideCombat));
			}
			if (d.totalKm > 0) {
				slides.add(new Slide("move", 0xFF0E2E4D, 0xFF050C14, 0xFF4FC3FF, this::slideMove));
			}
			if (d.worldsPlayed > 0 || !d.serversJoined.isEmpty() || !d.savedServers.isEmpty() || d.advancements > 0) {
				slides.add(new Slide("worlds", 0xFF113F3F, 0xFF051212, 0xFF3EE6D0, this::slideWorlds));
			}
			slides.add(new Slide("launchers", 0xFF2B1B4D, 0xFF0A0614, 0xFF8B7CFF, this::slideLaunchers));
			if (d.sessions > 0 || d.screenshots > 0) {
				slides.add(new Slide("activity", 0xFF3D3A0E, 0xFF121104, 0xFFF5E050, this::slideActivity));
			}
		}
		slides.add(new Slide("summary", 0xFF1D1036, 0xFF07050E, 0xFFB27CFF, this::slideSummary));
		if (resetIndex || index >= slides.size()) {
			index = 0;
		}
		prevIndex = -1;
		slideStart = System.currentTimeMillis();
		releaseShots();
		shotsRequested = false;
	}

	private void go(int to) {
		if (slides.isEmpty()) {
			return;
		}
		to = Math.max(0, Math.min(slides.size() - 1, to));
		if (to == index) {
			if (to == slides.size() - 1) {
				slideStart = System.currentTimeMillis() - (long) (slideMs() * 0.999); // keep the last bar full
			}
			return;
		}
		dir = to > index ? 1 : -1;
		prevIndex = index;
		index = to;
		slideStart = System.currentTimeMillis();
		pausedAt = slideStart;
	}

	private long slideMs() {
		return WrappedConfig.get().slideSeconds * 1000L;
	}

	private void cycleTimeframe() {
		List<Integer> tf = WrappedManager.timeframes();
		int i = tf.indexOf(year);
		year = tf.get((i + 1) % tf.size());
		WrappedConfig.get().year = year == WrappedManager.currentYear() ? -1 : year;
		WrappedConfig.save();
		rebuild(true);
	}

	@Override
	public void tick() {
		WrappedMusic.tick();
		if (builtVersion != WrappedManager.version()) {
			rebuild(false);
		}
		if (captureState == 1 && captureFrames >= 2) {
			captureState = 2;
			saveCard();
		}
		if (!slides.isEmpty() && WrappedConfig.get().autoAdvance && !paused && captureState == 0 && index < slides.size() - 1
			&& System.currentTimeMillis() - slideStart > slideMs()) {
			go(index + 1);
		}
	}

	// ============================================================================================ rendering
	@Override
	public void extractBackground(GuiGraphicsExtractor g, int mx, int my, float a) {
		mouseX = mx;
		mouseY = my;
		hits.clear();
		uploadShots();
		long now = System.currentTimeMillis();
		float t = (now - slideStart) / 1000f;
		if (paused) {
			t = (pausedAt - slideStart) / 1000f;
		}
		float tr = clamp((now - slideStart) / 320f);
		float e = ease(tr);
		if (slides.isEmpty()) {
			drawGradient(g, 0xFF1A0B33, 0xFF07050E, 1f);
			drawParticles(g, now, 0xFFB27CFF);
			drawScanning(g, now);
			return;
		}
		Slide s = slides.get(index);
		if (prevIndex >= 0 && prevIndex < slides.size() && tr < 1f) {
			Slide p = slides.get(prevIndex);
			drawGradient(g, p.top, p.bottom, 1f);
			drawGradient(g, s.top, s.bottom, e);
		} else {
			drawGradient(g, s.top, s.bottom, 1f);
		}
		drawParticles(g, now, s.accent);
		alpha = Math.max(0.04f, e);
		g.pose().pushMatrix();
		g.pose().translate((1 - e) * 28 * dir, 0);
		try {
			s.draw.draw(g, t);
		} catch (RuntimeException ex) {
			WrappedClient.LOGGER.warn("Wrapped slide {} failed to draw", s.id, ex);
		}
		g.pose().popMatrix();
		alpha = 1f;
		if (captureState == 0) {
			drawProgress(g, now);
			drawMacBanner(g);
			drawControls(g);
		} else {
			captureFrames++;
		}
		if (!status.isEmpty() && now < statusUntil) {
			int w = font.width(status) + 12;
			Ui.rr(g, (width - w) / 2, height - 56, w, 14, 4, 0xC0000000);
			g.text(font, status, (width - w) / 2 + 6, height - 53, 0xFFFFFFFF, false);
		}
	}

	private void drawGradient(GuiGraphicsExtractor g, int top, int bottom, float a) {
		g.fillGradient(0, 0, width, height, Ui.alpha(top, a), Ui.alpha(bottom, a));
	}

	private void drawParticles(GuiGraphicsExtractor g, long now, int accent) {
		float time = (now % 1_000_000L) / 1000f;
		for (Particle p : particles) {
			float prog = (time * p.speed + p.phase) % 1f;
			int y = (int) (height + 12 - prog * (height + 24));
			int x = (int) (p.x * width + Math.sin(time * 0.6 + p.phase * 12) * 10);
			int sz = (int) p.size;
			int a = (int) (40 * Math.sin(prog * Math.PI));
			int col = p.light ? Ui.withAlpha(0xFFFFFF, Math.max(0, a / 2)) : Ui.withAlpha(accent, Math.max(0, a));
			Ui.rr(g, x, y, sz, sz, Math.min(2, sz / 3), col);
		}
	}

	private void drawScanning(GuiGraphicsExtractor g, long now) {
		MinecraftScanner.Progress p = WrappedManager.progress();
		int cx = width / 2;
		int y = height / 2 - 50;
		big(g, "Minecraft Wrapped", cx, y, 2.2f, 0xFFFFFFFF, true);
		y += 30;
		g.centeredText(font, "Searching your whole computer for Minecraft data" + ".".repeat((int) (now / 400 % 4)), cx, y, 0xFFD8CCFF);
		y += 18;
		// spinner
		for (int i = 0; i < 8; i++) {
			double ang = i / 8.0 * Math.PI * 2 + now / 180.0;
			int px = (int) (cx + Math.cos(ang) * 10);
			int py = (int) (y + 10 + Math.sin(ang) * 10);
			int aa = 60 + (int) (195 * ((i + now / 120) % 8) / 8.0);
			Ui.rr(g, px - 2, py - 2, 4, 4, 1, Ui.withAlpha(0xB27CFF, aa));
		}
		y += 30;
		String line = p.dirs.get() + " folders scanned  \u00b7  " + p.launchers.get() + " launchers  \u00b7  " + p.instances.get()
			+ " game folders  \u00b7  " + p.files.get() + " files read";
		g.centeredText(font, line, cx, y, 0xFFFFFFFF);
		y += 14;
		g.centeredText(font, clipW(p.phase, width - 40), cx, y, 0xFF9C90C0);
		button(g, cx - 50, height - 30, 100, 18, "Settings & Scan", false, () -> minecraft.gui.setScreen(new WrappedSettingsScreen(this)));
	}

	private void drawProgress(GuiGraphicsExtractor g, long now) {
		int n = slides.size();
		int gap = 3;
		int x0 = 12;
		int total = width - 24;
		int w = (total - gap * (n - 1)) / Math.max(1, n);
		float cur = paused ? (pausedAt - slideStart) / (float) slideMs() : (now - slideStart) / (float) slideMs();
		if (!WrappedConfig.get().autoAdvance) {
			cur = 1f;
		}
		for (int i = 0; i < n; i++) {
			int x = x0 + i * (w + gap);
			Ui.rr(g, x, 8, w, 3, 1, 0x50FFFFFF);
			float f = i < index ? 1f : i == index ? clamp(cur) : 0f;
			if (f > 0) {
				Ui.rr(g, x, 8, Math.max(2, (int) (w * f)), 3, 1, 0xFFFFFFFF);
			}
		}
		String tf = data == null ? "" : data.timeframeLabel;
		g.text(font, "MINECRAFT WRAPPED  \u00b7  " + tf.toUpperCase(Locale.ROOT), 12, 15, 0xC0FFFFFF, false);
		String right = (index + 1) + " / " + n + (paused ? "  \u00b7  paused" : "");
		g.text(font, right, width - 12 - font.width(right), 15, 0xC0FFFFFF, false);
	}

	/** macOS: shown when protected folders (Documents, Desktop, Downloads...) could not be read. */
	private void drawMacBanner(GuiGraphicsExtractor g) {
		if (!MacPermissions.needsHelp() || WrappedConfig.get().hideMacPermissionBanner) {
			return;
		}
		int w = Math.min(width - 24, 520);
		int x = (width - w) / 2;
		int y = 28;
		Ui.rrb(g, x, y, w, 36, 6, 0xD0201020, 0xFFFFD24A);
		String t = clipW("macOS blocked access to: " + MacPermissions.shortList() + ". Some Minecraft data may be missing.", w - 16);
		g.text(font, t, x + 8, y + 5, 0xFFFFD24A, false);
		int bw = (w - 16 - 12) / 3;
		button(g, x + 8, y + 17, bw, 15, "Grant Mac Permission", true, () -> MacPermissions.requestAccess(WrappedManager::startScan));
		button(g, x + 8 + bw + 6, y + 17, bw, 15, "Open Mac Settings", false, MacPermissions::openFullDiskAccess);
		button(g, x + 8 + 2 * (bw + 6), y + 17, bw, 15, "Hide", false, () -> {
			WrappedConfig.get().hideMacPermissionBanner = true;
			WrappedConfig.save();
		});
	}

	private void drawControls(GuiGraphicsExtractor g) {
		int y = height - 24;
		int bw = 96;
		boolean last = index == slides.size() - 1;
		int count = last ? 4 : 3;
		int total = count * bw + (count - 1) * 6;
		int x = (width - total) / 2;
		button(g, x, y, bw, 16, "Settings & Scan", false, () -> minecraft.gui.setScreen(new WrappedSettingsScreen(this)));
		x += bw + 6;
		button(g, x, y, bw, 16, "Timeframe: " + WrappedManager.label(year), false, this::cycleTimeframe);
		x += bw + 6;
		if (last) {
			button(g, x, y, bw, 16, "Save Card", true, this::startCapture);
			x += bw + 6;
		}
		musicButton(g, x, y, bw, 16);
		// corner hints only when the bottom bar leaves room for them
		int barLeft = (width - total) / 2;
		String nav = "\u25C0 \u25B6  click / arrows";
		if (barLeft > font.width(nav) + 20) {
			g.text(font, nav, 12, height - 20, 0x90FFFFFF, false);
		}
		String sp = paused ? "Space: resume" : "Space: pause";
		if (width - (barLeft + total) > font.width(sp) + 20) {
			g.text(font, sp, width - 12 - font.width(sp), height - 20, 0x90FFFFFF, false);
		}
	}

	/** Music button: left click mutes/unmutes, right click switches to the next track. */
	private void musicButton(GuiGraphicsExtractor g, int x, int y, int w, int h) {
		boolean hov = mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + h;
		Ui.rrb(g, x, y, w, h, 6, hov ? 0x60FFFFFF : 0x38000000, hov ? 0xA0FFFFFF : 0x50FFFFFF);
		String l = clipW(WrappedMusic.buttonLabel(), w - 8);
		g.text(font, l, x + (w - font.width(l)) / 2, y + (h - 8) / 2, 0xFFFFFFFF, false);
		hits.add(new Hit(x, y, w, h, WrappedMusic::toggleMute));
		musicRect = new int[] {x, y, w, h};
	}

	private void button(GuiGraphicsExtractor g, int x, int y, int w, int h, String label, boolean primary, Runnable run) {
		boolean hov = mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + h;
		int fill = primary ? (hov ? 0xFFFFFFFF : 0xFFEDE7FF) : (hov ? 0x60FFFFFF : 0x38000000);
		int border = primary ? 0xFFFFFFFF : (hov ? 0xA0FFFFFF : 0x50FFFFFF);
		Ui.rrb(g, x, y, w, h, 6, fill, border);
		String l = clipW(label, w - 8);
		g.text(font, l, x + (w - font.width(l)) / 2, y + (h - 8) / 2, primary ? 0xFF1A1030 : 0xFFFFFFFF, false);
		hits.add(new Hit(x, y, w, h, run));
	}

	// ============================================================================================ slides
	private void slideWelcome(GuiGraphicsExtractor g, float t) {
		WrappedData d = data;
		int cx = width / 2;
		int y = top(0.14f);
		g.centeredText(font, label("WE SEARCHED YOUR WHOLE COMPUTER"), cx, y, col(0xC8B8FF));
		y += 20;
		big(g, "Your Minecraft", cx, y, 2.4f, col(0xFFFFFF), true);
		y += 26;
		big(g, "Wrapped " + (d.year == 0 ? "" : d.year), cx, y, 3.2f, col(0xB27CFF), true);
		y += 40;
		int tw = Math.min(110, (width - 60) / 3);
		int tx = cx - (tw * 3 + 16) / 2;
		tile(g, tx, y, tw, 40, roll(d.launchers, t, 0.2f), d.launchers == 1 ? "launcher" : "launchers", 0xB27CFF);
		tile(g, tx + tw + 8, y, tw, 40, roll(d.instances, t, 0.35f), d.instances == 1 ? "game folder" : "game folders", 0xB27CFF);
		tile(g, tx + 2 * (tw + 8), y, tw, 40, roll(d.worldsFound, t, 0.5f), d.worldsFound == 1 ? "world" : "worlds", 0xB27CFF);
		y += 52;
		chips(g, d.launcherNames, cx, y, Math.min(width - 40, 420), 0xB27CFF, t, 0.7f);
	}

	private void slideEmpty(GuiGraphicsExtractor g, float t) {
		int cx = width / 2;
		int y = top(0.3f);
		big(g, "No Minecraft play found", cx, y, 2f, col(0xFFFFFF), true);
		y += 28;
		g.centeredText(font, "for " + data.timeframeLabel + ". Try another timeframe, or add a folder in Settings & Scan.", cx, y, col(0xC0C0D0));
	}

	private void slideTime(GuiGraphicsExtractor g, float t) {
		WrappedData d = data;
		int cx = width / 2;
		int y = top(0.12f);
		g.centeredText(font, label("YOU PLAYED FOR"), cx, y, col(0xA8F0C4));
		y += 18;
		double hours = d.hours * ease(clamp(t / 1.4f));
		big(g, hours < 10 ? String.format(Locale.ROOT, "%.1f", hours) : fmt(Math.round(hours)), cx, y, 5f, col(0x4ADE80), true);
		y += 46;
		big(g, d.hours == 1 ? "hour" : "hours", cx, y, 1.6f, col(0xFFFFFF), true);
		y += 18;
		String sub = d.hours >= 24 ? String.format(Locale.ROOT, "That's %.1f full days of Minecraft.", d.hours / 24)
			: fmt(Math.round(d.hours * 60)) + " minutes of Minecraft.";
		g.centeredText(font, sub, cx, y, col(0xD0E8DA));
		y += 18;
		int tw = Math.min(96, (width - 60) / 4);
		int tx = cx - (tw * 4 + 24) / 2;
		tile(g, tx, y, tw, 40, roll(d.sessions, t, 0.4f), "sessions", 0x4ADE80);
		tile(g, tx + (tw + 8), y, tw, 40, roll(d.activeDays, t, 0.5f), "days played", 0x4ADE80);
		tile(g, tx + 2 * (tw + 8), y, tw, 40, roll(d.longestStreak, t, 0.6f), "day streak", 0x4ADE80);
		tile(g, tx + 3 * (tw + 8), y, tw, 40, DataAggregator.hourLabel(d.peakHour), "peak hour", 0x4ADE80);
		y += 50;
		if (d.peakHour >= 0 && t > 0.8f) {
			String nick = hourNickname(d.peakHour);
			String extra = (d.peakDay.isEmpty() ? "" : "  \u00b7  Favorite day: " + d.peakDay)
				+ (d.avgSessionMin > 0 ? "  \u00b7  Avg session " + mins(d.avgSessionMin) : "");
			g.centeredText(font, Component.literal(nick).withStyle(ChatFormatting.BOLD), cx, y, col(0x4ADE80));
			g.centeredText(font, clipW(extra.replaceFirst("^  \u00b7  ", ""), width - 30), cx, y + 12, col(0xC8D8CE));
		}
		if (d.hoursStats > 0 && d.hoursLogs > 0) {
			g.centeredText(font, String.format(Locale.ROOT, "World stats: %.1f h  \u00b7  Game logs: %.1f h (incl. servers)", d.hoursStats, d.hoursLogs),
				cx, height - 46, col(0x80A090));
		}
	}

	private void slideStyle(GuiGraphicsExtractor g, float t) {
		WrappedData d = data;
		int cx = width / 2;
		int y = top(0.16f);
		g.centeredText(font, label("YOUR PLAY STYLE IS"), cx, y, col(0xFFB8D6));
		y += 28;
		float reveal = ease(clamp((t - 0.5f) / 0.7f));
		float sc = 2.2f + 1.0f * reveal;
		int oldA = (int) (alpha * 255);
		alpha *= Math.max(0.05f, reveal);
		big(g, d.archetype, cx, y, Math.min(sc, fitScale(d.archetype, width - 40, 3.2f)), col(0xFF5FA2), true);
		alpha = oldA / 255f;
		y += 44;
		if (t > 1.0f) {
			int ly = y;
			for (String line : wrap(d.archetypeReason, Math.min(width - 60, 360))) {
				g.centeredText(font, line, cx, ly, col(0xFFFFFF));
				ly += 11;
			}
			y = ly + 12;
			chips(g, d.archetypeBadges, cx, y, Math.min(width - 40, 420), 0xFF5FA2, t, 1.2f);
		}
	}

	private void slideBlocks(GuiGraphicsExtractor g, float t) {
		WrappedData d = data;
		int cx = width / 2;
		int y = top(0.1f);
		g.centeredText(font, label("YOU BROKE"), cx, y, col(0xFFE0A8));
		y += 16;
		big(g, fmt(roll(d.blocksMined, t)), cx, y, 4f, col(0xFFB547), true);
		y += 38;
		big(g, "blocks", cx, y, 1.5f, col(0xFFFFFF), true);
		y += 22;
		g.centeredText(font, "Your top blocks", cx, y, col(0xFFE0A8));
		y += 14;
		int w = Math.min(width - 60, 340);
		bars(g, d.topMined, cx - w / 2, y, w, 16, 0xFFB547, t, v -> fmt((long) v));
	}

	private void slideCombat(GuiGraphicsExtractor g, float t) {
		WrappedData d = data;
		int cx = width / 2;
		int y = top(0.08f);
		g.centeredText(font, label("YOU TOOK DOWN"), cx, y, col(0xFFB0B0));
		y += 16;
		big(g, fmt(roll(d.mobKills, t)), cx, y, 4f, col(0xFF5A5A), true);
		y += 38;
		big(g, d.mobKills == 1 ? "mob" : "mobs", cx, y, 1.5f, col(0xFFFFFF), true);
		y += 20;
		int tw = Math.min(96, (width - 60) / 3);
		int tx = cx - (tw * 3 + 16) / 2;
		String kd = d.deaths == 0 ? (d.mobKills > 0 ? "\u221E" : "-") : String.format(Locale.ROOT, "%.1f", d.mobKills / (double) d.deaths);
		tile(g, tx, y, tw, 34, fmt(roll(d.deaths, t, 0.3f)), "deaths", 0xFF5A5A);
		tile(g, tx + tw + 8, y, tw, 34, kd, "kills per death", 0xFF5A5A);
		tile(g, tx + 2 * (tw + 8), y, tw, 34, fmt(Math.round(d.damageDealt / 20.0)), "hearts dealt", 0xFF5A5A);
		y += 42;
		int w = Math.min(width - 60, 340);
		bars(g, d.topKilled, cx - w / 2, y, w, 15, 0xFF5A5A, t, v -> fmt((long) v));
		if (!d.topKilledBy.isEmpty() && t > 1.5f) {
			g.centeredText(font, "Your nemesis: " + d.topKilledBy.get(0).name() + " (" + fmt((long) d.topKilledBy.get(0).value()) + " deaths)",
				cx, height - 46, col(0xFFB0B0));
		}
	}

	private void slideMove(GuiGraphicsExtractor g, float t) {
		WrappedData d = data;
		int cx = width / 2;
		int y = top(0.1f);
		g.centeredText(font, label("YOU TRAVELED"), cx, y, col(0xB8E4FF));
		y += 16;
		double km = d.totalKm * ease(clamp(t / 1.4f));
		big(g, km < 100 ? String.format(Locale.ROOT, "%.1f", km) : fmt(Math.round(km)), cx, y, 4f, col(0x4FC3FF), true);
		y += 38;
		big(g, "kilometers", cx, y, 1.5f, col(0xFFFFFF), true);
		y += 18;
		g.centeredText(font, fmt(Math.round(d.totalKm * 1000)) + " blocks  \u00b7  " + fmt(d.jumps) + " jumps", cx, y, col(0xC8DCEB));
		y += 16;
		List<WrappedData.Entry> modes = new ArrayList<>();
		for (Map.Entry<String, Double> e : d.distanceKm.entrySet()) {
			modes.add(new WrappedData.Entry(e.getKey(), e.getValue()));
			if (modes.size() == 6) {
				break;
			}
		}
		int w = Math.min(width - 60, 340);
		bars(g, modes, cx - w / 2, y, w, 15, 0x4FC3FF, t, v -> v < 10 ? String.format(Locale.ROOT, "%.1f km", v) : fmt(Math.round(v)) + " km");
	}

	private void slideWorlds(GuiGraphicsExtractor g, float t) {
		WrappedData d = data;
		int cx = width / 2;
		int y = top(0.08f);
		g.centeredText(font, label("WORLDS & SERVERS"), cx, y, col(0xB0F5EC));
		y += 14;
		big(g, d.worldsPlayed + (d.worldsPlayed == 1 ? " world" : " worlds") + "  \u00b7  "
			+ Math.max(d.serversJoined.size(), d.savedServers.size()) + " servers", cx, y, 2f, col(0x3EE6D0), true);
		y += 26;
		int colW = Math.min((width - 50) / 2, 220);
		int lx = cx - colW - 5;
		int rx = cx + 5;
		g.text(font, Component.literal("Top worlds").withStyle(ChatFormatting.BOLD), lx, y, col(0xFFFFFF), false);
		g.text(font, Component.literal(d.serversJoined.isEmpty() ? "Saved servers" : "Most joined servers").withStyle(ChatFormatting.BOLD),
			rx, y, col(0xFFFFFF), false);
		int ly = y + 13;
		int i = 0;
		for (WrappedData.WorldInfo w : d.topWorlds) {
			if (t < 0.3f + i * 0.12f) {
				break;
			}
			Ui.rr(g, lx, ly, colW, 22, 4, Ui.withAlpha(0x000000, (int) (70 * alpha)));
			g.text(font, clipW((i + 1) + ". " + w.name(), colW - 8), lx + 4, ly + 2, col(0xFFFFFF), false);
			String sub = w.launcher() + " \u00b7 " + w.mode() + (w.hours() > 0 ? " \u00b7 " + hrs(w.hours()) : "") + (w.days() > 0 ? " \u00b7 day " + fmt(w.days()) : "");
			g.text(font, clipW(sub, colW - 8), lx + 4, ly + 12, col(0x9ADCD4), false);
			ly += 25;
			i++;
		}
		int ry = y + 13;
		List<String> servers = new ArrayList<>();
		if (!d.serversJoined.isEmpty()) {
			for (WrappedData.Entry e : d.serversJoined) {
				servers.add(e.name() + "  \u00b7 " + e.detail());
			}
		} else {
			servers.addAll(d.savedServers);
		}
		i = 0;
		for (String s : servers) {
			if (i >= 6 || t < 0.4f + i * 0.1f) {
				break;
			}
			Ui.rr(g, rx, ry, colW, 14, 4, Ui.withAlpha(0x000000, (int) (70 * alpha)));
			g.text(font, clipW(s, colW - 8), rx + 4, ry + 3, col(0xE8FFFC), false);
			ry += 16;
			i++;
		}
		if (servers.isEmpty()) {
			g.text(font, "No servers this time", rx, ry, col(0x9ADCD4), false);
		}
		if (d.advancements > 0 && t > 1.0f) {
			String adv = fmt(d.advancements) + " advancements unlocked" + (d.rarestAdvancement.isEmpty() ? "" : "  \u00b7  Rarest: " + d.rarestAdvancement)
				+ (d.latestAdvancement.isEmpty() ? "" : "  \u00b7  Latest: " + d.latestAdvancement);
			g.centeredText(font, clipW(adv, width - 30), cx, height - 46, col(0x3EE6D0));
		}
	}

	private void slideLaunchers(GuiGraphicsExtractor g, float t) {
		WrappedData d = data;
		int cx = width / 2;
		int y = top(0.08f);
		g.centeredText(font, label("LAUNCHERS & MODS"), cx, y, col(0xCFC8FF));
		y += 14;
		big(g, d.launchers + (d.launchers == 1 ? " launcher" : " launchers") + "  \u00b7  " + fmt(d.uniqueMods) + " mods", cx, y, 2f, col(0x8B7CFF), true);
		y += 26;
		int colW = Math.min((width - 50) / 2, 220);
		int lx = cx - colW - 5;
		int rx = cx + 5;
		boolean anyHours = d.launcherInfo.stream().anyMatch(l -> l.hours() > 0.05);
		List<WrappedData.Entry> ls = new ArrayList<>();
		for (WrappedData.LauncherInfo l : d.launcherInfo) {
			ls.add(new WrappedData.Entry(l.name(), anyHours ? l.hours() : l.instances()));
			if (ls.size() == 6) {
				break;
			}
		}
		g.text(font, Component.literal(anyHours ? "Hours by launcher" : "Game folders by launcher").withStyle(ChatFormatting.BOLD), lx, y, col(0xFFFFFF), false);
		bars(g, ls, lx, y + 13, colW, 15, 0x8B7CFF, t, v -> anyHours ? hrs(v) : fmt((long) v));
		g.text(font, Component.literal(d.topMods.isEmpty() ? "No mods found" : "Mods you use the most").withStyle(ChatFormatting.BOLD), rx, y, col(0xFFFFFF), false);
		int ry = y + 13;
		int i = 0;
		for (WrappedData.Entry m : d.topMods) {
			if (t < 0.4f + i * 0.08f) {
				break;
			}
			Ui.rr(g, rx, ry, colW, 14, 4, Ui.withAlpha(0x000000, (int) (70 * alpha)));
			g.text(font, clipW(m.name(), colW - 70), rx + 4, ry + 3, col(0xFFFFFF), false);
			g.text(font, m.detail(), rx + colW - 4 - font.width(m.detail()), ry + 3, col(0xB8B0FF), false);
			ry += 16;
			i++;
		}
		if (d.modJars > 0 && t > 1.0f) {
			g.centeredText(font, fmt(d.modJars) + " mod files across " + d.instances + " game folders", cx, height - 46, col(0xB8B0FF));
		}
	}

	private static final String[] MONTHS = {"J", "F", "M", "A", "M", "J", "J", "A", "S", "O", "N", "D"};
	private static final String[] MONTH_NAMES = {"January", "February", "March", "April", "May", "June", "July", "August", "September",
		"October", "November", "December"};

	private void slideActivity(GuiGraphicsExtractor g, float t) {
		WrappedData d = data;
		int cx = width / 2;
		int y = top(0.08f);
		g.centeredText(font, label("ACTIVITY & MEMORIES"), cx, y, col(0xFFF4B0));
		y += 14;
		int bestM = 0;
		for (int m = 1; m < 12; m++) {
			if (d.monthMinutes[m] > d.monthMinutes[bestM]) {
				bestM = m;
			}
		}
		boolean anyMonth = d.monthMinutes[bestM] > 0;
		big(g, anyMonth ? "Your month: " + MONTH_NAMES[bestM] : fmt(d.screenshots) + " screenshots", cx, y, 2f, col(0xF5E050), true);
		y += 26;
		boolean shots = d.screenshots > 0;
		requestShots();
		int chartW = Math.min(width - 60, shots && !shotTex.isEmpty() ? 250 : 360);
		int chartX = shots && !shotTex.isEmpty() ? cx - (chartW + 10 + 140) / 2 : cx - chartW / 2;
		int chartH = Math.max(50, Math.min(100, height - y - 80));
		double max = 1;
		for (double v : d.monthMinutes) {
			max = Math.max(max, v);
		}
		int colW = chartW / 12;
		Ui.rr(g, chartX - 6, y - 4, chartW + 12, chartH + 22, 6, Ui.withAlpha(0x000000, (int) (70 * alpha)));
		for (int m = 0; m < 12; m++) {
			float grow = ease(clamp((t - 0.2f - m * 0.05f) / 0.8f));
			int h = (int) (chartH * (d.monthMinutes[m] / max) * grow);
			int x = chartX + m * colW + 2;
			Ui.rr(g, x, y + chartH - Math.max(1, h), colW - 4, Math.max(1, h), 2, m == bestM && anyMonth ? col(0xFFFFFF) : col(0xF5E050));
			g.text(font, MONTHS[m], x + (colW - 4 - font.width(MONTHS[m])) / 2, y + chartH + 4, col(0xD8D0A0), false);
		}
		if (shots && !shotTex.isEmpty()) {
			int sx = chartX + chartW + 16;
			int sy = y - 4;
			for (int i = 0; i < shotTex.size(); i++) {
				ShotTex st = shotTex.get(i);
				int tw = 134;
				int th = Math.max(20, Math.min((chartH + 22 - 6) / 2, (int) (tw * (st.h / (double) st.w))));
				Ui.rr(g, sx - 2, sy - 2, tw + 4, th + 4, 3, col(0xFFFFFF));
				g.blit(RenderPipelines.GUI_TEXTURED, st.id, sx, sy, 0f, 0f, tw, th, st.w, st.h, st.w, st.h);
				sy += th + 6;
			}
		}
		y += chartH + 28;
		int tw = Math.min(110, (width - 60) / 3);
		int tx = cx - (tw * 3 + 16) / 2;
		tile(g, tx, y, tw, 34, fmt(roll(d.screenshots, t, 0.6f)), "screenshots", 0xF5E050);
		tile(g, tx + tw + 8, y, tw, 34, mins(d.longestSessionMin), "longest session", 0xF5E050);
		tile(g, tx + 2 * (tw + 8), y, tw, 34, d.versions.isEmpty() ? "-" : d.versions.get(0), "top version", 0xF5E050);
	}

	private void slideSummary(GuiGraphicsExtractor g, float t) {
		WrappedData d = data;
		int cw = Math.min(width - 40, 330);
		int ch = Math.min(height - (captureState == 0 ? 70 : 30), 236);
		int x = (width - cw) / 2;
		int y = captureState == 0 ? Math.max(24, (height - ch) / 2 - 6) : (height - ch) / 2;
		Ui.rr(g, x - 2, y - 2, cw + 4, ch + 4, 10, col(0xB27CFF));
		g.fillGradient(x + 2, y + 2, x + cw - 2, y + ch - 2, col(0x2A0D4F), col(0x0B0814));
		String player = "";
		try {
			player = minecraft.getUser().getName();
		} catch (Exception ignored) {
		}
		int py = y + 12;
		g.centeredText(font, label("MY MINECRAFT WRAPPED"), width / 2, py, col(0xC8B8FF));
		py += 13;
		big(g, d.timeframeLabel, width / 2, py, 2.4f, col(0xFFFFFF), true);
		py += 26;
		big(g, d.archetype, width / 2, py, fitScale(d.archetype, cw - 20, 1.6f), col(0xFF7FC0), true);
		py += 20;
		String[][] cells = {
			{hrs(d.hours), "played"},
			{d.topBlock(), "top block"},
			{d.topMob(), "top mob"},
			{d.totalKm < 100 ? String.format(Locale.ROOT, "%.1f km", d.totalKm) : fmt(Math.round(d.totalKm)) + " km", "traveled"},
			{Integer.toString(d.launchers), d.launchers == 1 ? "launcher" : "launchers"},
			{fmt(d.sessions), "sessions"},
		};
		int gw = (cw - 24) / 2;
		int gh = Math.max(24, Math.min(30, (y + ch - 22 - py) / 3 - 4));
		for (int i = 0; i < cells.length; i++) {
			int gx = x + 10 + (i % 2) * (gw + 4);
			int gy = py + (i / 2) * (gh + 4);
			Ui.rr(g, gx, gy, gw, gh, 5, Ui.withAlpha(0x000000, (int) (90 * alpha)));
			g.text(font, Component.literal(clipW(cells[i][0], gw - 10)).withStyle(ChatFormatting.BOLD), gx + 6, gy + 4, col(0xFFFFFF), false);
			g.text(font, cells[i][1], gx + 6, gy + gh - 11, col(0xB8A8E0), false);
		}
		String foot = (player.isEmpty() ? "" : player + "  \u00b7  ") + "Minecraft Wrapped  \u00b7  " + d.instances + " game folders";
		g.centeredText(font, clipW(foot, cw - 12), width / 2, y + ch - 13, col(0x9C90C0));
	}

	// ============================================================================================ drawing helpers
	private int top(float f) {
		return 30 + (int) ((height - 30 - 40) * f * 0.6f);
	}

	private int col(int rgb) {
		return Ui.withAlpha(rgb, Math.max(8, Math.min(255, (int) (255 * alpha))));
	}

	private void big(GuiGraphicsExtractor g, String s, int cx, int y, float scale, int color, boolean center) {
		g.pose().pushMatrix();
		g.pose().translate(cx, y);
		g.pose().scale(scale, scale);
		Component c = Component.literal(s).withStyle(ChatFormatting.BOLD);
		int w = font.width(c);
		g.text(font, c, center ? -w / 2 : 0, 0, color, true);
		g.pose().popMatrix();
	}

	private float fitScale(String s, int maxW, float want) {
		int w = font.width(Component.literal(s).withStyle(ChatFormatting.BOLD));
		return w <= 0 ? want : Math.max(0.8f, Math.min(want, maxW / (float) w));
	}

	private void tile(GuiGraphicsExtractor g, int x, int y, int w, int h, Object value, String label, int accent) {
		Ui.rr(g, x, y, w, h, 6, Ui.withAlpha(0x000000, (int) (80 * alpha)));
		Ui.rr(g, x, y + 4, 2, h - 8, 1, col(accent));
		String v = value instanceof Long l ? fmt(l) : String.valueOf(value);
		float sc = h >= 38 ? 1.6f : 1.3f;
		v = clipW(v, (int) ((w - 10) / sc));
		big(g, v, x + w / 2, y + 6, sc, col(0xFFFFFF), true);
		float ls = Math.min(1f, (w - 8) / (float) Math.max(1, font.width(label)));
		g.pose().pushMatrix();
		g.pose().translate(x + w / 2f, y + h - 12 + (1 - ls) * 4);
		g.pose().scale(ls, ls);
		g.text(font, label, -font.width(label) / 2, 0, col(0xC8C8D8), false);
		g.pose().popMatrix();
	}

	private void chips(GuiGraphicsExtractor g, List<String> items, int cx, int y, int maxW, int accent, float t, float delay) {
		List<List<String>> rows = new ArrayList<>();
		List<String> row = new ArrayList<>();
		int rw = 0;
		for (String s : items) {
			int w = font.width(s) + 16;
			if (rw + w > maxW && !row.isEmpty()) {
				rows.add(row);
				row = new ArrayList<>();
				rw = 0;
			}
			row.add(s);
			rw += w + 6;
		}
		if (!row.isEmpty()) {
			rows.add(row);
		}
		int n = 0;
		for (List<String> r : rows) {
			int total = -6;
			for (String s : r) {
				total += font.width(s) + 16 + 6;
			}
			int x = cx - total / 2;
			for (String s : r) {
				float a = ease(clamp((t - delay - n * 0.07f) / 0.4f));
				if (a <= 0.02f) {
					return;
				}
				int w = font.width(s) + 16;
				int old = (int) (alpha * 1000);
				alpha *= a;
				Ui.rrb(g, x, y + (int) ((1 - a) * 6), w, 16, 7, Ui.withAlpha(accent, (int) (60 * alpha)), col(accent));
				g.text(font, s, x + 8, y + 4 + (int) ((1 - a) * 6), col(0xFFFFFF), false);
				alpha = old / 1000f;
				x += w + 6;
				n++;
			}
			y += 20;
		}
	}

	private void bars(GuiGraphicsExtractor g, List<WrappedData.Entry> list, int x, int y, int w, int rowH, int accent, float t, DoubleFunction<String> fmtV) {
		if (list.isEmpty()) {
			return;
		}
		double max = 0;
		for (WrappedData.Entry e : list) {
			max = Math.max(max, e.value());
		}
		if (max <= 0) {
			max = 1;
		}
		int labelW = Math.min(110, w * 2 / 5);
		int valueW = 0;
		for (WrappedData.Entry e : list) {
			valueW = Math.max(valueW, font.width(fmtV.apply(e.value())));
		}
		int trackX = x + labelW + 6;
		int trackW = Math.max(20, w - labelW - 12 - valueW);
		for (int i = 0; i < list.size(); i++) {
			WrappedData.Entry e = list.get(i);
			float grow = ease(clamp((t - 0.25f - i * 0.09f) / 0.9f));
			int yy = y + i * (rowH + 3);
			g.text(font, clipW((i + 1) + "  " + e.name(), labelW), x, yy + (rowH - 8) / 2, col(0xFFFFFF), false);
			Ui.rr(g, trackX, yy, trackW, rowH, 4, Ui.withAlpha(0x000000, (int) (70 * alpha)));
			int fw = (int) (trackW * (e.value() / max) * grow);
			if (fw > 1) {
				Ui.rr(g, trackX, yy, fw, rowH, 4, col(i == 0 ? Ui.mix(0xFF000000 | accent, 0xFFFFFFFF, 0.25f) & 0xFFFFFF : accent));
			}
			String v = fmtV.apply(e.value() * grow);
			g.text(font, v, x + w - font.width(v), yy + (rowH - 8) / 2, col(0xE0E0EA), false);
		}
	}

	private String label(String s) {
		return s;
	}

	private String clipW(String s, int maxW) {
		if (s == null) {
			return "";
		}
		if (font.width(s) <= maxW) {
			return s;
		}
		String e = "\u2026";
		int n = s.length();
		while (n > 0 && font.width(s.substring(0, n) + e) > maxW) {
			n--;
		}
		return s.substring(0, n) + e;
	}

	private List<String> wrap(String text, int maxW) {
		List<String> out = new ArrayList<>();
		StringBuilder line = new StringBuilder();
		for (String word : text.split(" ")) {
			String test = line.isEmpty() ? word : line + " " + word;
			if (font.width(test) > maxW && !line.isEmpty()) {
				out.add(line.toString());
				line = new StringBuilder(word);
			} else {
				line = new StringBuilder(test);
			}
		}
		if (!line.isEmpty()) {
			out.add(line.toString());
		}
		return out;
	}

	private static float clamp(float v) {
		return Math.max(0f, Math.min(1f, v));
	}

	private static float ease(float v) {
		float f = 1 - v;
		return 1 - f * f * f;
	}

	private static long roll(long v, float t) {
		return Math.round(v * ease(clamp(t / 1.4f)));
	}

	private static long roll(long v, float t, float delay) {
		return Math.round(v * ease(clamp((t - delay) / 1.2f)));
	}

	static String fmt(long v) {
		return String.format(Locale.US, "%,d", v);
	}

	private static String hrs(double h) {
		if (h < 1) {
			return Math.round(h * 60) + " min";
		}
		return (h < 10 ? String.format(Locale.ROOT, "%.1f", h) : fmt(Math.round(h))) + " h";
	}

	private static String mins(double m) {
		if (m <= 0) {
			return "-";
		}
		long mm = Math.round(m);
		return mm < 60 ? mm + " min" : (mm / 60) + "h " + (mm % 60) + "m";
	}

	private static String hourNickname(int h) {
		if (h >= 22 || h < 4) {
			return "Night Owl";
		}
		if (h < 9) {
			return "Early Bird";
		}
		if (h < 12) {
			return "Morning Miner";
		}
		if (h < 18) {
			return "Afternoon Grinder";
		}
		return "Evening Adventurer";
	}

	// ============================================================================================ screenshots
	private void requestShots() {
		if (shotsRequested || data == null || data.recentShots.isEmpty()) {
			return;
		}
		shotsRequested = true;
		List<String> paths = new ArrayList<>(data.recentShots);
		Thread t = new Thread(() -> {
			List<NativeImage> imgs = new ArrayList<>();
			for (String s : paths) {
				if (imgs.size() >= 2) {
					break;
				}
				try {
					Path p = Paths.get(s);
					if (!s.toLowerCase(Locale.ROOT).endsWith(".png") || Files.size(p) > 16L << 20) {
						continue;
					}
					try (InputStream in = Files.newInputStream(p)) {
						imgs.add(NativeImage.read(in));
					}
				} catch (Throwable ignored) {
					// not a real PNG, unreadable, ... just skip it
				}
			}
			pendingShots = imgs;
		}, "Minecraft Wrapped thumbnails");
		t.setDaemon(true);
		t.start();
	}

	private void uploadShots() {
		List<NativeImage> imgs = pendingShots;
		if (imgs == null) {
			return;
		}
		pendingShots = null;
		int i = 0;
		for (NativeImage img : imgs) {
			try {
				Identifier id = Identifier.fromNamespaceAndPath(WrappedClient.MOD_ID, "wrapped_shot_" + i++);
				int w = img.getWidth();
				int h = img.getHeight();
				minecraft.getTextureManager().register(id, new DynamicTexture(() -> "minecraft_wrapped_shot", img));
				shotTex.add(new ShotTex(id, w, h));
			} catch (Throwable e) {
				img.close();
			}
		}
	}

	private void releaseShots() {
		for (ShotTex s : shotTex) {
			try {
				minecraft.getTextureManager().release(s.id);
			} catch (Throwable ignored) {
			}
		}
		shotTex.clear();
		List<NativeImage> imgs = pendingShots;
		pendingShots = null;
		if (imgs != null) {
			for (NativeImage img : imgs) {
				img.close();
			}
		}
	}

	// ============================================================================================ Save Card
	private void startCapture() {
		captureState = 1;
		captureFrames = 0;
	}

	private void saveCard() {
		String name = "wrapped-" + (data == null ? "" : data.timeframeLabel.toLowerCase(Locale.ROOT).replace(' ', '-') + "-")
			+ LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd_HH.mm.ss")) + ".png";
		try {
			Screenshot.grab(minecraft.gameDirectory, name, minecraft.gameRenderer.mainRenderTarget(), 1, msg -> minecraft.execute(() -> {
				setStatus("Saved screenshots/" + name);
			}));
		} catch (Throwable e) {
			WrappedClient.LOGGER.warn("Save Card failed", e);
			setStatus("Could not save the card: " + e.getMessage());
		}
		captureState = 0;
	}

	private void setStatus(String s) {
		status = s;
		statusUntil = System.currentTimeMillis() + 4000;
	}

	// ============================================================================================ input
	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (captureState != 0) {
			return true;
		}
		double mx = event.x();
		double my = event.y();
		for (int i = hits.size() - 1; i >= 0; i--) {
			Hit h = hits.get(i);
			if (h.contains(mx, my)) {
				if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
					h.run.run();
				}
				return true;
			}
		}
		if (slides.isEmpty()) {
			return true;
		}
		if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
			if (mx < width * 0.33) {
				go(index - 1);
			} else {
				go(index + 1);
			}
		} else if (event.button() == InputConstants.MOUSE_BUTTON_RIGHT) {
			int[] m = musicRect;
			if (m != null && mx >= m[0] && mx < m[0] + m[2] && my >= m[1] && my < m[1] + m[3]) {
				WrappedMusic.cycleTrack();
			} else {
				go(index - 1);
			}
		}
		return true;
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		int k = event.key();
		if (k == InputConstants.KEY_ESCAPE) {
			onClose();
			return true;
		}
		if (captureState != 0) {
			return true;
		}
		if (k == InputConstants.KEY_RIGHT || k == InputConstants.KEY_D) {
			go(index + 1);
			return true;
		}
		if (k == InputConstants.KEY_LEFT || k == InputConstants.KEY_A) {
			go(index - 1);
			return true;
		}
		if (k == InputConstants.KEY_SPACE) {
			long now = System.currentTimeMillis();
			if (paused) {
				slideStart += now - pausedAt;
				paused = false;
			} else {
				pausedAt = now;
				paused = true;
			}
			return true;
		}
		return super.keyPressed(event);
	}
}
