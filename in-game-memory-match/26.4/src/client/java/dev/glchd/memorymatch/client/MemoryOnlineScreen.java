package dev.glchd.memorymatch.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.glchd.memorymatch.client.ui.Ui;
import dev.glchd.memorymatch.core.MemoryConfig;
import dev.glchd.memorymatch.core.MemoryGame;
import dev.glchd.memorymatch.core.MemoryMatch;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/** Online 1v1 turn-based Memory Match: matchmaking lobby (Join Queue, Find Mod Users, challenges) and the shared-board match. */
public final class MemoryOnlineScreen extends Screen {
	private final @Nullable Screen parent;
	private final List<MemoryMatchScreen.Hit> hits = new ArrayList<>();
	private int px, py, pw, ph;
	private int mouseX, mouseY;
	private final BoardView view = new BoardView();
	private int playerScroll;
	private String status = "";
	private long lastEventAt;
	private boolean peekWas;

	public MemoryOnlineScreen(@Nullable Screen parent) {
		super(Component.literal("In-Game Memory Match Online"));
		this.parent = parent;
	}

	private MemoryConfig cfg() {
		return MemoryMatchClient.config();
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public void onClose() {
		MemoryMatchClient.saveConfig();
		Minecraft.getInstance().gui.setScreen(parent);
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (event.key() == InputConstants.KEY_ESCAPE) {
			onClose();
			return true;
		}
		return super.keyPressed(event);
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
			for (int i = hits.size() - 1; i >= 0; i--) {
				MemoryMatchScreen.Hit h = hits.get(i);
				if (h.contains(event.x(), event.y())) {
					h.action.run();
					return true;
				}
			}
		}
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean mouseScrolled(double x, double y, double sx, double sy) {
		if (MemoryOnline.match == null && x > px + pw - 190) {
			playerScroll = Math.max(0, playerScroll - (int) Math.signum(sy));
			return true;
		}
		return super.mouseScrolled(x, y, sx, sy);
	}

	private int button(GuiGraphicsExtractor g, int x, int y, int w, int h, String label, @Nullable Runnable action, int style) {
		return MemoryMatchScreen.drawButton(g, font, hits, mouseX, mouseY, x, y, w, h, label, action, style);
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor g) { int mx = g.mouseX(); int my = g.mouseY(); float a = g.partialTicks();
		mouseX = mx;
		mouseY = my;
		hits.clear();
		long now = System.currentTimeMillis();
		MemoryOnline.tick();
		g.fill(0, 0, width, height, 0x99080810);
		pw = Math.min(600, width - 8);
		ph = Math.min(340, height - 8);
		px = (width - pw) / 2;
		py = (height - ph) / 2;
		Ui.rrb(g, px, py, pw, ph, 7, 0xFF101016, 0xFF2E2E3E);
		drawHeader(g);
		MemoryMatch m = MemoryOnline.match;
		if (m == null) {
			drawLobby(g);
		} else {
			sounds(m);
			drawMatch(g, m, now);
		}
		drawInvites(g);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g) { int mx = g.mouseX(); int my = g.mouseY(); float a = g.partialTicks();
		super.extractRenderState(g);
	}

	private void sounds(MemoryMatch m) {
		if (MemoryOnline.eventAt != lastEventAt) {
			lastEventAt = MemoryOnline.eventAt;
			switch (MemoryOnline.event) {
				case 1, 2 -> MemoryMatchScreen.sound("item.book.page_turn", 1.3f, 0.6f);
				case 3 -> MemoryMatchScreen.sound("block.note_block.chime", 1.2f, 0.8f);
				case 4 -> MemoryMatchScreen.sound("block.note_block.bass", 0.7f, 0.6f);
				case 5 -> {
					int r = m.result();
					MemoryMatchScreen.sound(r > 0 ? "ui.toast.challenge_complete" : "block.note_block.bass", r > 0 ? 1f : 0.6f, 0.7f);
				}
				default -> {
				}
			}
		}
		boolean peek = m.board.peeking();
		if (peekWas && !peek) {
			MemoryMatchScreen.sound("item.book.page_turn", 0.8f, 0.4f);
		}
		peekWas = peek;
	}

	private void drawHeader(GuiGraphicsExtractor g) {
		g.text(font, "In-Game Memory Match", px + 10, py + 8, Ui.C_TEXT, false);
		int tx = px + 18 + font.width("In-Game Memory Match");
		button(g, tx, py + 5, 44, 14, "Solo", () -> {
			MemoryMatchScreen.click();
			Minecraft.getInstance().gui.setScreen(new MemoryMatchScreen(parent));
		}, 0);
		String onlineLabel = "Online" + (!Online.incoming.isEmpty() ? " (" + Online.incoming.size() + ")" : "");
		button(g, tx + 48, py + 5, 64, 14, onlineLabel, null, 2);
		int rx = px + pw - 8;
		rx -= 14;
		button(g, rx, py + 5, 14, 14, "X", this::onClose, 0);
		int bw = font.width("Settings") + 10;
		rx -= bw + 4;
		button(g, rx, py + 5, bw, 14, "Settings", () -> {
			MemoryMatchClient.saveConfig();
			Minecraft.getInstance().gui.setScreen(new SettingsScreen(this));
		}, 0);
	}

	// ------------------------------------------------------------------ match
	private void drawMatch(GuiGraphicsExtractor g, MemoryMatch m, long now) {
		int sideW = 150;
		int gx = px + 8, gy = py + 26;
		int gw = pw - sideW - 22, gh = ph - 26 - 8;
		view.bind(m.board);
		view.layout(m.board, gx, gy, gw, gh);
		boolean myTurn = m.myTurnNow(now);
		view.draw(g, font, m.board, mouseX, mouseY, cfg().flipAnimation, myTurn, now);
		if (myTurn && !m.over()) {
			for (int i = 0; i < m.board.deck.length; i++) {
				if (m.board.canFlip(i)) {
					int idx = i;
					hits.add(new MemoryMatchScreen.Hit(view.cardX(i), view.cardY(i), view.cardW, view.cardH, () -> MemoryOnline.flip(idx)));
				}
			}
		}
		// highlight the two cards of the current turn
		drawSide(g, m, px + pw - sideW - 8, py + 26, sideW, ph - 34, now);
		if (m.over()) {
			drawResult(g, m, gx, gy, gw, gh);
		}
	}

	private void drawSide(GuiGraphicsExtractor g, MemoryMatch m, int x, int y, int w, int h, long now) {
		Ui.rrb(g, x, y, w, h, 4, 0xFF14141C, Ui.C_CARD_BORDER);
		int cy = y + 6;
		// score cards
		int hw = (w - 16) / 2;
		scoreCard(g, x + 6, cy, hw, "You", m.myPairs, m.myTurn && !m.over(), 0xFF3FBF6A);
		scoreCard(g, x + 10 + hw, cy, hw, m.opponent, m.oppPairs, !m.myTurn && !m.over(), 0xFFE08A3C);
		cy += 44;
		String turn;
		int tc;
		if (m.over()) {
			turn = m.resultText();
			tc = m.result() > 0 ? Ui.C_GOOD : m.result() < 0 ? Ui.C_BAD : Ui.C_WARN;
		} else if (m.board.peeking()) {
			turn = m.lastActor > 0 ? "No match - watch..." : m.opponent + " missed...";
			tc = Ui.C_WARN;
		} else if (m.myTurn) {
			turn = m.board.first >= 0 ? "Your turn: flip one more" : "Your turn - flip 2 cards";
			tc = Ui.C_GOOD;
		} else {
			turn = m.opponent + "'s turn...";
			tc = Ui.C_SUB;
		}
		for (String l : wrap(turn, w - 12)) {
			g.text(font, l, x + 6, cy, tc, false);
			cy += 10;
		}
		cy += 4;
		g.fill(x + 5, cy, x + w - 5, cy + 1, Ui.C_CARD_BORDER);
		cy += 6;
		stat(g, x, w, cy, "Pairs left", String.valueOf(m.board.size.pairs() - m.board.pairsFound));
		cy += 12;
		stat(g, x, w, cy, "Board", m.board.size.dims() + " " + m.board.theme.label);
		cy += 12;
		stat(g, x, w, cy, "Moves", String.valueOf(m.board.moves));
		cy += 12;
		stat(g, x, w, cy, "Time", MemoryConfig.formatTime(m.board.elapsedMs(now)));
		cy += 16;
		g.fill(x + 5, cy, x + w - 5, cy + 1, Ui.C_CARD_BORDER);
		cy += 6;
		for (String l : wrap("Find a match and you go again! Most pairs when the board is cleared wins.", w - 12)) {
			g.text(font, l, x + 6, cy, Ui.C_SUB, false);
			cy += 10;
		}
		if (m.over()) {
			int bw = w - 12;
			button(g, x + 6, y + h - 38, bw, 15, m.rematchAskedByMe ? "Rematch sent" : m.rematchAskedByThem ? "Accept Rematch" : "Rematch", m.rematchAskedByMe ? null : () -> {
				MemoryOnline.requestRematch();
				MemoryMatchScreen.click();
			}, 1);
			button(g, x + 6, y + h - 20, bw, 15, "Back to Lobby", () -> {
				MemoryOnline.leave();
				MemoryMatchScreen.click();
			}, 0);
		} else {
			button(g, x + 6, y + h - 20, w - 12, 15, "Leave Match", () -> {
				MemoryOnline.leave();
				MemoryMatchScreen.click();
			}, 3);
		}
	}

	private void scoreCard(GuiGraphicsExtractor g, int x, int y, int w, String name, int pairs, boolean active, int accent) {
		Ui.rrb(g, x, y, w, 38, 3, active ? Ui.mix(0xFF1A1A24, accent, 0.18f) : 0xFF1A1A24, active ? accent : Ui.C_CARD_BORDER);
		String n = MemoryMatchScreen.clipText(font, name, w - 6);
		g.text(font, n, x + (w - font.width(n)) / 2, y + 5, active ? Ui.C_TEXT : Ui.C_SUB, false);
		String p = String.valueOf(pairs);
		g.pose().pushMatrix();
		g.pose().translate(x + w / 2f, y + 17);
		g.pose().scale(1.6f, 1.6f);
		g.text(font, p, -font.width(p) / 2, 0, accent, false);
		g.pose().popMatrix();
	}

	private void stat(GuiGraphicsExtractor g, int x, int w, int y, String label, String value, int col) {
		g.text(font, label, x + 6, y, Ui.C_SUB, false);
		String v = MemoryMatchScreen.clipText(font, value, w - 16 - font.width(label));
		g.text(font, v, x + w - 6 - font.width(v), y, col, false);
	}

	private void stat(GuiGraphicsExtractor g, int x, int w, int y, String label, String value) {
		stat(g, x, w, y, label, value, Ui.C_TEXT);
	}

	private void drawResult(GuiGraphicsExtractor g, MemoryMatch m, int gx, int gy, int gw, int gh) {
		int w = Math.min(230, gw - 10);
		int h = 84;
		int x = gx + (gw - w) / 2;
		int y = gy + (gh - h) / 2;
		int r = m.result();
		int accent = r > 0 ? 0xFF3FBF6A : r < 0 ? 0xFFB04040 : 0xFFC8A030;
		Ui.rrb(g, x, y, w, h, 5, 0xF0141418, accent);
		String t = m.resultText();
		g.text(font, t, x + (w - font.width(t)) / 2, y + 8, r > 0 ? Ui.C_GOOD : r < 0 ? Ui.C_BAD : Ui.C_WARN, false);
		String l1 = "You " + m.myPairs + "  -  " + m.oppPairs + " " + MemoryMatchScreen.clipText(font, m.opponent, 70);
		g.text(font, l1, x + (w - font.width(l1)) / 2, y + 24, Ui.C_TEXT, false);
		if (m.rematchAskedByThem && !m.rematchAskedByMe) {
			String l2 = m.opponent + " wants a rematch!";
			g.text(font, MemoryMatchScreen.clipText(font, l2, w - 8), x + (w - font.width(MemoryMatchScreen.clipText(font, l2, w - 8))) / 2, y + 36, Ui.C_WARN, false);
		}
		int bw = (w - 18) / 2;
		button(g, x + 6, y + h - 22, bw, 16, m.rematchAskedByMe ? "Rematch sent" : m.rematchAskedByThem ? "Accept Rematch" : "Rematch", m.rematchAskedByMe ? null : () -> {
			MemoryOnline.requestRematch();
			MemoryMatchScreen.click();
		}, 1);
		button(g, x + 12 + bw, y + h - 22, bw, 16, "Back to Lobby", () -> {
			MemoryOnline.leave();
			MemoryMatchScreen.click();
		}, 0);
	}

	// ------------------------------------------------------------------ lobby
	private void drawLobby(GuiGraphicsExtractor g) {
		int x = px + 10;
		int y = py + 30;
		int leftW = pw - 200;
		boolean onServer = GameNet.online();
		g.text(font, "Online 1v1 Memory Match", x, y, Ui.C_TEXT, false);
		y += 14;
		if (!onServer) {
			for (String l : wrap("You are not on a multiplayer server. Join a server (for example DonutSMP) to use the matchmaking queue or challenge friends who have In-Game Memory Match. Solo play works anywhere.", leftW - 10)) {
				g.text(font, l, x, y, Ui.C_SUB, false);
				y += 10;
			}
			y += 6;
		}
		Ui.rrb(g, x, y, leftW - 10, 62, 4, 0xFF14141C, Ui.C_CARD_BORDER);
		g.text(font, "Matchmaking Queue", x + 8, y + 6, Ui.C_TEXT, false);
		if (Online.searching) {
			int s = Online.searchSeconds();
			String t = "Searching Queue... " + (s / 60) + ":" + String.format("%02d", s % 60);
			g.text(font, t, x + 8, y + 20, Ui.C_WARN, false);
			List<String> q = Online.queuedNames();
			g.text(font, MemoryMatchScreen.clipText(font, q.isEmpty() ? "Waiting for another player with the mod to join" : "In queue: " + String.join(", ", q), leftW - 100), x + 8, y + 34, Ui.C_SUB, false);
			button(g, x + leftW - 10 - 66, y + 40, 58, 15, "Cancel", () -> {
				Online.leaveQueue();
				MemoryMatchScreen.click();
			}, 3);
		} else {
			g.text(font, MemoryMatchScreen.clipText(font, "Get paired automatically with the next player in the queue.", leftW - 26), x + 8, y + 20, Ui.C_SUB, false);
			button(g, x + 8, y + 38, 90, 16, "Join Queue", onServer ? () -> {
				Online.joinQueue();
				MemoryMatchScreen.click();
			} : null, 1);
		}
		if (Online.joining != null) {
			g.text(font, "Joining match with " + Online.joining.player + "...", x + 106, y + 42, Ui.C_WARN, false);
		} else if (!Online.outgoing.isEmpty()) {
			Online.Invite o = Online.outgoing.get(0);
			g.text(font, MemoryMatchScreen.clipText(font, "Challenge sent to " + o.player + "...", leftW - 120), x + 106, y + 42, Ui.C_WARN, false);
		}
		y += 70;
		g.text(font, "Online record: " + cfg().onlineWins + " W / " + cfg().onlineLosses + " L / " + cfg().onlineTies + " T", x, y, Ui.C_TEXT, false);
		y += 12;
		g.text(font, "Board: " + cfg().size().dims() + " " + cfg().size().label + ", " + cfg().theme().label + " (host picks, change in Settings)", x, y, Ui.C_SUB, false);
		y += 14;
		for (String l : wrap("How online play works: both players get the exact same shuffled board. Take turns flipping two cards - everyone sees every flip live. Find a match to score a pair and go again! Most pairs wins. Works on any server - no plugins needed.", leftW - 10)) {
			g.text(font, l, x, y, Ui.C_SUB, false);
			y += 10;
		}
		if (!status.isEmpty()) {
			g.text(font, MemoryMatchScreen.clipText(font, status, leftW - 10), x, py + ph - 16, Ui.C_WARN, false);
		}

		int sx = px + pw - 190;
		int sy = py + 30;
		int sw = 180;
		int sh = ph - 40;
		Ui.rrb(g, sx, sy, sw, sh, 4, 0xFF14141C, Ui.C_CARD_BORDER);
		g.text(font, "Challenge Player", sx + 6, sy + 5, Ui.C_TEXT, false);
		List<String> names = onServer ? new ArrayList<>(GameNet.onlineNames()) : new ArrayList<>();
		names.sort((a, b) -> {
			boolean ka = cfg().knows(a), kb = cfg().knows(b);
			if (ka != kb) {
				return ka ? -1 : 1;
			}
			return String.CASE_INSENSITIVE_ORDER.compare(a, b);
		});
		int rows = (sh - 22) / 16;
		playerScroll = Math.min(playerScroll, Math.max(0, names.size() - rows));
		int yy = sy + 18;
		if (names.isEmpty()) {
			g.text(font, onServer ? "No other players online" : "Not on a server", sx + 6, yy, Ui.C_SUB, false);
		}
		for (int i = playerScroll; i < names.size() && i < playerScroll + rows; i++) {
			String n = names.get(i);
			boolean known = cfg().knows(n);
			Online.Invite out = Online.outgoingTo(n);
			Ui.rr(g, sx + 4, yy, sw - 8, 14, 2, known ? 0xFF1C2A22 : 0xFF1A1A24);
			g.text(font, MemoryMatchScreen.clipText(font, n, sw - 80), sx + 8, yy + 3, known ? Ui.C_GOOD : Ui.C_TEXT, false);
			if (out != null) {
				button(g, sx + sw - 50, yy + 1, 44, 12, "Cancel", () -> {
					Online.cancel(out);
					MemoryMatchScreen.click();
				}, 3);
			} else {
				button(g, sx + sw - 50, yy + 1, 44, 12, "Challenge", () -> {
					if (Online.challenge(n, false)) {
						status = "Challenge sent to " + n + (known ? "" : " (checking if they have the mod)");
					}
					MemoryMatchScreen.click();
				}, 0);
			}
			if (!known) {
				hits.add(new MemoryMatchScreen.Hit(sx + 4, yy, sw - 56, 14, () -> {
					Online.ping(n);
					status = "Checking if " + n + " has In-Game Memory Match...";
				}));
			}
			yy += 16;
		}
		if (names.size() > rows) {
			g.text(font, "^v scroll", sx + sw - 46, sy + 5, Ui.C_SUB, false);
		}
	}

	private void drawInvites(GuiGraphicsExtractor g) {
		if (Online.incoming.isEmpty()) {
			return;
		}
		Online.Invite inv = Online.incoming.get(0);
		int w = 300;
		int x = px + (pw - w) / 2;
		int y = py + ph - 26;
		Ui.rrb(g, x, y, w, 20, 4, 0xFF1E2A3A, Ui.C_ACCENT);
		String t = inv.player + (inv.rematch ? " wants a rematch" : " challenges you!");
		g.text(font, MemoryMatchScreen.clipText(font, t, w - 120), x + 6, y + 6, Ui.C_TEXT, false);
		button(g, x + w - 108, y + 3, 50, 14, "Accept", () -> {
			Online.accept(inv);
			MemoryMatchScreen.click();
		}, 1);
		button(g, x + w - 54, y + 3, 50, 14, "Decline", () -> {
			Online.decline(inv);
			MemoryMatchScreen.click();
		}, 3);
	}

	private List<String> wrap(String text, int maxW) {
		List<String> out = new ArrayList<>();
		StringBuilder cur = new StringBuilder();
		for (String word : text.split(" ")) {
			String cand = cur.length() == 0 ? word : cur + " " + word;
			if (font.width(cand) > maxW && cur.length() > 0) {
				out.add(cur.toString());
				cur = new StringBuilder(word);
			} else {
				cur = new StringBuilder(cand);
			}
		}
		if (cur.length() > 0) {
			out.add(cur.toString());
		}
		return out;
	}

}
