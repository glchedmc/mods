package dev.glchd.ingamewordle.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.glchd.ingamewordle.client.ui.Ui;
import dev.glchd.ingamewordle.core.TileState;
import dev.glchd.ingamewordle.core.WordleConfig;
import dev.glchd.ingamewordle.core.WordleGame;
import dev.glchd.ingamewordle.core.WordleMode;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import org.jspecify.annotations.Nullable;

/** Full interactive In-Game Wordle screen matching the dark GLCHD UI theme. */
public final class WordleScreen extends Screen {
	private static final String[] KB_ROWS = {
		"QWERTYUIOP",
		"ASDFGHJKL",
		">ZXCVBNM<"
	};

	private static final class Hit {
		final int x, y, w, h;
		final Runnable action;
		Hit(int x, int y, int w, int h, Runnable action) {
			this.x = x; this.y = y; this.w = w; this.h = h; this.action = action;
		}
		boolean contains(double mx, double my) {
			return mx >= x && mx < x + w && my >= y && my < y + h;
		}
	}

	private final @Nullable Screen parent;
	private WordleMode mode;
	private WordleGame game;
	private boolean showStatsModal;
	private String toastText = "";
	private long toastUntilMs = 0L;
	private final List<Hit> hits = new ArrayList<>();

	// Panel bounds
	private int px, py, pw, ph;
	private int mouseX, mouseY;

	public WordleScreen(@Nullable Screen parent, @Nullable WordleMode initialMode) {
		super(Component.literal("In-Game Wordle"));
		this.parent = parent;
		WordleConfig cfg = InGameWordleClient.config();
		this.mode = initialMode != null ? initialMode : cfg.lastModeEnum();
		cfg.lastMode = this.mode.name();
		this.game = InGameWordleClient.getOrCreateGame(this.mode);
	}

	private WordleConfig cfg() {
		return InGameWordleClient.config();
	}

	private void switchMode(WordleMode next) {
		if (next == mode) return;
		mode = next;
		cfg().lastMode = next.name();
		InGameWordleClient.saveConfig();
		game = InGameWordleClient.getOrCreateGame(next);
		showStatsModal = false;
		toastText = "";
		playClick(1.1f);
	}

	private void startNewWord() {
		if (mode == WordleMode.DAILY) return;
		game = InGameWordleClient.newRandomGame(mode);
		showStatsModal = false;
		showToast("New " + mode.label + " word!", 1400);
		playClick(1.2f);
	}

	private void showToast(String msg, long durationMs) {
		if (msg == null || msg.isEmpty()) return;
		toastText = msg;
		toastUntilMs = System.currentTimeMillis() + durationMs;
	}

	private void playClick(float pitch) {
		if (!cfg().soundEffects) return;
		try {
			Ver.ui(SoundEvents.UI_BUTTON_CLICK.value(), pitch, 0.35f);
		} catch (Exception ignored) {}
	}

	private void playWinSound() {
		if (!cfg().soundEffects) return;
		try {
			Ver.ui(SoundEvents.NOTE_BLOCK_CHIME.value(), 1.25f, 0.6f);
		} catch (Exception ignored) {}
	}

	private void playErrorSound() {
		if (!cfg().soundEffects) return;
		try {
			Ver.ui(SoundEvents.NOTE_BLOCK_BASS.value(), 0.7f, 0.45f);
		} catch (Exception ignored) {}
	}

	private void handleLetter(char c) {
		if (showStatsModal) return;
		if (game.typeLetter(c)) {
			playClick(1.35f);
		}
	}

	private void handleBackspace() {
		if (showStatsModal) return;
		if (game.backspace()) {
			playClick(0.85f);
		}
	}

	private void handleSubmit() {
		if (showStatsModal) return;
		WordleConfig c = cfg();
		WordleGame.SubmitResult res = game.submit(InGameWordleClient.wordLists(), c.hardMode);
		switch (res.status()) {
			case TOO_SHORT, NOT_IN_LIST, HARD_MODE_VIOLATION -> {
				showToast(res.message(), 2200);
				playErrorSound();
			}
			case ACCEPTED -> {
				if (mode == WordleMode.DAILY) {
					c.saveDailyProgress(game);
					InGameWordleClient.saveConfig();
				}
				playClick(1.0f);
			}
			case WON -> {
				if (mode == WordleMode.DAILY) {
					c.saveDailyProgress(game);
				}
				c.recordResult(mode, LocalDate.now(), true, game.guesses().size());
				InGameWordleClient.saveConfig();
				showToast(res.message(), 3200);
				playWinSound();
				if (c.showStatsOnFinish) {
					showStatsModal = true;
				}
			}
			case LOST -> {
				if (mode == WordleMode.DAILY) {
					c.saveDailyProgress(game);
				}
				c.recordResult(mode, LocalDate.now(), false, game.guesses().size());
				InGameWordleClient.saveConfig();
				showToast(res.message(), 4000);
				playErrorSound();
				if (c.showStatsOnFinish) {
					showStatsModal = true;
				}
			}
			case ALREADY_OVER -> {}
		}
	}

	private void copyResultToClipboard() {
		WordleConfig c = cfg();
		String text = game.shareText(c.hardMode, c.highContrast);
		Minecraft.getInstance().keyboardHandler.setClipboard(text);
		showToast("Copied result to clipboard!", 2200);
		playClick(1.4f);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public void onClose() {
		if (mode == WordleMode.DAILY) {
			cfg().saveDailyProgress(game);
		}
		InGameWordleClient.saveConfig();
		Minecraft.getInstance().gui.setScreen(parent);
	}

	@Override
	public boolean charTyped(CharacterEvent event) {
		int cp = event.codepoint();
		if ((cp >= 'a' && cp <= 'z') || (cp >= 'A' && cp <= 'Z')) {
			handleLetter((char) cp);
			return true;
		}
		return super.charTyped(event);
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		int k = event.key();
		if (k == InputConstants.KEY_ESCAPE) {
			if (showStatsModal) {
				showStatsModal = false;
				return true;
			}
			onClose();
			return true;
		}
		if (k == InputConstants.KEY_BACKSPACE) {
			handleBackspace();
			return true;
		}
		if (k == InputConstants.KEY_RETURN || k == InputConstants.KEY_NUMPADENTER) {
			if (showStatsModal && mode != WordleMode.DAILY && game.isFinished()) {
				startNewWord();
			} else {
				handleSubmit();
			}
			return true;
		}
		return super.keyPressed(event);
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (event.button() == 0) {
			double mx = event.x(), my = event.y();
			for (int i = hits.size() - 1; i >= 0; i--) {
				Hit h = hits.get(i);
				if (h.contains(mx, my)) {
					h.action.run();
					return true;
				}
			}
		}
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor g) { int mx = g.mouseX(); int my = g.mouseY(); float a = g.partialTicks();
		mouseX = mx;
		mouseY = my;
		hits.clear();

		// Fullscreen dim
		g.fill(0, 0, width, height, 0x99080810);

		// Compute responsive panel dimensions
		pw = Math.min(380, width - 16);
		ph = Math.min(340, height - 14);
		px = (width - pw) / 2;
		py = (height - ph) / 2;

		Ui.rrb(g, px, py, pw, ph, 7, Ui.C_PANEL, Ui.C_CARD_BORDER);
		drawHeader(g);
		drawModeTabs(g);
		drawBoard(g);
		drawKeyboard(g);
		drawFooter(g);

		if (showStatsModal) {
			drawStatsModal(g);
		}
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g) {
		super.extractRenderState(g);
		// All rendering is handled in extractBackground for crisp layering
	}

	private void drawHeader(GuiGraphicsExtractor g) {
		// Title
		String title = "In-Game Wordle";
		g.text(font, title, px + 10, py + 8, Ui.C_TEXT, false);
		if (cfg().hardMode) {
			int tx = px + 14 + font.width(title);
			Ui.rr(g, tx, py + 6, 30, 12, 3, 0xFF3A1E24);
			g.text(font, "HARD", tx + 3, py + 8, 0xFFFF6B6B, false);
		}

		// Right-side header buttons: [Stats] [Settings] [X]
		int rx = px + pw - 8;
		rx = drawHeaderBtn(g, rx, py + 5, "X", () -> onClose(), false);
		rx = drawHeaderBtn(g, rx - 4, py + 5, "Settings", () -> {
			if (mode == WordleMode.DAILY) cfg().saveDailyProgress(game);
			InGameWordleClient.saveConfig();
			Minecraft.getInstance().gui.setScreen(new SettingsScreen(this));
		}, false);
		drawHeaderBtn(g, rx - 4, py + 5, "Stats", () -> {
			showStatsModal = !showStatsModal;
			playClick(1.1f);
		}, showStatsModal);

		g.fill(px + 8, py + 23, px + pw - 8, py + 24, 0xFF23232F);
	}

	private int drawHeaderBtn(GuiGraphicsExtractor g, int rightEdge, int y, String label, Runnable action, boolean active) {
		int bw = Math.max(16, font.width(label) + 10);
		int bx = rightEdge - bw;
		int bh = 15;
		boolean hov = !showStatsModal && mouseX >= bx && mouseX < bx + bw && mouseY >= y && mouseY < y + bh;
		int fill = active ? Ui.C_ACCENT : (hov ? 0xFF262636 : Ui.C_CARD);
		int border = active ? Ui.C_ACCENT : Ui.C_CARD_BORDER;
		Ui.rrb(g, bx, y, bw, bh, 4, fill, border);
		g.text(font, label, bx + (bw - font.width(label)) / 2, y + 4, active ? 0xFFFFFFFF : Ui.C_TEXT, false);
		if (!showStatsModal) {
			hits.add(new Hit(bx, y, bw, bh, action));
		}
		return bx;
	}

	private void drawModeTabs(GuiGraphicsExtractor g) {
		int tabY = py + 28;
		int tabH = 16;
		int totalW = pw - 20;
		int gap = 4;
		int tabW = (totalW - gap * 3) / 4;
		int startX = px + 10;

		WordleMode[] modes = WordleMode.values();
		{
			int tx = startX + 3 * (tabW + gap);
			boolean hov = !showStatsModal && mouseX >= tx && mouseX < tx + tabW && mouseY >= tabY && mouseY < tabY + tabH;
			Ui.rrb(g, tx, tabY, tabW, tabH, 4, hov ? 0xFF2A3A5A : 0xFF1C2638, Ui.C_ACCENT);
			String lab = Online.queued ? "Queue..." : WordleOnline.race != null ? "Race!" : "Online Race";
			g.text(font, lab, tx + (tabW - font.width(lab)) / 2, tabY + 4, 0xFF9CC0FF, false);
			if (!showStatsModal) {
				hits.add(new Hit(tx, tabY, tabW, tabH, () -> {
					playClick(1.1f);
					Minecraft.getInstance().gui.setScreen(new WordleOnlineScreen(this));
				}));
			}
		}
		for (int i = 0; i < modes.length; i++) {
			WordleMode m = modes[i];
			int tx = startX + i * (tabW + gap);
			boolean sel = (m == mode);
			boolean hov = !showStatsModal && mouseX >= tx && mouseX < tx + tabW && mouseY >= tabY && mouseY < tabY + tabH;
			int fill = sel ? Ui.C_ACCENT : (hov ? 0xFF262636 : Ui.C_CARD);
			int border = sel ? Ui.C_ACCENT : Ui.C_CARD_BORDER;
			Ui.rrb(g, tx, tabY, tabW, tabH, 4, fill, border);
			String lab = m == WordleMode.DAILY ? "Daily #" + game.dailyNumber() : m.label;
			if (m == WordleMode.DAILY && mode != WordleMode.DAILY) {
				lab = "Daily";
			}
			g.text(font, lab, tx + (tabW - font.width(lab)) / 2, tabY + 4, sel ? 0xFFFFFFFF : Ui.C_SUB, false);
			if (!showStatsModal) {
				hits.add(new Hit(tx, tabY, tabW, tabH, () -> switchMode(m)));
			}
		}
	}

	private void drawBoard(GuiGraphicsExtractor g) {
		long now = System.currentTimeMillis();
		WordleConfig c = cfg();

		// Available vertical space for 6x5 grid between tabs (py+48) and keyboard (py+ph-92)
		int topY = py + 50;
		int bottomY = py + ph - 98;
		int availH = Math.max(120, bottomY - topY);
		int gap = 4;
		int tile = Math.min(28, Math.max(18, (availH - gap * 5) / 6));
		int gridW = tile * 5 + gap * 4;
		int gridH = tile * 6 + gap * 5;
		int gx = px + (pw - gridW) / 2;
		int gy = topY + Math.max(0, (availH - gridH) / 2);

		// Shake offset for current row on invalid guess
		int shakeX = 0;
		long shakeElapsed = now - game.lastShakeMs();
		if (shakeElapsed >= 0 && shakeElapsed < 360) {
			double t = shakeElapsed / 360.0;
			shakeX = (int) Math.round(Math.sin(t * Math.PI * 6) * 5.0 * (1.0 - t));
		}

		List<String> guesses = game.guesses();
		List<TileState[]> states = game.states();
		String cur = game.currentInput();

		for (int r = 0; r < WordleGame.MAX_GUESSES; r++) {
			int rowOffsetX = (r == game.currentRow() && !game.isFinished()) ? shakeX : 0;
			for (int col = 0; col < WordleGame.WORD_LENGTH; col++) {
				int tx = gx + col * (tile + gap) + rowOffsetX;
				int ty = gy + r * (tile + gap);

				char ch = 0;
				TileState st = TileState.EMPTY;
				if (r < guesses.size()) {
					ch = guesses.get(r).charAt(col);
					st = states.get(r)[col];
				} else if (r == guesses.size() && col < cur.length()) {
					ch = cur.charAt(col);
					st = TileState.TYPING;
				}

				// Flip reveal animation for the most recently submitted row
				float scaleY = 1.0f;
				TileState visualState = st;
				if (r == game.lastRevealedRow() && r < guesses.size()) {
					long elapsed = now - game.lastRevealMs() - col * 95L;
					if (elapsed < 0) {
						visualState = TileState.TYPING;
					} else if (elapsed < 260) {
						float p = elapsed / 260.0f;
						if (p < 0.5f) {
							scaleY = 1.0f - p * 2.0f;
							visualState = TileState.TYPING;
						} else {
							scaleY = (p - 0.5f) * 2.0f;
							visualState = st;
						}
					}
				}

				// Pop animation when typing a letter
				int popExpand = 0;
				if (r == guesses.size() && col == game.lastPopCol() && st == TileState.TYPING) {
					long pe = now - game.lastPopMs();
					if (pe >= 0 && pe < 110) {
						popExpand = 1;
					}
				}

				int drawH = Math.max(2, Math.round((tile + popExpand * 2) * scaleY));
				int drawW = tile + popExpand * 2;
				int drawX = tx - popExpand;
				int drawY = ty + (tile - drawH) / 2;

				int fill = tileFill(visualState, c);
				int border = tileBorder(visualState, c);
				Ui.rrb(g, drawX, drawY, drawW, drawH, 4, fill, border);

				if (ch != 0 && drawH >= 10) {
					String s = String.valueOf(ch);
					int sw = font.width(s);
					g.text(font, s, drawX + (drawW - sw) / 2, drawY + (drawH - 7) / 2, 0xFFF4F6FC, false);
				}
			}
		}

		// Floating toast pill above/over top of grid
		if (!toastText.isEmpty() && now < toastUntilMs) {
			int tw = font.width(toastText) + 16;
			int tx = px + (pw - tw) / 2;
			int ty = topY + 2;
			Ui.rrb(g, tx, ty, tw, 16, 4, 0xEE101018, Ui.C_ACCENT);
			g.text(font, toastText, tx + 8, ty + 4, 0xFFFFFFFF, false);
		}
	}

	private int tileFill(TileState st, WordleConfig c) {
		return switch (st) {
			case CORRECT -> Ui.withAlpha(c.effectiveCorrectColor(), 255);
			case PRESENT -> Ui.withAlpha(c.effectivePresentColor(), 255);
			case ABSENT -> Ui.withAlpha(c.effectiveAbsentColor(), 255);
			case TYPING -> 0xFF1F1F2D;
			case EMPTY -> 0xFF161620;
		};
	}

	private int tileBorder(TileState st, WordleConfig c) {
		return switch (st) {
			case CORRECT -> Ui.mix(Ui.withAlpha(c.effectiveCorrectColor(), 255), 0xFFFFFFFF, 0.18f);
			case PRESENT -> Ui.mix(Ui.withAlpha(c.effectivePresentColor(), 255), 0xFFFFFFFF, 0.18f);
			case ABSENT -> 0xFF4C4C5C;
			case TYPING -> 0xFF6A6A84;
			case EMPTY -> 0xFF2B2B3C;
		};
	}

	private void drawKeyboard(GuiGraphicsExtractor g) {
		WordleConfig c = cfg();
		Map<Character, TileState> kb = game.keyboardStates();

		int kbBottom = py + ph - 22;
		int keyH = 20;
		int gap = 3;
		int startY = kbBottom - (keyH * 3 + gap * 2);

		int maxRowW = pw - 18;
		int keyW = Math.min(30, (maxRowW - gap * 9) / 10);
		int wideW = Math.max(keyW + 14, (int) (keyW * 1.55));

		for (int r = 0; r < KB_ROWS.length; r++) {
			String row = KB_ROWS[r];
			int rowW = 0;
			for (int i = 0; i < row.length(); i++) {
				char ch = row.charAt(i);
				rowW += (ch == '>' || ch == '<') ? wideW : keyW;
				if (i > 0) rowW += gap;
			}
			int x = px + (pw - rowW) / 2;
			int y = startY + r * (keyH + gap);

			for (int i = 0; i < row.length(); i++) {
				char ch = row.charAt(i);
				int w = (ch == '>' || ch == '<') ? wideW : keyW;
				String label = ch == '>' ? "ENTER" : (ch == '<' ? "DEL" : String.valueOf(ch));

				TileState st = (ch >= 'A' && ch <= 'Z') ? kb.get(ch) : null;
				boolean hov = !showStatsModal && mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + keyH;

				int baseFill;
				if (st == TileState.CORRECT) baseFill = Ui.withAlpha(c.effectiveCorrectColor(), 255);
				else if (st == TileState.PRESENT) baseFill = Ui.withAlpha(c.effectivePresentColor(), 255);
				else if (st == TileState.ABSENT) baseFill = 0xFF272732;
				else baseFill = 0xFF474859;

				int fill = hov ? Ui.mix(baseFill, 0xFFFFFFFF, 0.16f) : baseFill;
				int border = hov ? Ui.C_ACCENT : Ui.mix(baseFill, 0xFFFFFFFF, 0.12f);
				Ui.rrb(g, x, y, w, keyH, 4, fill, border);

				int textCol = (st == TileState.ABSENT) ? 0xFF8C8CA0 : 0xFFF5F6FA;
				g.text(font, label, x + (w - font.width(label)) / 2, y + 6, textCol, false);

				if (!showStatsModal) {
					final char keyChar = ch;
					hits.add(new Hit(x, y, w, keyH, () -> {
						if (keyChar == '>') handleSubmit();
						else if (keyChar == '<') handleBackspace();
						else handleLetter(keyChar);
					}));
				}
				x += w + gap;
			}
		}
	}

	private void drawFooter(GuiGraphicsExtractor g) {
		int fy = py + ph - 17;
		g.fill(px + 8, fy - 3, px + pw - 8, fy - 2, 0xFF23232F);

		// Left side: status or streak
		String left;
		if (game.isFinished()) {
			left = game.isWon() ? ("Solved in " + game.guesses().size() + "/6") : ("Word: " + game.target());
		} else {
			left = "Streak: " + cfg().currentStreak + "  |  Best: " + cfg().maxStreak;
		}
		g.text(font, left, px + 10, fy + 2, Ui.C_SUB, false);

		// Right side action buttons: [Copy Result] (if finished) and [New Word] (if Unlimited or Minecraft)
		int rx = px + pw - 8;
		if (mode != WordleMode.DAILY) {
			rx = drawFooterBtn(g, rx, fy, "New Word", this::startNewWord, game.isFinished());
			rx -= 4;
		}
		if (game.isFinished()) {
			drawFooterBtn(g, rx, fy, "Copy Result", this::copyResultToClipboard, true);
		}
	}

	private int drawFooterBtn(GuiGraphicsExtractor g, int rightEdge, int y, String label, Runnable action, boolean accent) {
		int bw = font.width(label) + 12;
		int bx = rightEdge - bw;
		int bh = 13;
		boolean hov = !showStatsModal && mouseX >= bx && mouseX < bx + bw && mouseY >= y && mouseY < y + bh;
		int fill = accent ? (hov ? 0xFF6DA1FF : Ui.C_ACCENT) : (hov ? 0xFF262636 : Ui.C_CARD);
		Ui.rrb(g, bx, y, bw, bh, 3, fill, accent ? 0xFF6DA1FF : Ui.C_CARD_BORDER);
		g.text(font, label, bx + 6, y + 3, 0xFFFFFFFF, false);
		if (!showStatsModal) {
			hits.add(new Hit(bx, y, bw, bh, action));
		}
		return bx;
	}

	private void drawStatsModal(GuiGraphicsExtractor g) {
		g.fill(px, py, px + pw, py + ph, 0xBB090910);

		int mw = Math.min(280, pw - 24);
		int mh = 216;
		int mx = px + (pw - mw) / 2;
		int my = py + (ph - mh) / 2;
		Ui.rrb(g, mx, my, mw, mh, 7, 0xFF181822, Ui.C_ACCENT);

		// Modal title + close X
		g.text(font, "Wordle Statistics", mx + 12, my + 10, Ui.C_TEXT, false);
		int cx = mx + mw - 22;
		int cy = my + 7;
		boolean chov = mouseX >= cx && mouseX < cx + 15 && mouseY >= cy && mouseY < cy + 15;
		Ui.rrb(g, cx, cy, 15, 15, 3, chov ? 0xFF262636 : Ui.C_CARD, Ui.C_CARD_BORDER);
		g.text(font, "X", cx + 5, cy + 4, Ui.C_TEXT, false);
		hits.add(new Hit(cx, cy, 15, 15, () -> showStatsModal = false));

		WordleConfig c = cfg();
		// 4 stat boxes
		String[] vals = {
			String.valueOf(c.played),
			c.winPercent() + "%",
			String.valueOf(c.currentStreak),
			String.valueOf(c.maxStreak)
		};
		String[] labs = {"Played", "Win %", "Streak", "Max"};
		int boxW = (mw - 24 - 12) / 4;
		int by = my + 28;
		for (int i = 0; i < 4; i++) {
			int bx = mx + 12 + i * (boxW + 4);
			Ui.rrb(g, bx, by, boxW, 34, 4, Ui.C_CARD, Ui.C_CARD_BORDER);
			g.text(font, vals[i], bx + (boxW - font.width(vals[i])) / 2, by + 7, Ui.C_TEXT, false);
			g.text(font, labs[i], bx + (boxW - font.width(labs[i])) / 2, by + 20, Ui.C_SUB, false);
		}

		// Guess distribution 1-6
		g.text(font, "Guess Distribution", mx + 12, my + 70, Ui.C_ACCENT, false);
		int maxDist = 1;
		for (int v : c.guessDistribution) {
			if (v > maxDist) maxDist = v;
		}
		int barMaxW = mw - 44;
		int dy = my + 84;
		int lastWinIdx = (game.isFinished() && game.isWon()) ? game.guesses().size() - 1 : -1;
		for (int i = 0; i < 6; i++) {
			int count = c.guessDistribution[i];
			g.text(font, String.valueOf(i + 1), mx + 14, dy + 2, Ui.C_SUB, false);
			int bw = count == 0 ? 16 : Math.max(18, (int) Math.round((double) count / maxDist * barMaxW));
			int barCol = (i == lastWinIdx) ? Ui.withAlpha(c.effectiveCorrectColor(), 255) : 0xFF3E3F52;
			Ui.rr(g, mx + 26, dy, bw, 12, 3, barCol);
			String cs = String.valueOf(count);
			g.text(font, cs, mx + 26 + bw - font.width(cs) - 4, dy + 2, 0xFFFFFFFF, false);
			dy += 15;
		}

		// Bottom modal actions: Copy Result + New Word / Next Daily countdown
		int ay = my + mh - 28;
		if (game.isFinished()) {
			int btnW = (mode == WordleMode.DAILY) ? (mw - 24) : (mw - 28) / 2;
			int bx1 = mx + 12;
			boolean h1 = mouseX >= bx1 && mouseX < bx1 + btnW && mouseY >= ay && mouseY < ay + 18;
			Ui.rrb(g, bx1, ay, btnW, 18, 4, h1 ? 0xFF6DA1FF : Ui.C_ACCENT, 0xFF6DA1FF);
			String l1 = "Copy Result";
			g.text(font, l1, bx1 + (btnW - font.width(l1)) / 2, ay + 5, 0xFFFFFFFF, false);
			hits.add(new Hit(bx1, ay, btnW, 18, this::copyResultToClipboard));

			if (mode != WordleMode.DAILY) {
				int bx2 = bx1 + btnW + 4;
				boolean h2 = mouseX >= bx2 && mouseX < bx2 + btnW && mouseY >= ay && mouseY < ay + 18;
				int fill2 = Ui.withAlpha(c.effectiveCorrectColor(), 255);
				Ui.rrb(g, bx2, ay, btnW, 18, 4, h2 ? Ui.mix(fill2, 0xFFFFFFFF, 0.15f) : fill2, Ui.mix(fill2, 0xFFFFFFFF, 0.25f));
				String l2 = "New Word";
				g.text(font, l2, bx2 + (btnW - font.width(l2)) / 2, ay + 5, 0xFFFFFFFF, false);
				hits.add(new Hit(bx2, ay, btnW, 18, this::startNewWord));
			} else {
				LocalDateTime now = LocalDateTime.now();
				LocalDateTime nextMidnight = now.toLocalDate().plusDays(1).atStartOfDay();
				Duration rem = Duration.between(now, nextMidnight);
				String cd = String.format("Next Daily in %02dh %02dm %02ds", rem.toHours(), rem.toMinutesPart(), rem.toSecondsPart());
				g.text(font, cd, mx + (mw - font.width(cd)) / 2, ay - 12, Ui.C_SUB, false);
			}
		} else {
			String hint = "Finish the current board to copy your result.";
			g.text(font, hint, mx + (mw - font.width(hint)) / 2, ay + 5, Ui.C_SUB, false);
		}
	}
}
