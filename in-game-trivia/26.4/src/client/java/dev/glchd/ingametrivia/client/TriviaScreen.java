package dev.glchd.ingametrivia.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.glchd.ingametrivia.client.ui.Ui;
import dev.glchd.ingametrivia.core.QuestionBank;
import dev.glchd.ingametrivia.core.TriviaConfig;
import dev.glchd.ingametrivia.core.TriviaGame;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import org.jspecify.annotations.Nullable;

/** Solo In-Game Trivia: mode menu and the TV-quiz style question board. */
public class TriviaScreen extends Screen {
	static final int[] ANSWER_COLORS = {0xFFE0453C, 0xFF2F7FE0, 0xFFE0A526, 0xFF3FA34D};
	static final String[] SHAPES = {"\u25B2", "\u25C6", "\u25CF", "\u25A0"};
	static final int GOLD = 0xFFF2C14E;
	static final int EMERALD = 0xFF3FD68A;

	static final class Hit {
		final int x, y, w, h;
		final Runnable action;
		Hit(int x, int y, int w, int h, Runnable action) { this.x = x; this.y = y; this.w = w; this.h = h; this.action = action; }
		boolean contains(double mx, double my) { return mx >= x && mx < x + w && my >= y && my < y + h; }
	}

	final @Nullable Screen parent;
	final List<Hit> hits = new ArrayList<>();
	int px, py, pw, ph, mouseX, mouseY;
	final Random rng = new Random();

	@Nullable TriviaGame game;
	TriviaGame.Mode menuMode;
	int practiceCategory = 0;
	boolean recorded;
	TriviaGame.Phase lastPhase;
	int lastTickSecond = -1;
	boolean showStats;

	public TriviaScreen(@Nullable Screen parent, TriviaGame.@Nullable Mode startMode) {
		super(Component.literal("In-Game Trivia"));
		this.parent = parent;
		this.menuMode = startMode != null ? startMode : cfg().lastModeEnum();
		if (startMode != null) start(startMode);
	}

	static TriviaConfig cfg() { return InGameTriviaClient.config(); }

	// ------------------------------------------------------------------ game flow
	void start(TriviaGame.Mode mode) {
		TriviaConfig c = cfg();
		QuestionBank bank = QuestionBank.get();
		List<QuestionBank.Question> pool;
		int count;
		if (mode == TriviaGame.Mode.PRACTICE) {
			pool = bank.filtered(1 << practiceCategory, c.difficulty, 4);
			count = Math.min(TriviaGame.PRACTICE_COUNT, pool.size());
		} else if (mode == TriviaGame.Mode.ENDLESS) {
			pool = bank.filtered(c.categoryMask, c.difficulty, 10);
			count = 0;
		} else {
			pool = bank.filtered(c.categoryMask, c.difficulty, TriviaGame.QUICK_COUNT);
			count = Math.min(TriviaGame.QUICK_COUNT, pool.size());
		}
		game = new TriviaGame(mode, rng.nextLong(), c.timerSeconds, pool, count);
		game.autoAdvance = c.autoAdvance;
		game.start(System.currentTimeMillis());
		recorded = false;
		lastPhase = TriviaGame.Phase.ASKING;
		menuMode = mode;
		c.lastMode = mode.name();
		InGameTriviaClient.saveConfig();
		click(1.2f);
	}

	void answer(int slot) {
		TriviaGame g = game;
		if (g == null || g.phase() != TriviaGame.Phase.ASKING) return;
		click(1.0f);
		g.answer(slot, System.currentTimeMillis());
	}

	void next() {
		TriviaGame g = game;
		if (g != null && g.phase() == TriviaGame.Phase.REVEAL) {
			g.next(System.currentTimeMillis());
			click(1.3f);
		}
	}

	/** Plays sounds on phase changes and records stats when the round ends. */
	void update() {
		TriviaGame g = game;
		if (g == null) return;
		long now = System.currentTimeMillis();
		g.tick(now);
		if (g.phase() != lastPhase) {
			if (g.phase() == TriviaGame.Phase.REVEAL) {
				onReveal(g);
				cfg().recordCategory(g.current().category(), g.lastCorrect());
			}
			if (g.phase() == TriviaGame.Phase.OVER && !recorded) {
				recorded = true;
				TriviaConfig c = cfg();
				boolean best = (g.mode() == TriviaGame.Mode.QUICK10 && g.score() > c.bestQuickScore)
					|| (g.mode() == TriviaGame.Mode.ENDLESS && g.score() > c.bestEndlessScore);
				c.recordSolo(g);
				InGameTriviaClient.saveConfig();
				if (best && g.score() > 0) sound(SoundEvents.PLAYER_LEVELUP, 1.0f, 0.7f);
			}
			lastPhase = g.phase();
		}
		if (g.phase() == TriviaGame.Phase.ASKING) {
			int sec = (int) Math.ceil(g.remainingMs(now) / 1000.0);
			if (sec != lastTickSecond && sec <= 5 && sec > 0) sound(SoundEvents.UI_BUTTON_CLICK.value(), 1.8f, 0.25f);
			lastTickSecond = sec;
		}
	}

	void onReveal(TriviaGame g) {
		if (g.lastCorrect()) {
			float pitch = 1.0f + 0.1f * Math.min(4, g.streak());
			sound(SoundEvents.EXPERIENCE_ORB_PICKUP, pitch, 0.7f);
		} else if (!g.lastSkipped()) {
			sound(SoundEvents.VILLAGER_NO, 1.0f, 0.8f);
		}
	}

	static void sound(net.minecraft.sounds.SoundEvent s, float pitch, float vol) {
		if (!cfg().soundEffects) return;
		try { Ver.ui(s, pitch, vol); } catch (Exception ignored) { }
	}

	static void click(float pitch) {
		sound(SoundEvents.UI_BUTTON_CLICK.value(), pitch, 0.35f);
	}

	// ------------------------------------------------------------------ input
	@Override
	public boolean isPauseScreen() { return false; }

	@Override
	public void onClose() {
		InGameTriviaClient.saveConfig();
		Minecraft.getInstance().gui.setScreen(parent);
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		int k = event.key();
		TriviaGame g = game;
		if (k == InputConstants.KEY_ESCAPE) {
			if (showStats) { showStats = false; return true; }
			if (g != null) { game = null; click(0.9f); return true; }
			onClose();
			return true;
		}
		if (g != null) {
			int slot = slotForKey(k);
			if (slot >= 0) { answer(slot); return true; }
			if (k == InputConstants.KEY_RETURN || k == InputConstants.KEY_NUMPADENTER || k == InputConstants.KEY_SPACE) {
				if (g.phase() == TriviaGame.Phase.REVEAL) next();
				else if (g.phase() == TriviaGame.Phase.OVER) start(g.mode());
				return true;
			}
		}
		return super.keyPressed(event);
	}

	static int slotForKey(int k) {
		if (k >= InputConstants.KEY_1 && k <= InputConstants.KEY_4) return k - InputConstants.KEY_1;
		if (k >= InputConstants.KEY_NUMPAD1 && k <= InputConstants.KEY_NUMPAD4) return k - InputConstants.KEY_NUMPAD1;
		return -1;
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
			for (int i = hits.size() - 1; i >= 0; i--) {
				Hit h = hits.get(i);
				if (h.contains(event.x(), event.y())) { h.action.run(); return true; }
			}
		}
		return super.mouseClicked(event, doubleClick);
	}

	// ------------------------------------------------------------------ drawing
	@Override
	public void extractBackground(GuiGraphicsExtractor g) { int mx = g.mouseX(); int my = g.mouseY(); float a = g.partialTicks();
		mouseX = mx;
		mouseY = my;
		hits.clear();
		update();
		g.fill(0, 0, width, height, 0xB0080810);
		pw = Math.min(440, width - 12);
		ph = Math.min(290, height - 10);
		px = (width - pw) / 2;
		py = (height - ph) / 2;
		Ui.rrb(g, px, py, pw, ph, 7, Ui.C_PANEL, Ui.C_CARD_BORDER);
		drawHeader(g);
		if (game == null) drawMenu(g);
		else if (game.isOver()) drawResults(g, game, null);
		else drawBoard(g, game, null);
		if (showStats) drawStats(g);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g) {
		super.extractRenderState(g);
	}

	int button(GuiGraphicsExtractor g, int x, int y, int w, int h, String label, @Nullable Runnable action, int style) {
		boolean enabled = action != null;
		boolean hov = enabled && mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + h;
		int fill = style == 1 ? Ui.C_ACCENT : style == 2 ? 0xFF2F6B3A : style == 3 ? 0xFF6B2F35 : style == 4 ? 0xFF8A6A1E : 0xFF22222E;
		if (hov) fill = Ui.mix(fill, 0xFFFFFFFF, 0.15f);
		if (!enabled) fill = 0xFF1A1A22;
		Ui.rrb(g, x, y, w, h, 4, fill, Ui.C_CARD_BORDER);
		String l = trim(font, label, w - 6);
		g.text(font, l, x + (w - font.width(l)) / 2, y + (h - 8) / 2, enabled ? Ui.C_TEXT : 0xFF5A5A6C, false);
		if (enabled) hits.add(new Hit(x, y, w, h, action));
		return x + w;
	}

	static String trim(Font font, String s, int w) {
		return font.width(s) <= w ? s : font.plainSubstrByWidth(s, Math.max(0, w - 6)) + "..";
	}

	static List<String> wrap(Font font, String text, int w) {
		List<String> out = new ArrayList<>();
		StringBuilder cur = new StringBuilder();
		for (String word : text.split(" ")) {
			String cand = cur.length() == 0 ? word : cur + " " + word;
			if (font.width(cand) > w && cur.length() > 0) {
				out.add(cur.toString());
				cur = new StringBuilder(word);
			} else {
				cur = new StringBuilder(cand);
			}
		}
		if (cur.length() > 0) out.add(cur.toString());
		return out;
	}

	void drawHeader(GuiGraphicsExtractor g) {
		g.text(font, "In-Game Trivia", px + 10, py + 8, Ui.C_TEXT, false);
		int tx = px + 14 + font.width("In-Game Trivia");
		String sub = game == null ? "TV-Quiz" : game.mode().label;
		g.text(font, sub, tx, py + 8, GOLD, false);
		int rx = px + pw - 8;
		rx = hdr(g, rx, "X", this::onClose);
		rx = hdr(g, rx - 4, "Settings", () -> { InGameTriviaClient.saveConfig(); Minecraft.getInstance().gui.setScreen(new SettingsScreen(this)); });
		rx = hdr(g, rx - 4, "Stats", () -> { showStats = !showStats; click(1.1f); });
		if (game != null) hdr(g, rx - 4, "Menu", () -> { game = null; click(0.9f); });
		g.fill(px + 8, py + 23, px + pw - 8, py + 24, 0xFF23232F);
	}

	int hdr(GuiGraphicsExtractor g, int rightEdge, String label, Runnable action) {
		int bw = Math.max(16, font.width(label) + 10);
		int bx = rightEdge - bw;
		boolean hov = !showStats && mouseX >= bx && mouseX < bx + bw && mouseY >= py + 5 && mouseY < py + 20;
		Ui.rrb(g, bx, py + 5, bw, 15, 4, hov ? 0xFF262636 : Ui.C_CARD, Ui.C_CARD_BORDER);
		g.text(font, label, bx + (bw - font.width(label)) / 2, py + 9, Ui.C_TEXT, false);
		if (!showStats) hits.add(new Hit(bx, py + 5, bw, 15, action));
		return bx;
	}

	void drawMenu(GuiGraphicsExtractor g) {
		int y = py + 32;
		String t = "Choose a mode";
		g.text(font, t, px + (pw - font.width(t)) / 2, y, Ui.C_SUB, false);
		y += 14;
		int gap = 8;
		int cw = (pw - 20 - gap) / 2;
		int ch = 52;
		modeCard(g, px + 10, y, cw, ch, "Quick 10", "10 random questions. Beat your best score.", EMERALD, () -> start(TriviaGame.Mode.QUICK10));
		modeCard(g, px + 10 + cw + gap, y, cw, ch, "Endless Streak", "Keep going until you miss one.", 0xFFFF8A3D, () -> start(TriviaGame.Mode.ENDLESS));
		y += ch + gap;
		modeCard(g, px + 10, y, cw, ch, "Category Practice", "10 questions from one category.", 0xFF4FA3E3, () -> start(TriviaGame.Mode.PRACTICE));
		modeCard(g, px + 10 + cw + gap, y, cw, ch, "Online 1v1 Battle", "Join Queue or challenge a player.", 0xFFA465E0,
			() -> Minecraft.getInstance().gui.setScreen(new TriviaOnlineScreen(this)));
		// category chips for practice
		int cy = py + 32 + 14 + ch + 6;
		QuestionBank.Category[] cats = QuestionBank.Category.values();
		int chipY = y + ch - 16;
		int total = 0;
		int[] ws = new int[cats.length];
		for (int i = 0; i < cats.length; i++) { ws[i] = font.width(shortCat(cats[i])) + 8; total += ws[i] + 3; }
		int cx = px + 10 + Math.max(2, (cw - total) / 2);
		for (int i = 0; i < cats.length; i++) {
			boolean sel = i == practiceCategory;
			boolean hov = mouseX >= cx && mouseX < cx + ws[i] && mouseY >= chipY && mouseY < chipY + 12;
			Ui.rrb(g, cx, chipY, ws[i], 12, 3, sel ? cats[i].color : hov ? 0xFF2A2A3A : 0xFF1C1C28, sel ? 0xFFFFFFFF : Ui.C_CARD_BORDER);
			g.text(font, shortCat(cats[i]), cx + 4, chipY + 2, sel ? 0xFFFFFFFF : Ui.C_SUB, false);
			final int fi = i;
			hits.add(new Hit(cx, chipY, ws[i], 12, () -> { practiceCategory = fi; click(1.4f); }));
			cx += ws[i] + 3;
		}
		y += ch + 8;
		TriviaConfig c = cfg();
		String info = "Timer " + c.timerSeconds + "s   Difficulty " + (c.difficulty == 0 ? "Mixed" : QuestionBank.Difficulty.values()[c.difficulty - 1].label)
			+ "   Best Quick 10: " + c.bestQuickScore + "   Best streak: " + c.bestEndlessStreak;
		g.text(font, trim(font, info, pw - 20), px + (pw - font.width(trim(font, info, pw - 20))) / 2, Math.min(y, py + ph - 14), Ui.C_SUB, false);
	}

	static String shortCat(QuestionBank.Category c) {
		return switch (c) {
			case MOBS -> "Mobs";
			case CRAFTING -> "Craft";
			case BIOMES -> "Biomes";
			case REDSTONE -> "Redstone";
			case NETHER_END -> "Nether";
		};
	}

	void modeCard(GuiGraphicsExtractor g, int x, int y, int w, int h, String title, String desc, int accent, Runnable action) {
		boolean hov = !showStats && mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + h;
		Ui.rrb(g, x, y, w, h, 5, hov ? 0xFF20202C : Ui.C_CARD, hov ? accent : Ui.C_CARD_BORDER);
		Ui.rr(g, x + 1, y + 1, 3, h - 2, 1, accent);
		g.text(font, title, x + 10, y + 8, Ui.C_TEXT, false);
		int ly = y + 21;
		for (String line : wrap(font, desc, w - 18)) {
			g.text(font, line, x + 10, ly, Ui.C_SUB, false);
			ly += 10;
		}
		if (!showStats) hits.add(new Hit(x, y, w, h, action));
	}

	/** The quiz board. {@code m} is non-null for online battles. */
	void drawBoard(GuiGraphicsExtractor g, TriviaGame q, dev.glchd.ingametrivia.core.@Nullable TriviaMatch m) {
		long now = System.currentTimeMillis();
		QuestionBank.Question cur = q.current();
		int y = py + 29;
		// category badge + difficulty + counter
		String cat = cur.category().label;
		int bw = font.width(cat) + 10;
		Ui.rr(g, px + 10, y, bw, 13, 3, cur.category().color);
		g.text(font, cat, px + 15, y + 3, 0xFFFFFFFF, false);
		String diff = cur.difficulty().label;
		g.text(font, diff, px + 14 + bw, y + 3, Ui.C_SUB, false);
		String counter = q.mode() == TriviaGame.Mode.ENDLESS ? "Question " + (q.index() + 1) : "Question " + (q.index() + 1) + "/" + q.total();
		g.text(font, counter, px + pw - 10 - font.width(counter), y + 3, Ui.C_TEXT, false);
		y += 17;

		// timer bar
		float frac = q.remainingFraction(now);
		int barX = px + 10, barW = pw - 20;
		Ui.rr(g, barX, y, barW, 6, 2, Ui.C_TRACK);
		int col = frac > 0.5f ? EMERALD : frac > 0.25f ? GOLD : 0xFFE0453C;
		if (q.phase() != TriviaGame.Phase.ASKING) col = Ui.mix(col, 0xFF000000, 0.35f);
		int fw = (int) (barW * frac);
		if (fw > 2) Ui.rr(g, barX, y, fw, 6, 2, col);
		String secs = String.valueOf((int) Math.ceil(q.remainingMs(now) / 1000.0));
		y += 9;

		// score / streak row
		String score = "Score " + q.score();
		g.text(font, score, px + 10, y, GOLD, false);
		int mult = TriviaGame.multiplier(Math.max(1, q.streak()));
		String streak = q.streak() >= 2 ? "Streak " + q.streak() + "  x" + mult : "Streak " + q.streak();
		int stCol = q.streak() >= 2 ? 0xFFFF8A3D : Ui.C_SUB;
		if (m == null) {
			g.text(font, streak, px + pw - 10 - font.width(streak), y, stCol, false);
		} else {
			g.text(font, streak, px + (pw - font.width(streak)) / 2, y, stCol, false);
			String opp = oppLabel(m);
			g.text(font, trim(font, opp, pw / 2 - 60), px + pw - 10 - font.width(trim(font, opp, pw / 2 - 60)), y, Ui.C_ACCENT, false);
		}
		String tm = secs + "s";
		y += 12;

		// question card
		List<String> lines = wrap(font, cur.text(), pw - 36);
		int qh = Math.max(30, lines.size() * 11 + 12);
		Ui.rrb(g, px + 10, y, pw - 20, qh, 5, 0xFF1B1B2A, 0xFF30304A);
		int ly = y + (qh - lines.size() * 11) / 2 + 1;
		for (String line : lines) {
			g.text(font, line, px + (pw - font.width(line)) / 2, ly, 0xFFFFFFFF, false);
			ly += 11;
		}
		y += qh + 6;

		// bottom area: lifelines / next / reveal banner
		int bottomH = 44;
		int bottomTop = py + ph - 8 - bottomH;
		int gap = 5;
		int aw = (pw - 20 - gap) / 2;
		int ah = Math.max(18, (bottomTop - 4 - y - gap) / 2);
		boolean reveal = q.phase() == TriviaGame.Phase.REVEAL;
		for (int i = 0; i < 4; i++) {
			int ax = px + 10 + (i % 2) * (aw + gap);
			int ay = y + (i / 2) * (ah + gap);
			drawAnswer(g, q, i, ax, ay, aw, ah, reveal);
		}

		if (!reveal) {
			if (m == null) {
				int lw = (pw - 20 - gap) / 2;
				int lyy = py + ph - 8 - 18;
				button(g, px + 10, lyy, lw, 18, q.fiftyUsed() ? "50/50 used" : "50/50", q.fiftyUsed() ? null : () -> { if (q.useFifty(System.currentTimeMillis())) click(1.5f); }, 4);
				button(g, px + 10 + lw + gap, lyy, lw, 18, q.skipUsed() ? "Skip used" : "Skip", q.skipUsed() ? null : () -> { if (q.useSkip(System.currentTimeMillis())) click(0.8f); }, 0);
				g.text(font, "Keys 1-4", px + pw / 2 - font.width("Keys 1-4") / 2, py + ph - 8 - 30, 0xFF55556A, false);
			} else {
				String hint = "Keys 1-4 or click an answer";
				g.text(font, hint, px + (pw - font.width(hint)) / 2, py + ph - 8 - 28, Ui.C_SUB, false);
				String os = oppStatus(m, q);
				g.text(font, os, px + (pw - font.width(os)) / 2, py + ph - 8 - 15, Ui.C_SUB, false);
			}
		} else {
			drawReveal(g, q, m);
		}
	}

	String oppLabel(dev.glchd.ingametrivia.core.TriviaMatch m) {
		return m.opponent + ": " + m.oppScore;
	}

	String oppStatus(dev.glchd.ingametrivia.core.TriviaMatch m, TriviaGame q) {
		if (m.oppLeft) return m.opponent + " left the battle";
		int i = q.index();
		if (m.oppDone || (i < m.oppResults.length && m.oppResults[i] != null)) return m.opponent + " has answered";
		return "Waiting for " + m.opponent + " to answer...";
	}

	void drawAnswer(GuiGraphicsExtractor g, TriviaGame q, int i, int x, int y, int w, int h, boolean reveal) {
		boolean hidden = q.hidden(i);
		int base = ANSWER_COLORS[i];
		boolean hov = !reveal && !hidden && mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + h;
		int fill = base;
		int border = Ui.mix(base, 0xFFFFFFFF, 0.2f);
		if (hidden) fill = 0xFF1A1A22;
		if (reveal) {
			if (i == q.correctSlot()) { border = 0xFFFFFFFF; fill = Ui.mix(base, 0xFF3FD68A, 0.35f); }
			else if (i == q.chosen()) { border = 0xFFFF4040; fill = Ui.mix(base, 0xFF000000, 0.45f); }
			else fill = Ui.mix(base, 0xFF000000, 0.55f);
		} else if (hov) {
			fill = Ui.mix(base, 0xFFFFFFFF, 0.18f);
		}
		Ui.rrb(g, x, y, w, h, 5, fill, border);
		if (reveal && i == q.correctSlot()) Ui.rrb(g, x + 2, y + 2, w - 4, h - 4, 4, fill, 0xFFFFFFFF);
		String key = (i + 1) + "";
		g.text(font, key, x + 5, y + 4, hidden ? 0xFF444455 : 0xCCFFFFFF, false);
		g.text(font, SHAPES[i], x + 15, y + (h - 8) / 2, hidden ? 0xFF444455 : 0xFFFFFFFF, false);
		if (hidden) {
			return;
		}
		List<String> ls = wrap(font, q.option(i), w - 36);
		int ty = y + (h - ls.size() * 10) / 2 + 1;
		for (String l : ls) {
			g.text(font, l, x + 27 + (w - 34 - font.width(l)) / 2, ty, 0xFFFFFFFF, false);
			ty += 10;
		}
		if (reveal && i == q.correctSlot()) {
			g.text(font, "\u2714", x + w - 11, y + 4, 0xFFFFFFFF, false);
		} else if (reveal && i == q.chosen()) {
			g.text(font, "\u2716", x + w - 11, y + 4, 0xFFFFB0B0, false);
		}
		if (!reveal) {
			final int slot = i;
			hits.add(new Hit(x, y, w, h, () -> answer(slot)));
		}
	}

	void drawReveal(GuiGraphicsExtractor g, TriviaGame q, dev.glchd.ingametrivia.core.@Nullable TriviaMatch m) {
		int bh = 42;
		int by = py + ph - 6 - bh;
		int col = q.lastCorrect() ? 0xFF1E4A2C : q.lastSkipped() ? 0xFF2A2A44 : 0xFF4A1E22;
		int border = q.lastCorrect() ? EMERALD : q.lastSkipped() ? Ui.C_ACCENT : 0xFFE0453C;
		Ui.rrb(g, px + 8, by, pw - 16, bh, 5, col, border);
		String head;
		if (q.lastCorrect()) head = "Correct!  +" + q.lastPoints() + (q.lastMultiplier() > 1 ? "  (x" + q.lastMultiplier() + " streak)" : "");
		else if (q.lastSkipped()) head = "Skipped - the answer was " + q.current().correct();
		else if (q.lastTimedOut()) head = "Time's up!  Answer: " + q.current().correct();
		else head = "Wrong!  Answer: " + q.current().correct();
		g.text(font, trim(font, head, pw - 100), px + 14, by + 4, 0xFFFFFFFF, false);
		int fy = by + 15;
		List<String> fl = wrap(font, q.current().fact(), pw - 100);
		for (int i = 0; i < Math.min(2, fl.size()); i++) {
			g.text(font, fl.get(i), px + 14, fy, 0xFFD8D8E8, false);
			fy += 10;
		}
		boolean manual = m != null || !cfg().autoAdvance;
		String label = q.index() + 1 >= q.total() && q.mode() != TriviaGame.Mode.ENDLESS || (q.mode() == TriviaGame.Mode.ENDLESS && !q.lastCorrect() && !q.lastSkipped()) ? "Results" : "Next";
		button(g, px + pw - 8 - 64, by + (bh - 18) / 2, 60, 18, label + " >", this::next, 1);
		if (!manual) {
			long left = TriviaGame.REVEAL_MS - (System.currentTimeMillis() - q.revealedAt());
			String s = Math.max(0, (int) Math.ceil(left / 1000.0)) + "s";
			g.text(font, s, px + pw - 8 - 64 - 4 - font.width(s), by + (bh - 8) / 2, 0xFFB0B0C0, false);
		}
	}

	void drawResults(GuiGraphicsExtractor g, TriviaGame q, dev.glchd.ingametrivia.core.@Nullable TriviaMatch m) {
		int y = py + 36;
		String title = q.mode() == TriviaGame.Mode.ENDLESS ? "Streak over!" : "Round complete!";
		g.text(font, title, px + (pw - font.width(title)) / 2, y, GOLD, false);
		y += 18;
		String sc = String.valueOf(q.score());
		// big score
		var pose = g.pose();
		pose.pushMatrix();
		pose.translate(px + pw / 2f, y);
		pose.scale(2.2f, 2.2f);
		g.text(font, sc, -font.width(sc) / 2, 0, 0xFFFFFFFF, false);
		pose.popMatrix();
		y += 26;
		String sub = "points";
		g.text(font, sub, px + (pw - font.width(sub)) / 2, y, Ui.C_SUB, false);
		y += 16;

		TriviaConfig c = cfg();
		int best = switch (q.mode()) {
			case QUICK10 -> c.bestQuickScore;
			case ENDLESS -> c.bestEndlessScore;
			case PRACTICE -> c.bestPracticeScore;
			default -> c.bestOnlineScore;
		};
		String[] labels = {"Correct", "Accuracy", "Best streak", "Best score"};
		String[] vals = {q.correct() + "/" + q.answered(), q.accuracy() + "%", String.valueOf(q.bestStreak()), String.valueOf(best)};
		int cw = (pw - 20 - 3 * 6) / 4;
		for (int i = 0; i < 4; i++) {
			int x = px + 10 + i * (cw + 6);
			Ui.rrb(g, x, y, cw, 32, 4, Ui.C_CARD, Ui.C_CARD_BORDER);
			g.text(font, trim(font, labels[i], cw - 4), x + (cw - font.width(trim(font, labels[i], cw - 4))) / 2, y + 5, Ui.C_SUB, false);
			g.text(font, vals[i], x + (cw - font.width(vals[i])) / 2, y + 18, Ui.C_TEXT, false);
		}
		y += 40;
		// answer dots
		List<Boolean> res = q.results();
		int n = res.size();
		if (n > 0 && n <= 40) {
			int d = 8, gp = 3;
			int per = Math.max(1, (pw - 20 + gp) / (d + gp));
			int start = px + (pw - (Math.min(n, per) * (d + gp) - gp)) / 2;
			for (int i = 0; i < n; i++) {
				int dx = start + (i % per) * (d + gp), dy = y + (i / per) * (d + gp);
				Ui.rr(g, dx, dy, d, d, 2, res.get(i) ? EMERALD : 0xFFE0453C);
			}
			y += ((n + per - 1) / per) * (d + gp) + 6;
		}
		if (q.score() >= best && q.score() > 0) {
			String nb = "New high score!";
			g.text(font, nb, px + (pw - font.width(nb)) / 2, Math.min(y, py + ph - 44), GOLD, false);
		}
		int byy = py + ph - 8 - 20;
		int bw = (pw - 20 - 2 * 6) / 3;
		button(g, px + 10, byy, bw, 20, "Play Again", () -> start(q.mode()), 2);
		button(g, px + 10 + bw + 6, byy, bw, 20, "Online Battle", () -> Minecraft.getInstance().gui.setScreen(new TriviaOnlineScreen(this)), 1);
		button(g, px + 10 + 2 * (bw + 6), byy, bw, 20, "Menu", () -> { game = null; click(0.9f); }, 0);
	}

	void drawStats(GuiGraphicsExtractor g) {
		TriviaConfig c = cfg();
		int w = Math.min(300, pw - 30), h = Math.min(230, ph - 30);
		int x = px + (pw - w) / 2, y = py + (ph - h) / 2;
		g.fill(px, py, px + pw, py + ph, 0x99000000);
		Ui.rrb(g, x, y, w, h, 6, 0xFF14141C, Ui.C_ACCENT);
		g.text(font, "Stats & High Scores", x + 10, y + 8, Ui.C_TEXT, false);
		int ly = y + 24;
		String[][] rows = {
			{"Games played", String.valueOf(c.gamesPlayed)},
			{"Questions answered", c.questionsAnswered + " (" + c.accuracy() + "%)"},
			{"Best Quick 10", String.valueOf(c.bestQuickScore)},
			{"Best Endless streak", String.valueOf(c.bestEndlessStreak)},
			{"Online W/L/D", c.onlineWins + "/" + c.onlineLosses + "/" + c.onlineDraws},
		};
		for (String[] r : rows) {
			g.text(font, r[0], x + 10, ly, Ui.C_SUB, false);
			g.text(font, r[1], x + w - 10 - font.width(r[1]), ly, Ui.C_TEXT, false);
			ly += 12;
		}
		ly += 4;
		for (QuestionBank.Category cat : QuestionBank.Category.values()) {
			Ui.rr(g, x + 10, ly + 1, 6, 6, 1, cat.color);
			g.text(font, cat.label, x + 20, ly, Ui.C_SUB, false);
			String v = c.categorySummary(cat);
			g.text(font, v, x + w - 10 - font.width(v), ly, Ui.C_TEXT, false);
			ly += 12;
		}
		button(g, x + w / 2 - 35, y + h - 24, 70, 18, "Close", () -> showStats = false, 0);
	}
}
