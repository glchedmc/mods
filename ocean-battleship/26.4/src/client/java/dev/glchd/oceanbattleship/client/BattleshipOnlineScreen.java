package dev.glchd.oceanbattleship.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.glchd.oceanbattleship.client.ui.Ui;
import dev.glchd.oceanbattleship.core.BattleshipConfig;
import dev.glchd.oceanbattleship.core.Board;
import dev.glchd.oceanbattleship.core.OnlineMatch;
import dev.glchd.oceanbattleship.core.ShipType;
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

/** Online 1v1 lobby (queue, challenges, player list) and the 1v1 match board. */
public final class BattleshipOnlineScreen extends Screen {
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
	
	public BattleshipOnlineScreen(@Nullable Screen parent) {
		super(Component.literal("Ocean Battleship Online"));
		this.parent = parent;
	}

	public void refresh() {
	}

	private BattleshipConfig cfg() {
		return OceanBattleshipClient.config();
	}

	private void click() {
		if (!cfg().sounds) return;
		try { Ver.ui(SoundEvents.UI_BUTTON_CLICK.value(), 1.1f, 0.35f); } catch (Exception ignored) { }
	}

	private void showToast(String s) {
		toast = s;
		toastUntil = System.currentTimeMillis() + 2200;
	}

	private boolean racing() {
		return BattleshipOnline.match != null;
	}

	@Override
	public boolean isPauseScreen() { return false; }

	@Override
	public void onClose() {
		Minecraft.getInstance().gui.setScreen(parent != null ? parent : new BattleshipScreen(null));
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
		pw = Math.min(470, width - 8);
		ph = Math.min(318, height - 6);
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
		g.text(font, "Ocean Battleship", px + 10, py + 8, Ui.C_TEXT, false);
		g.text(font, "Online 1v1", px + 16 + font.width("Ocean Battleship"), py + 8, Ui.C_ACCENT, false);
		int rx = px + pw - 8;
		rx -= 16;
		button(g, rx, py + 5, 16, 15, "X", this::onClose, 0);
		int bw = font.width("Back to Solo") + 10;
		rx -= bw + 4;
		button(g, rx, py + 5, bw, 15, "Back to Solo", this::onClose, 0);
		if (racing()) {
			bw = font.width("Leave Match") + 10;
			rx -= bw + 4;
			button(g, rx, py + 5, bw, 15, "Leave Match", () -> { BattleshipOnline.leave(); }, 3);
		}
		g.fill(px + 8, py + 23, px + pw - 8, py + 24, 0xFF23232F);
	}

	private void drawLobby(GuiGraphicsExtractor g) {
		int y = py + 30;
		if (!GameNet.online()) {
			g.text(font, "Join a multiplayer server to battle other players.", px + 10, y, Ui.C_WARN, false);
		} else {
			g.text(font, "Play 1v1 against another player with the mod: place privately, then take turns firing.", px + 10, y, Ui.C_SUB, false);
		}
		y += 14;
		int bw = (pw - 28) / 2;
		if (Online.queued) {
			String dots = ".".repeat((int) ((System.currentTimeMillis() / 400) % 4));
			button(g, px + 10, y, bw, 18, "Searching Queue" + dots + " (" + Online.queueSeconds() + "s)", () -> { }, 1);
			button(g, px + 18 + bw, y, bw, 18, "Cancel", () -> { Online.cancelQueue(); click(); }, 3);
		} else {
			button(g, px + 10, y, bw, 18, "Join Queue", GameNet.online() ? () -> { Online.joinQueue(); click(); } : null, 2);
			button(g, px + 18 + bw, y, bw, 18, "Find Mod Users", GameNet.online() ? () -> { Online.pingAll(); click(); } : null, 0);
		}
		y += 24;
		if (!Online.status.isEmpty()) {
			g.text(font, trim(Online.status, pw - 20), px + 10, y, Ui.C_SUB, false);
		}
		y += 13;

		// Incoming / outgoing challenges
		for (Online.Invite inv : new ArrayList<>(Online.incoming)) {
			Ui.rrb(g, px + 10, y, pw - 20, 20, 4, 0xFF1E2A1E, Ui.C_GOOD);
			g.text(font, trim(inv.player + (inv.rematch ? " wants a rematch" : " challenges you!"), pw - 130), px + 16, y + 6, Ui.C_TEXT, false);
			button(g, px + pw - 112, y + 2, 48, 16, "Accept", () -> { Online.accept(inv); click(); }, 2);
			button(g, px + pw - 60, y + 2, 48, 16, "Decline", () -> { Online.decline(inv); click(); }, 3);
			y += 24;
		}
		for (Online.Invite inv : new ArrayList<>(Online.outgoing)) {
			Ui.rrb(g, px + 10, y, pw - 20, 20, 4, Ui.C_CARD, Ui.C_CARD_BORDER);
			g.text(font, trim("Waiting for " + inv.player + " to accept...", pw - 90), px + 16, y + 6, Ui.C_SUB, false);
			button(g, px + pw - 64, y + 2, 52, 16, "Cancel", () -> { Online.cancelChallenge(inv); click(); }, 3);
			y += 24;
		}

		g.text(font, "Players online (Challenge Player)", px + 10, y, Ui.C_TEXT, false);
		y += 12;
		List<String> names = GameNet.online() ? GameNet.onlineNames() : List.of();
		int bottom = py + ph - 8;
		int rows = Math.max(1, (bottom - y) / 18);
		if (names.isEmpty()) {
			g.text(font, GameNet.online() ? "No other players online." : "Not on a server.", px + 10, y + 2, Ui.C_SUB, false);
		}
		playerScroll = Math.min(playerScroll, Math.max(0, names.size() - rows));
		for (int i = playerScroll; i < names.size() && i < playerScroll + rows; i++) {
			String n = names.get(i);
			Ui.rrb(g, px + 10, y, pw - 20, 16, 3, Ui.C_CARD, Ui.C_CARD_BORDER);
			g.text(font, n, px + 16, y + 4, Ui.C_TEXT, false);
			boolean known = Online.knows(n);
			String badge = known ? "has mod" : "?";
			g.text(font, badge, px + pw - 100 - font.width(badge), y + 4, known ? Ui.C_GOOD : Ui.C_SUB, false);
			button(g, px + pw - 92, y + 1, 70, 14, "Challenge", Online.queued ? null : () -> { Online.challenge(n, false); click(); }, 1);
			y += 18;
		}
	}

	private String trim(String s, int w) {
		return font.width(s) <= w ? s : font.plainSubstrByWidth(s, w - 6) + "..";
	}

	private ShipType selected = ShipType.GALLEON;
	private boolean horizontal = true;
	private int hoverCol = -1, hoverRow = -1;

	@Override
	public boolean keyPressed(KeyEvent event) {
		int k = event.key();
		if (k == InputConstants.KEY_ESCAPE) {
			onClose();
			return true;
		}
		if (k == InputConstants.KEY_R && racing() && BattleshipOnline.match.phase == OnlineMatch.Phase.PLACEMENT) {
			horizontal = !horizontal;
			click();
			return true;
		}
		return super.keyPressed(event);
	}

	private ShipType nextUnplaced(Board b) {
		for (ShipType t : ShipType.values()) if (!b.isPlaced(t)) return t;
		return null;
	}

	private void placeAt(int col, int row) {
		OnlineMatch m = BattleshipOnline.match;
		if (m == null || m.phase != OnlineMatch.Phase.PLACEMENT) return;
		Board b = m.mine;
		int occ = b.shipIndexAt(Board.cell(col, row));
		if (occ >= 0 && ShipType.values()[occ] != selected) {
			selected = ShipType.values()[occ];
			horizontal = b.ship(selected).horizontal;
			click();
			return;
		}
		ShipType t = selected;
		if (b.isPlaced(t) && occ != t.ordinal()) {
			ShipType n = nextUnplaced(b);
			if (n != null) t = n;
		}
		if (b.place(t, col, row, horizontal)) {
			selected = t;
			ShipType n = nextUnplaced(b);
			if (n != null) selected = n;
			click();
		} else {
			try { Ver.ui(SoundEvents.NOTE_BLOCK_BASS.value(), 0.7f, 0.45f); } catch (Exception ignored) { }
		}
	}

	/** kind: 0 own board (placement or battle), 1 enemy waters. */
	private void grid(GuiGraphicsExtractor g, OnlineMatch m, int gx, int gy, int cs, int kind) {
		var c = cfg();
		int ocean = Ui.withAlpha(c.oceanColor, 255);
		int ship = Ui.withAlpha(c.shipColor, 255);
		int hit = Ui.withAlpha(c.hitColor, 255);
		int ox = gx + cs, oy = gy + cs;
		for (int i = 0; i < 10; i++) {
			String col = String.valueOf((char) ('A' + i));
			g.text(font, col, ox + i * cs + (cs - font.width(col)) / 2, gy + (cs - 8) / 2, Ui.C_SUB, false);
			String row = String.valueOf(i + 1);
			g.text(font, row, gx + cs - font.width(row) - 2, oy + i * cs + (cs - 8) / 2, Ui.C_SUB, false);
		}
		Board b = m.mine;
		boolean placing = kind == 0 && m.phase == OnlineMatch.Phase.PLACEMENT;
		hoverCol = -1;
		hoverRow = -1;
		for (int r = 0; r < 10; r++) {
			for (int cc = 0; cc < 10; cc++) {
				int x = ox + cc * cs, y = oy + r * cs;
				int cell = Board.cell(cc, r);
				boolean hov = mouseX >= x && mouseX < x + cs && mouseY >= y && mouseY < y + cs;
				if (hov && placing) { hoverCol = cc; hoverRow = r; }
				g.fill(x, y, x + cs - 1, y + cs - 1, ((cc + r) & 1) == 0 ? ocean : Ui.mix(ocean, 0xFF000000, 0.18f));
				if (kind == 0) {
					if (b.hasShip(cell)) {
						Board.Ship s = b.ships().get(b.shipIndexAt(cell));
						g.fill(x + 2, y + 2, x + cs - 2, y + cs - 2, ship);
						if (s.isSunk()) g.fill(x + 1, y + 1, x + cs - 1, y + cs - 1, Ui.withAlpha(0x8B1E1E, 110));
					}
					int shot = b.shotAt(cell);
					if (shot == Board.MISS) splash(g, x, y, cs);
					else if (shot == Board.HIT) burst(g, x, y, cs, hit);
				} else {
					int v = m.enemy[cell];
					if (v == 1) splash(g, x, y, cs);
					else if (v == 2 || v == 3) {
						burst(g, x, y, cs, hit);
						if (v == 3) {
							g.fill(x + 1, y + 1, x + cs - 1, y + 2, 0xFFFF3B3B);
							g.fill(x + 1, y + cs - 2, x + cs - 1, y + cs - 1, 0xFFFF3B3B);
							g.fill(x + 1, y + 1, x + 2, y + cs - 1, 0xFFFF3B3B);
							g.fill(x + cs - 2, y + 1, x + cs - 1, y + cs - 1, 0xFFFF3B3B);
						}
					}
					if (hov && m.canFire(cell)) {
						g.fill(x, y, x + cs - 1, y + cs - 1, 0x44FFFFFF);
					}
					final int fc = cell;
					if (m.canFire(cell)) hits.add(new Hit(x, y, cs, cs, () -> { BattleshipOnline.fire(fc); click(); }));
				}
			}
		}
		if (placing && hoverCol >= 0) {
			ShipType t = selected;
			if (b.isPlaced(t) && b.shipIndexAt(Board.cell(hoverCol, hoverRow)) != t.ordinal()) {
				ShipType n = nextUnplaced(b);
				if (n != null) t = n;
			}
			boolean ok = b.canPlace(t, hoverCol, hoverRow, horizontal) || b.shipIndexAt(Board.cell(hoverCol, hoverRow)) >= 0;
			for (int cell : Board.cellsFor(t, hoverCol, hoverRow, horizontal)) {
				if (cell < 0) continue;
				int x = ox + Board.col(cell) * cs, y = oy + Board.row(cell) * cs;
				g.fill(x, y, x + cs - 1, y + cs - 1, ok ? 0x5533FF66 : 0x55FF3333);
			}
		}
		if (placing) {
			for (int r = 0; r < 10; r++) for (int cc = 0; cc < 10; cc++) {
				int x = ox + cc * cs, y = oy + r * cs;
				final int fc = cc, fr = r;
				hits.add(new Hit(x, y, cs, cs, () -> placeAt(fc, fr)));
			}
		}
	}

	private void splash(GuiGraphicsExtractor g, int x, int y, int cs) {
		int cx = x + cs / 2, cy = y + cs / 2;
		int s = Math.max(1, cs / 6);
		g.fill(cx - s, cy - s, cx + s + 1, cy + s + 1, 0xFFD8F1FF);
	}

	private void burst(GuiGraphicsExtractor g, int x, int y, int cs, int hit) {
		int cx = x + cs / 2, cy = y + cs / 2;
		int s = Math.max(2, cs / 3);
		g.fill(cx - s, cy - 1, cx + s + 1, cy + 2, hit);
		g.fill(cx - 1, cy - s, cx + 2, cy + s + 1, hit);
	}

	private void drawRace(GuiGraphicsExtractor g) {
		OnlineMatch m = BattleshipOnline.match;
		int top = py + 27;
		int bottom = py + ph - 8;
		int cs = Math.max(8, Math.min((pw / 2 - 16) / 11, (bottom - top - 14) / 11));
		int gridW = 11 * cs;
		int gy = top + 12;
		int lx = px + 8;
		int rx = px + pw - 8 - gridW;
		boolean placement = m.phase == OnlineMatch.Phase.PLACEMENT;
		g.text(font, placement ? "Your Fleet (place privately)" : "Your Fleet", lx + cs, top + 1, Ui.C_TEXT, false);
		grid(g, m, lx, gy, cs, 0);
		if (placement) {
			int sx = lx + gridW + 12;
			int sw = px + pw - 8 - sx;
			int y = top + 2;
			g.text(font, "Ships  -  vs " + m.opponent, sx, y, Ui.C_TEXT, false);
			y += 12;
			Board b = m.mine;
			for (ShipType t : ShipType.values()) {
				boolean placed = b.isPlaced(t);
				boolean sel = t == selected;
				boolean hov = mouseX >= sx && mouseX < sx + sw && mouseY >= y && mouseY < y + 16;
				Ui.rrb(g, sx, y, sw, 16, 3, sel ? 0xFF26365A : hov ? 0xFF20202C : 0xFF181821, sel ? Ui.C_ACCENT : 0xFF2A2A3A);
				g.text(font, t.label, sx + 5, y + 4, placed ? Ui.C_GOOD : Ui.C_TEXT, false);
				String st = placed ? "set" : String.valueOf(t.length);
				g.text(font, st, sx + sw - font.width(st) - 4, y + 4, placed ? Ui.C_GOOD : Ui.C_SUB, false);
				final ShipType ft = t;
				hits.add(new Hit(sx, y, sw, 16, () -> {
					selected = ft;
					if (b.isPlaced(ft)) horizontal = b.ship(ft).horizontal;
					click();
				}));
				y += 19;
			}
			y += 3;
			int half = (sw - 4) / 2;
			button(g, sx, y, half, 16, "Rotate (R)", () -> { horizontal = !horizontal; click(); }, 0);
			button(g, sx + half + 4, y, sw - half - 4, 16, horizontal ? "Horizontal" : "Vertical", () -> { horizontal = !horizontal; click(); }, 0);
			y += 19;
			button(g, sx, y, half, 16, "Auto-Place", () -> { b.autoPlace(new java.util.Random()); click(); }, 0);
			button(g, sx + half + 4, y, sw - half - 4, 16, "Clear", () -> { b.clear(); selected = ShipType.GALLEON; click(); }, 0);
			y += 22;
			button(g, sx, y, sw, 18, b.allPlaced() ? "Ready" : "Place all 5 ships", b.allPlaced() ? () -> { BattleshipOnline.ready(); click(); } : null, 2);
			y += 22;
			g.text(font, m.theirReady ? m.opponent + " is ready." : trim(m.opponent + " is placing...", sw), sx, y, Ui.C_SUB, false);
			return;
		}
		if (m.phase == OnlineMatch.Phase.WAITING) {
			g.text(font, "Enemy Waters", rx + cs, top + 1, Ui.C_TEXT, false);
			grid(g, m, rx, gy, cs, 1);
			String s = "Ready! Waiting for " + m.opponent + " to finish placing...";
			g.text(font, s, px + (pw - font.width(s)) / 2, bottom - 10, Ui.C_WARN, false);
			return;
		}
		g.text(font, "Enemy Waters (" + m.opponent + ")", rx + cs, top + 1, Ui.C_TEXT, false);
		grid(g, m, rx, gy, cs, 1);
		String status;
		int col;
		if (m.phase == OnlineMatch.Phase.OVER) {
			status = m.iWon ? "Victory!" : "Defeat";
			col = m.iWon ? Ui.C_GOOD : Ui.C_BAD;
		} else {
			status = m.myTurn ? (m.pendingShot ? "Waiting for result..." : "Your shot") : m.opponent + "'s turn";
			col = m.myTurn ? Ui.C_GOOD : Ui.C_SUB;
		}
		int mx0 = lx + gridW + 4;
		int mw = rx - 4 - mx0;
		int y = gy + cs;
		if (mw > 20) {
			g.text(font, trim(status, mw), mx0 + (mw - font.width(trim(status, mw))) / 2, y, col, false);
		}
		String msg = m.message == null ? "" : m.message;
		// message under grids if there is room
		int my2 = gy + 11 * cs + 2;
		if (my2 < bottom - 8) {
			g.text(font, trim(msg, pw - 20), px + 10, my2, Ui.C_SUB, false);
		}
		if (m.phase == OnlineMatch.Phase.OVER) {
			int bw = 80;
			String lab = m.rematchAskedByThem ? "Accept Rematch" : m.rematchAskedByMe ? "Rematch sent" : "Rematch";
			button(g, px + (pw - bw * 2 - 6) / 2, bottom - 20, bw, 16, lab, m.opponentLeft || m.rematchAskedByMe ? null : () -> { BattleshipOnline.rematch(); click(); }, 2);
			button(g, px + (pw - bw * 2 - 6) / 2 + bw + 6, bottom - 20, bw, 16, "Back to Lobby", () -> { BattleshipOnline.leave(); click(); }, 0);
			if (m.rematchAskedByThem && !m.opponentLeft) {
				String s = m.opponent + " wants a rematch!";
				g.text(font, s, px + (pw - font.width(s)) / 2, bottom - 32, Ui.C_WARN, false);
			}
		}
	}
}
