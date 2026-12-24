package dev.glchd.ingameuno.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.glchd.ingameuno.client.ui.Ui;
import dev.glchd.ingameuno.core.Card;
import dev.glchd.ingameuno.core.Card.Color;
import dev.glchd.ingameuno.core.Card.Kind;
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

/** Online Uno: matchmaking lobby (queue, challenges, player list), the 2-4 player waiting lobby, and the online table. */
public final class UnoOnlineScreen extends Screen {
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
	private final List<Hit> hits = new ArrayList<>();
	private int px, py, pw, ph, mouseX, mouseY;
	private int playerScroll;
	private String toast = "";
	private long toastUntil;
	private int pendingWild = -1;
	private boolean fillAi = true;

	public UnoOnlineScreen(@Nullable Screen parent) {
		super(Component.literal("In-Game Uno Online"));
		this.parent = parent;
	}

	public void refresh() {
	}

	private UnoConfig cfg() {
		return InGameUnoClient.config();
	}

	private UnoGame game() {
		return UnoOnline.game;
	}

	private void click() {
		if (!cfg().soundEffects) return;
		try { Ver.ui(SoundEvents.UI_BUTTON_CLICK.value(), 1.1f, 0.35f); } catch (Exception ignored) { }
	}

	private void showToast(String s) {
		toast = s;
		toastUntil = System.currentTimeMillis() + 2200;
	}

	private boolean inTable() {
		return UnoOnline.active && game() != null;
	}

	private int me() {
		return UnoOnline.mySeat;
	}

	private boolean myTurn() {
		UnoGame g = game();
		return g != null && !g.isOver() && !UnoOnline.hostGone && g.current() == me();
	}

	// ------------------------------------------------------------------ actions
	private void clickHand(int idx) {
		UnoGame g = game();
		if (g == null || !myTurn() || g.phase() == UnoGame.Phase.CHOOSE_COLOR || pendingWild >= 0) return;
		List<Card> hand = g.hand(me());
		if (idx < 0 || idx >= hand.size()) return;
		Card c = hand.get(idx);
		if (!g.canPlay(c)) {
			showToast(g.pendingDraw() > 0 ? "Stack a draw card or draw " + g.pendingDraw() + "!"
				: g.phase() == UnoGame.Phase.DRAWN ? "You can only play the card you just drew."
				: c.name() + " doesn't match " + g.activeColor().label + " or " + g.top().symbol() + ".");
			return;
		}
		if (c.isWild()) {
			pendingWild = idx;
			return;
		}
		UnoOnline.play(idx, null);
		click();
	}

	private void clickDraw() {
		UnoGame g = game();
		if (g == null || !myTurn() || g.phase() == UnoGame.Phase.CHOOSE_COLOR) return;
		if (g.phase() == UnoGame.Phase.DRAWN) {
			UnoOnline.pass();
		} else {
			UnoOnline.draw();
		}
		click();
	}

	private void clickUno() {
		if (game() == null) return;
		UnoOnline.uno();
		click();
	}

	private void leaveTable() {
		UnoOnline.leave();
		Online.leaveLobby(true);
	}

	// ------------------------------------------------------------------ input
	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public void onClose() {
		Minecraft.getInstance().gui.setScreen(parent != null ? parent : new UnoScreen(null, false));
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		int k = event.key();
		if (k == InputConstants.KEY_ESCAPE) {
			if (pendingWild >= 0) {
				pendingWild = -1;
				return true;
			}
			onClose();
			return true;
		}
		if (inTable()) {
			if (k == InputConstants.KEY_U) {
				clickUno();
				return true;
			}
			if (k == InputConstants.KEY_D || k == InputConstants.KEY_SPACE) {
				clickDraw();
				return true;
			}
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
		g.fill(0, 0, width, height, 0x99080810);
		if (inTable()) {
			pw = Math.min(440, width - 8);
			ph = Math.min(250, height - 8);
		} else {
			pw = Math.min(440, width - 8);
			ph = Math.min(260, height - 8);
		}
		px = (width - pw) / 2;
		py = (height - ph) / 2;
		Ui.rrb(g, px, py, pw, ph, 7, Ui.C_PANEL, Ui.C_CARD_BORDER);
		drawHeader(g);
		if (inTable()) {
			drawTable(g);
		} else if (Online.inLobby) {
			drawUnoLobby(g);
		} else {
			drawLobby(g);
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

	private int button(GuiGraphicsExtractor g, int x, int y, int w, int h, String label, @Nullable Runnable action, int style) {
		boolean enabled = action != null;
		boolean hov = enabled && mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + h;
		int fill = style == 1 ? Ui.C_ACCENT : style == 2 ? 0xFF2F6B3A : style == 3 ? 0xFF6B2F35 : 0xFF22222E;
		if (hov) fill = Ui.mix(fill, 0xFFFFFFFF, 0.15f);
		if (!enabled) fill = 0xFF1A1A22;
		Ui.rrb(g, x, y, w, h, 4, fill, Ui.C_CARD_BORDER);
		g.text(font, label, x + (w - font.width(label)) / 2, y + (h - 8) / 2, enabled ? Ui.C_TEXT : 0xFF5A5A6C, false);
		if (enabled) hits.add(new Hit(x, y, w, h, action));
		return x + w;
	}

	private void drawHeader(GuiGraphicsExtractor g) {
		g.text(font, "In-Game Uno", px + 10, py + 8, Ui.C_TEXT, false);
		String sub = inTable() ? (game().direction() > 0 ? ">> Clockwise" : "<< Counter-clockwise") : "Online";
		g.text(font, sub, px + 16 + font.width("In-Game Uno"), py + 8, inTable() ? Ui.C_SUB : Ui.C_ACCENT, false);
		int rx = px + pw - 8;
		int bw = 16;
		rx -= bw;
		button(g, rx, py + 5, bw, 15, "X", this::onClose, 0);
		bw = font.width("Back to Solo") + 10;
		rx -= bw + 4;
		button(g, rx, py + 5, bw, 15, "Back to Solo", this::onClose, 0);
		if (inTable()) {
			bw = font.width("Leave Match") + 10;
			rx -= bw + 4;
			button(g, rx, py + 5, bw, 15, "Leave Match", this::leaveTable, 3);
		} else if (Online.inLobby) {
			bw = font.width("Leave Lobby") + 10;
			rx -= bw + 4;
			button(g, rx, py + 5, bw, 15, "Leave Lobby", () -> { Online.leaveLobby(true); }, 3);
		}
		g.fill(px + 8, py + 23, px + pw - 8, py + 24, 0xFF23232F);
	}

	// ------------------------------------------------------------------ matchmaking lobby
	private List<String> wrapLines(String text, int maxW) {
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

	private void drawLobby(GuiGraphicsExtractor g) {
		int top = py + 30;
		int leftW = (pw - 28) * 54 / 100;
		int rightX = px + 10 + leftW + 8;
		int rightW = px + pw - 10 - rightX;
		int bottom = py + ph - 10;
		int y = top;

		g.text(font, "Online Multiplayer Uno", px + 10, y, Ui.C_TEXT, false);
		y += 12;
		String intro = GameNet.online() ? "Play 2-4 player Uno on any server (AI can fill empty seats)." : "Join a multiplayer server to play Uno with friends. Solo vs. AI works anywhere.";
		for (String ln : wrapLines(intro, leftW)) {
			g.text(font, ln, px + 10, y, GameNet.online() ? Ui.C_SUB : Ui.C_WARN, false);
			y += 10;
		}
		y += 4;

		// Matchmaking Queue card
		int qh = Online.queued ? 64 : 58;
		Ui.rrb(g, px + 10, y, leftW, qh, 4, Ui.C_CARD, Online.queued ? Ui.C_ACCENT : Ui.C_CARD_BORDER);
		g.text(font, "Matchmaking Queue", px + 16, y + 6, Ui.C_TEXT, false);
		if (Online.queued) {
			String dots = ".".repeat((int) ((System.currentTimeMillis() / 400) % 4));
			g.text(font, "Searching Queue" + dots + " (" + Online.queueSeconds() + "s)", px + 16, y + 19, Ui.C_WARN, false);
			button(g, px + 16, y + 36, leftW - 12, 18, "Cancel Queue", () -> { Online.cancelQueue(); click(); }, 3);
		} else {
			g.text(font, trim("Pairs you with the next queued player.", leftW - 12), px + 16, y + 19, Ui.C_SUB, false);
			button(g, px + 16, y + 33, leftW - 12, 18, "Join Queue", GameNet.online() ? () -> { Online.joinQueue(); click(); } : null, 2);
		}
		y += qh + 8;

		if (GameNet.online() && !Online.status.isEmpty() && !Online.status.startsWith("Join a multiplayer server")) {
			g.text(font, trim(Online.status, leftW), px + 10, y, Ui.C_SUB, false);
			y += 12;
		}

		// Incoming / outgoing challenges
		for (Online.Invite inv : new ArrayList<>(Online.incoming)) {
			if (y + 34 > bottom) break;
			Ui.rrb(g, px + 10, y, leftW, 34, 4, 0xFF1E2A1E, Ui.C_GOOD);
			g.text(font, trim(inv.player + (inv.rematch ? " wants a rematch" : " challenges you!"), leftW - 12), px + 16, y + 5, Ui.C_TEXT, false);
			int hw = (leftW - 16) / 2;
			button(g, px + 16, y + 17, hw, 13, "Accept", () -> { Online.accept(inv); click(); }, 2);
			button(g, px + 20 + hw, y + 17, hw, 13, "Decline", () -> { Online.decline(inv); click(); }, 3);
			y += 38;
		}
		for (Online.Invite inv : new ArrayList<>(Online.outgoing)) {
			if (y + 30 > bottom) break;
			Ui.rrb(g, px + 10, y, leftW, 30, 4, Ui.C_CARD, Ui.C_CARD_BORDER);
			g.text(font, trim("Waiting for " + inv.player + "...", leftW - 12), px + 16, y + 4, Ui.C_WARN, false);
			button(g, px + 16, y + 15, leftW - 12, 12, "Cancel Challenge", () -> { Online.cancelChallenge(inv); click(); }, 3);
			y += 34;
		}

		// How online play works
		if (y + 24 < bottom) {
			for (String ln : wrapLines("How it works: join the queue for an instant 1v1, or challenge up to 3 friends into a shared table lobby. Works on any server — no plugins needed.", leftW)) {
				if (y + 10 > bottom) break;
				g.text(font, ln, px + 10, y, Ui.C_SUB, false);
				y += 10;
			}
		}

		// Right column: Players online (Challenge Player)
		Ui.rrb(g, rightX, top, rightW, bottom - top, 4, Ui.C_CARD, Ui.C_CARD_BORDER);
		g.text(font, "Challenge Player", rightX + 8, top + 6, Ui.C_TEXT, false);
		int scanW = Math.min(70, font.width("Find Users") + 10);
		button(g, rightX + rightW - scanW - 6, top + 4, scanW, 13, "Find Users", GameNet.online() ? () -> { Online.pingAll(); click(); } : null, 0);
		g.fill(rightX + 6, top + 20, rightX + rightW - 6, top + 21, Ui.C_CARD_BORDER);

		int pyRow = top + 25;
		List<String> names = GameNet.online() ? GameNet.onlineNames() : List.of();
		int rows = Math.max(1, (bottom - 6 - pyRow) / 18);
		if (names.isEmpty()) {
			g.text(font, GameNet.online() ? "No other players online." : "Not on a server", rightX + 8, pyRow + 2, Ui.C_SUB, false);
		}
		playerScroll = Math.min(playerScroll, Math.max(0, names.size() - rows));
		for (int i = playerScroll; i < names.size() && i < playerScroll + rows; i++) {
			String n = names.get(i);
			Ui.rrb(g, rightX + 6, pyRow, rightW - 12, 16, 3, 0xFF14141D, Ui.C_CARD_BORDER);
			boolean known = Online.knows(n);
			int chW = 54;
			int badgeW = known ? font.width("MOD") + 4 : 0;
			g.text(font, trim(n, rightW - chW - badgeW - 24), rightX + 10, pyRow + 4, Ui.C_TEXT, false);
			if (known) {
				g.text(font, "MOD", rightX + rightW - chW - 12 - font.width("MOD"), pyRow + 4, Ui.C_GOOD, false);
			}
			button(g, rightX + rightW - chW - 8, pyRow + 1, chW, 14, "Challenge", Online.queued ? null : () -> { Online.challenge(n, false); click(); }, 1);
			pyRow += 18;
		}
	}

	// ------------------------------------------------------------------ 2-4 player waiting lobby
	private void drawUnoLobby(GuiGraphicsExtractor g) {
		int y = py + 32;
		String t = Online.lobbyHost ? "Your lobby - waiting for players (up to 4)" : "In " + Online.lobbyHostName + "'s lobby - waiting for the host to start";
		g.text(font, t, px + 10, y, Ui.C_TEXT, false);
		y += 16;
		List<String> members = new ArrayList<>(Online.lobbyMembers);
		for (int i = 0; i < 4; i++) {
			boolean has = i < members.size();
			Ui.rrb(g, px + 10, y, pw - 20, 18, 4, has ? Ui.C_CARD : 0xFF14141C, Ui.C_CARD_BORDER);
			String label = has ? (i + 1) + ". " + members.get(i) + (members.get(i).equalsIgnoreCase(Online.lobbyHostName) ? "  (host)" : "")
				+ (members.get(i).equalsIgnoreCase(GameNet.me()) ? "  (you)" : "") : (i + 1) + ". Empty seat" + (fillAi ? " - AI will play" : "");
			g.text(font, label, px + 16, y + 5, has ? Ui.C_TEXT : Ui.C_SUB, false);
			y += 22;
		}
		y += 4;
		if (!Online.status.isEmpty()) {
			g.text(font, trim(Online.status, pw - 20), px + 10, y, Ui.C_SUB, false);
		}
		int by = py + ph - 28;
		if (Online.lobbyHost) {
			int bw = (pw - 30) / 2;
			button(g, px + 10, by, bw, 18, "Fill empty seats with AI: " + (fillAi ? "ON" : "OFF"), () -> { fillAi = !fillAi; click(); }, fillAi ? 2 : 0);
			boolean canStart = members.size() >= 2 || fillAi;
			button(g, px + 20 + bw, by, bw, 18, "Start Game (" + members.size() + " player" + (members.size() == 1 ? "" : "s") + ")", canStart ? () -> { Online.startLobby(fillAi); click(); } : null, 1);
		} else {
			g.text(font, "The host starts the game.", px + 10, by + 5, Ui.C_SUB, false);
		}
	}

	// ------------------------------------------------------------------ online table
	private int rel(int seat) {
		return Math.floorMod(seat - me(), 4);
	}

	private int seatAt(int rel) {
		return Math.floorMod(me() + rel, 4);
	}

	private void drawTable(GuiGraphicsExtractor g) {
		UnoGame game = game();
		// Opponents: relative 2 = top, 1 = left, 3 = right
		drawOpponentBox(g, seatAt(2), px + pw / 2 - 62, py + 28, 124, 22, true);
		drawOpponentBox(g, seatAt(1), px + 8, py + 62, 62, 64, false);
		drawOpponentBox(g, seatAt(3), px + pw - 70, py + 62, 62, 64, false);
		drawCenter(g);
		drawHand(g);
		drawControls(g);

		if (pendingWild >= 0 && myTurn()) {
			hits.clear();
			drawColorPicker(g, pendingWild);
		} else if (game.phase() == UnoGame.Phase.CHOOSE_COLOR && game.current() == me() && UnoOnline.host) {
			hits.clear();
			drawColorPicker(g, -1);
		} else if (game.isOver() || UnoOnline.hostGone) {
			hits.clear();
			drawGameOver(g);
		}
	}

	private boolean active(int p) {
		UnoGame game = game();
		return !game.isOver() && game.current() == p;
	}

	private void drawOpponentBox(GuiGraphicsExtractor g, int p, int x, int y, int w, int h, boolean horizontal) {
		UnoGame game = game();
		if (!UnoOnline.seated(p) || !game.seated(p)) {
			Ui.rrb(g, x, y, w, h, 5, 0xFF14141C, Ui.C_CARD_BORDER);
			String e = "Empty";
			g.text(font, e, x + (w - font.width(e)) / 2, y + (h - 8) / 2, 0xFF4A4A5C, false);
			return;
		}
		boolean act = active(p);
		Ui.rrb(g, x, y, w, h, 5, act ? 0xFF1E2740 : Ui.C_CARD, act ? Ui.C_ACCENT : Ui.C_CARD_BORDER);
		String name = trim(UnoOnline.seatName[p] == null ? "?" : UnoOnline.seatName[p], horizontal ? 60 : w - 6);
		int n = game.handSize(p);
		if (horizontal) {
			g.text(font, name, x + 6, y + 7, act ? 0xFFFFFFFF : Ui.C_TEXT, false);
			int bx = x + 10 + font.width(name);
			int shown = Math.min(n, 6);
			for (int i = 0; i < shown; i++) {
				drawBack(g, bx + i * 5, y + 4, 10, 14);
			}
			badge(g, bx + shown * 5 + 14, y + 5, n, p);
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
		UnoGame game = game();
		int cy = py + 58;
		int drawX = px + pw / 2 - CW - 18;
		int discX = px + pw / 2 + 18;
		boolean canDrawNow = myTurn() && game.phase() != UnoGame.Phase.CHOOSE_COLOR && pendingWild < 0;
		boolean hovDraw = canDrawNow && mouseX >= drawX - 2 && mouseX < drawX + CW + 2 && mouseY >= cy - 2 && mouseY < cy + CH + 4;
		if (game.drawPileSize() > 1) drawBack(g, drawX + 2, cy + 2, CW, CH);
		drawBack(g, drawX, cy - (hovDraw ? 2 : 0), CW, CH);
		if (hovDraw) outline(g, drawX - 2, cy - 4, CW + 4, CH + 4, Ui.C_ACCENT);
		String dl = game.phase() == UnoGame.Phase.DRAWN && game.current() == me() ? "Pass" : "Draw";
		g.text(font, dl, drawX + CW / 2 - font.width(dl) / 2 + 1, cy + CH + 4, hovDraw ? Ui.C_TEXT : Ui.C_SUB, false);
		if (canDrawNow) hits.add(new Hit(drawX - 3, cy - 3, CW + 6, CH + 14, this::clickDraw));

		Card top = game.top();
		drawCard(g, discX, cy, CW, CH, top, top.isWild() ? game.activeColor() : null, false, false);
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

		String msg = UnoOnline.host ? game.message() : UnoOnline.status;
		int maxW = pw - 160;
		if (font.width(msg) > maxW) {
			while (msg.length() > 3 && font.width(msg + "...") > maxW) msg = msg.substring(0, msg.length() - 1);
			msg = msg + "...";
		}
		g.text(font, msg, px + pw / 2 - font.width(msg) / 2, cy + CH + 18, Ui.C_SUB, false);

		int cur = game.current();
		String turn = game.isOver() ? "Game over" : cur == me() ? "Your turn" : (UnoOnline.seatName[cur] == null ? "?" : UnoOnline.seatName[cur]) + "'s turn...";
		g.text(font, turn, px + pw / 2 - font.width(turn) / 2, py + ph - 66, cur == me() && !game.isOver() ? Ui.C_GOOD : Ui.C_SUB, false);
	}

	private void outline(GuiGraphicsExtractor g, int x, int y, int w, int h, int col) {
		g.fill(x, y, x + w, y + 1, col);
		g.fill(x, y + h - 1, x + w, y + h, col);
		g.fill(x, y, x + 1, y + h, col);
		g.fill(x + w - 1, y, x + w, y + h, col);
	}

	private void drawCard(GuiGraphicsExtractor g, int x, int y, int w, int h, Card c, @Nullable Color wildTint, boolean playable, boolean hovered) {
		int face = c.isWild() ? 0xFF1C1C24 : c.color.argb;
		Ui.rrb(g, x, y, w, h, 4, 0xFFF2F2F6, 0xFF0E0E14);
		Ui.rr(g, x + 2, y + 2, w - 4, h - 4, 3, face);
		if (c.isWild()) {
			int ix = x + 3, iy = y + 3, iw = w - 6, ih = h - 6;
			g.fill(ix, iy, ix + iw / 2, iy + ih / 2, Color.RED.argb);
			g.fill(ix + iw / 2, iy, ix + iw, iy + ih / 2, Color.BLUE.argb);
			g.fill(ix, iy + ih / 2, ix + iw / 2, iy + ih, Color.YELLOW.argb);
			g.fill(ix + iw / 2, iy + ih / 2, ix + iw, iy + ih, Color.GREEN.argb);
		}
		int ow = w - 8, oh = h / 2 + 2;
		Ui.rr(g, x + 4, y + (h - oh) / 2, ow, oh, 4, 0xEEF4F4F8);
		String sym = c.symbol();
		int symCol = c.isWild() ? 0xFF1C1C24 : c.color.argb;
		if (c.kind == Kind.SKIP) {
			int ccx = x + w / 2, ccy = y + h / 2;
			Ui.rr(g, ccx - 6, ccy - 6, 12, 12, 4, symCol);
			Ui.rr(g, ccx - 4, ccy - 4, 8, 8, 3, 0xFFF4F4F8);
			for (int i = -4; i <= 4; i++) g.fill(ccx + i, ccy - i, ccx + i + 2, ccy - i + 1, symCol);
		} else if (c.kind == Kind.REVERSE) {
			boldCentered(g, "R", x + w / 2, y + h / 2 - 4, symCol);
		} else {
			boldCentered(g, sym, x + w / 2, y + h / 2 - 4, symCol);
		}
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
		int n = Math.max(1, game().handSize(me()));
		int avail = pw - 24;
		if (n <= 1) return CW + 3;
		return Math.max(7, Math.min(CW + 3, (avail - CW) / (n - 1)));
	}

	private int handX0() {
		int n = game().handSize(me());
		int step = handStep();
		int total = CW + (n - 1) * step;
		return px + (pw - total) / 2;
	}

	private int hoveredHandIndex() {
		int n = game().handSize(me());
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
		UnoGame game = game();
		int n = game.handSize(me());
		int step = handStep();
		int x0 = handX0();
		int y = py + ph - 12 - CH;
		int hover = hoveredHandIndex();
		if (game.phase() == UnoGame.Phase.CHOOSE_COLOR || game.isOver() || pendingWild >= 0) hover = -1;
		boolean mine = myTurn();
		for (int i = 0; i < n; i++) {
			Card c = game.hand(me()).get(i);
			boolean playable = mine && game.canPlay(c);
			boolean hov = i == hover;
			int lift = hov ? 5 : 0;
			int x = x0 + i * step;
			drawCard(g, x, y - lift, CW, CH, c, null, playable, hov);
			final int idx = i;
			int right = (i == n - 1) ? x + CW : x + step;
			hits.add(new Hit(x, y - 6, right - x, CH + 8, () -> clickHand(idx)));
		}
		String label = "You  (" + n + " card" + (n == 1 ? "" : "s") + ")";
		int lx = px + 10;
		g.text(font, label, lx, py + ph - 66, active(me()) ? Ui.C_GOOD : Ui.C_SUB, false);
		if (n == 1 && game.unoCalled(me())) {
			g.text(font, "UNO!", lx + font.width(label) + 6, py + ph - 66, Ui.C_WARN, false);
		}
	}

	private void drawControls(GuiGraphicsExtractor g) {
		UnoGame game = game();
		int by = py + ph - 70;
		boolean unoOn = !game.isOver() && game.unoButtonActive(me());
		int uw = 44, ux = px + pw - uw - 10;
		boolean uh = mouseX >= ux && mouseX < ux + uw && mouseY >= by && mouseY < by + 16;
		int pulse = unoOn && (System.currentTimeMillis() / 400) % 2 == 0 ? 0xFFFF3B30 : 0xFFB3261E;
		Ui.rrb(g, ux, by, uw, 16, 4, unoOn ? pulse : 0xFF3A2226, unoOn ? 0xFFFFD24A : 0xFF4A2A2E);
		g.text(font, "UNO!", ux + (uw - font.width("UNO!")) / 2, by + 4, unoOn ? 0xFFFFFFFF : 0xFF8A6A6E, false);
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

	/** idx >= 0: wild card chosen locally, send play with the colour. idx < 0: host finishing CHOOSE_COLOR. */
	private void drawColorPicker(GuiGraphicsExtractor g, int idx) {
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
			g.text(font, c.label, bx + (bw - font.width(c.label)) / 2, by + bh + 3, hov ? Ui.C_TEXT : Ui.C_SUB, false);
			final Color cc = c;
			hits.add(new Hit(bx, by - 2, bw, bh + 12, () -> {
				if (idx >= 0) {
					UnoOnline.play(idx, cc);
					pendingWild = -1;
				} else if (game() != null) {
					game().chooseColor(cc);
				}
				click();
			}));
			bx += bw + gap;
		}
	}

	private void drawGameOver(GuiGraphicsExtractor g) {
		UnoGame game = game();
		int mw = 240, mh = 96;
		int[] o = new int[2];
		modal(g, mw, mh, o);
		String t;
		int col;
		if (UnoOnline.hostGone && !game.isOver()) {
			t = "The host left the match.";
			col = Ui.C_WARN;
		} else {
			int w = game.winner();
			boolean won = w == me();
			t = won ? "You win!" : (w >= 0 && w < 4 && UnoOnline.seatName[w] != null ? UnoOnline.seatName[w] : "Someone") + " wins!";
			col = won ? Ui.C_GOOD : Ui.C_BAD;
		}
		g.text(font, t, o[0] + (mw - font.width(t)) / 2, o[1] + 12, col, false);
		StringBuilder sb = new StringBuilder();
		for (int p = 0; p < 4; p++) {
			if (!UnoOnline.seated(p)) continue;
			if (sb.length() > 0) sb.append("  ");
			sb.append(p == me() ? "You" : UnoOnline.seatName[p]).append(": ").append(game.handSize(p));
		}
		String s3 = trim(sb.toString(), mw - 16);
		g.text(font, s3, o[0] + (mw - font.width(s3)) / 2, o[1] + 34, Ui.C_SUB, false);
		int bw = (mw - 30) / 2;
		button(g, o[0] + 10, o[1] + mh - 28, bw, 18, "Back to Lobby", () -> { leaveTable(); }, 1);
		button(g, o[0] + 20 + bw, o[1] + mh - 28, bw, 18, "Close", this::onClose, 0);
	}

	private String trim(String s, int w) {
		return font.width(s) <= w ? s : font.plainSubstrByWidth(s, w - 6) + "..";
	}
}
