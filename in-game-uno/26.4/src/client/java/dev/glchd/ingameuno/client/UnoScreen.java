package dev.glchd.ingameuno.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.glchd.ingameuno.client.ui.Ui;
import dev.glchd.ingameuno.core.Card;
import dev.glchd.ingameuno.core.Card.Color;
import dev.glchd.ingameuno.core.Card.Kind;
import dev.glchd.ingameuno.core.UnoAi;
import dev.glchd.ingameuno.core.UnoConfig;
import dev.glchd.ingameuno.core.UnoGame;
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

/** The Uno table: you vs. Alex (left), Steve (top) and Villager (right). */
public final class UnoScreen extends Screen {
	private static final int CW = 26, CH = 38;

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
	private UnoGame game;
	private final List<Hit> hits = new ArrayList<>();
	private int px, py, pw, ph;
	private int mouseX, mouseY;
	private boolean showStats;
	private boolean recorded;
	private int seenRevision = -1;
	private long aiDueAt = 0;
	private String toast = "";
	private long toastUntil = 0;

	public UnoScreen(@Nullable Screen parent, boolean fresh) {
		super(Component.literal("In-Game Uno"));
		this.parent = parent;
		this.game = fresh ? InGameUnoClient.newGame() : InGameUnoClient.game();
		this.recorded = game.isOver();
	}

	private UnoConfig cfg() {
		return InGameUnoClient.config();
	}

	private void sound(Sound kind) {
		if (!cfg().soundEffects) return;
		try {
			switch (kind) {
				case CLICK -> Ver.ui(SoundEvents.UI_BUTTON_CLICK.value(), 1.1f, 0.35f);
				case CARD -> Ver.ui(SoundEvents.UI_BUTTON_CLICK.value(), 1.6f, 0.5f);
				case DRAW -> Ver.ui(SoundEvents.UI_BUTTON_CLICK.value(), 0.7f, 0.5f);
				case UNO -> Ver.ui(SoundEvents.NOTE_BLOCK_BELL.value(), 1.4f, 0.7f);
				case WIN -> Ver.ui(SoundEvents.NOTE_BLOCK_CHIME.value(), 1.25f, 0.7f);
				case LOSE -> Ver.ui(SoundEvents.NOTE_BLOCK_BASS.value(), 0.7f, 0.6f);
				case ERROR -> Ver.ui(SoundEvents.NOTE_BLOCK_BASS.value(), 0.6f, 0.4f);
			}
		} catch (Exception ignored) {
		}
	}

	private enum Sound { CLICK, CARD, DRAW, UNO, WIN, LOSE, ERROR }

	private void showToast(String s) {
		toast = s;
		toastUntil = System.currentTimeMillis() + 2200;
	}

	// ------------------------------------------------------------------ turn flow
	private void update() {
		if (game.revision != seenRevision) {
			seenRevision = game.revision;
			aiDueAt = System.currentTimeMillis() + cfg().speed().delayMs;
		}
		if (game.isOver()) {
			if (!recorded) {
				recorded = true;
				boolean won = game.winner() == UnoGame.HUMAN;
				cfg().recordGame(won, game.cardsPlayedByHuman, game.unosCalledByHuman);
				InGameUnoClient.saveConfig();
				sound(won ? Sound.WIN : Sound.LOSE);
			}
			return;
		}
		if (showStats) return;
		boolean aiTurn = game.current() != UnoGame.HUMAN
			|| (game.phase() == UnoGame.Phase.CHOOSE_COLOR && game.current() != UnoGame.HUMAN);
		if (aiTurn && System.currentTimeMillis() >= aiDueAt) {
			int before = game.handSize(UnoGame.HUMAN);
			UnoAi.takeTurn(game, cfg().difficulty(), InGameUnoClient.RNG);
			seenRevision = game.revision;
			aiDueAt = System.currentTimeMillis() + cfg().speed().delayMs;
			sound(game.handSize(UnoGame.HUMAN) > before ? Sound.DRAW : Sound.CARD);
		}
	}

	private boolean humanCanAct() {
		return !game.isOver() && game.current() == UnoGame.HUMAN && !showStats;
	}

	private void clickHand(int idx) {
		if (!humanCanAct() || game.phase() == UnoGame.Phase.CHOOSE_COLOR) return;
		List<Card> hand = game.hand(UnoGame.HUMAN);
		if (idx < 0 || idx >= hand.size()) return;
		Card c = hand.get(idx);
		if (!game.canPlay(c)) {
			sound(Sound.ERROR);
			showToast(game.pendingDraw() > 0 ? "Stack a draw card or draw " + game.pendingDraw() + "!"
				: game.phase() == UnoGame.Phase.DRAWN ? "You can only play the card you just drew."
				: c.name() + " doesn't match " + game.activeColor().label + " or " + game.top().symbol() + ".");
			return;
		}
		game.play(idx, null);
		sound(Sound.CARD);
	}

	private void clickDraw() {
		if (!humanCanAct()) return;
		if (game.phase() == UnoGame.Phase.CHOOSE_COLOR) return;
		if (game.phase() == UnoGame.Phase.DRAWN) {
			game.pass();
			sound(Sound.CLICK);
			return;
		}
		game.draw();
		sound(Sound.DRAW);
	}

	private void clickUno() {
		if (game.callUno(UnoGame.HUMAN)) {
			sound(Sound.UNO);
		} else {
			sound(Sound.ERROR);
			showToast(game.unoCalled(UnoGame.HUMAN) ? "You already called UNO!" : "Call UNO! when you have 2 cards or just reached 1.");
		}
	}

	private void newMatch() {
		game = InGameUnoClient.newGame();
		recorded = false;
		showStats = false;
		seenRevision = -1;
		sound(Sound.CLICK);
	}

	// ------------------------------------------------------------------ input
	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public void onClose() {
		InGameUnoClient.saveConfig();
		Minecraft.getInstance().gui.setScreen(parent);
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		int k = event.key();
		if (k == InputConstants.KEY_ESCAPE) {
			if (showStats) {
				showStats = false;
				return true;
			}
			onClose();
			return true;
		}
		if (k == InputConstants.KEY_U) {
			clickUno();
			return true;
		}
		if (k == InputConstants.KEY_D || k == InputConstants.KEY_SPACE) {
			clickDraw();
			return true;
		}
		if (k == InputConstants.KEY_N && game.isOver()) {
			newMatch();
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

	// ------------------------------------------------------------------ rendering
	@Override
	public void extractBackground(GuiGraphicsExtractor g) { int mx = g.mouseX(); int my = g.mouseY(); float a = g.partialTicks();
		mouseX = mx;
		mouseY = my;
		hits.clear();
		update();

		g.fill(0, 0, width, height, 0x99080810);
		pw = Math.min(440, width - 8);
		ph = Math.min(250, height - 8);
		px = (width - pw) / 2;
		py = (height - ph) / 2;
		Ui.rrb(g, px, py, pw, ph, 7, Ui.C_PANEL, Ui.C_CARD_BORDER);

		drawHeader(g);
		drawOpponents(g);
		drawCenter(g);
		drawHand(g);
		drawControls(g);

		if (game.phase() == UnoGame.Phase.CHOOSE_COLOR && game.current() == UnoGame.HUMAN) {
			hits.clear();
			drawColorPicker(g);
		} else if (game.isOver() && !showStats) {
			hits.clear();
			drawGameOver(g);
		}
		if (showStats) {
			hits.clear();
			drawStats(g);
		}
		if (!toast.isEmpty() && System.currentTimeMillis() < toastUntil) {
			int tw = font.width(toast) + 12;
			int tx = px + (pw - tw) / 2, ty = py + 26;
			Ui.rrb(g, tx, ty, tw, 14, 4, 0xF02A1A1E, Ui.C_BAD);
			g.text(font, toast, tx + 6, ty + 3, Ui.C_TEXT, false);
		}
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g) {
		super.extractRenderState(g);
	}

	private void drawHeader(GuiGraphicsExtractor g) {
		g.text(font, "In-Game Uno", px + 10, py + 8, Ui.C_TEXT, false);
		String dir = game.direction() > 0 ? ">> Clockwise" : "<< Counter-clockwise";
		int dx = px + 16 + font.width("In-Game Uno");
		g.text(font, dir, dx, py + 8, Ui.C_SUB, false);

		int rx = px + pw - 8;
		rx = headerBtn(g, rx, "X", this::onClose, false);
		rx = headerBtn(g, rx - 4, "Settings", () -> {
			InGameUnoClient.saveConfig();
			Minecraft.getInstance().gui.setScreen(new SettingsScreen(this));
		}, false);
		rx = headerBtn(g, rx - 4, "New", this::newMatch, false);
		rx = headerBtn(g, rx - 4, "Stats", () -> {
			showStats = !showStats;
			sound(Sound.CLICK);
		}, showStats);
		headerBtn(g, rx - 8, UnoOnline.active ? "Online..." : "Online", () -> Minecraft.getInstance().gui.setScreen(new UnoOnlineScreen(this)), UnoOnline.active);
		g.fill(px + 8, py + 23, px + pw - 8, py + 24, 0xFF23232F);
	}

	private int headerBtn(GuiGraphicsExtractor g, int rightEdge, String label, Runnable action, boolean active) {
		int bw = Math.max(16, font.width(label) + 10);
		int bx = rightEdge - bw;
		int by = py + 5, bh = 15;
		boolean hov = mouseX >= bx && mouseX < bx + bw && mouseY >= by && mouseY < by + bh;
		Ui.rrb(g, bx, by, bw, bh, 4, active ? Ui.C_ACCENT : (hov ? 0xFF262636 : Ui.C_CARD), active ? Ui.C_ACCENT : Ui.C_CARD_BORDER);
		g.text(font, label, bx + (bw - font.width(label)) / 2, by + 4, active ? 0xFFFFFFFF : Ui.C_TEXT, false);
		hits.add(new Hit(bx, by, bw, bh, action));
		return bx;
	}

	private boolean active(int p) {
		return !game.isOver() && game.current() == p;
	}

	private void drawOpponents(GuiGraphicsExtractor g) {
		// Top: Steve
		drawOpponentBox(g, 2, px + pw / 2 - 62, py + 28, 124, 22, true);
		// Left: Alex, Right: Villager
		drawOpponentBox(g, 1, px + 8, py + 62, 62, 64, false);
		drawOpponentBox(g, 3, px + pw - 70, py + 62, 62, 64, false);
	}

	private void drawOpponentBox(GuiGraphicsExtractor g, int p, int x, int y, int w, int h, boolean horizontal) {
		boolean act = active(p);
		Ui.rrb(g, x, y, w, h, 5, act ? 0xFF1E2740 : Ui.C_CARD, act ? Ui.C_ACCENT : Ui.C_CARD_BORDER);
		String name = UnoGame.NAMES[p];
		int n = game.handSize(p);
		if (horizontal) {
			int shown = Math.min(n, 9);
			int nameW = font.width(name);
			int cardsW = shown > 0 ? (shown - 1) * 5 + 10 : 0;
			int badgeW = Math.max(14, font.width(String.valueOf(n)) + 8);
			int totalW = nameW + 6 + cardsW + 8 + badgeW;
			int sx = x + Math.max(6, (w - totalW) / 2);
			g.text(font, name, sx, y + 7, act ? 0xFFFFFFFF : Ui.C_TEXT, false);
			int bx = sx + nameW + 6;
			for (int i = 0; i < shown; i++) {
				drawBack(g, bx + i * 5, y + 4, 10, 14);
			}
			badge(g, bx + cardsW + 8 + badgeW / 2, y + 5, n, p);
		} else {
			g.text(font, name, x + (w - font.width(name)) / 2, y + 4, act ? 0xFFFFFFFF : Ui.C_TEXT, false);
			int shown = Math.min(n, 5);
			int bw = 14, step = 6;
			int total = bw + (shown - 1) * step;
			int bx = x + (w - total) / 2;
			for (int i = 0; i < shown; i++) {
				drawBack(g, bx + i * step, y + 16, bw, 22);
			}
			badge(g, x + w / 2, y + 44, n, p);
		}
		if (n == 1 && game.unoCalled(p)) {
			String u = "UNO!";
			g.text(font, u, x + w - font.width(u) - 4, y + h - 10, Ui.C_WARN, false);
		}
	}

	private void badge(GuiGraphicsExtractor g, int cx, int y, int n, int p) {
		String s = String.valueOf(n);
		int bw = Math.max(14, font.width(s) + 8);
		int col = n == 1 ? 0xFFB3261E : n <= 2 ? 0xFF8A6A12 : 0xFF30304A;
		Ui.rr(g, cx - bw / 2, y, bw, 12, 4, col);
		g.text(font, s, cx - font.width(s) / 2, y + 2, 0xFFFFFFFF, false);
	}

	private void drawBack(GuiGraphicsExtractor g, int x, int y, int w, int h) {
		Ui.rrb(g, x, y, w, h, 2, 0xFF15151C, 0xFFD8D8E0);
		Ui.rr(g, x + 2, y + 2, w - 4, h - 4, 2, 0xFFB3261E);
	}

	private void drawCenter(GuiGraphicsExtractor g) {
		int cy = py + 58;
		int drawX = px + pw / 2 - CW - 18;
		int discX = px + pw / 2 + 18;
		boolean canDrawNow = humanCanAct() && game.phase() != UnoGame.Phase.CHOOSE_COLOR;
		boolean hovDraw = canDrawNow && mouseX >= drawX - 2 && mouseX < drawX + CW + 2 && mouseY >= cy - 2 && mouseY < cy + CH + 4;
		// draw pile
		if (game.drawPileSize() > 1) drawBack(g, drawX + 2, cy + 2, CW, CH);
		drawBack(g, drawX, cy - (hovDraw ? 2 : 0), CW, CH);
		if (hovDraw) outline(g, drawX - 2, cy - 4, CW + 4, CH + 4, Ui.C_ACCENT);
		String dl = game.phase() == UnoGame.Phase.DRAWN && game.current() == 0 ? "Pass" : "Draw (" + game.drawPileSize() + ")";
		g.text(font, dl, drawX + CW / 2 - font.width(dl) / 2 + 1, cy + CH + 4, hovDraw ? Ui.C_TEXT : Ui.C_SUB, false);
		if (canDrawNow) hits.add(new Hit(drawX - 3, cy - 3, CW + 6, CH + 14, this::clickDraw));

		// discard pile
		Card top = game.top();
		drawCard(g, discX, cy, CW, CH, top, top.isWild() ? game.activeColor() : null, false, false);
		// active color chip
		int chipY = cy + CH + 4;
		String cl = "Color: " + game.activeColor().label;
		int cw = font.width(cl) + 14;
		int cx = discX + CW / 2 - cw / 2;
		Ui.rrb(g, cx, chipY - 1, cw, 12, 3, Ui.C_CARD, game.activeColor().argb);
		Ui.rr(g, cx + 3, chipY + 2, 6, 6, 2, game.activeColor().argb);
		g.text(font, cl, cx + 11, chipY + 1, Ui.C_TEXT, false);

		if (game.pendingDraw() > 0) {
			String pd = "+" + game.pendingDraw() + " pending";
			g.text(font, pd, px + pw / 2 - font.width(pd) / 2, cy - 9, Ui.C_WARN, false);
		}

		// status message under the piles
		String msg = game.message();
		int maxW = pw - 160;
		if (font.width(msg) > maxW) {
			while (msg.length() > 3 && font.width(msg + "...") > maxW) msg = msg.substring(0, msg.length() - 1);
			msg = msg + "...";
		}
		g.text(font, msg, px + pw / 2 - font.width(msg) / 2, cy + CH + 18, Ui.C_SUB, false);

		// turn indicator
		String turn = game.isOver() ? "Game over" : game.current() == 0 ? "Your turn" : UnoGame.NAMES[game.current()] + "'s turn...";
		g.text(font, turn, px + pw / 2 - font.width(turn) / 2, py + ph - 66, game.current() == 0 && !game.isOver() ? Ui.C_GOOD : Ui.C_SUB, false);
	}

	private void outline(GuiGraphicsExtractor g, int x, int y, int w, int h, int col) {
		g.fill(x, y, x + w, y + 1, col);
		g.fill(x, y + h - 1, x + w, y + h, col);
		g.fill(x, y, x + 1, y + h, col);
		g.fill(x + w - 1, y, x + w, y + h, col);
	}

	/** Draws an Uno card face. wildTint shows the chosen color on a wild card in the discard pile. */
	private void drawCard(GuiGraphicsExtractor g, int x, int y, int w, int h, Card c, @Nullable Color wildTint, boolean playable, boolean hovered) {
		int face = c.isWild() ? 0xFF1C1C24 : c.color.argb;
		Ui.rrb(g, x, y, w, h, 4, 0xFFF2F2F6, 0xFF0E0E14);
		Ui.rr(g, x + 2, y + 2, w - 4, h - 4, 3, face);
		if (c.isWild()) {
			// four-color quadrants
			int ix = x + 3, iy = y + 3, iw = w - 6, ih = h - 6;
			g.fill(ix, iy, ix + iw / 2, iy + ih / 2, Color.RED.argb);
			g.fill(ix + iw / 2, iy, ix + iw, iy + ih / 2, Color.BLUE.argb);
			g.fill(ix, iy + ih / 2, ix + iw / 2, iy + ih, Color.YELLOW.argb);
			g.fill(ix + iw / 2, iy + ih / 2, ix + iw, iy + ih, Color.GREEN.argb);
		}
		// white tilted-ish oval (drawn as a rounded block) behind the symbol
		int ow = w - 8, oh = h / 2 + 2;
		Ui.rr(g, x + 4, y + (h - oh) / 2, ow, oh, 4, 0xEEF4F4F8);
		String sym = c.symbol();
		int symCol = c.isWild() ? 0xFF1C1C24 : c.color.argb;
		if (c.kind == Kind.SKIP) {
			// "skip" symbol: circle with a slash
			int ccx = x + w / 2, ccy = y + h / 2;
			Ui.rr(g, ccx - 6, ccy - 6, 12, 12, 4, symCol);
			Ui.rr(g, ccx - 4, ccy - 4, 8, 8, 3, 0xFFF4F4F8);
			for (int i = -4; i <= 4; i++) g.fill(ccx + i, ccy - i, ccx + i + 2, ccy - i + 1, symCol);
		} else if (c.kind == Kind.REVERSE) {
			boldCentered(g, "R", x + w / 2, y + h / 2 - 4, symCol);
		} else {
			boldCentered(g, sym, x + w / 2, y + h / 2 - 4, symCol);
		}
		// bold corner symbols
		String corner = c.kind == Kind.SKIP ? "S" : c.kind == Kind.REVERSE ? "R" : sym;
		g.text(font, corner, x + 3, y + 3, 0xFFFFFFFF, true);
		int tw = font.width(corner);
		g.text(font, corner, x + w - 3 - tw, y + h - 11, 0xFFFFFFFF, true);

		if (wildTint != null && c.isWild()) {
			Ui.rr(g, x + w / 2 - 4, y + h - 9, 8, 5, 2, wildTint.argb);
		}
		if (playable) {
			outline(g, x - 1, y - 1, w + 2, h + 2, hovered ? 0xFFFFFFFF : 0xFFFFE066);
			outline(g, x - 2, y - 2, w + 4, h + 4, hovered ? 0xFFFFE066 : 0x88FFE066);
		}
	}

	private void boldCentered(GuiGraphicsExtractor g, String s, int cx, int y, int col) {
		int x = cx - font.width(s) / 2;
		g.text(font, s, x + 1, y + 1, 0x66000000, false);
		g.text(font, s, x, y, col, false);
		g.text(font, s, x + 1, y, col, false);
	}

	private int handStep() {
		int n = Math.max(1, game.handSize(0));
		int avail = pw - 24;
		if (n <= 1) return CW + 3;
		return Math.max(7, Math.min(CW + 3, (avail - CW) / (n - 1)));
	}

	private int handX0() {
		int n = game.handSize(0);
		int step = handStep();
		int total = CW + (n - 1) * step;
		return px + (pw - total) / 2;
	}

	private int hoveredHandIndex() {
		int n = game.handSize(0);
		int step = handStep();
		int x0 = handX0();
		int y = py + ph - 12 - CH;
		if (mouseY < y - 6 || mouseY >= y + CH + 2) return -1;
		for (int i = n - 1; i >= 0; i--) {
			int x = x0 + i * step;
			int right = (i == n - 1) ? x + CW : x + step;
			if (mouseX >= x && mouseX < right) return i;
		}
		return -1;
	}

	private void drawHand(GuiGraphicsExtractor g) {
		int n = game.handSize(0);
		int step = handStep();
		int x0 = handX0();
		int y = py + ph - 12 - CH;
		int hover = (humanCanAct() && game.phase() != UnoGame.Phase.CHOOSE_COLOR) || true ? hoveredHandIndex() : -1;
		if (game.phase() == UnoGame.Phase.CHOOSE_COLOR || game.isOver() || showStats) hover = -1;
		boolean mine = humanCanAct();
		for (int i = 0; i < n; i++) {
			Card c = game.hand(0).get(i);
			boolean playable = mine && game.canPlay(c);
			boolean hov = i == hover;
			int lift = hov ? 5 : 0;
			int x = x0 + i * step;
			drawCard(g, x, y - lift, CW, CH, c, null, playable, hov);
			final int idx = i;
			// hit area: the visible strip of this card
			int right = (i == n - 1) ? x + CW : x + step;
			hits.add(new Hit(x, y - 6, right - x, CH + 8, () -> clickHand(idx)));
		}
		String label = "You  (" + n + " card" + (n == 1 ? "" : "s") + ")";
		int lx = px + 10;
		boolean act = active(0);
		g.text(font, label, lx, py + ph - 66, act ? Ui.C_GOOD : Ui.C_SUB, false);
		if (n == 1 && game.unoCalled(0)) {
			g.text(font, "UNO!", lx + font.width(label) + 6, py + ph - 66, Ui.C_WARN, false);
		} else if (game.humanVulnerable() && cfg().unoPenalty) {
			String warn = "Press UNO!";
			g.text(font, warn, lx + font.width(label) + 6, py + ph - 66, Ui.C_BAD, false);
		}
	}

	private void drawControls(GuiGraphicsExtractor g) {
		// UNO! button on the right, Draw/Pass button on the left, aligned with your label row
		int by = py + ph - 70;
		boolean unoOn = game.unoButtonActive();
		String ul = "UNO!";
		int uw = 44, ux = px + pw - uw - 10;
		boolean uh = mouseX >= ux && mouseX < ux + uw && mouseY >= by && mouseY < by + 16;
		int pulse = unoOn && (System.currentTimeMillis() / 400) % 2 == 0 ? 0xFFFF3B30 : 0xFFB3261E;
		Ui.rrb(g, ux, by, uw, 16, 4, unoOn ? pulse : 0xFF3A2226, unoOn ? 0xFFFFD24A : 0xFF4A2A2E);
		g.text(font, ul, ux + (uw - font.width(ul)) / 2, by + 4, unoOn ? 0xFFFFFFFF : 0xFF8A6A6E, false);
		if (unoOn && uh) outline(g, ux - 1, by - 1, uw + 2, 18, 0xFFFFFFFF);
		hits.add(new Hit(ux, by, uw, 16, this::clickUno));

		String hint = "U = UNO!   D = Draw";
		g.text(font, hint, ux - font.width(hint) - 8, by + 4, 0xFF5E5E74, false);
	}

	private void modal(GuiGraphicsExtractor g, int mw, int mh, int[] out) {
		g.fill(px, py, px + pw, py + ph, 0xB0000000);
		int mx = px + (pw - mw) / 2, my = py + (ph - mh) / 2;
		Ui.rrb(g, mx, my, mw, mh, 6, Ui.C_PANEL, Ui.C_PANEL_BORDER);
		out[0] = mx;
		out[1] = my;
	}

	private void drawColorPicker(GuiGraphicsExtractor g) {
		int mw = 200, mh = 92;
		int[] o = new int[2];
		modal(g, mw, mh, o);
		String t = "Choose a color";
		g.text(font, t, o[0] + (mw - font.width(t)) / 2, o[1] + 8, Ui.C_TEXT, false);
		int bw = 40, bh = 50, gap = 6;
		int total = 4 * bw + 3 * gap;
		int bx = o[0] + (mw - total) / 2, by = o[1] + 26;
		for (Color c : Color.PLAY) {
			boolean hov = mouseX >= bx && mouseX < bx + bw && mouseY >= by && mouseY < by + bh;
			Ui.rrb(g, bx, by - (hov ? 2 : 0), bw, bh, 5, c.argb, hov ? 0xFFFFFFFF : 0xFF0E0E14);
			String l = c.label;
			g.text(font, l, bx + (bw - font.width(l)) / 2, by + bh + 3, hov ? Ui.C_TEXT : Ui.C_SUB, false);
			final Color cc = c;
			hits.add(new Hit(bx, by - 2, bw, bh + 12, () -> {
				if (game.chooseColor(cc)) sound(Sound.CARD);
			}));
			bx += bw + gap;
		}
	}

	private void button(GuiGraphicsExtractor g, int x, int y, int w, int h, String label, boolean primary, Runnable action) {
		boolean hov = mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + h;
		int fill = primary ? (hov ? 0xFF6A9EFF : Ui.C_ACCENT) : (hov ? 0xFF262636 : Ui.C_CARD);
		Ui.rrb(g, x, y, w, h, 4, fill, primary ? 0xFF6A9EFF : Ui.C_CARD_BORDER);
		g.text(font, label, x + (w - font.width(label)) / 2, y + (h - 8) / 2, primary ? 0xFFFFFFFF : Ui.C_TEXT, false);
		hits.add(new Hit(x, y, w, h, action));
	}

	private void drawGameOver(GuiGraphicsExtractor g) {
		int mw = 220, mh = 110;
		int[] o = new int[2];
		modal(g, mw, mh, o);
		boolean won = game.winner() == UnoGame.HUMAN;
		String t = won ? "You win!" : UnoGame.NAMES[game.winner()] + " wins!";
		g.text(font, t, o[0] + (mw - font.width(t)) / 2, o[1] + 10, won ? Ui.C_GOOD : Ui.C_BAD, false);
		UnoConfig c = cfg();
		String s1 = "Wins " + c.wins + " / " + c.gamesPlayed + "   Streak " + c.currentStreak + " (best " + c.bestStreak + ")";
		g.text(font, s1, o[0] + (mw - font.width(s1)) / 2, o[1] + 28, Ui.C_SUB, false);
		String s2 = "Cards played " + game.cardsPlayedByHuman + "   UNOs called " + game.unosCalledByHuman;
		g.text(font, s2, o[0] + (mw - font.width(s2)) / 2, o[1] + 40, Ui.C_SUB, false);
		// show opponents remaining cards counts
		StringBuilder sb = new StringBuilder();
		for (int p = 0; p < 4; p++) {
			if (p > 0) sb.append("  ");
			sb.append(UnoGame.NAMES[p]).append(": ").append(game.handSize(p));
		}
		String s3 = sb.toString();
		g.text(font, s3, o[0] + (mw - font.width(s3)) / 2, o[1] + 54, Ui.C_SUB, false);
		int bw = (mw - 30) / 2;
		button(g, o[0] + 10, o[1] + mh - 28, bw, 18, "New Match", true, this::newMatch);
		button(g, o[0] + 20 + bw, o[1] + mh - 28, bw, 18, "Close", false, this::onClose);
	}

	private void drawStats(GuiGraphicsExtractor g) {
		int mw = 220, mh = 140;
		int[] o = new int[2];
		modal(g, mw, mh, o);
		String t = "Uno Stats";
		g.text(font, t, o[0] + (mw - font.width(t)) / 2, o[1] + 8, Ui.C_TEXT, false);
		UnoConfig c = cfg();
		String[][] rows = {
			{"Games played", String.valueOf(c.gamesPlayed)},
			{"Wins", c.wins + " (" + c.winPercent() + "%)"},
			{"Current win streak", String.valueOf(c.currentStreak)},
			{"Best win streak", String.valueOf(c.bestStreak)},
			{"Total cards played", String.valueOf(c.totalCardsPlayed)},
			{"UNOs called", String.valueOf(c.unosCalled)},
		};
		int y = o[1] + 24;
		for (String[] r : rows) {
			g.text(font, r[0], o[0] + 14, y, Ui.C_SUB, false);
			g.text(font, r[1], o[0] + mw - 14 - font.width(r[1]), y, Ui.C_TEXT, false);
			y += 13;
		}
		button(g, o[0] + (mw - 70) / 2, o[1] + mh - 24, 70, 16, "Close", false, () -> showStats = false);
	}
}
