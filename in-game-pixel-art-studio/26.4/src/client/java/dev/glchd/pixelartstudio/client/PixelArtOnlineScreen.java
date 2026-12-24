package dev.glchd.pixelartstudio.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.glchd.pixelartstudio.client.ui.Ui;
import dev.glchd.pixelartstudio.core.BlockPalette;
import dev.glchd.pixelartstudio.core.PictionaryMatch;
import dev.glchd.pixelartstudio.core.PixelCanvas;
import dev.glchd.pixelartstudio.core.StudioConfig;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.sounds.SoundEvents;
import org.jspecify.annotations.Nullable;

/** Online Pictionary lobby (Join Queue, Find Mod Users, challenges) and the live drawing/guessing board. */
public final class PixelArtOnlineScreen extends PixelArtScreen {
	private int playerScroll;
	private boolean recorded;
	private int seenCorrect, seenWrong;
	private int seenRound = -1;
	private boolean seenRoundOver;
	private long revealAt;
	private String feedback = "";
	private int feedbackColor = Ui.C_SUB;
	private String guessBuf = "";
	private int ocell, ocx, ocy;
	private boolean ostroke, oerase;
	private int olx = -1, oly = -1;
	private PixelArtScreen.Tool otool = PixelArtScreen.Tool.PENCIL;
	private int ocolor = 3;

	public PixelArtOnlineScreen(@Nullable Screen parent) {
		super(parent);
	}

	public void refresh() {
	}

	private boolean playing() {
		return PixelArtOnline.match != null;
	}

	@Override
	public void onClose() {
		Minecraft.getInstance().gui.setScreen(parent != null ? parent : new PixelArtScreen(null));
	}

	static void sound2(net.minecraft.sounds.SoundEvent s, float pitch, float vol) { sound(s, pitch, vol); }

	void updateOnline() {
		PictionaryMatch m = PixelArtOnline.match;
		if (m == null) { recorded = false; seenRound = -1; return; }
		m.tick(System.currentTimeMillis());
		if (m.round != seenRound) {
			seenRound = m.round;
			seenRoundOver = false;
			feedback = "";
			guessBuf = "";
			revealAt = 0;
		}
		if (m.roundOver && !seenRoundOver) {
			seenRoundOver = true;
			revealAt = System.currentTimeMillis();
			sound(m.roundGuessed ? SoundEvents.PLAYER_LEVELUP : SoundEvents.VILLAGER_NO, 1.0f, 0.7f);
		}
		if (PixelArtOnline.correctEvents != seenCorrect) seenCorrect = PixelArtOnline.correctEvents;
		if (PixelArtOnline.wrongEvents != seenWrong) { seenWrong = PixelArtOnline.wrongEvents; sound(SoundEvents.UI_BUTTON_CLICK.value(), 1.7f, 0.25f); }
		// auto-advance 6 s after the reveal (the drawer drives it; guesser follows nx)
		if (m.roundOver && !m.finished() && m.iDraw() && revealAt > 0 && System.currentTimeMillis() - revealAt > 6000) {
			revealAt = 0;
			PixelArtOnline.next();
		}
		if ((m.finished() || m.oppLeft) && !recorded) {
			recorded = true;
			StudioConfig c = cfg();
			int r = m.oppLeft ? 1 : m.result();
			if (r > 0) c.onlineWins++; else if (r < 0) c.onlineLosses++; else c.onlineDraws++;
			c.bestOnlineScore = Math.max(c.bestOnlineScore, m.myScore);
			PixelArtStudioClient.saveConfig();
		}
	}

	void submitGuess() {
		PictionaryMatch m = PixelArtOnline.match;
		if (m == null || guessBuf.isBlank() || m.iDraw() || m.roundOver) return;
		String g = guessBuf.strip();
		guessBuf = "";
		PictionaryMatch.Guess v = PixelArtOnline.guess(g);
		if (v == PictionaryMatch.Guess.CORRECT) { feedback = "Correct! " + m.prompt(); feedbackColor = Ui.C_GOOD; }
		else if (v == PictionaryMatch.Guess.CLOSE) { feedback = "\"" + g + "\" is close!"; feedbackColor = Ui.C_WARN; sound(SoundEvents.UI_BUTTON_CLICK.value(), 1.2f, 0.3f); }
		else { feedback = "\"" + g + "\" is not it."; feedbackColor = Ui.C_SUB; }
	}

	// ------------------------------------------------------------------ input
	@Override
	public boolean charTyped(CharacterEvent event) {
		PictionaryMatch m = PixelArtOnline.match;
		if (m != null && !m.iDraw() && !m.roundOver && !m.finished()) {
			int cp = event.codepoint();
			if ((Character.isLetterOrDigit(cp) || cp == ' ') && guessBuf.length() < 32) guessBuf += (char) cp;
			return true;
		}
		return m != null || super.charTyped(event);
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		int k = event.key();
		PictionaryMatch m = PixelArtOnline.match;
		if (k == InputConstants.KEY_ESCAPE) {
			onClose();
			return true;
		}
		if (m == null) return false;
		if (!m.iDraw() && !m.roundOver) {
			if (k == InputConstants.KEY_BACKSPACE) { if (!guessBuf.isEmpty()) guessBuf = guessBuf.substring(0, guessBuf.length() - 1); return true; }
			if (k == InputConstants.KEY_RETURN || k == InputConstants.KEY_NUMPADENTER) { submitGuess(); return true; }
		}
		if (m.iDraw() && !m.roundOver) {
			if (event.hasControlDown() && k == InputConstants.KEY_Z) { onlineUndo(); return true; }
			if (k == InputConstants.KEY_B) otool = Tool.PENCIL;
			if (k == InputConstants.KEY_E) otool = Tool.ERASER;
			if (k == InputConstants.KEY_F) otool = Tool.FILL;
		}
		return true;
	}

	PixelCanvas onlineCanvas(PictionaryMatch m) {
		PixelCanvas c = new PixelCanvas(16);
		c.setPixels(m.canvas);
		return c;
	}

	void onlineUndo() {
		// Online undo clears the canvas back to blank via snapshot-free clear (keeps both sides in sync cheaply).
		PictionaryMatch m = PixelArtOnline.match;
		if (m == null) return;
		java.util.Arrays.fill(m.canvas, BlockPalette.EMPTY);
		PixelArtOnline.queueOp("C");
		click(0.8f);
	}

	boolean ocellAt(double mx, double my, int[] out) {
		if (ocell <= 0 || mx < ocx || my < ocy) return false;
		int x = (int) ((mx - ocx) / ocell), y = (int) ((my - ocy) / ocell);
		if (x < 0 || y < 0 || x >= 16 || y >= 16) return false;
		out[0] = x; out[1] = y;
		return true;
	}

	void odraw(PictionaryMatch m, int x, int y, boolean first) {
		PixelCanvas c = onlineCanvas(m);
		boolean erase = oerase || otool == Tool.ERASER;
		int col = erase ? BlockPalette.EMPTY : ocolor;
		if (otool == Tool.FILL) {
			if (first) {
				c.fill(x, y, col, false);
				System.arraycopy(c.pixels(), 0, m.canvas, 0, 256);
				if (!erase) PixelArtOnline.queueOp(PictionaryMatch.bucket(ocolor, x, y));
				else PixelArtOnline.queueOps(PictionaryMatch.snapshot(m.canvas));
			}
			return;
		}
		if (first || olx < 0) {
			c.plot(x, y, col, false);
			PixelArtOnline.queueOp(PictionaryMatch.dot(ocolor, x, y, erase));
		} else if (x != olx || y != oly) {
			c.line(olx, oly, x, y, col, false);
			PixelArtOnline.queueOp(PictionaryMatch.lineTo(ocolor, x, y, erase));
		}
		System.arraycopy(c.pixels(), 0, m.canvas, 0, 256);
		olx = x; oly = y;
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		PictionaryMatch m = PixelArtOnline.match;
		if (m != null && m.iDraw() && !m.roundOver && !m.finished() && !m.oppLeft && (event.button() == 0 || event.button() == 1)) {
			int[] p = new int[2];
			if (ocellAt(event.x(), event.y(), p)) {
				ostroke = true;
				oerase = event.button() == 1;
				olx = -1;
				odraw(m, p[0], p[1], true);
				sound(SoundEvents.UI_BUTTON_CLICK.value(), 1.6f, 0.12f);
				return true;
			}
		}
		for (int i = hits.size() - 1; i >= 0; i--) {
			Hit h = hits.get(i);
			if (h.contains(event.x(), event.y()) && event.button() == 0) { h.action.run(); return true; }
		}
		return false;
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
		PictionaryMatch m = PixelArtOnline.match;
		if (ostroke && m != null) {
			int[] p = new int[2];
			if (ocellAt(event.x(), event.y(), p)) odraw(m, p[0], p[1], false);
			return true;
		}
		return super.mouseDragged(event, dx, dy);
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		ostroke = false;
		olx = -1;
		return true;
	}

	@Override
	public boolean mouseScrolled(double mx, double my, double sx, double sy) {
		playerScroll = Math.max(0, playerScroll - (int) Math.signum(sy));
		return true;
	}

	// ------------------------------------------------------------------ drawing
	@Override
	public void extractBackground(GuiGraphicsExtractor g) { int mx = g.mouseX(); int my = g.mouseY(); float a = g.partialTicks();
		mouseX = mx;
		mouseY = my;
		hits.clear();
		updateOnline();
		g.fill(0, 0, width, height, 0xB0080810);
		pw = Math.min(480, width - 8);
		ph = Math.min(320, height - 6);
		px = (width - pw) / 2;
		py = (height - ph) / 2;
		Ui.rrb(g, px, py, pw, ph, 7, Ui.C_PANEL, Ui.C_CARD_BORDER);
		drawOnlineHeader(g);
		PictionaryMatch m = PixelArtOnline.match;
		if (m == null) drawLobby(g);
		else if (m.finished() || m.oppLeft) drawResults(g, m);
		else drawMatch(g, m);
	}

	private void drawOnlineHeader(GuiGraphicsExtractor g) {
		g.text(font, "Pixel Art Studio", px + 10, py + 7, Ui.C_TEXT, false);
		g.text(font, "Online Pictionary", px + 16 + font.width("Pixel Art Studio"), py + 7, 0xFFA465E0, false);
		int rx = px + pw - 8;
		rx = hdr(g, rx, "X", this::onClose);
		rx = hdr(g, rx - 4, "Studio", this::onClose);
		if (playing()) hdr(g, rx - 4, "Leave Match", () -> { PixelArtOnline.leave(); recorded = false; click(0.9f); });
		g.fill(px + 8, py + 21, px + pw - 8, py + 22, 0xFF23232F);
	}

	private void drawLobby(GuiGraphicsExtractor g) {
		recorded = false;
		int y = py + 28;
		g.text(font, trim(font, GameNet.online() ? "Take turns drawing a secret Minecraft word while the other player guesses." : "Join a multiplayer server to play Pictionary online.", pw - 20), px + 10, y, GameNet.online() ? Ui.C_SUB : Ui.C_WARN, false);
		y += 14;
		int bw = (pw - 28) / 2;
		if (Online.queued) {
			String dots = ".".repeat((int) ((System.currentTimeMillis() / 400) % 4));
			button(g, px + 10, y, bw, 18, "Searching Queue" + dots + " (" + Online.queueSeconds() + "s)", () -> { }, 1);
			button(g, px + 18 + bw, y, bw, 18, "Cancel", () -> { Online.cancelQueue(); click(1.1f); }, 3);
		} else {
			button(g, px + 10, y, bw, 18, "Join Queue", GameNet.online() ? () -> { Online.joinQueue(); click(1.1f); } : null, 2);
			button(g, px + 18 + bw, y, bw, 18, "Find Mod Users", GameNet.online() ? () -> { Online.pingAll(); click(1.1f); } : null, 0);
		}
		y += 24;
		if (!Online.status.isEmpty()) g.text(font, trim(font, Online.status, pw - 20), px + 10, y, Ui.C_SUB, false);
		y += 13;

		for (Online.Invite inv : new ArrayList<>(Online.incoming)) {
			Ui.rrb(g, px + 10, y, pw - 20, 20, 4, 0xFF1E2A1E, Ui.C_GOOD);
			g.text(font, trim(font, inv.player + (inv.rematch ? " wants a rematch" : " challenges you to Pictionary!"), pw - 130), px + 16, y + 6, Ui.C_TEXT, false);
			button(g, px + pw - 112, y + 2, 48, 16, "Accept", () -> { Online.accept(inv); click(1.1f); }, 2);
			button(g, px + pw - 60, y + 2, 48, 16, "Decline", () -> { Online.decline(inv); click(1.1f); }, 3);
			y += 24;
		}
		for (Online.Invite inv : new ArrayList<>(Online.outgoing)) {
			Ui.rrb(g, px + 10, y, pw - 20, 20, 4, Ui.C_CARD, Ui.C_CARD_BORDER);
			g.text(font, trim(font, "Waiting for " + inv.player + " to accept...", pw - 90), px + 16, y + 6, Ui.C_SUB, false);
			button(g, px + pw - 64, y + 2, 52, 16, "Cancel", () -> { Online.cancelChallenge(inv); click(1.1f); }, 3);
			y += 24;
		}

		g.text(font, "Players online (Challenge Player)", px + 10, y, Ui.C_TEXT, false);
		y += 12;
		List<String> names = GameNet.online() ? GameNet.onlineNames() : List.of();
		int bottom = py + ph - 8;
		int rows = Math.max(1, (bottom - y) / 18);
		if (names.isEmpty()) g.text(font, GameNet.online() ? "No other players online." : "Not on a server.", px + 10, y + 2, Ui.C_SUB, false);
		playerScroll = Math.min(playerScroll, Math.max(0, names.size() - rows));
		for (int i = playerScroll; i < names.size() && i < playerScroll + rows; i++) {
			String n = names.get(i);
			Ui.rrb(g, px + 10, y, pw - 20, 16, 3, Ui.C_CARD, Ui.C_CARD_BORDER);
			g.text(font, n, px + 16, y + 4, Ui.C_TEXT, false);
			boolean known = Online.knows(n);
			String badge = known ? "has mod" : "?";
			g.text(font, badge, px + pw - 100 - font.width(badge), y + 4, known ? Ui.C_GOOD : Ui.C_SUB, false);
			button(g, px + pw - 92, y + 1, 70, 14, "Challenge", Online.queued ? null : () -> { Online.challenge(n, false); click(1.1f); }, 1);
			y += 18;
		}
	}

	private void drawMatch(GuiGraphicsExtractor g, PictionaryMatch m) {
		long now = System.currentTimeMillis();
		boolean draw = m.iDraw();
		int y = py + 26;
		// top status row
		String role = draw ? "You draw:" : "Draw by " + m.opponent + ":";
		g.text(font, role, px + 10, y + 3, Ui.C_SUB, false);
		String word = draw || m.roundOver ? m.prompt() : hint(m.prompt());
		g.text(font, word, px + 14 + font.width(role), y + 3, draw ? GOLD : m.roundOver ? Ui.C_GOOD : Ui.C_TEXT, false);
		String rnd = "Round " + m.roundNumber() + "/" + PictionaryMatch.ROUNDS;
		int secs = (int) Math.ceil(m.remainingMs(now) / 1000.0);
		String timer = m.roundOver ? "" : secs + "s";
		g.text(font, rnd, px + pw - 10 - font.width(rnd) - (timer.isEmpty() ? 0 : font.width(timer) + 10), y + 3, Ui.C_SUB, false);
		if (!timer.isEmpty()) g.text(font, timer, px + pw - 10 - font.width(timer), y + 3, secs <= 10 ? Ui.C_BAD : Ui.C_TEXT, false);
		y += 15;

		// canvas
		int sideX = px + 10 + 0;
		int avail = ph - (y - py) - 10 - 34;
		ocell = Math.max(4, Math.min(12, avail / 16));
		int cs = ocell * 16;
		ocx = px + 12;
		ocy = y;
		Ui.rrb(g, ocx - 2, ocy - 2, cs + 4, cs + 4, 2, 0xFF0C0C12, Ui.C_CARD_BORDER);
		for (int yy = 0; yy < 16; yy++) for (int xx = 0; xx < 16; xx++) {
			int v = m.canvas[yy * 16 + xx];
			int col = v == BlockPalette.EMPTY ? (((xx + yy) & 1) == 0 ? PAPER : PAPER_ALT) : BlockPalette.argb(v);
			g.fill(ocx + xx * ocell, ocy + yy * ocell, ocx + (xx + 1) * ocell, ocy + (yy + 1) * ocell, col);
		}
		for (int i = 1; i < 16; i++) {
			g.fill(ocx + i * ocell, ocy, ocx + i * ocell + 1, ocy + cs, 0x30000000);
			g.fill(ocx, ocy + i * ocell, ocx + cs, ocy + i * ocell + 1, 0x30000000);
		}
		int[] hp = new int[2];
		if (draw && !m.roundOver && ocellAt(mouseX, mouseY, hp)) outline(g, ocx + hp[0] * ocell, ocy + hp[1] * ocell, ocell, 0xFFFFFFFF);

		// side panel
		int sx = ocx + cs + 10, sw = px + pw - 8 - sx;
		int sy = y;
		Ui.rrb(g, sx, sy, sw, 30, 4, Ui.C_CARD, Ui.C_CARD_BORDER);
		String me = "You";
		g.text(font, me, sx + 6, sy + 4, Ui.C_TEXT, false);
		g.text(font, String.valueOf(m.myScore), sx + sw / 2 - font.width(String.valueOf(m.myScore)) - 8, sy + 16, GOLD, false);
		String on = trim(font, m.opponent, sw / 2 - 8);
		g.text(font, on, sx + sw - 6 - font.width(on), sy + 4, Ui.C_TEXT, false);
		g.text(font, String.valueOf(m.oppScore), sx + sw / 2 + 8, sy + 16, GOLD, false);
		g.text(font, ":", sx + sw / 2 - 2, sy + 16, Ui.C_SUB, false);
		sy += 34;

		int bottom = py + ph - 8;
		if (draw) {
			// palette 8 x 3
			int cols = 8, psw = sw / cols, psh = 13;
			for (int i = 0; i < BlockPalette.SIZE; i++) {
				int bx = sx + (i % cols) * psw, byy = sy + (i / cols) * (psh + 2);
				boolean sel = i == ocolor;
				Ui.rrb(g, bx, byy, psw - 2, psh, 2, sel ? 0xFFFFFFFF : Ui.C_CARD_BORDER, sel ? 0xFFFFFFFF : Ui.C_CARD_BORDER);
				g.fill(bx + 1, byy + 1, bx + psw - 3, byy + psh - 1, BlockPalette.argb(i));
				final int idx = i;
				if (!m.roundOver) hits.add(new Hit(bx, byy, psw - 2, psh, () -> { ocolor = idx; if (otool == Tool.ERASER) otool = Tool.PENCIL; click(1.3f); }, null));
			}
			sy += 3 * (psh + 2) + 2;
			int tw = (sw - 6) / 3;
			button(g, sx, sy, tw, 15, "Pencil", m.roundOver ? null : () -> { otool = Tool.PENCIL; click(1.2f); }, otool == Tool.PENCIL ? 1 : 0);
			button(g, sx + tw + 3, sy, tw, 15, "Eraser", m.roundOver ? null : () -> { otool = Tool.ERASER; click(1.2f); }, otool == Tool.ERASER ? 1 : 0);
			button(g, sx + 2 * (tw + 3), sy, tw, 15, "Fill", m.roundOver ? null : () -> { otool = Tool.FILL; click(1.2f); }, otool == Tool.FILL ? 1 : 0);
			sy += 18;
			button(g, sx, sy, sw, 15, "Clear Canvas", m.roundOver ? null : this::onlineUndo, 3);
			sy += 19;
		}
		// guess log
		int logBottom = bottom - (draw ? 0 : 22) - (m.roundOver ? 20 : 0);
		g.text(font, draw ? "Guesses" : "Your guesses", sx, sy, Ui.C_SUB, false);
		sy += 11;
		for (String l : m.guessLog) {
			if (sy + 10 > logBottom) break;
			int col = l.contains("guessed it") ? Ui.C_GOOD : l.contains("close") ? Ui.C_WARN : Ui.C_TEXT;
			g.text(font, trim(font, l, sw), sx, sy, col, false);
			sy += 10;
		}
		if (!draw && !m.roundOver) {
			int gy = bottom - 18;
			int gw = sw - 46;
			Ui.rrb(g, sx, gy, gw, 18, 3, 0xFF0C0C12, Ui.C_ACCENT);
			boolean caret = (now / 500) % 2 == 0;
			String t = guessBuf.isEmpty() ? "Type your guess..." : guessBuf + (caret ? "_" : "");
			g.text(font, trim(font, t, gw - 8), sx + 4, gy + 5, guessBuf.isEmpty() ? Ui.C_SUB : Ui.C_TEXT, false);
			button(g, sx + gw + 4, gy, 42, 18, "Guess", guessBuf.isBlank() ? null : this::submitGuess, 2);
			if (!feedback.isEmpty()) g.text(font, trim(font, feedback, sw), sx, gy - 11, feedbackColor, false);
		}
		if (m.roundOver) {
			int ry = bottom - 16;
			String msg = m.roundGuessed ? "Guessed! The word was " + m.prompt() : "Time's up! The word was " + m.prompt();
			g.text(font, trim(font, msg, sw - 60), sx, ry + 4, m.roundGuessed ? Ui.C_GOOD : Ui.C_WARN, false);
			button(g, sx + sw - 56, ry, 56, 16, m.round + 1 >= PictionaryMatch.ROUNDS ? "Results" : "Next", () -> { PixelArtOnline.next(); click(1.2f); }, 2);
		}
	}

	static String hint(String prompt) {
		StringBuilder sb = new StringBuilder();
		for (char c : prompt.toCharArray()) {
			if (sb.length() > 0) sb.append(' ');
			sb.append(c == ' ' ? '/' : '_');
		}
		return sb.toString();
	}

	private void drawResults(GuiGraphicsExtractor g, PictionaryMatch m) {
		int y = py + 36;
		int r = m.oppLeft ? 1 : m.result();
		String title = m.oppLeft ? m.opponent + " left - you win!" : r > 0 ? "You win!" : r < 0 ? "You lose" : "Draw!";
		g.text(font, title, px + (pw - font.width(title)) / 2, y, r > 0 ? GOLD : r < 0 ? Ui.C_BAD : Ui.C_TEXT, false);
		y += 22;
		int cw = (pw - 36) / 2;
		scoreCard(g, px + 12, y, cw, "You", m.myScore, r > 0);
		scoreCard(g, px + 24 + cw, y, cw, m.opponent, m.oppScore, r < 0);
		int byy = py + ph - 8 - 20;
		int bw = (pw - 20 - 12) / 3;
		boolean canRematch = !m.oppLeft && GameNet.online();
		button(g, px + 10, byy, bw, 20, "Rematch", canRematch ? () -> { String opp = m.opponent; PixelArtOnline.leave(); Online.challenge(opp, true); click(1.1f); } : null, 2);
		button(g, px + 10 + bw + 6, byy, bw, 20, "Join Queue", GameNet.online() ? () -> { PixelArtOnline.leave(); Online.joinQueue(); click(1.1f); } : null, 1);
		button(g, px + 10 + 2 * (bw + 6), byy, bw, 20, "Lobby", () -> { PixelArtOnline.leave(); click(1.1f); }, 0);
	}

	private void scoreCard(GuiGraphicsExtractor g, int x, int y, int w, String name, int score, boolean winner) {
		Ui.rrb(g, x, y, w, 56, 5, Ui.C_CARD, winner ? GOLD : Ui.C_CARD_BORDER);
		String n = trim(font, name, w - 10);
		g.text(font, n, x + (w - font.width(n)) / 2, y + 6, winner ? GOLD : Ui.C_TEXT, false);
		String s = String.valueOf(score);
		g.pose().pushMatrix();
		g.pose().translate(x + w / 2f, y + 20);
		g.pose().scale(2f, 2f);
		g.text(font, s, -font.width(s) / 2, 0, 0xFFFFFFFF, false);
		g.pose().popMatrix();
		g.text(font, "points", x + (w - font.width("points")) / 2, y + 42, Ui.C_SUB, false);
	}
}
