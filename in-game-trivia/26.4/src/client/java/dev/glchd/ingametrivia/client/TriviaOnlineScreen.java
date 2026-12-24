package dev.glchd.ingametrivia.client;

import dev.glchd.ingametrivia.client.ui.Ui;
import dev.glchd.ingametrivia.core.TriviaGame;
import dev.glchd.ingametrivia.core.TriviaMatch;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.sounds.SoundEvents;
import org.jspecify.annotations.Nullable;

/** Online lobby (Join Queue, Find Mod Users, challenges) and the 1v1 Trivia Battle board with live opponent score. */
public final class TriviaOnlineScreen extends TriviaScreen {
	private int playerScroll;
	private int seenAnswered = -1;
	private boolean sentFinish;
	private boolean announced;

	public TriviaOnlineScreen(@Nullable Screen parent) {
		super(parent, null);
		this.game = null;
	}

	public void refresh() {
	}

	private boolean battling() {
		return TriviaOnline.match != null;
	}

	@Override
	public void onClose() {
		Minecraft.getInstance().gui.setScreen(parent != null ? parent : new TriviaScreen(null, null));
	}

	@Override
	void answer(int slot) {
		TriviaMatch m = TriviaOnline.match;
		if (m == null || m.mine.phase() != TriviaGame.Phase.ASKING) return;
		click(1.0f);
		if (m.mine.answer(slot, System.currentTimeMillis())) TriviaOnline.afterAnswer();
	}

	@Override
	void next() {
		TriviaMatch m = TriviaOnline.match;
		if (m != null && m.mine.phase() == TriviaGame.Phase.REVEAL) {
			m.mine.next(System.currentTimeMillis());
			click(1.3f);
		}
	}

	@Override
	void update() {
		TriviaMatch m = TriviaOnline.match;
		if (m == null) return;
		TriviaGame q = m.mine;
		TriviaGame.Phase before = q.phase();
		boolean changed = q.tick(System.currentTimeMillis());
		if (changed && before == TriviaGame.Phase.ASKING && q.phase() == TriviaGame.Phase.REVEAL) {
			TriviaOnline.afterAnswer(); // timed out
		}
		if (q.phase() != lastPhase) {
			if (q.phase() == TriviaGame.Phase.REVEAL) {
				onReveal(q);
				cfg().recordCategory(q.current().category(), q.lastCorrect());
			}
			lastPhase = q.phase();
		}
		if (q.isOver() && !sentFinish) {
			sentFinish = true;
			TriviaOnline.afterFinish();
		}
		if (m.bothDone() && !m.recorded) {
			m.recorded = true;
			int r = m.result();
			cfg().recordOnline(r, q.score());
			InGameTriviaClient.saveConfig();
			if (r > 0) sound(SoundEvents.PLAYER_LEVELUP, 1.0f, 0.7f);
		}
		if (q.phase() == TriviaGame.Phase.ASKING) {
			int sec = (int) Math.ceil(q.remainingMs(System.currentTimeMillis()) / 1000.0);
			if (sec != lastTickSecond && sec <= 5 && sec > 0) sound(SoundEvents.UI_BUTTON_CLICK.value(), 1.8f, 0.25f);
			lastTickSecond = sec;
		}
	}

	@Override
	public boolean mouseScrolled(double mx, double my, double sx, double sy) {
		playerScroll = Math.max(0, playerScroll - (int) Math.signum(sy));
		return true;
	}

	@Override
	public boolean keyPressed(net.minecraft.client.input.KeyEvent event) {
		int k = event.key();
		TriviaMatch m = TriviaOnline.match;
		if (k == com.mojang.blaze3d.platform.InputConstants.KEY_ESCAPE) {
			onClose();
			return true;
		}
		if (m != null) {
			int slot = slotForKey(k);
			if (slot >= 0) { answer(slot); return true; }
			if (k == com.mojang.blaze3d.platform.InputConstants.KEY_RETURN || k == com.mojang.blaze3d.platform.InputConstants.KEY_NUMPADENTER
				|| k == com.mojang.blaze3d.platform.InputConstants.KEY_SPACE) {
				next();
				return true;
			}
			return true;
		}
		return false;
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor g) { int mx = g.mouseX(); int my = g.mouseY(); float a = g.partialTicks();
		mouseX = mx;
		mouseY = my;
		hits.clear();
		update();
		g.fill(0, 0, width, height, 0xB0080810);
		pw = Math.min(440, width - 12);
		ph = Math.min(300, height - 10);
		px = (width - pw) / 2;
		py = (height - ph) / 2;
		Ui.rrb(g, px, py, pw, ph, 7, Ui.C_PANEL, Ui.C_CARD_BORDER);
		drawOnlineHeader(g);
		TriviaMatch m = TriviaOnline.match;
		if (m == null) drawLobby(g);
		else if (m.mine.isOver()) drawBattleResults(g, m);
		else drawBoard(g, m.mine, m);
	}

	private void drawOnlineHeader(GuiGraphicsExtractor g) {
		g.text(font, "In-Game Trivia", px + 10, py + 8, Ui.C_TEXT, false);
		g.text(font, "Online 1v1 Battle", px + 16 + font.width("In-Game Trivia"), py + 8, 0xFFA465E0, false);
		int rx = px + pw - 8;
		rx = hdr(g, rx, "X", this::onClose);
		rx = hdr(g, rx - 4, "Back to Solo", this::onClose);
		if (battling()) hdr(g, rx - 4, "Leave Battle", () -> { TriviaOnline.leave(); sentFinish = false; announced = false; click(0.9f); });
		g.fill(px + 8, py + 23, px + pw - 8, py + 24, 0xFF23232F);
	}

	private void drawLobby(GuiGraphicsExtractor g) {
		sentFinish = false;
		int y = py + 30;
		if (!GameNet.online()) {
			g.text(font, "Join a multiplayer server to battle other players.", px + 10, y, Ui.C_WARN, false);
		} else {
			g.text(font, "Battle another player with the mod: same 10 questions, live scores.", px + 10, y, Ui.C_SUB, false);
		}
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
			g.text(font, trim(font, inv.player + (inv.rematch ? " wants a rematch" : " challenges you!"), pw - 130), px + 16, y + 6, Ui.C_TEXT, false);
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

	private void drawBattleResults(GuiGraphicsExtractor g, TriviaMatch m) {
		TriviaGame q = m.mine;
		int y = py + 32;
		String title;
		int col;
		if (!m.bothDone()) {
			title = "Finished! Waiting for " + m.opponent + "...";
			col = Ui.C_SUB;
		} else {
			int r = m.result();
			title = m.oppLeft ? m.opponent + " left - you win!" : r > 0 ? "You win!" : r < 0 ? "You lose" : "Draw!";
			col = r > 0 ? EMERALD : r < 0 ? Ui.C_BAD : GOLD;
		}
		g.text(font, trim(font, title, pw - 20), px + (pw - font.width(trim(font, title, pw - 20))) / 2, y, col, false);
		y += 18;

		int cw = (pw - 20 - 16) / 2;
		scoreCard(g, px + 10, y, cw, "You", q.score(), q.correct(), m.bothDone() && m.result() > 0);
		scoreCard(g, px + 10 + cw + 16, y, cw, m.opponent, m.oppScore, oppCorrect(m), m.bothDone() && m.result() < 0);
		String vs = "VS";
		g.text(font, vs, px + (pw - font.width(vs)) / 2, y + 20, Ui.C_SUB, false);
		y += 58;

		// per-question breakdown
		g.text(font, "Question breakdown", px + 10, y, Ui.C_SUB, false);
		y += 12;
		int n = TriviaMatch.QUESTIONS;
		int d = Math.min(18, (pw - 20 - (n - 1) * 4) / n);
		int sx = px + (pw - (n * (d + 4) - 4)) / 2;
		List<Boolean> mine = q.results();
		for (int i = 0; i < n; i++) {
			int x = sx + i * (d + 4);
			Boolean me = i < mine.size() ? mine.get(i) : null;
			Ui.rr(g, x, y, d, d, 3, me == null ? Ui.C_TRACK : me ? EMERALD : 0xFFE0453C);
			String num = String.valueOf(i + 1);
			g.text(font, num, x + (d - font.width(num)) / 2, y + (d - 8) / 2, 0xFFFFFFFF, false);
			Boolean op = m.oppResults[i];
			Ui.rr(g, x, y + d + 3, d, d, 3, op == null ? Ui.C_TRACK : op ? EMERALD : 0xFFE0453C);
		}
		g.text(font, "", px, y, 0, false);
		y += 2 * d + 8;
		String legend = "Top row: you    Bottom row: " + m.opponent;
		g.text(font, trim(font, legend, pw - 20), px + (pw - font.width(trim(font, legend, pw - 20))) / 2, y, Ui.C_SUB, false);

		int byy = py + ph - 8 - 20;
		int bw = (pw - 20 - 2 * 6) / 3;
		boolean canRematch = m.bothDone() && !m.oppLeft && GameNet.online();
		button(g, px + 10, byy, bw, 20, "Rematch", canRematch ? () -> { String opp = m.opponent; TriviaOnline.leave(); Online.challenge(opp, true); click(1.1f); } : null, 2);
		button(g, px + 10 + bw + 6, byy, bw, 20, "Join Queue", GameNet.online() ? () -> { TriviaOnline.leave(); Online.joinQueue(); click(1.1f); } : null, 1);
		button(g, px + 10 + 2 * (bw + 6), byy, bw, 20, "Lobby", () -> { TriviaOnline.leave(); click(1.1f); }, 0);
	}

	private static int oppCorrect(TriviaMatch m) {
		int c = 0;
		for (Boolean b : m.oppResults) if (b != null && b) c++;
		return c;
	}

	private void scoreCard(GuiGraphicsExtractor g, int x, int y, int w, String name, int score, int correct, boolean winner) {
		Ui.rrb(g, x, y, w, 50, 5, Ui.C_CARD, winner ? GOLD : Ui.C_CARD_BORDER);
		String n = trim(font, name, w - 10);
		g.text(font, n, x + (w - font.width(n)) / 2, y + 6, winner ? GOLD : Ui.C_TEXT, false);
		String s = String.valueOf(score);
		var pose = g.pose();
		pose.pushMatrix();
		pose.translate(x + w / 2f, y + 18);
		pose.scale(1.6f, 1.6f);
		g.text(font, s, -font.width(s) / 2, 0, 0xFFFFFFFF, false);
		pose.popMatrix();
		String c = correct + " correct";
		g.text(font, c, x + (w - font.width(c)) / 2, y + 38, Ui.C_SUB, false);
	}
}
