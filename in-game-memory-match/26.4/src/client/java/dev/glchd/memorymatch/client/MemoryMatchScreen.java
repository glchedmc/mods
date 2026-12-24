package dev.glchd.memorymatch.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.glchd.memorymatch.client.ui.Ui;
import dev.glchd.memorymatch.core.MemoryConfig;
import dev.glchd.memorymatch.core.MemoryDeck;
import dev.glchd.memorymatch.core.MemoryGame;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/** Solo In-Game Memory Match: pick a board size and theme, flip cards, chase your best time and fewest moves. */
public final class MemoryMatchScreen extends Screen {
	static final class Hit {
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

	private final @Nullable Screen parent;
	final List<Hit> hits = new ArrayList<>();
	int px, py, pw, ph;
	int mouseX, mouseY;
	private final BoardView view = new BoardView();
	private MemoryGame tracked;
	private int lastRevision;
	private int lastPairs;
	private boolean recorded;
	private int recordFlags;
	private String toast = "";
	private long toastAt;

	public MemoryMatchScreen(@Nullable Screen parent) {
		super(Component.literal("In-Game Memory Match"));
		this.parent = parent;
	}

	private MemoryConfig cfg() {
		return MemoryMatchClient.config();
	}

	static void sound(String id, float pitch, float vol) {
		if (!MemoryMatchClient.config().sounds) {
			return;
		}
		try {
			Ver.ui(Ver.sfx(id), pitch, vol);
		} catch (Exception ignored) {
		}
	}

	static void click() {
		sound("ui.button.click", 1.1f, 0.35f);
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
				Hit h = hits.get(i);
				if (h.contains(event.x(), event.y())) {
					h.action.run();
					return true;
				}
			}
		}
		return super.mouseClicked(event, doubleClick);
	}

	private void newGame(MemoryDeck.BoardSize size, MemoryDeck.Theme theme) {
		MemoryMatchClient.newSolo(size, theme);
		recorded = false;
		recordFlags = 0;
		tracked = null;
		click();
	}

	private void flip(int idx) {
		MemoryGame g = MemoryMatchClient.solo();
		long now = System.currentTimeMillis();
		MemoryGame.Result r = g.flip(idx, now);
		switch (r) {
			case FIRST -> sound("item.book.page_turn", 1.3f, 0.6f);
			case MATCH -> sound("block.note_block.chime", 1.0f + 0.1f * Math.min(6, g.combo), 0.8f);
			case MISMATCH -> sound("block.note_block.bass", 0.7f, 0.6f);
			default -> {
			}
		}
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor g) { int mx = g.mouseX(); int my = g.mouseY(); float a = g.partialTicks();
		mouseX = mx;
		mouseY = my;
		hits.clear();
		long now = System.currentTimeMillis();
		MemoryGame game = MemoryMatchClient.solo();
		if (tracked != game) {
			tracked = game;
			lastRevision = game.revision;
			lastPairs = game.pairsFound;
			recorded = game.over();
		}
		if (game.settle(now)) {
			sound("item.book.page_turn", 0.8f, 0.4f);
		}
		if (game.over() && !recorded) {
			recorded = true;
			recordFlags = cfg().recordSolo(game.size, game.elapsedMs(now), game.moves, game.bestCombo);
			MemoryMatchClient.saveConfig();
			sound("ui.toast.challenge_complete", 1f, 0.8f);
		}
		g.fill(0, 0, width, height, 0x99080810);
		pw = Math.min(600, width - 8);
		ph = Math.min(340, height - 8);
		px = (width - pw) / 2;
		py = (height - ph) / 2;
		Ui.rrb(g, px, py, pw, ph, 7, 0xFF101016, 0xFF2E2E3E);
		drawHeader(g);
		int sideW = 150;
		int gx = px + 8, gy = py + 26;
		int gw = pw - sideW - 22, gh = ph - 26 - 8;
		view.bind(game);
		view.layout(game, gx, gy, gw, gh);
		boolean canPlay = !game.over();
		view.draw(g, font, game, mouseX, mouseY, cfg().flipAnimation, canPlay && !game.peeking(), now);
		if (canPlay) {
			for (int i = 0; i < game.deck.length; i++) {
				if (game.canFlip(i)) {
					int idx = i;
					hits.add(new Hit(view.cardX(i), view.cardY(i), view.cardW, view.cardH, () -> flip(idx)));
				}
			}
		}
		drawSide(g, game, px + pw - sideW - 8, py + 26, sideW, ph - 34, now);
		if (game.over()) {
			drawWin(g, game, gx, gy, gw, gh, now);
		}
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g) { int mx = g.mouseX(); int my = g.mouseY(); float a = g.partialTicks();
		super.extractRenderState(g);
	}

	private void drawHeader(GuiGraphicsExtractor g) {
		g.text(font, "In-Game Memory Match", px + 10, py + 8, Ui.C_TEXT, false);
		int tx = px + 18 + font.width("In-Game Memory Match");
		button(g, tx, py + 5, 44, 14, "Solo", null, 2);
		String onlineLabel = "Online" + (!Online.incoming.isEmpty() ? " (" + Online.incoming.size() + ")" : MemoryOnline.match != null && !MemoryOnline.match.over() ? " *" : Online.searching ? " ..." : "");
		button(g, tx + 48, py + 5, 64, 14, onlineLabel, () -> {
			click();
			Minecraft.getInstance().gui.setScreen(new MemoryOnlineScreen(parent));
		}, 0);
		int rx = px + pw - 8;
		rx -= 14;
		button(g, rx, py + 5, 14, 14, "X", this::onClose, 0);
		int bw = font.width("Settings") + 10;
		rx -= bw + 4;
		button(g, rx, py + 5, bw, 14, "Settings", () -> {
			MemoryMatchClient.saveConfig();
			Minecraft.getInstance().gui.setScreen(new SettingsScreen(this));
		}, 0);
		MemoryGame game = MemoryMatchClient.solo();
		bw = font.width("New Game") + 10;
		rx -= bw + 4;
		button(g, rx, py + 5, bw, 14, "New Game", () -> newGame(game.size, game.theme), 0);
	}

	private void drawSide(GuiGraphicsExtractor g, MemoryGame game, int x, int y, int w, int h, long now) {
		Ui.rrb(g, x, y, w, h, 4, 0xFF14141C, Ui.C_CARD_BORDER);
		int cy = y + 5;
		g.text(font, "Board Size", x + 6, cy, Ui.C_SUB, false);
		cy += 10;
		int bw = (w - 12 - 6) / 3;
		MemoryDeck.BoardSize[] sizes = MemoryDeck.BoardSize.values();
		for (int i = 0; i < 3; i++) {
			MemoryDeck.BoardSize s = sizes[i];
			button(g, x + 6 + i * (bw + 3), cy, bw, 14, s.dims(), () -> {
				if (s != game.size) {
					newGame(s, game.theme);
				}
			}, s == game.size ? 2 : 0);
		}
		cy += 19;
		g.text(font, "Theme", x + 6, cy, Ui.C_SUB, false);
		cy += 10;
		MemoryDeck.Theme[] themes = MemoryDeck.Theme.values();
		for (int i = 0; i < 3; i++) {
			MemoryDeck.Theme t = themes[i];
			button(g, x + 6 + i * (bw + 3), cy, bw, 14, t == MemoryDeck.Theme.MOBS ? "Mobs" : t.label, () -> {
				if (t != game.theme) {
					newGame(game.size, t);
				}
			}, t == game.theme ? 2 : 0);
		}
		cy += 22;
		g.fill(x + 5, cy, x + w - 5, cy + 1, Ui.C_CARD_BORDER);
		cy += 6;
		stat(g, x, w, cy, "Time", MemoryConfig.formatTime(game.elapsedMs(now)), Ui.C_TEXT);
		cy += 12;
		stat(g, x, w, cy, "Moves", String.valueOf(game.moves), Ui.C_TEXT);
		cy += 12;
		stat(g, x, w, cy, "Pairs", game.pairsFound + " / " + game.size.pairs(), Ui.C_TEXT);
		cy += 12;
		String combo = game.combo >= 2 ? "x" + game.combo : game.combo == 1 ? "x1" : "-";
		stat(g, x, w, cy, "Combo", combo, game.combo >= 2 ? Ui.C_WARN : Ui.C_TEXT);
		cy += 12;
		stat(g, x, w, cy, "Score", String.valueOf(game.score), Ui.C_TEXT);
		cy += 12;
		stat(g, x, w, cy, "Best combo", game.bestCombo >= 2 ? "x" + game.bestCombo : "-", Ui.C_SUB);
		cy += 16;
		g.fill(x + 5, cy, x + w - 5, cy + 1, Ui.C_CARD_BORDER);
		cy += 6;
		int si = game.size.ordinal();
		g.text(font, "Best " + game.size.dims(), x + 6, cy, Ui.C_ACCENT, false);
		cy += 11;
		stat(g, x, w, cy, "Best time", MemoryConfig.formatTime(cfg().bestTimeMs[si]), Ui.C_GOOD);
		cy += 12;
		stat(g, x, w, cy, "Fewest moves", cfg().bestMoves[si] == 0 ? "-" : String.valueOf(cfg().bestMoves[si]), Ui.C_GOOD);
		cy += 18;
		for (String l : wrap("Flip two cards. Match = keep going with a combo!", w - 12)) {
			if (cy + 9 < y + h - 18) {
				g.text(font, l, x + 6, cy, Ui.C_SUB, false);
				cy += 10;
			}
		}
		button(g, x + 6, y + h - 20, w - 12, 15, "Shuffle New Board", () -> newGame(game.size, game.theme), 1);
	}

	private void stat(GuiGraphicsExtractor g, int x, int w, int y, String label, String value, int col) {
		g.text(font, label, x + 6, y, Ui.C_SUB, false);
		g.text(font, value, x + w - 6 - font.width(value), y, col, false);
	}

	private void drawWin(GuiGraphicsExtractor g, MemoryGame game, int gx, int gy, int gw, int gh, long now) {
		int w = Math.min(230, gw - 10);
		int h = 92;
		int x = gx + (gw - w) / 2;
		int y = gy + (gh - h) / 2;
		Ui.rrb(g, x, y, w, h, 5, 0xF0141C18, 0xFF3FBF6A);
		String t = "Board cleared!";
		g.text(font, t, x + (w - font.width(t)) / 2, y + 7, Ui.C_GOOD, false);
		String l1 = "Time " + MemoryConfig.formatTime(game.elapsedMs(now)) + "   Moves " + game.moves;
		g.text(font, l1, x + (w - font.width(l1)) / 2, y + 21, Ui.C_TEXT, false);
		String l2 = "Score " + game.score + (game.bestCombo >= 2 ? "   Best combo x" + game.bestCombo : "");
		g.text(font, l2, x + (w - font.width(l2)) / 2, y + 32, Ui.C_TEXT, false);
		String rec = (recordFlags & 1) != 0 && (recordFlags & 2) != 0 ? "New best time and fewest moves!" : (recordFlags & 1) != 0 ? "New best time!" : (recordFlags & 2) != 0 ? "New fewest moves!" : "";
		if (!rec.isEmpty()) {
			g.text(font, rec, x + (w - font.width(rec)) / 2, y + 44, Ui.C_WARN, false);
		}
		int bw = (w - 18) / 2;
		button(g, x + 6, y + h - 22, bw, 16, "Play Again", () -> newGame(game.size, game.theme), 1);
		button(g, x + 12 + bw, y + h - 22, bw, 16, "Play Online", () -> {
			click();
			Minecraft.getInstance().gui.setScreen(new MemoryOnlineScreen(parent));
		}, 2);
	}

	int button(GuiGraphicsExtractor g, int x, int y, int w, int h, String label, @Nullable Runnable action, int style) {
		return drawButton(g, font, hits, mouseX, mouseY, x, y, w, h, label, action, style);
	}

	static int drawButton(GuiGraphicsExtractor g, net.minecraft.client.gui.Font font, List<Hit> hits, int mouseX, int mouseY, int x, int y, int w, int h, String label, @Nullable Runnable action, int style) {
		boolean enabled = action != null;
		boolean hov = enabled && mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + h;
		int fill = style == 2 ? Ui.C_ACCENT : style == 1 ? 0xFF2F6B3A : style == 3 ? 0xFF6B2F2F : 0xFF22222E;
		if (hov) {
			fill = Ui.mix(fill, 0xFFFFFFFF, 0.15f);
		}
		if (!enabled) {
			fill = style == 2 ? Ui.mix(Ui.C_ACCENT, 0xFF101016, 0.35f) : 0xFF1A1A22;
		}
		Ui.rrb(g, x, y, w, h, 4, fill, style > 0 ? Ui.mix(fill, 0xFFFFFFFF, 0.25f) : 0xFF34344A);
		String l = clipText(font, label, w - 4);
		g.text(font, l, x + (w - font.width(l)) / 2, y + (h - 8) / 2, enabled || style == 2 ? Ui.C_TEXT : 0xFF5A5A6C, false);
		if (enabled) {
			hits.add(new Hit(x, y, w, h, action));
		}
		return x + w;
	}

	static String clipText(net.minecraft.client.gui.Font font, String s, int maxW) {
		if (font.width(s) <= maxW) {
			return s;
		}
		String t = s;
		while (t.length() > 1 && font.width(t + "..") > maxW) {
			t = t.substring(0, t.length() - 1);
		}
		return t + "..";
	}

	List<String> wrap(String text, int maxW) {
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
