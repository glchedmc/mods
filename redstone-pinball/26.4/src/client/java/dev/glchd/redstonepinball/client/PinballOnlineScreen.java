package dev.glchd.redstonepinball.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.glchd.redstonepinball.client.ui.Ui;
import dev.glchd.redstonepinball.core.PinballConfig;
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

/** Online 1v1 Score Battle lobby: 2-column layout with Join Queue, Find Users, challenges (Accept/Decline) and the player list. */
public final class PinballOnlineScreen extends Screen {
	private static final class Hit {
		final int x, y, w, h;
		final Runnable action;
		Hit(int x, int y, int w, int h, Runnable action) { this.x = x; this.y = y; this.w = w; this.h = h; this.action = action; }
		boolean contains(double mx, double my) { return mx >= x && mx < x + w && my >= y && my < y + h; }
	}

	private final @Nullable Screen parent;
	private final List<Hit> hits = new ArrayList<>();
	private int px, py, pw, ph, mouseX, mouseY;
	private int playerScroll;

	public PinballOnlineScreen(@Nullable Screen parent) {
		super(Component.literal("Redstone Pinball Online"));
		this.parent = parent;
	}

	public void refresh() {
	}

	private PinballConfig cfg() { return RedstonePinballClient.config(); }

	private void click() {
		if (!cfg().soundEffects) return;
		try { Ver.ui(SoundEvents.UI_BUTTON_CLICK.value(), 1.1f, 0.35f); } catch (Exception ignored) { }
	}

	@Override
	public boolean isPauseScreen() { return false; }

	@Override
	public void onClose() {
		Minecraft.getInstance().gui.setScreen(parent != null ? parent : new PinballScreen(null));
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

	@Override
	public boolean mouseScrolled(double mx, double my, double sx, double sy) {
		playerScroll = Math.max(0, playerScroll - (int) Math.signum(sy));
		return true;
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (event.key() == InputConstants.KEY_ESCAPE) { onClose(); return true; }
		return super.keyPressed(event);
	}

	private String trim(String s, int w) {
		return font.width(s) <= w ? s : font.plainSubstrByWidth(s, w - 6) + "..";
	}

	private List<String> wrapLines(String text, int w) {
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

	private int button(GuiGraphicsExtractor g, int x, int y, int w, int h, String label, @Nullable Runnable action, int style) {
		boolean enabled = action != null;
		boolean hov = enabled && mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + h;
		int fill = style == 1 ? Ui.C_ACCENT : style == 2 ? 0xFF2F6B3A : style == 3 ? 0xFF6B2F35 : 0xFF22222E;
		if (hov) fill = Ui.mix(fill, 0xFFFFFFFF, 0.15f);
		if (!enabled) fill = 0xFF1A1A22;
		Ui.rrb(g, x, y, w, h, 4, fill, Ui.C_CARD_BORDER);
		String lab = trim(label, w - 4);
		g.text(font, lab, x + (w - font.width(lab)) / 2, y + (h - 8) / 2, enabled ? Ui.C_TEXT : 0xFF5A5A6C, false);
		if (enabled) hits.add(new Hit(x, y, w, h, action));
		return x + w;
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor g) { int mx = g.mouseX(); int my = g.mouseY(); float a = g.partialTicks();
		mouseX = mx;
		mouseY = my;
		hits.clear();
		if (PinballOnline.match != null) {
			Minecraft.getInstance().gui.setScreen(new PinballScreen(parent, true));
			return;
		}
		g.fill(0, 0, width, height, 0xB0080810);
		pw = Math.min(470, width - 8);
		ph = Math.min(318, height - 6);
		px = (width - pw) / 2;
		py = (height - ph) / 2;
		Ui.rrb(g, px, py, pw, ph, 7, Ui.C_PANEL, Ui.C_CARD_BORDER);
		drawHeader(g);
		drawLobby(g);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g) {
		super.extractRenderState(g);
	}

	private void drawHeader(GuiGraphicsExtractor g) {
		g.text(font, "Redstone Pinball", px + 10, py + 8, Ui.C_TEXT, false);
		g.text(font, "Online 1v1 Score Battle", px + 16 + font.width("Redstone Pinball"), py + 8, 0xFFE0241B, false);
		int rx = px + pw - 8;
		rx -= 16;
		button(g, rx, py + 5, 16, 15, "X", this::onClose, 0);
		int bw = font.width("Back to Solo") + 10;
		rx -= bw + 4;
		button(g, rx, py + 5, bw, 15, "Back to Solo", this::onClose, 0);
		g.fill(px + 8, py + 23, px + pw - 8, py + 24, 0xFF23232F);
	}

	private void drawLobby(GuiGraphicsExtractor g) {
		int top = py + 30;
		int leftW = (pw - 28) * 54 / 100;
		int rightX = px + 10 + leftW + 8;
		int rightW = px + pw - 10 - rightX;
		int bottom = py + ph - 10;
		int y = top;

		g.text(font, "Online Score Battle", px + 10, y, Ui.C_TEXT, false);
		y += 12;
		String intro = GameNet.online() ? "Battle another player with the mod: 3 balls each, live scores, highest score wins." : "Join a multiplayer server to battle other players. Solo pinball works anywhere.";
		for (String ln : wrapLines(intro, leftW)) {
			g.text(font, ln, px + 10, y, GameNet.online() ? Ui.C_SUB : Ui.C_WARN, false);
			y += 10;
		}
		y += 4;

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
			for (String ln : wrapLines(Online.status, leftW)) {
				if (y + 10 > bottom) break;
				g.text(font, ln, px + 10, y, Ui.C_SUB, false);
				y += 10;
			}
			y += 2;
		}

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

		if (y + 24 < bottom) {
			PinballConfig c = cfg();
			String rec = "Online record: " + c.onlineWins + "W / " + c.onlineLosses + "L / " + c.onlineDraws + "D   Best online: " + String.format(java.util.Locale.ROOT, "%,d", c.bestOnlineScore);
			for (String ln : wrapLines(rec, leftW)) {
				if (y + 10 > bottom) break;
				g.text(font, ln, px + 10, y, Ui.C_SUB, false);
				y += 10;
			}
			y += 2;
		}
		if (y + 24 < bottom) {
			for (String ln : wrapLines("How it works: both players play a full 3-ball game. You see your opponent's live score and ball. Works on any server - no plugins needed.", leftW)) {
				if (y + 10 > bottom) break;
				g.text(font, ln, px + 10, y, Ui.C_SUB, false);
				y += 10;
			}
		}

		// Right column: players online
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
}
