package dev.glchd.mobtowerdefense.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.glchd.mobtowerdefense.client.ui.Ui;
import dev.glchd.mobtowerdefense.core.EnemyKind;
import dev.glchd.mobtowerdefense.core.MtdConfig;
import dev.glchd.mobtowerdefense.core.RushKind;
import dev.glchd.mobtowerdefense.core.TdGame;
import dev.glchd.mobtowerdefense.core.TdMap;
import dev.glchd.mobtowerdefense.core.TowerKind;
import dev.glchd.mobtowerdefense.core.Waves;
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

/** Mob Tower Defense: lobby (maps, solo/endless, online queue & challenges) and the tower defense arena. */
public final class MobTdScreen extends Screen {
	private enum View { LOBBY, PLAY }

	private static final class Hit {
		final int x, y, w, h;
		final Runnable action;
		final @Nullable Runnable right;

		Hit(int x, int y, int w, int h, Runnable action, @Nullable Runnable right) {
			this.x = x; this.y = y; this.w = w; this.h = h; this.action = action; this.right = right;
		}
		boolean contains(double mx, double my) {
			return mx >= x && mx < x + w && my >= y && my < y + h;
		}
	}

	private final @Nullable Screen parent;
	private View view = View.LOBBY;
	private TdGame game;
	private boolean versus;
	private final List<Hit> hits = new ArrayList<>();
	private int px, py, pw, ph;
	private int mouseX, mouseY;
	private int mapSel;
	private boolean endlessSel;
	private @Nullable TowerKind placing;
	private TdGame.@Nullable Tower selected;
	private String toast = "";
	private long toastUntil;
	private long lastFrame = System.currentTimeMillis();
	private long lastStatus;
	private int lastLives = -1;
	private boolean recorded;
	private int result; // 0 none, 1 win, 2 loss
	private String resultText = "";
	private boolean confirmLeave;
	private int playerScroll;

	public MobTdScreen(@Nullable Screen parent, boolean fresh) {
		super(Component.literal("Mob Tower Defense"));
		this.parent = parent;
		MtdConfig c = MobTowerDefenseClient.config();
		mapSel = c.lastMap;
		endlessSel = c.lastEndless;
		if (Online.match != null && MobTowerDefenseClient.versusGame() != null) {
			startVersusView();
		} else {
			game = MobTowerDefenseClient.soloGame(fresh);
			versus = false;
			view = fresh ? View.LOBBY : (game.wave > 0 || !game.towers.isEmpty() ? View.PLAY : View.LOBBY);
		}
	}

	public void openOnlineAndQueue() {
		view = View.LOBBY;
		lobbyTab = 1;
		if (!Online.queued && Online.match == null) {
			Online.joinQueue(mapSel);
		}
	}

	private int lobbyTab; // 0 play, 1 online

	private void startVersusView() {
		game = MobTowerDefenseClient.versusGame();
		versus = true;
		view = View.PLAY;
		recorded = false;
		result = 0;
		placing = null;
		selected = null;
		lastLives = -1;
	}

	private MtdConfig cfg() {
		return MobTowerDefenseClient.config();
	}

	private void toast(String s) {
		toast = s;
		toastUntil = System.currentTimeMillis() + 2200;
	}

	private void sound(int kind) {
		if (!cfg().soundEffects) return;
		try {
			switch (kind) {
				case 0 -> Ver.ui(SoundEvents.UI_BUTTON_CLICK.value(), 1.1f, 0.35f);
				case 1 -> Ver.ui(SoundEvents.UI_BUTTON_CLICK.value(), 0.7f, 0.5f);
				case 2 -> Ver.ui(SoundEvents.NOTE_BLOCK_CHIME.value(), 1.25f, 0.7f);
				case 3 -> Ver.ui(SoundEvents.NOTE_BLOCK_BASS.value(), 0.7f, 0.6f);
				default -> Ver.ui(SoundEvents.NOTE_BLOCK_PLING.value(), 1.5f, 0.6f);
			}
		} catch (Exception ignored) {
		}
	}

	// ------------------------------------------------------------------ simulation & match flow
	private void update() {
		long now = System.currentTimeMillis();
		float dt = Math.min(0.25f, (now - lastFrame) / 1000f);
		lastFrame = now;
		if (Online.match != null && MobTowerDefenseClient.versusGame() != null && game != MobTowerDefenseClient.versusGame()) {
			startVersusView();
		}
		if (view != View.PLAY) {
			return;
		}
		game.update(dt);
		int ev = game.soundEvents;
		game.soundEvents = 0;
		if ((ev & TdGame.SND_LEAK) != 0) sound(1);
		if ((ev & TdGame.SND_WAVE_CLEAR) != 0) sound(4);
		if ((ev & TdGame.SND_RUSH) != 0) sound(3);
		if (versus) {
			updateVersus(now);
		} else if (game.over() && !recorded) {
			recorded = true;
			boolean won = game.phase == TdGame.Phase.WON;
			cfg().recordSolo(game.map, won, won ? game.wavesCleared : game.wave, game.score, game.kills, game.endless);
			MobTowerDefenseClient.saveConfig();
			result = won ? 1 : 2;
			resultText = won ? "Victory! All 15 waves cleared." : (game.endless ? "Defeated on Endless wave " + game.wave + "." : "Defeat on wave " + game.wave + ".");
			sound(won ? 2 : 3);
		}
		if (!versus && game.endless && game.phase == TdGame.Phase.LOST && !recorded) {
			recorded = true;
		}
	}

	private void updateVersus(long now) {
		Online.Opponent m = Online.match;
		if (m == null) {
			return;
		}
		boolean changed = game.lives != lastLives;
		if (now - lastStatus > 4000 || (changed && now - lastStatus > 1500) || (game.over() && result == 0)) {
			lastStatus = now;
			lastLives = game.lives;
			Online.sendStatus(game, game.over() ? 1 : 0);
		}
		if (result != 0) {
			return;
		}
		boolean oppDown = m.state != 0 || m.lives <= 0;
		boolean meDown = game.over();
		if (oppDown && !meDown) {
			finishVersus(true, m.state == 2 ? m.name + " left the match." : m.name + " was overrun!");
		} else if (meDown && oppDown) {
			boolean win = game.wave != m.wave ? game.wave > m.wave : game.score >= m.score;
			finishVersus(win, "Both bases fell - " + (win ? "you" : m.name) + " had the higher wave/score.");
		} else if (meDown) {
			finishVersus(false, "Your base was overrun.");
		} else if (now - m.lastSeen > 180_000) {
			finishVersus(true, m.name + " stopped responding.");
		}
	}

	private void finishVersus(boolean win, String why) {
		result = win ? 1 : 2;
		resultText = (win ? "Victory! " : "Defeat. ") + why;
		recorded = true;
		cfg().recordVersus(win, game.kills);
		MobTowerDefenseClient.saveConfig();
		sound(win ? 2 : 3);
	}

	// ------------------------------------------------------------------ input
	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public void onClose() {
		MobTowerDefenseClient.saveConfig();
		Minecraft.getInstance().gui.setScreen(parent);
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		int k = event.key();
		if (k == InputConstants.KEY_ESCAPE) {
			if (placing != null) {
				placing = null;
				return true;
			}
			if (selected != null) {
				selected = null;
				return true;
			}
			if (view == View.PLAY) {
				view = View.LOBBY;
				return true;
			}
			onClose();
			return true;
		}
		if (view == View.PLAY) {
			if (k == InputConstants.KEY_SPACE) {
				if (game.phase == TdGame.Phase.PREP) game.startWave(); else game.togglePause();
				return true;
			}
			if (k == InputConstants.KEY_F) {
				game.toggleSpeed();
				return true;
			}
			if (k >= InputConstants.KEY_1 && k <= InputConstants.KEY_5) {
				placing = TowerKind.byOrdinal(k - InputConstants.KEY_1);
				selected = null;
				return true;
			}
		}
		return super.keyPressed(event);
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		boolean left = event.button() == InputConstants.MOUSE_BUTTON_LEFT;
		boolean right = event.button() == InputConstants.MOUSE_BUTTON_RIGHT;
		if (left || right) {
			double mx = event.x(), my = event.y();
			for (int i = hits.size() - 1; i >= 0; i--) {
				Hit h = hits.get(i);
				if (h.contains(mx, my)) {
					if (left) {
						h.action.run();
					} else if (h.right != null) {
						h.right.run();
					} else {
						h.action.run();
					}
					return true;
				}
			}
			if (right && placing != null) {
				placing = null;
				return true;
			}
		}
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean mouseScrolled(double x, double y, double sx, double sy) {
		if (view == View.LOBBY && lobbyTab == 1) {
			playerScroll = Math.max(0, playerScroll - (int) Math.signum(sy));
			return true;
		}
		return super.mouseScrolled(x, y, sx, sy);
	}

	// ------------------------------------------------------------------ rendering
	@Override
	public void extractBackground(GuiGraphicsExtractor g, int mx, int my, float a) {
		drawAll(g, mx, my);
	}

	private void drawAll(GuiGraphicsExtractor g, int mx, int my) {
		mouseX = mx;
		mouseY = my;
		hits.clear();
		update();
		g.fill(0, 0, width, height, 0xB0080810);
		pw = Math.min(width - 6, 640);
		ph = Math.min(height - 6, 360);
		px = (width - pw) / 2;
		py = (height - ph) / 2;
		Ui.rrb(g, px, py, pw, ph, 7, Ui.C_PANEL, Ui.C_PANEL_BORDER);
		if (view == View.LOBBY) {
			drawLobby(g);
		} else {
			drawPlay(g);
		}
		if (!toast.isEmpty() && System.currentTimeMillis() < toastUntil) {
			int tw = font.width(toast) + 12;
			int tx = px + (pw - tw) / 2, ty = py + ph - 30;
			Ui.rrb(g, tx, ty, tw, 14, 4, 0xF02A1A1E, Ui.C_WARN);
			g.text(font, toast, tx + 6, ty + 3, Ui.C_TEXT, false);
		}
	}

	private boolean hover(int x, int y, int w, int h) {
		return mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + h;
	}

	private void button(GuiGraphicsExtractor g, int x, int y, int w, int h, String label, boolean enabled, boolean accent, Runnable action) {
		boolean hov = enabled && hover(x, y, w, h);
		int fill = !enabled ? 0xFF1A1A22 : accent ? (hov ? 0xFF6AA0FF : Ui.C_ACCENT) : (hov ? 0xFF2A2A38 : Ui.C_CARD);
		Ui.rrb(g, x, y, w, h, 3, fill, accent ? 0xFF7FB0FF : Ui.C_CARD_BORDER);
		int col = enabled ? Ui.C_TEXT : Ui.C_SUB;
		g.text(font, label, x + (w - font.width(label)) / 2, y + (h - 8) / 2, col, false);
		if (enabled) {
			hits.add(new Hit(x, y, w, h, () -> { sound(0); action.run(); }, null));
		}
	}

	private void addHit(int x, int y, int w, int h, Runnable r, @Nullable Runnable right) {
		hits.add(new Hit(x, y, w, h, r, right));
	}

	// ================================================================== lobby
	private void drawLobby(GuiGraphicsExtractor g) {
		g.text(font, "Mob Tower Defense", px + 10, py + 8, Ui.C_TEXT, false);
		g.text(font, "Defend with real Minecraft mobs", px + 10 + font.width("Mob Tower Defense") + 8, py + 8, Ui.C_SUB, false);
		button(g, px + pw - 20, py + 5, 14, 14, "x", true, false, this::onClose);
		button(g, px + pw - 74, py + 5, 50, 14, "Settings", true, false, () -> Minecraft.getInstance().gui.setScreen(new SettingsScreen(this)));

		int tabY = py + 24;
		button(g, px + 10, tabY, 70, 15, "Play", true, lobbyTab == 0, () -> lobbyTab = 0);
		String onlineLbl = "Online" + (Online.incoming.isEmpty() ? "" : " (" + Online.incoming.size() + ")");
		button(g, px + 84, tabY, 70, 15, onlineLbl, true, lobbyTab == 1, () -> lobbyTab = 1);

		if (lobbyTab == 0) {
			drawLobbyPlay(g);
		} else {
			drawLobbyOnline(g);
		}
	}

	private void drawLobbyPlay(GuiGraphicsExtractor g) {
		int top = py + 46;
		g.text(font, "Choose a map", px + 10, top, Ui.C_SUB, false);
		int cardW = (pw - 20 - 12) / 3;
		int cardH = Math.min(110, ph - 150);
		for (int i = 0; i < TdMap.values().length; i++) {
			TdMap m = TdMap.byOrdinal(i);
			int x = px + 10 + i * (cardW + 6);
			int y = top + 12;
			boolean sel = mapSel == i;
			Ui.rrb(g, x, y, cardW, cardH, 4, Ui.C_CARD, sel ? Ui.C_ACCENT : Ui.C_CARD_BORDER);
			drawMiniMap(g, m, x + 4, y + 4, cardW - 8, cardH - 18);
			int lw = font.width(m.label);
			g.text(font, m.label, x + (cardW - lw) / 2, y + cardH - 11, sel ? Ui.C_TEXT : Ui.C_SUB, false);
			final int idx = i;
			addHit(x, y, cardW, cardH, () -> { mapSel = idx; sound(0); }, null);
		}
		int by = top + 12 + cardH + 8;
		int bw = (pw - 20 - 12) / 3;
		button(g, px + 10, by, bw, 18, "Start - 15 Waves", true, true, () -> startSolo(false));
		button(g, px + 10 + bw + 6, by, bw, 18, "Start - Endless", true, false, () -> startSolo(true));
		TdGame cur = MobTowerDefenseClient.soloGame(false);
		boolean resumable = !cur.over() && (cur.wave > 0 || !cur.towers.isEmpty());
		button(g, px + 10 + 2 * (bw + 6), by, bw, 18, "Resume Game", resumable, false, () -> {
			game = cur;
			versus = false;
			view = View.PLAY;
			recorded = false;
			result = 0;
		});
		int sy = by + 24;
		MtdConfig c = cfg();
		TdMap m = TdMap.byOrdinal(mapSel);
		g.text(font, "Best on " + m.label + ":  score " + c.get(c.bestScore, m) + "   wave " + c.get(c.bestWave, m) + "   wins " + c.get(c.mapWins, m), px + 10, sy, Ui.C_SUB, false);
		g.text(font, "Games " + c.gamesPlayed + "   Wins " + c.victories + "   Best Endless wave " + c.bestWaveEndless + "   Versus " + c.versusWins + "/" + c.versusPlayed, px + 10, sy + 11, Ui.C_SUB, false);
	}

	private void startSolo(boolean endless) {
		game = MobTowerDefenseClient.newSolo(TdMap.byOrdinal(mapSel), endless);
		versus = false;
		view = View.PLAY;
		recorded = false;
		result = 0;
		placing = null;
		selected = null;
	}

	private void drawMiniMap(GuiGraphicsExtractor g, TdMap m, int x, int y, int w, int h) {
		float t = Math.min(w / (float) TdMap.COLS, h / (float) TdMap.ROWS);
		int ox = x + Math.round((w - t * TdMap.COLS) / 2), oy = y + Math.round((h - t * TdMap.ROWS) / 2);
		for (int cx = 0; cx < TdMap.COLS; cx++) {
			for (int cy = 0; cy < TdMap.ROWS; cy++) {
				int col = m.isPath(cx, cy) ? m.pathColor : ((cx + cy) % 2 == 0 ? m.groundA : m.groundB);
				g.fill(ox + Math.round(cx * t), oy + Math.round(cy * t), ox + Math.round((cx + 1) * t), oy + Math.round((cy + 1) * t), col);
			}
		}
	}

	private void drawLobbyOnline(GuiGraphicsExtractor g) {
		int top = py + 46;
		if (!MtdNet.online()) {
			int leftW = (pw - 30) / 2;
			g.text(font, "Online Versus", px + 10, top, Ui.C_TEXT, false);
			int ty = top + 12;
			for (String line : wrapText("Join a multiplayer server to use the matchmaking queue or challenge friends with Mob Tower Defense. Solo and Endless work anywhere.", leftW)) {
				g.text(font, line, px + 10, ty, Ui.C_SUB, false);
				ty += 10;
			}
			ty += 6;
			Ui.rrb(g, px + 10, ty, leftW, 56, 4, Ui.C_CARD, Ui.C_CARD_BORDER);
			g.text(font, "Matchmaking Queue", px + 16, ty + 6, Ui.C_TEXT, false);
			g.text(font, "Get paired with the next player on your server.", px + 16, ty + 18, Ui.C_SUB, false);
			button(g, px + 16, ty + 33, Math.min(120, leftW - 12), 16, "Join Queue", false, false, () -> {});
			ty += 64;
			for (String line : wrapText("How Versus works: both players defend the same map and identical waves. Spend emeralds to Send Rush Mobs to your opponent's path. Last player standing wins — works on any server, no plugins needed.", leftW)) {
				g.text(font, line, px + 10, ty, Ui.C_SUB, false);
				ty += 10;
			}
			int lx = px + 20 + leftW;
			int lw = px + pw - 10 - lx;
			Ui.rrb(g, lx, top, lw, ph - (top - py) - 10, 4, Ui.C_CARD, Ui.C_CARD_BORDER);
			g.text(font, "Challenge Player", lx + 8, top + 6, Ui.C_TEXT, false);
			g.text(font, "Not on a server", lx + 8, top + 20, Ui.C_SUB, false);
			return;
		}
		int leftW = (pw - 30) / 2;
		// queue card
		Ui.rrb(g, px + 10, top, leftW, 76, 4, Ui.C_CARD, Ui.C_CARD_BORDER);
		g.text(font, "Matchmaking Queue", px + 16, top + 5, Ui.C_TEXT, false);
		if (Online.queued) {
			int s = Online.queueSeconds();
			g.text(font, String.format("Searching... %d:%02d", s / 60, s % 60), px + 16, top + 18, Ui.C_WARN, false);
			g.text(font, "Other queued players seen: " + Online.queuedPlayersSeen(), px + 16, top + 29, Ui.C_SUB, false);
			button(g, px + 16, top + 44, leftW - 12, 16, "Cancel", true, false, Online::leaveQueue);
		} else {
			g.text(font, "Pairs you with the next player", px + 16, top + 18, Ui.C_SUB, false);
			g.text(font, "searching on this server.", px + 16, top + 28, Ui.C_SUB, false);
			button(g, px + 16, top + 44, leftW - 12, 16, "Join Queue (" + TdMap.byOrdinal(mapSel).label + ")", Online.match == null, true, () -> Online.joinQueue(mapSel));
		}
		// incoming banner
		int iy = top + 82;
		if (!Online.incoming.isEmpty()) {
			Online.Invite inv = Online.incoming.get(0);
			Ui.rrb(g, px + 10, iy, leftW, 40, 4, 0xFF1E2A1E, Ui.C_GOOD);
			g.text(font, inv.player + " challenges you!", px + 16, iy + 5, Ui.C_TEXT, false);
			g.text(font, "Map: " + TdMap.byOrdinal(inv.map).label, px + 16, iy + 15, Ui.C_SUB, false);
			button(g, px + 16, iy + 24, (leftW - 18) / 2, 13, "Accept", true, true, () -> Online.accept(inv));
			button(g, px + 19 + (leftW - 18) / 2, iy + 24, (leftW - 18) / 2, 13, "Decline", true, false, () -> Online.decline(inv));
		} else if (!Online.outgoing.isEmpty()) {
			Online.Invite inv = Online.outgoing.get(0);
			Ui.rrb(g, px + 10, iy, leftW, 40, 4, Ui.C_CARD, Ui.C_CARD_BORDER);
			g.text(font, "Waiting for " + inv.player + "...", px + 16, iy + 6, Ui.C_WARN, false);
			button(g, px + 16, iy + 22, leftW - 12, 13, "Cancel Challenge", true, false, () -> Online.cancel(inv));
		} else {
			g.text(font, "Or challenge a player on the right.", px + 12, iy + 4, Ui.C_SUB, false);
			g.text(font, "Map for challenges: " + TdMap.byOrdinal(mapSel).label, px + 12, iy + 15, Ui.C_SUB, false);
			button(g, px + 12, iy + 26, leftW - 4, 13, "Change Map", true, false, () -> mapSel = (mapSel + 1) % TdMap.values().length);
		}
		// players list
		int lx = px + 20 + leftW;
		int lw = px + pw - 10 - lx;
		Ui.rrb(g, lx, top, lw, ph - (top - py) - 10, 4, Ui.C_CARD, Ui.C_CARD_BORDER);
		g.text(font, "Online Players", lx + 6, top + 5, Ui.C_TEXT, false);
		List<String> names = MtdNet.onlineNames();
		int rowH = 15;
		int rows = Math.max(1, (ph - (top - py) - 30) / rowH);
		playerScroll = Math.min(playerScroll, Math.max(0, names.size() - rows));
		if (names.isEmpty()) {
			g.text(font, "Nobody else is online.", lx + 6, top + 20, Ui.C_SUB, false);
		}
		for (int i = 0; i < rows && i + playerScroll < names.size(); i++) {
			String n = names.get(i + playerScroll);
			int y = top + 18 + i * rowH;
			boolean mod = Online.hasMod(n);
			g.text(font, n, lx + 6, y + 3, Ui.C_TEXT, false);
			String badge = mod ? "MOD" : "?";
			g.text(font, badge, lx + lw - 62 - font.width(badge), y + 3, mod ? Ui.C_GOOD : Ui.C_SUB, false);
			button(g, lx + lw - 58, y + 1, 54, 13, "Challenge", Online.match == null, mod, () -> {
				if (Online.challenge(n, mapSel)) toast("Challenge sent to " + n);
			});
		}
	}

	// ================================================================== play
	private int tile, bx, by, sideX, sideW, topH;

	private void layoutPlay() {
		topH = 20;
		sideW = Math.max(118, Math.min(160, pw / 4));
		int availW = pw - sideW - 16;
		int availH = ph - topH - 10;
		tile = Math.max(6, Math.min(availW / TdMap.COLS, availH / TdMap.ROWS));
		bx = px + 6 + (availW - tile * TdMap.COLS) / 2;
		by = py + topH + 4 + (availH - tile * TdMap.ROWS) / 2;
		sideX = px + pw - sideW - 5;
	}

	private float sx(float tx) {
		return bx + tx * tile;
	}

	private float sy(float ty) {
		return by + ty * tile;
	}

	private void drawPlay(GuiGraphicsExtractor g) {
		layoutPlay();
		TdMap m = game.map;
		// top bar
		g.text(font, "Mob Tower Defense", px + 8, py + 6, Ui.C_TEXT, false);
		int ix = px + 8 + font.width("Mob Tower Defense") + 10;
		String lives = "\u2665 " + game.lives;
		g.text(font, lives, ix, py + 6, game.lives <= 5 ? Ui.C_BAD : Ui.C_GOOD, false);
		ix += font.width(lives) + 8;
		String em = "\u25C6 " + game.emeralds;
		g.text(font, em, ix, py + 6, Ui.C_GOOD, false);
		ix += font.width(em) + 8;
		String wv = game.endless ? "Wave " + Math.max(1, game.wave) + (game.wave > Waves.HANDCRAFTED ? " (Endless)" : "") : "Wave " + Math.max(1, game.wave) + "/" + Waves.HANDCRAFTED;
		g.text(font, wv, ix, py + 6, Ui.C_TEXT, false);
		ix += font.width(wv) + 8;
		g.text(font, m.label, ix, py + 6, Ui.C_SUB, false);

		int rx = px + pw - 6;
		rx -= 14;
		button(g, rx, py + 4, 14, 13, "x", true, false, this::onClose);
		String menuLbl = "Menu";
		int wMenu = Math.max(36, font.width(menuLbl) + 10);
		rx -= wMenu + 4;
		button(g, rx, py + 4, wMenu, 13, menuLbl, true, false, () -> view = View.LOBBY);
		String spdLbl = game.speed + "x";
		int wSpd = Math.max(22, font.width(spdLbl) + 10);
		rx -= wSpd + 4;
		button(g, rx, py + 4, wSpd, 13, spdLbl, true, game.speed == 2, game::toggleSpeed);
		String pauseLbl = game.paused ? "Play" : "Pause";
		int wPause = Math.max(34, font.width(pauseLbl) + 10);
		rx -= wPause + 4;
		button(g, rx, py + 4, wPause, 13, pauseLbl, !game.over(), game.paused, game::togglePause);
		String autoLbl = "Auto:" + (game.autoWave ? "On" : "Off");
		int wAuto = Math.max(46, font.width(autoLbl) + 10);
		rx -= wAuto + 4;
		button(g, rx, py + 4, wAuto, 13, autoLbl, true, game.autoWave, () -> game.autoWave = !game.autoWave);

		// map tiles
		for (int cx = 0; cx < TdMap.COLS; cx++) {
			for (int cy = 0; cy < TdMap.ROWS; cy++) {
				int col = m.isPath(cx, cy) ? m.pathColor : ((cx + cy) % 2 == 0 ? m.groundA : m.groundB);
				g.fill(bx + cx * tile, by + cy * tile, bx + (cx + 1) * tile, by + (cy + 1) * tile, col);
			}
		}
		// path edges
		for (int cx = 0; cx < TdMap.COLS; cx++) {
			for (int cy = 0; cy < TdMap.ROWS; cy++) {
				if (!m.isPath(cx, cy)) continue;
				int x0 = bx + cx * tile, y0 = by + cy * tile;
				if (!m.isPath(cx, cy - 1)) g.fill(x0, y0, x0 + tile, y0 + 1, m.pathEdge);
				if (!m.isPath(cx, cy + 1)) g.fill(x0, y0 + tile - 1, x0 + tile, y0 + tile, m.pathEdge);
				if (!m.isPath(cx - 1, cy)) g.fill(x0, y0, x0 + 1, y0 + tile, m.pathEdge);
				if (!m.isPath(cx + 1, cy)) g.fill(x0 + tile - 1, y0, x0 + tile, y0 + tile, m.pathEdge);
			}
		}
		// start / end markers
		float[] sp = m.posAt(0), ep = m.posAt(m.length);
		g.fill(Math.round(sx(sp[0])) - 2, Math.round(sy(sp[1])) - 2, Math.round(sx(sp[0])) + 2, Math.round(sy(sp[1])) + 2, 0xFF66FF66);
		g.fill(Math.round(sx(ep[0])) - 2, Math.round(sy(ep[1])) - 2, Math.round(sx(ep[0])) + 2, Math.round(sy(ep[1])) + 2, 0xFFFF5555);

		int clipX0 = bx, clipY0 = Math.max(py + topH, by - tile), clipX1 = bx + tile * TdMap.COLS, clipY1 = by + tile * TdMap.ROWS;
		float anim = game.time * 20f;

		// towers
		TdGame.Tower hoverTower = null;
		for (TdGame.Tower t : game.towers) {
			float cxp = sx(t.cx()), cyp = sy(t.ty + 0.92f);
			float scale = tile * 0.42f;
			String key = MobModels.keyFor(t.kind);
			boolean drawn = MobModels.draw(g, key, cxp, cyp, scale, anim + t.tx * 7, false, clipX0, clipY0, clipX1, clipY1);
			if (!drawn) {
				fallbackMob(g, t.kind.color, cxp, cyp, tile * 0.7f);
			}
			// level pips
			for (int l = 0; l < t.level; l++) {
				g.fill(bx + t.tx * tile + 2 + l * 3, by + (t.ty + 1) * tile - 3, bx + t.tx * tile + 4 + l * 3, by + (t.ty + 1) * tile - 1, Ui.C_WARN);
			}
			if (t == selected) {
				outline(g, bx + t.tx * tile, by + t.ty * tile, tile, tile, Ui.C_ACCENT);
			}
			if (hover(bx + t.tx * tile, by + t.ty * tile, tile, tile)) {
				hoverTower = t;
			}
		}

		// enemies (draw back-to-front by y)
		List<TdGame.Enemy> sorted = new ArrayList<>(game.enemies);
		sorted.sort((a, b) -> Float.compare(m.posAt(a.dist)[1], m.posAt(b.dist)[1]));
		for (TdGame.Enemy e : sorted) {
			float[] p = m.posAt(e.dist);
			float cxp = sx(p[0]), feet = sy(p[1]) + tile * 0.35f;
			float scale = tile * (e.kind.boss() ? 0.40f : 0.36f);
			String key = MobModels.keyFor(e.kind);
			if (e.rush) {
				outline(g, Math.round(cxp - tile * 0.45f), Math.round(feet - tile * 0.9f), Math.round(tile * 0.9f), Math.round(tile * 0.95f), 0xFFFF4040);
			}
			if (!MobModels.draw(g, key, cxp, feet, scale, anim + e.id * 3, e.hurtFlash > 0, clipX0, clipY0, clipX1, clipY1)) {
				fallbackMob(g, e.kind.color, cxp, feet, tile * 0.6f);
			}
			// health bar
			int bw = Math.max(8, Math.round(tile * 0.8f));
			int hx = Math.round(cxp - bw / 2f), hy = Math.round(feet - MobModels.modelHeight(key) * scale) - 2;
			hy = Math.max(clipY0, hy);
			g.fill(hx, hy, hx + bw, hy + 2, 0xFF300000);
			int fw = Math.round(bw * Math.max(0, e.hp / e.maxHp));
			g.fill(hx, hy, hx + fw, hy + 2, e.hp / e.maxHp > 0.5f ? 0xFF40D040 : e.hp / e.maxHp > 0.25f ? 0xFFE0C020 : 0xFFE03030);
			if (e.slowed()) g.fill(hx, hy + 2, hx + 2, hy + 4, 0xFF80D0FF);
			if (e.burning()) g.fill(hx + bw - 2, hy + 2, hx + bw, hy + 4, 0xFFFF8020);
		}

		// shots
		for (TdGame.Shot s : game.shots) {
			float f = Math.min(1f, s.age / s.life);
			int col = switch (s.kind) {
				case SNOW_GOLEM -> 0xFFE0F4FF;
				case SKELETON_ARCHER -> 0xFFD0B080;
				case IRON_GOLEM -> 0x90FFFFFF;
				case BLAZE -> 0xFFFF9020;
				case EVOKER -> 0xFFC0A0FF;
			};
			if (s.kind == TowerKind.IRON_GOLEM || s.kind == TowerKind.EVOKER) {
				int r = Math.round(s.aoe * tile * (0.5f + 0.5f * f));
				int cxp = Math.round(sx(s.x1)), cyp = Math.round(sy(s.y1));
				ring(g, cxp, cyp, r, col);
			} else {
				int x = Math.round(sx(s.x0 + (s.x1 - s.x0) * f)), y = Math.round(sy(s.y0 + (s.y1 - s.y0) * f) - tile * 0.4f);
				g.fill(x - 1, y - 1, x + 2, y + 2, col);
			}
		}
		for (TdGame.Popup p : game.popups) {
			int x = Math.round(sx(p.x)), y = Math.round(sy(p.y) - tile * 0.8f - p.age * 10);
			g.text(font, p.text, x - font.width(p.text) / 2, y, p.color, true);
		}

		// range ring for selected / hovered tower, or placement preview
		TdGame.Tower ringT = selected != null ? selected : hoverTower;
		if (ringT != null) {
			ring(g, Math.round(sx(ringT.cx())), Math.round(sy(ringT.cy())), Math.round(ringT.range() * tile), 0xC0FFFFFF);
		}
		int htx = (int) Math.floor((mouseX - bx) / (float) tile), hty = (int) Math.floor((mouseY - by) / (float) tile);
		boolean onBoard = mouseX >= bx && mouseY >= by && htx < TdMap.COLS && hty < TdMap.ROWS;
		if (placing != null && onBoard) {
			boolean ok = game.canBuild(htx, hty) && game.emeralds >= placing.cost;
			outline(g, bx + htx * tile, by + hty * tile, tile, tile, ok ? Ui.C_GOOD : Ui.C_BAD);
			ring(g, bx + htx * tile + tile / 2, by + hty * tile + tile / 2, Math.round(placing.range * tile), ok ? 0xC080FF80 : 0xC0FF8080);
			final TowerKind pk = placing;
			final int fx = htx, fy = hty;
			addHit(bx + htx * tile, by + hty * tile, tile, tile, () -> {
				if (game.build(pk, fx, fy)) {
					sound(0);
				} else {
					sound(1);
					toast(game.emeralds < pk.cost ? "Not enough Emeralds" : "Can't build there");
				}
			}, () -> placing = null);
		} else if (onBoard) {
			final int fx = htx, fy = hty;
			addHit(bx + htx * tile, by + hty * tile, tile, tile, () -> {
				TdGame.Tower t = game.towerAt(fx, fy);
				selected = t;
			}, null);
		}

		drawSide(g);
		drawBanners(g);
	}

	private void fallbackMob(GuiGraphicsExtractor g, int color, float cx, float feet, float size) {
		int s = Math.max(3, Math.round(size));
		int x = Math.round(cx - s / 2f), y = Math.round(feet - s);
		Ui.rrb(g, x, y, s, s, 2, color, 0xFF000000);
		g.fill(x + s / 4, y + s / 3, x + s / 4 + 2, y + s / 3 + 2, 0xFF000000);
		g.fill(x + s - s / 4 - 2, y + s / 3, x + s - s / 4, y + s / 3 + 2, 0xFF000000);
	}

	private void outline(GuiGraphicsExtractor g, int x, int y, int w, int h, int col) {
		g.fill(x, y, x + w, y + 1, col);
		g.fill(x, y + h - 1, x + w, y + h, col);
		g.fill(x, y, x + 1, y + h, col);
		g.fill(x + w - 1, y, x + w, y + h, col);
	}

	private void ring(GuiGraphicsExtractor g, int cx, int cy, int r, int col) {
		if (r <= 0) return;
		int steps = Math.max(24, r * 2);
		for (int i = 0; i < steps; i++) {
			double a = i * Math.PI * 2 / steps;
			int x = cx + (int) Math.round(Math.cos(a) * r), y = cy + (int) Math.round(Math.sin(a) * r);
			g.fill(x, y, x + 1, y + 1, col);
		}
	}

	private void drawSide(GuiGraphicsExtractor g) {
		int x = sideX, y = py + topH + 4, w = sideW, h = ph - topH - 9;
		Ui.rrb(g, x, y, w, h, 4, Ui.C_CARD, Ui.C_CARD_BORDER);
		int cy = y + 4;
		if (selected != null && game.towers.contains(selected)) {
			TdGame.Tower t = selected;
			g.text(font, t.kind.label + "  Lv." + t.level, x + 5, cy, Ui.C_TEXT, false);
			cy += 11;
			g.text(font, String.format("Damage %.0f  Range %.1f", t.damage(), t.range()), x + 5, cy, Ui.C_SUB, false);
			cy += 10;
			g.text(font, "Kills " + t.kills, x + 5, cy, Ui.C_SUB, false);
			cy += 12;
			int uc = t.kind.upgradeCost(t.level);
			String ul = uc < 0 ? "Max Level" : "Upgrade \u25C6" + uc;
			button(g, x + 4, cy, w - 8, 14, ul, uc >= 0 && game.emeralds >= uc && !game.over(), uc >= 0, () -> {
				if (game.upgrade(t)) sound(4); else sound(1);
			});
			cy += 17;
			button(g, x + 4, cy, w - 8, 14, "Sell +\u25C6" + game.sellValue(t), !game.over(), false, () -> {
				game.sell(t);
				selected = null;
			});
			cy += 17;
			button(g, x + 4, cy, w - 8, 12, "Deselect", true, false, () -> selected = null);
			cy += 16;
		} else {
			g.text(font, "Towers (1-5)", x + 5, cy, Ui.C_SUB, false);
			cy += 11;
			int rowH = 17;
			for (TowerKind k : TowerKind.values()) {
				boolean sel = placing == k;
				boolean afford = game.emeralds >= k.cost;
				boolean hov = hover(x + 3, cy, w - 6, rowH - 1);
				Ui.rrb(g, x + 3, cy, w - 6, rowH - 1, 3, sel ? 0xFF2A3A5A : hov ? 0xFF222230 : 0xFF1C1C26, sel ? Ui.C_ACCENT : Ui.C_CARD_BORDER);
				float ms = k == TowerKind.IRON_GOLEM ? 6.0f : Math.min(7.5f, rowH * 0.43f);
				if (!MobModels.draw(g, MobModels.keyFor(k), x + 12, cy + rowH - 3, ms, game.time * 20f, false, x + 4, cy + 1, x + 19, cy + rowH - 1)) {
					g.fill(x + 7, cy + 4, x + 15, cy + 12, k.color);
				}
				g.text(font, k.label, x + 20, cy + 4, afford ? Ui.C_TEXT : Ui.C_SUB, false);
				String c = "\u25C6" + k.cost;
				g.text(font, c, x + w - 6 - font.width(c), cy + 4, afford ? Ui.C_GOOD : Ui.C_BAD, false);
				final TowerKind kk = k;
				addHit(x + 3, cy, w - 6, rowH - 1, () -> { placing = placing == kk ? null : kk; selected = null; sound(0); }, null);
				cy += rowH;
			}
			if (placing != null && h > 200) {
				for (String line : wrapText(placing.desc, w - 10)) {
					g.text(font, line, x + 5, cy, Ui.C_SUB, false);
					cy += 9;
				}
				cy += 2;
			}
		}

		// wave controls
		int bottom = y + h - 4;
		int byy = bottom - 14;
		if (game.phase == TdGame.Phase.PREP && !game.over()) {
			button(g, x + 4, byy, w - 8, 14, "Start Wave " + game.nextWaveNumber() + " (" + (int) Math.ceil(game.prepTimer) + "s)", true, true, game::startWave);
		} else if (game.phase == TdGame.Phase.WAVE) {
			String s = "Enemies left: " + game.enemiesLeftInWave();
			g.text(font, s, x + 5, byy + 3, Ui.C_SUB, false);
		}
		// next wave preview
		int pv = byy - 22;
		if (versus) {
			pv = drawVersusPanel(g, x, cy + 2, w, byy - 4);
		}
		if (!versus && pv > cy) {
			int nw = game.phase == TdGame.Phase.PREP ? game.nextWaveNumber() : game.wave + 1;
			if (game.endless || nw <= Waves.HANDCRAFTED) {
				g.text(font, "Next: Wave " + nw, x + 5, pv, Ui.C_SUB, false);
				int mx0 = x + 5;
				for (EnemyKind k : Waves.preview(nw)) {
					if (!MobModels.draw(g, MobModels.keyFor(k), mx0 + 6, pv + 20, 5f, game.time * 20f, false, 0, 0, 0, 0)) {
						g.fill(mx0 + 2, pv + 11, mx0 + 10, pv + 19, k.color);
					}
					mx0 += 13;
				}
			}
		}
	}

	private int drawVersusPanel(GuiGraphicsExtractor g, int x, int top, int w, int bottom) {
		Online.Opponent m = Online.match;
		if (m == null) {
			g.text(font, "Match ended", x + 5, top, Ui.C_SUB, false);
			return top + 12;
		}
		g.text(font, "vs " + m.name, x + 5, top, Ui.C_WARN, false);
		g.text(font, "Wave " + m.wave + "  \u2665" + m.lives + "  " + m.score + " pts", x + 5, top + 10, Ui.C_SUB, false);
		int cy = top + 21;
		g.text(font, "Send Rush Mobs:", x + 5, cy, Ui.C_SUB, false);
		cy += 10;
		for (RushKind r : RushKind.values()) {
			if (cy + 13 > bottom) break;
			boolean ok = game.emeralds >= r.cost && !game.over() && m.state == 0 && result == 0;
			button(g, x + 4, cy, w - 8, 12, r.label + " \u25C6" + r.cost, ok, false, () -> {
				if (Online.sendRush(r, game)) toast("Sent " + r.label + " to " + m.name);
			});
			cy += 14;
		}
		return bottom + 1;
	}

	private List<String> wrapText(String s, int maxW) {
		List<String> out = new ArrayList<>();
		StringBuilder cur = new StringBuilder();
		for (String word : s.split(" ")) {
			String t = cur.length() == 0 ? word : cur + " " + word;
			if (font.width(t) > maxW && cur.length() > 0) {
				out.add(cur.toString());
				cur = new StringBuilder(word);
			} else {
				cur = new StringBuilder(t);
			}
		}
		if (cur.length() > 0) out.add(cur.toString());
		return out;
	}

	private void drawBanners(GuiGraphicsExtractor g) {
		int cx = bx + tile * TdMap.COLS / 2;
		if (game.paused && !game.over()) {
			String s = "PAUSED";
			g.text(font, s, cx - font.width(s) / 2, by + tile * TdMap.ROWS / 2 - 4, Ui.C_WARN, true);
		}
		if (versus && game.incomingRushCount() > 0) {
			String s = "Incoming rush mobs: " + game.incomingRushCount();
			g.text(font, s, bx + 4, by + 3, Ui.C_BAD, true);
		}
		boolean finished = result != 0 || (!versus && game.over());
		if (!finished) {
			return;
		}
		hits.clear();
		int w = Math.min(240, pw - 40), h = 70;
		int x = px + (pw - w) / 2, y = py + (ph - h) / 2;
		Ui.rrb(g, x, y, w, h, 6, 0xF814141C, result == 1 ? Ui.C_GOOD : Ui.C_BAD);
		String title = result == 1 ? "VICTORY" : "DEFEAT";
		g.text(font, title, x + (w - font.width(title)) / 2, y + 8, result == 1 ? Ui.C_GOOD : Ui.C_BAD, false);
		List<String> lines = wrapText(resultText, w - 12);
		int ly = y + 21;
		for (String l : lines) {
			g.text(font, l, x + (w - font.width(l)) / 2, ly, Ui.C_TEXT, false);
			ly += 10;
		}
		String st = "Score " + game.score + "   Kills " + game.kills;
		g.text(font, st, x + (w - font.width(st)) / 2, y + 42, Ui.C_SUB, false);
		button(g, x + 8, y + h - 18, (w - 24) / 2, 13, "Play Again", true, true, () -> {
			if (versus) {
				Online.endMatch();
				MobTowerDefenseClient.clearVersus();
			}
			view = View.LOBBY;
			lobbyTab = versus ? 1 : 0;
			versus = false;
			result = 0;
		});
		button(g, x + 16 + (w - 24) / 2, y + h - 18, (w - 24) / 2, 13, "Close", true, false, this::onClose);
	}
}
