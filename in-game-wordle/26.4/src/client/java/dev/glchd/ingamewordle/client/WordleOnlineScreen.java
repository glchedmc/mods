package dev.glchd.ingamewordle.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.glchd.ingamewordle.client.ui.Ui;
import dev.glchd.ingamewordle.core.TileState;
import dev.glchd.ingamewordle.core.WordleConfig;
import dev.glchd.ingamewordle.core.WordleGame;
import dev.glchd.ingamewordle.core.WordleRace;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import org.jspecify.annotations.Nullable;

/** Online Race lobby (queue, challenges, player list) and the race board with the opponent's colour-only grid. */
public final class WordleOnlineScreen extends Screen {
	private static final String[] KB_ROWS = {"QWERTYUIOP", "ASDFGHJKL", ">ZXCVBNM<"};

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
	private int seenRevision = -1;
	private boolean announcedResult;

	public WordleOnlineScreen(@Nullable Screen parent) {
		super(Component.literal("In-Game Wordle Online"));
		this.parent = parent;
	}

	public void refresh() {
	}

	private WordleConfig cfg() {
		return InGameWordleClient.config();
	}

	private void click() {
		if (!cfg().soundEffects) return;
		try { Ver.ui(SoundEvents.UI_BUTTON_CLICK.value(), 1.1f, 0.35f); } catch (Exception ignored) { }
	}

	private void showToast(String s) {
		toast = s;
		toastUntil = System.currentTimeMillis() + 2200;
	}

	private boolean racing() {
		return WordleOnline.race != null;
	}

	@Override
	public boolean isPauseScreen() { return false; }

	@Override
	public void onClose() {
		Minecraft.getInstance().gui.setScreen(parent != null ? parent : new WordleScreen(null, null));
	}

	// ------------------------------------------------------------------ race input
	private void letter(char c) {
		WordleRace r = WordleOnline.race;
		if (r != null && r.mine.typeLetter(c)) click();
	}

	private void backspace() {
		WordleRace r = WordleOnline.race;
		if (r != null && r.mine.backspace()) click();
	}

	private void submit() {
		WordleRace r = WordleOnline.race;
		if (r == null) return;
		WordleGame.SubmitResult res = r.mine.submit(InGameWordleClient.wordLists(), cfg().hardMode);
		switch (res.status()) {
			case TOO_SHORT, NOT_IN_LIST, HARD_MODE_VIOLATION -> {
				showToast(res.message());
				try { Ver.ui(SoundEvents.NOTE_BLOCK_BASS.value(), 0.7f, 0.45f); } catch (Exception ignored) { }
			}
			case ACCEPTED, WON, LOST -> WordleOnline.afterGuess();
			default -> { }
		}
	}

	@Override
	public boolean charTyped(CharacterEvent event) {
		int cp = event.codepoint();
		if (racing() && ((cp >= 'a' && cp <= 'z') || (cp >= 'A' && cp <= 'Z'))) {
			letter((char) cp);
			return true;
		}
		return super.charTyped(event);
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		int k = event.key();
		if (k == InputConstants.KEY_ESCAPE) {
			onClose();
			return true;
		}
		if (racing() && k == InputConstants.KEY_BACKSPACE) {
			backspace();
			return true;
		}
		if (racing() && (k == InputConstants.KEY_RETURN || k == InputConstants.KEY_NUMPADENTER)) {
			submit();
			return true;
		}
		return super.keyPressed(event);
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (event.button() == 0) {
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

	// ------------------------------------------------------------------ drawing
	@Override
	public void extractBackground(GuiGraphicsExtractor g) { int mx = g.mouseX(); int my = g.mouseY(); float a = g.partialTicks();
		mouseX = mx;
		mouseY = my;
		hits.clear();
		g.fill(0, 0, width, height, 0x99080810);
		pw = Math.min(400, width - 12);
		ph = Math.min(340, height - 10);
		px = (width - pw) / 2;
		py = (height - ph) / 2;
		Ui.rrb(g, px, py, pw, ph, 7, Ui.C_PANEL, Ui.C_CARD_BORDER);
		drawHeader(g);
		if (racing()) {
			drawRace(g);
		} else {
			drawLobby(g);
		}
		if (!toast.isEmpty() && System.currentTimeMillis() < toastUntil) {
			int tw = font.width(toast) + 16;
			int tx = px + (pw - tw) / 2;
			Ui.rrb(g, tx, py + 26, tw, 16, 4, 0xEE101018, Ui.C_ACCENT);
			g.text(font, toast, tx + 8, py + 30, 0xFFFFFFFF, false);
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
		g.text(font, "In-Game Wordle", px + 10, py + 8, Ui.C_TEXT, false);
		g.text(font, "Online Race", px + 16 + font.width("In-Game Wordle"), py + 8, Ui.C_ACCENT, false);
		int rx = px + pw - 8;
		rx -= 16;
		button(g, rx, py + 5, 16, 15, "X", this::onClose, 0);
		int bw = font.width("Back to Solo") + 10;
		rx -= bw + 4;
		button(g, rx, py + 5, bw, 15, "Back to Solo", this::onClose, 0);
		if (racing()) {
			bw = font.width("Leave Race") + 10;
			rx -= bw + 4;
			button(g, rx, py + 5, bw, 15, "Leave Race", () -> { WordleOnline.leave(); announcedResult = false; }, 3);
		}
		g.fill(px + 8, py + 23, px + pw - 8, py + 24, 0xFF23232F);
	}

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

		g.text(font, "Online Wordle Race", px + 10, y, Ui.C_TEXT, false);
		y += 12;
		String intro = GameNet.online() ? "Race another player on this server: same secret word, live colour-only opponent grid." : "Join a multiplayer server to race other players. Solo modes work anywhere.";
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
			g.text(font, trim("Auto-match with a queued player.", leftW - 12), px + 16, y + 19, Ui.C_SUB, false);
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
			for (String ln : wrapLines("How it works: both players solve the same 5-letter word in real time. You see your opponent's tile colors without spoilers. Works on any server — no plugins needed.", leftW)) {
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

	private String trim(String s, int w) {
		return font.width(s) <= w ? s : font.plainSubstrByWidth(s, w - 6) + "..";
	}

	private int tileColor(char c) {
		WordleConfig cf = cfg();
		return switch (c) {
			case '2' -> Ui.withAlpha(cf.effectiveCorrectColor(), 255);
			case '1' -> Ui.withAlpha(cf.effectivePresentColor(), 255);
			default -> Ui.withAlpha(cf.effectiveAbsentColor(), 255);
		};
	}

	private void drawRace(GuiGraphicsExtractor g) {
		WordleRace r = WordleOnline.race;
		if (seenRevision != WordleOnline.revision) {
			seenRevision = WordleOnline.revision;
		}
		int top = py + 28;
		String head = "vs " + r.opponent + (r.opponentLeft ? " (left)" : r.opponentResult > 0 ? " (finished)" : "");
		g.text(font, head, px + 10, top, Ui.C_SUB, false);

		// Layout: my board left, opponent colour grid right, keyboard below
		int kbH = 3 * 18 + 2 * 3;
		int kbTop = py + ph - 8 - kbH;
		int availH = kbTop - (top + 14) - 6;
		int gap = 3;
		int tile = Math.max(12, Math.min(26, (availH - gap * 5) / 6));
		int gridW = tile * 5 + gap * 4;
		int gx = px + 14;
		int gy = top + 14;

		List<String> guesses = r.mine.guesses();
		List<TileState[]> states = r.mine.states();
		String cur = r.mine.currentInput();
		for (int row = 0; row < 6; row++) {
			for (int col = 0; col < 5; col++) {
				int tx = gx + col * (tile + gap), ty = gy + row * (tile + gap);
				char ch = 0;
				int fill = 0xFF161620, border = 0xFF2B2B3C;
				if (row < guesses.size()) {
					ch = guesses.get(row).charAt(col);
					char c = WordleRace.encodeRow(states.get(row)).charAt(col);
					fill = tileColor(c);
					border = Ui.mix(fill, 0xFFFFFFFF, 0.18f);
				} else if (row == guesses.size() && col < cur.length()) {
					ch = cur.charAt(col);
					fill = 0xFF1F1F2D;
					border = 0xFF6A6A84;
				}
				Ui.rrb(g, tx, ty, tile, tile, 3, fill, border);
				if (ch != 0) {
					String s = String.valueOf(ch);
					g.text(font, s, tx + (tile - font.width(s)) / 2, ty + (tile - 8) / 2, 0xFFF4F6FC, false);
				}
			}
		}

		// Opponent progress grid: colours only, never letters
		int mt = Math.max(6, Math.min(14, tile / 2));
		int mg = 2;
		int ox = px + pw - 14 - (mt * 5 + mg * 4);
		int oy = gy + 12;
		String ol = trim(r.opponent, px + pw - 14 - (gx + gridW + 8));
		g.text(font, ol, ox, gy, Ui.C_TEXT, false);
		for (int row = 0; row < 6; row++) {
			String colors = row < r.opponentRows.size() ? r.opponentRows.get(row) : null;
			for (int col = 0; col < 5; col++) {
				int tx = ox + col * (mt + mg), ty = oy + row * (mt + mg);
				int fill = colors != null ? tileColor(colors.charAt(col)) : 0xFF161620;
				Ui.rrb(g, tx, ty, mt, mt, 2, fill, colors != null ? Ui.mix(fill, 0xFFFFFFFF, 0.18f) : 0xFF2B2B3C);
			}
			}
		int sy = oy + 6 * (mt + mg) + 4;
		String os = r.opponentLeft ? "Left the race" : r.opponentResult == 0 ? "Playing..." : r.opponentResult <= 6 ? "Solved in " + r.opponentResult : "Failed";
		g.text(font, trim(os, px + pw - 10 - ox), ox, sy, Ui.C_SUB, false);

		// Middle status
		int midX = gx + gridW + 10;
		int midW = ox - 8 - midX;
		String st;
		int sc = Ui.C_SUB;
		if (r.bothDone() || (r.opponentLeft && r.myResult > 0)) {
			int w = r.winner();
			st = w == WordleRace.ME ? "You win!" : w == WordleRace.OPPONENT ? "You lose" : "Draw!";
			sc = w == WordleRace.ME ? Ui.C_GOOD : w == WordleRace.OPPONENT ? Ui.C_BAD : Ui.C_WARN;
		} else if (r.myResult > 0) {
			st = "Waiting for " + r.opponent;
		} else {
			st = "Guess " + (guesses.size() + (r.mine.isFinished() ? 0 : 1)) + "/6";
		}
		if (midW > 30) {
			g.text(font, trim(st, midW), midX, gy + 30, sc, false);
			if (r.myResult > 0) {
				g.text(font, trim("Word: " + r.mine.target(), midW), midX, gy + 42, Ui.C_SUB, false);
			}
		}
		if ((r.bothDone()) && !announcedResult) {
			announcedResult = true;
		}

		drawKeyboard(g, kbTop, r);
	}

	private void drawKeyboard(GuiGraphicsExtractor g, int startY, WordleRace r) {
		var kb = r.mine.keyboardStates();
		int keyH = 18, gap = 3;
		int keyW = Math.min(30, (pw - 18 - gap * 9) / 10);
		int wideW = keyW + 14;
		boolean canType = !r.mine.isFinished();
		for (int ri = 0; ri < KB_ROWS.length; ri++) {
			String row = KB_ROWS[ri];
			int rowW = 0;
			for (int i = 0; i < row.length(); i++) {
				char ch = row.charAt(i);
				rowW += (ch == '>' || ch == '<') ? wideW : keyW;
				if (i > 0) rowW += gap;
			}
			int x = px + (pw - rowW) / 2;
			int y = startY + ri * (keyH + gap);
			for (int i = 0; i < row.length(); i++) {
				char ch = row.charAt(i);
				int w = (ch == '>' || ch == '<') ? wideW : keyW;
				String label = ch == '>' ? "ENTER" : ch == '<' ? "DEL" : String.valueOf(ch);
				TileState st = kb.get(ch);
				int base = st == TileState.CORRECT ? tileColor('2') : st == TileState.PRESENT ? tileColor('1') : st == TileState.ABSENT ? 0xFF272732 : 0xFF474859;
				boolean hov = canType && mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + keyH;
				Ui.rrb(g, x, y, w, keyH, 4, hov ? Ui.mix(base, 0xFFFFFFFF, 0.16f) : base, Ui.mix(base, 0xFFFFFFFF, 0.12f));
				g.text(font, label, x + (w - font.width(label)) / 2, y + 5, 0xFFF5F6FA, false);
				if (canType) {
					final char kc = ch;
					hits.add(new Hit(x, y, w, keyH, () -> {
						if (kc == '>') submit();
						else if (kc == '<') backspace();
						else letter(kc);
					}));
				}
				x += w + gap;
			}
		}
	}
}
