package dev.glchd.mobguesswho.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.glchd.mobguesswho.client.ui.Ui;
import dev.glchd.mobguesswho.core.GuessAi;
import dev.glchd.mobguesswho.core.GuessGame;
import dev.glchd.mobguesswho.core.GwConfig;
import dev.glchd.mobguesswho.core.Mobs;
import dev.glchd.mobguesswho.core.Mobs.Mob;
import dev.glchd.mobguesswho.core.Mobs.Trait;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/** Mob Guess Who: 6x4 grid of real 3D mob cards, trait questions, vs AI and the Online tab (queue + challenges). */
public final class GuessWhoScreen extends Screen {
	private static final class Hit {
		final int x, y, w, h;
		final Runnable action;

		Hit(int x, int y, int w, int h, Runnable action) {
			this.x = x;
			this.y = y;
			this.w = w;
			this.h = h;
			this.action = action;
		}

		boolean contains(double mx, double my) {
			return mx >= x && mx < x + w && my >= y && my < y + h;
		}
	}

	private enum Tab { AI, ONLINE }

	private final @Nullable Screen parent;
	private final List<Hit> hits = new ArrayList<>();
	private int px, py, pw, ph;
	private int mouseX, mouseY;
	private Tab tab = Tab.AI;
	private boolean guessMode;
	private @Nullable Mob guessPick;
	private @Nullable Mob hoverCard;
	private int logScroll;
	private int playerScroll;
	private String status = "";

	public GuessWhoScreen(@Nullable Screen parent) {
		super(Component.literal("Mob Guess Who"));
		this.parent = parent;
		if (MobGuessWhoClient.openOnlineTab || MobGuessWhoClient.onlineGame() != null || Online.searching) {
			tab = Tab.ONLINE;
		}
		MobGuessWhoClient.openOnlineTab = false;
	}

	private GwConfig cfg() {
		return MobGuessWhoClient.config();
	}

	/** The match shown: online match on the Online tab (if any), otherwise the AI match. */
	private @Nullable GuessGame game() {
		if (tab == Tab.ONLINE) {
			return MobGuessWhoClient.onlineGame();
		}
		return MobGuessWhoClient.aiGame();
	}

	private void sound(String id, float pitch, float vol) {
		if (!cfg().sounds) {
			return;
		}
		try {
			Ver.ui(Ver.sfx(id), pitch, vol);
		} catch (Exception ignored) {
		}
	}

	private void click() {
		sound("ui.button.click", 1.1f, 0.35f);
	}

	// ------------------------------------------------------------------ actions
	private void cardClicked(GuessGame g, Mob m) {
		if (g.phase == GuessGame.Phase.PICK) {
			if (!g.myConfirmed) {
				g.pickSecret(m);
				click();
			}
			return;
		}
		if (g.phase == GuessGame.Phase.PLAY) {
			if (guessMode) {
				guessPick = m;
				click();
				return;
			}
			if (cfg().manualFlip) {
				g.toggleManual(m);
				click();
			}
		}
	}

	private void ask(GuessGame g, Trait t) {
		if (!g.canAsk()) {
			return;
		}
		int before = g.log.size();
		MobGuessWhoClient.ask(g, t);
		if (g.log.size() > before) {
			GuessGame.Entry e = g.log.get(g.log.size() - 1);
			sound(e.answer == 1 ? "block.note_block.pling" : "block.note_block.hat", e.answer == 1 ? 1.6f : 0.8f, 0.5f);
		}
	}

	private void confirmGuess(GuessGame g) {
		if (guessPick == null || !g.canAsk()) {
			return;
		}
		Mob m = guessPick;
		guessMode = false;
		guessPick = null;
		MobGuessWhoClient.guess(g, m);
		if (g.over) {
			sound(g.won ? "ui.toast.challenge_complete" : "block.note_block.bass", g.won ? 1f : 0.6f, 0.7f);
		}
	}

	private void tickAi(GuessGame g) {
		if (g.mode == GuessGame.Mode.AI && g.aiAt > 0 && System.currentTimeMillis() >= g.aiAt) {
			g.aiTurn();
			MobGuessWhoClient.recordIfFinished(g);
			if (g.over) {
				sound(g.won ? "ui.toast.challenge_complete" : "block.note_block.bass", g.won ? 1f : 0.6f, 0.7f);
			}
		}
	}

	// ------------------------------------------------------------------ input
	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public void onClose() {
		MobGuessWhoClient.recordIfFinished(MobGuessWhoClient.aiGame());
		MobGuessWhoClient.recordIfFinished(MobGuessWhoClient.onlineGame());
		MobGuessWhoClient.saveConfig();
		Minecraft.getInstance().gui.setScreen(parent);
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (event.key() == InputConstants.KEY_ESCAPE) {
			if (guessMode) {
				guessMode = false;
				guessPick = null;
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
	public boolean mouseScrolled(double x, double y, double sx, double sy) {
		if (x > px + pw - 170) {
			if (tab == Tab.ONLINE && game() == null) {
				playerScroll = Math.max(0, playerScroll - (int) Math.signum(sy));
			} else {
				logScroll = Math.max(0, logScroll - (int) Math.signum(sy));
			}
			return true;
		}
		return super.mouseScrolled(x, y, sx, sy);
	}

	// ------------------------------------------------------------------ drawing
	@Override
	public void extractBackground(GuiGraphicsExtractor g) { int mx = g.mouseX(); int my = g.mouseY(); float a = g.partialTicks();
		mouseX = mx;
		mouseY = my;
		hits.clear();
		hoverCard = null;
		GuessGame og = MobGuessWhoClient.onlineGame();
		if (og != null && tab != Tab.ONLINE && !og.over) {
			tab = Tab.ONLINE;
		}
		g.fill(0, 0, width, height, 0x99080810);
		pw = Math.min(616, width - 8);
		ph = Math.min(346, height - 8);
		px = (width - pw) / 2;
		py = (height - ph) / 2;
		Ui.rrb(g, px, py, pw, ph, 7, 0xFF101016, 0xFF2E2E3E);
		drawHeader(g);
		GuessGame game = game();
		if (game == null) {
			drawLobby(g);
		} else {
			tickAi(game);
			MobGuessWhoClient.recordIfFinished(game);
			drawMatch(g, game);
		}
		drawInvites(g);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g) {
		super.extractRenderState(g);
	}

	private int button(GuiGraphicsExtractor g, int x, int y, int w, int h, String label, @Nullable Runnable action, int style) {
		boolean enabled = action != null;
		boolean hov = enabled && mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + h;
		int fill = style == 2 ? Ui.C_ACCENT : style == 1 ? 0xFF2F6B3A : style == 3 ? 0xFF6B2F2F : 0xFF22222E;
		if (hov) {
			fill = Ui.mix(fill, 0xFFFFFFFF, 0.15f);
		}
		if (!enabled) {
			fill = 0xFF1A1A22;
		}
		Ui.rrb(g, x, y, w, h, 4, fill, style > 0 ? Ui.mix(fill, 0xFFFFFFFF, 0.25f) : 0xFF34344A);
		String l = clipText(label, w - 4);
		g.text(font, l, x + (w - font.width(l)) / 2, y + (h - 8) / 2, enabled ? Ui.C_TEXT : 0xFF5A5A6C, false);
		if (enabled) {
			hits.add(new Hit(x, y, w, h, action));
		}
		return x + w;
	}

	private String clipText(String s, int maxW) {
		if (font.width(s) <= maxW) {
			return s;
		}
		String t = s;
		while (t.length() > 1 && font.width(t + "..") > maxW) {
			t = t.substring(0, t.length() - 1);
		}
		return t + "..";
	}

	private void drawHeader(GuiGraphicsExtractor g) {
		g.text(font, "Mob Guess Who", px + 10, py + 8, Ui.C_TEXT, false);
		int tx = px + 18 + font.width("Mob Guess Who");
		button(g, tx, py + 5, 52, 14, "vs AI", () -> {
			tab = Tab.AI;
			guessMode = false;
			click();
		}, tab == Tab.AI ? 2 : 0);
		GuessGame og = MobGuessWhoClient.onlineGame();
		String onlineLabel = "Online" + (!Online.incoming.isEmpty() ? " (" + Online.incoming.size() + ")" : og != null && !og.over ? " *" : Online.searching ? " ..." : "");
		button(g, tx + 56, py + 5, 64, 14, onlineLabel, () -> {
			tab = Tab.ONLINE;
			guessMode = false;
			click();
		}, tab == Tab.ONLINE ? 2 : 0);

		int rx = px + pw - 8;
		rx -= 14;
		button(g, rx, py + 5, 14, 14, "X", this::onClose, 0);
		int bw = font.width("Settings") + 10;
		rx -= bw + 4;
		button(g, rx, py + 5, bw, 14, "Settings", () -> {
			MobGuessWhoClient.saveConfig();
			Minecraft.getInstance().gui.setScreen(new SettingsScreen(this));
		}, 0);
		if (tab == Tab.AI) {
			bw = font.width("New Game") + 10;
			rx -= bw + 4;
			button(g, rx, py + 5, bw, 14, "New Game", () -> {
				MobGuessWhoClient.newAiGame(cfg().difficultyEnum());
				guessMode = false;
				guessPick = null;
				logScroll = 0;
				click();
			}, 0);
			GuessAi.Difficulty d = cfg().difficultyEnum();
			bw = font.width("AI: " + d.label) + 10;
			rx -= bw + 4;
			button(g, rx, py + 5, bw, 14, "AI: " + d.label, () -> {
				GuessAi.Difficulty n = cfg().difficultyEnum().next();
				MobGuessWhoClient.newAiGame(n);
				MobGuessWhoClient.saveConfig();
				guessMode = false;
				click();
			}, 0);
		}
	}

	// ------------------------------------------------------------------ match
	private void drawMatch(GuiGraphicsExtractor g, GuessGame game) {
		int sideW = 198;
		int gx = px + 8;
		int gy = py + 26;
		int gw = pw - sideW - 20;
		int gh = ph - 26 - 8;
		String head;
		int hc = Ui.C_SUB;
		if (game.phase == GuessGame.Phase.PICK) {
			head = game.mySecret == null ? "Pick your secret mob, then confirm" : game.myConfirmed ? "Waiting for " + game.opponent + " to lock in..." : "Your secret: " + game.mySecret.label + " - confirm it";
		} else if (game.phase == GuessGame.Phase.OVER) {
			head = (game.won ? "You win! " : "You lose. ") + game.reason;
			hc = game.won ? Ui.C_GOOD : Ui.C_BAD;
		} else if (game.waitingReply) {
			head = "Waiting for " + game.opponent + "'s answer...";
		} else if (game.mode == GuessGame.Mode.AI && game.aiAt > 0) {
			head = "AI is thinking...";
		} else if (game.myTurn) {
			head = guessMode ? "Click the mob you think is " + (game.mode == GuessGame.Mode.AI ? "the AI's" : game.opponent + "'s") + " secret" : "Your turn: ask a question or make a guess";
		} else {
			head = "Waiting for " + game.opponent + "...";
		}
		if (game.dishonest) {
			head += " (opponent's reveal did not match its commitment!)";
		}
		g.text(font, clipText(head, gw), gx, gy, hc, false);

		int top = gy + 12;
		int bottom = gy + gh - (game.phase == GuessGame.Phase.PICK ? 18 : 0);
		int cw = gw / 6;
		int ch = (bottom - top) / 4;
		boolean manual = cfg().manualFlip && game.phase != GuessGame.Phase.PICK;
		Mob[] mobs = Mob.values();
		for (int i = 0; i < mobs.length; i++) {
			Mob m = mobs[i];
			int cx = gx + (i % 6) * cw;
			int cy = top + (i / 6) * ch;
			drawCard(g, game, m, cx, cy, cw - 2, ch - 2, manual, i);
		}
		if (game.phase == GuessGame.Phase.PICK) {
			int by = gy + gh - 16;
			if (!game.myConfirmed) {
				button(g, gx, by, 70, 15, "Random", () -> {
					game.randomSecret();
					click();
				}, 0);
				button(g, gx + 74, by, 110, 15, "Confirm Secret", game.mySecret == null ? null : () -> {
					MobGuessWhoClient.confirmSecret(game);
					click();
				}, 1);
			} else {
				g.text(font, "Secret locked in: " + game.mySecret.label, gx, by + 4, Ui.C_GOOD, false);
			}
		}
		drawSide(g, game, px + pw - sideW - 8, py + 26, sideW, ph - 34);
	}

	private void drawCard(GuiGraphicsExtractor g, GuessGame game, Mob m, int x, int y, int w, int h, boolean manual, int index) {
		boolean hov = mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + h;
		if (hov) {
			hoverCard = m;
		}
		boolean flipped = game.phase != GuessGame.Phase.PICK && game.flipped(m, manual);
		boolean secret = game.mySecret == m && (game.phase == GuessGame.Phase.PICK || hov && false);
		boolean reveal = game.phase == GuessGame.Phase.OVER && game.revealedTheirSecret == m;
		int border = reveal ? Ui.C_WARN : guessMode && guessPick == m ? Ui.C_BAD : secret && !game.myConfirmed ? Ui.C_ACCENT : game.mySecret == m && game.phase != GuessGame.Phase.PICK ? 0xFF3C6E4A : Ui.C_CARD_BORDER;
		Ui.rrb(g, x, y, w, h, 3, flipped ? 0xFF12121A : Ui.C_CARD, border);
		int nameH = 9;
		if (flipped) {
			// face-down card
			Ui.rr(g, x + 3, y + 3, w - 6, h - 6, 2, 0xFF1C1C28);
			String q = "?";
			g.text(font, q, x + (w - font.width(q)) / 2, y + (h - nameH - 8) / 2, 0xFF3A3A50, false);
			g.text(font, clipText(m.label, w - 4), x + (w - font.width(clipText(m.label, w - 4))) / 2, y + h - nameH, 0xFF4A4A60, false);
		} else {
			int size = Math.max(8, Math.min(w, h - nameH) * 3 / 5);
			boolean drawn = MobModels.draw(g, m, x + 1, y + 1, x + w - 1, y + h - nameH, size, cfg().animateMobs, index);
			if (!drawn) {
				int s = Math.min(w - 10, h - nameH - 6);
				Ui.rrb(g, x + (w - s) / 2, y + 3, s, s, 3, MobModels.fallbackColor(m), 0xFF000000);
				String ini = m.label.substring(0, Math.min(2, m.label.length()));
				g.text(font, ini, x + (w - font.width(ini)) / 2, y + 3 + (s - 8) / 2, 0xFF101016, false);
			}
			String n = clipText(m.label, w - 4);
			g.text(font, n, x + (w - font.width(n)) / 2, y + h - nameH, Ui.C_TEXT, false);
		}
		if (reveal) {
			g.text(font, "!", x + w - 7, y + 2, Ui.C_WARN, false);
		}
		if (game.mySecret == m && game.myConfirmed && game.phase != GuessGame.Phase.PICK) {
			g.fill(x + 2, y + 2, x + 6, y + 6, Ui.C_GOOD);
		}
		if (hov) {
			g.fill(x + 1, y + 1, x + w - 1, y + h - 1, Ui.C_HOVER);
		}
		boolean clickable = game.phase == GuessGame.Phase.PICK && !game.myConfirmed
			|| game.phase == GuessGame.Phase.PLAY && (guessMode && g_canAsk(game) || manual && !guessMode);
		if (clickable) {
			hits.add(new Hit(x, y, w, h, () -> cardClicked(game, m)));
		}
	}

	private boolean g_canAsk(GuessGame game) {
		return game.canAsk();
	}

	private void drawSide(GuiGraphicsExtractor g, GuessGame game, int x, int y, int w, int h) {
		Ui.rrb(g, x, y, w, h, 4, 0xFF14141C, Ui.C_CARD_BORDER);
		int cy = y + 5;
		// your secret
		String sec = game.mySecret == null ? "Your secret: (none)" : "Your secret: " + game.mySecret.label;
		g.text(font, sec, x + 6, cy, Ui.C_ACCENT, false);
		cy += 10;
		String opp = game.mode == GuessGame.Mode.AI ? "AI (" + game.difficulty.label + ")" : game.opponent;
		g.text(font, "Opponent: " + clipText(opp, w - 60), x + 6, cy, Ui.C_SUB, false);
		cy += 10;
		g.text(font, "Your candidates: " + game.myRemaining(), x + 6, cy, Ui.C_TEXT, false);
		String tr = opp.startsWith("AI") ? "AI" : "Them";
		String t2 = tr + ": " + game.theirRemaining();
		g.text(font, t2, x + w - 6 - font.width(t2), cy, Ui.C_TEXT, false);
		cy += 11;

		int actionsH = 30;
		int logH = 66;
		int qBottom = y + h - actionsH - logH - 3;
		if (game.phase == GuessGame.Phase.PLAY || game.phase == GuessGame.Phase.OVER) {
			// trait question buttons, grouped by category
			String cat = "";
			int bx = x + 5;
			int bw = (w - 14) / 2;
			for (Trait t : Trait.values()) {
				if (!t.category.equals(cat)) {
					cat = t.category;
					if (bx != x + 5) {
						cy += 11;
						bx = x + 5;
					}
					if (cy + 19 > qBottom) {
						break;
					}
					g.text(font, cat, x + 6, cy, Ui.C_SUB, false);
					cy += 9;
				}
				boolean asked = game.myAsked.contains(t);
				boolean can = game.canAsk() && !guessMode && !asked && cy + 10 <= qBottom;
				if (cy + 10 > qBottom) {
					continue;
				}
				int col = bx;
				String label = (asked ? "- " : "") + t.label;
				button(g, col, cy, bw, 10, label, can ? () -> ask(game, t) : null, 0);
				if (bx == x + 5) {
					bx = x + 5 + bw + 4;
				} else {
					bx = x + 5;
					cy += 11;
				}
			}
		} else {
			for (String line : wrap("Click a mob card to choose your secret mob. Your opponent never sees it: online, only a secret fingerprint is sent, and answers are given automatically from your mob.", w - 12)) {
				g.text(font, line, x + 6, cy, Ui.C_SUB, false);
				cy += 10;
			}
		}

		// actions
		int ay = y + h - actionsH - logH;
		if (game.phase == GuessGame.Phase.OVER) {
			if (game.mode == GuessGame.Mode.AI) {
				button(g, x + 5, ay, w - 10, 14, "Play Again", () -> {
					MobGuessWhoClient.newAiGame(cfg().difficultyEnum());
					guessMode = false;
					click();
				}, 1);
			} else {
				int hw = (w - 14) / 2;
				button(g, x + 5, ay, hw, 14, game.rematchAskedByMe ? "Rematch sent" : game.rematchAskedByThem ? "Accept Rematch" : "Rematch", game.rematchAskedByMe ? null : () -> {
					MobGuessWhoClient.requestRematch();
					click();
				}, 1);
				button(g, x + 9 + hw, ay, hw, 14, "Leave", () -> {
					MobGuessWhoClient.leaveOnline();
					click();
				}, 3);
			}
			ay += 16;
			if (game.revealedTheirSecret != null) {
				g.text(font, clipText(opp.replaceAll(" \\(.*", "") + "'s mob: " + game.revealedTheirSecret.label, w - 12), x + 6, ay + 2, Ui.C_WARN, false);
			}
		} else if (game.phase == GuessGame.Phase.PLAY) {
			if (!guessMode) {
				button(g, x + 5, ay, w - 10, 14, "Make Final Guess", game.canAsk() ? () -> {
					guessMode = true;
					guessPick = null;
					click();
				} : null, 2);
				ay += 16;
				String tip = cfg().manualFlip ? "Manual flip: click cards to flip" : "Auto-flipping eliminated cards";
				g.text(font, clipText(tip, w - 12), x + 6, ay + 2, Ui.C_SUB, false);
			} else {
				int hw = (w - 14) / 2;
				button(g, x + 5, ay, hw, 14, guessPick == null ? "Pick a card" : "Guess!", guessPick == null ? null : () -> confirmGuess(game), 1);
				button(g, x + 9 + hw, ay, hw, 14, "Cancel", () -> {
					guessMode = false;
					guessPick = null;
					click();
				}, 0);
				ay += 16;
				if (guessPick != null) {
					g.text(font, "Guess: " + guessPick.label, x + 6, ay + 2, Ui.C_WARN, false);
				}
			}
		}

		// Q&A log (wrapped cleanly so questions never truncate awkwardly)
		int ly = y + h - logH;
		g.fill(x + 4, ly, x + w - 4, ly + 1, Ui.C_CARD_BORDER);
		record LogLine(String text, String ans, int ansCol, int textCol) {}
		List<LogLine> lines = new ArrayList<>();
		int textW = w - 24;
		for (GuessGame.Entry e : game.log) {
			String compact = e.text.replaceFirst("^You asked: ", "You: ").replaceFirst("^AI asked: ", "AI: ");
			String ans = e.answer == 1 ? " Yes" : e.answer == 0 ? " No" : "";
			int ac = e.answer == 1 ? Ui.C_GOOD : Ui.C_BAD;
			int tc = e.mine ? Ui.C_TEXT : 0xFFB8B8D0;
			List<String> wrapped = wrap(compact, textW);
			for (int k = 0; k < wrapped.size(); k++) {
				String ln = wrapped.get(k);
				boolean last = k == wrapped.size() - 1;
				if (last && !ans.isEmpty() && font.width(ln) + font.width(ans) > textW) {
					lines.add(new LogLine(ln, "", 0, tc));
					lines.add(new LogLine("  ", ans.trim(), ac, tc));
				} else {
					lines.add(new LogLine(ln, last ? ans : "", ac, tc));
				}
			}
		}
		int rows = (logH - 6) / 10;
		int maxScroll = Math.max(0, lines.size() - rows);
		logScroll = Math.min(logScroll, maxScroll);
		int end = lines.size() - logScroll;
		int start = Math.max(0, end - rows);
		int yy = ly + 4;
		for (int i = start; i < end; i++) {
			LogLine ln = lines.get(i);
			g.text(font, ln.text, x + 6, yy, ln.textCol, false);
			if (!ln.ans.isEmpty()) {
				g.text(font, ln.ans, x + 6 + font.width(ln.text), yy, ln.ansCol, false);
			}
			yy += 10;
		}
		if (maxScroll > 0) {
			g.text(font, "^v", x + w - 15, ly + 4, Ui.C_SUB, false);
		}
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
		if (line.length() > 0) {
			out.add(line.toString());
		}
		return out;
	}

	// ------------------------------------------------------------------ online lobby
	private void drawLobby(GuiGraphicsExtractor g) {
		int x = px + 10;
		int y = py + 30;
		int leftW = pw - 190;
		boolean onServer = GwNet.online();
		g.text(font, "Online Multiplayer", x, y, Ui.C_TEXT, false);
		y += 14;
		if (!onServer) {
			for (String l : wrap("You are not on a multiplayer server. Join a server (for example DonutSMP) to use the matchmaking queue or challenge friends who have Mob Guess Who. Playing vs the AI works anywhere.", leftW - 10)) {
				g.text(font, l, x, y, Ui.C_SUB, false);
				y += 10;
			}
			y += 6;
		}
		// queue card
		Ui.rrb(g, x, y, leftW - 10, 62, 4, 0xFF14141C, Ui.C_CARD_BORDER);
		g.text(font, "Matchmaking Queue", x + 8, y + 6, Ui.C_TEXT, false);
		if (Online.searching) {
			int s = Online.searchSeconds();
			String t = "Searching Queue... " + (s / 60) + ":" + String.format("%02d", s % 60);
			g.text(font, t + ((s / 2) % 4 == 0 ? "" : " ".repeat((s / 2) % 4)).replace(" ", "."), x + 8, y + 20, Ui.C_WARN, false);
			List<String> q = Online.queuedNames();
			g.text(font, clipText(q.isEmpty() ? "Waiting for another player with the mod to join" : "In queue: " + String.join(", ", q), leftW - 100), x + 8, y + 34, Ui.C_SUB, false);
			button(g, x + leftW - 10 - 66, y + 40, 58, 15, "Cancel", () -> {
				Online.leaveQueue();
				click();
			}, 3);
		} else {
			g.text(font, clipText("Get paired automatically with the next player in the queue.", leftW - 26), x + 8, y + 20, Ui.C_SUB, false);
			button(g, x + 8, y + 38, 90, 16, "Join Queue", onServer ? () -> {
				Online.joinQueue();
				click();
			} : null, 1);
		}
		if (Online.joining != null) {
			g.text(font, "Joining match with " + Online.joining.player + "...", x + 106, y + 42, Ui.C_WARN, false);
		}
		y += 70;
		for (String l : wrap("How online play works: both players secretly pick a mob, then take turns asking yes/no trait questions. Answers come straight from each player's secret mob, and the secret is only revealed at the end. Works on any server - no plugins needed.", leftW - 10)) {
			g.text(font, l, x, y, Ui.C_SUB, false);
			y += 10;
		}
		if (!status.isEmpty()) {
			g.text(font, clipText(status, leftW - 10), x, py + ph - 16, Ui.C_WARN, false);
		}

		// players list
		int sx = px + pw - 180;
		int sy = py + 30;
		int sw = 170;
		int sh = ph - 40;
		Ui.rrb(g, sx, sy, sw, sh, 4, 0xFF14141C, Ui.C_CARD_BORDER);
		g.text(font, "Challenge Player", sx + 6, sy + 5, Ui.C_TEXT, false);
		List<String> names = onServer ? GwNet.onlineNames() : List.of();
		names = new ArrayList<>(names);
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
			g.text(font, clipText(n, sw - 80), sx + 8, yy + 3, known ? Ui.C_GOOD : Ui.C_TEXT, false);
			if (out != null) {
				button(g, sx + sw - 50, yy + 1, 44, 12, "Cancel", () -> {
					Online.cancel(out);
					click();
				}, 3);
			} else {
				button(g, sx + sw - 50, yy + 1, 44, 12, "Challenge", () -> {
					if (Online.challenge(n, false)) {
						status = "Challenge sent to " + n + (known ? "" : " (checking if they have the mod)");
					}
					click();
				}, 0);
			}
			if (!known) {
				hits.add(new Hit(sx + 4, yy, sw - 56, 14, () -> Online.ping(n)));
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
		g.text(font, clipText(t, w - 120), x + 6, y + 6, Ui.C_TEXT, false);
		button(g, x + w - 108, y + 3, 50, 14, "Accept", () -> {
			Online.accept(inv);
			click();
		}, 1);
		button(g, x + w - 54, y + 3, 50, 14, "Decline", () -> {
			Online.decline(inv);
			click();
		}, 3);
	}
}
