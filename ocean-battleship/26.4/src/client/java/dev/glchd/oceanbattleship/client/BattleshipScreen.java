package dev.glchd.oceanbattleship.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.glchd.oceanbattleship.client.ui.Ui;
import dev.glchd.oceanbattleship.core.BattleshipConfig;
import dev.glchd.oceanbattleship.core.BattleshipGame;
import dev.glchd.oceanbattleship.core.Board;
import dev.glchd.oceanbattleship.core.Difficulty;
import dev.glchd.oceanbattleship.core.ShipType;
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

/** Ocean Battleship game screen: placement phase and battle phase, in the dark GLCHD UI theme. */
public final class BattleshipScreen extends Screen {
	private static final class Hit {
		final int x, y, w, h;
		final Runnable action;
		final @Nullable Runnable rightAction;
		Hit(int x, int y, int w, int h, Runnable action) { this(x, y, w, h, action, null); }
		Hit(int x, int y, int w, int h, Runnable action, @Nullable Runnable rightAction) {
			this.x = x; this.y = y; this.w = w; this.h = h; this.action = action; this.rightAction = rightAction;
		}
		boolean contains(double mx, double my) {
			return mx >= x && mx < x + w && my >= y && my < y + h;
		}
	}

	private final @Nullable Screen parent;
	private final List<Hit> hits = new ArrayList<>();
	private int px, py, pw, ph;
	private int mouseX, mouseY;

	// placement state
	private ShipType selected = ShipType.GALLEON;
	private boolean horizontal = true;
	private int hoverCol = -1, hoverRow = -1;

	// battle state
	private long aiTurnAt = 0L; // when > 0, the AI fires at this time

	public BattleshipScreen(@Nullable Screen parent) {
		super(Component.literal("Ocean Battleship"));
		this.parent = parent;
	}

	private BattleshipConfig cfg() { return OceanBattleshipClient.config(); }
	private BattleshipGame game() { return OceanBattleshipClient.game(); }

	private void sound(net.minecraft.sounds.SoundEvent s, float pitch, float vol) {
		if (!cfg().sounds) return;
		try { Ver.ui(s, pitch, vol); } catch (Exception ignored) {}
	}

	private void click() { sound(SoundEvents.UI_BUTTON_CLICK.value(), 1.1f, 0.35f); }

	// ---------------- placement ----------------

	private ShipType nextUnplaced(Board b) {
		for (ShipType t : ShipType.values()) if (!b.isPlaced(t)) return t;
		return null;
	}

	private void rotate() {
		horizontal = !horizontal;
		click();
	}

	private void placeAt(int col, int row) {
		BattleshipGame g = game();
		Board b = g.playerBoard();
		if (g.phase() != BattleshipGame.Phase.PLACEMENT) return;
		// clicking an already placed ship picks it up (selects it for moving)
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
		if (g.place(t, col, row, horizontal)) {
			selected = t;
			sound(SoundEvents.UI_BUTTON_CLICK.value(), 0.8f, 0.5f);
			ShipType n = nextUnplaced(b);
			if (n != null) selected = n;
		} else {
			sound(SoundEvents.NOTE_BLOCK_BASS.value(), 0.7f, 0.45f);
		}
	}

	// ---------------- battle ----------------

	private void fireAt(int cell) {
		BattleshipGame g = game();
		if (g.phase() != BattleshipGame.Phase.BATTLE || aiTurnAt > 0) return;
		Board.ShotOutcome o = g.playerFire(cell);
		if (o == null) return;
		if (o.sunk != null) sound(SoundEvents.GENERIC_EXPLODE.value(), 1.2f, 0.6f);
		else if (o.hit) sound(SoundEvents.NOTE_BLOCK_PLING.value(), 1.6f, 0.6f);
		else sound(SoundEvents.NOTE_BLOCK_HAT.value(), 0.8f, 0.5f);
		afterShot(g);
	}

	private void afterShot(BattleshipGame g) {
		if (g.phase() == BattleshipGame.Phase.OVER) {
			finish(g);
		} else if (g.playerTurnOver()) {
			aiTurnAt = System.currentTimeMillis() + 650L;
		}
	}

	private void finish(BattleshipGame g) {
		OceanBattleshipClient.recordIfFinished(g);
		if (g.playerWon()) sound(SoundEvents.UI_BUTTON_CLICK.value(), 1.5f, 0.7f);
		else sound(SoundEvents.NOTE_BLOCK_BASS.value(), 0.5f, 0.7f);
	}

	private void tickAi() {
		if (aiTurnAt > 0 && System.currentTimeMillis() >= aiTurnAt) {
			aiTurnAt = 0L;
			BattleshipGame g = game();
			List<Board.ShotOutcome> outs = g.aiTurn();
			boolean hit = false, sunk = false;
			for (Board.ShotOutcome o : outs) { hit |= o.hit; sunk |= o.sunk != null; }
			if (sunk) sound(SoundEvents.GENERIC_EXPLODE.value(), 0.9f, 0.6f);
			else if (hit) sound(SoundEvents.NOTE_BLOCK_PLING.value(), 1.1f, 0.6f);
			else if (!outs.isEmpty()) sound(SoundEvents.NOTE_BLOCK_HAT.value(), 0.6f, 0.5f);
			if (g.phase() == BattleshipGame.Phase.OVER) finish(g);
		}
	}

	private void newMatch() {
		OceanBattleshipClient.recordIfFinished(game());
		OceanBattleshipClient.newGame();
		selected = ShipType.GALLEON;
		aiTurnAt = 0L;
		click();
	}

	// ---------------- input ----------------

	@Override
	public boolean isPauseScreen() { return false; }

	@Override
	public void onClose() {
		OceanBattleshipClient.recordIfFinished(game());
		OceanBattleshipClient.saveConfig();
		Minecraft.getInstance().gui.setScreen(parent);
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		int k = event.key();
		if (k == InputConstants.KEY_ESCAPE) {
			onClose();
			return true;
		}
		if (k == InputConstants.KEY_R && game().phase() == BattleshipGame.Phase.PLACEMENT) {
			rotate();
			return true;
		}
		return super.keyPressed(event);
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		double mx = event.x(), my = event.y();
		boolean left = event.button() == InputConstants.MOUSE_BUTTON_LEFT;
		boolean right = event.button() == InputConstants.MOUSE_BUTTON_RIGHT;
		if (left || right) {
			for (int i = hits.size() - 1; i >= 0; i--) {
				Hit h = hits.get(i);
				if (h.contains(mx, my)) {
					if (left) h.action.run();
					else if (h.rightAction != null) h.rightAction.run();
					return true;
				}
			}
			if (right && game().phase() == BattleshipGame.Phase.PLACEMENT) {
				rotate();
				return true;
			}
		}
		return super.mouseClicked(event, doubleClick);
	}

	// ---------------- drawing ----------------

	@Override
	public void extractBackground(GuiGraphicsExtractor g) { int mx = g.mouseX(); int my = g.mouseY(); float a = g.partialTicks();
		mouseX = mx;
		mouseY = my;
		hits.clear();
		tickAi();
		BattleshipGame game = game();

		g.fill(0, 0, width, height, 0x99080810);
		pw = Math.min(470, width - 8);
		ph = Math.min(318, height - 6);
		px = (width - pw) / 2;
		py = (height - ph) / 2;
		Ui.rrb(g, px, py, pw, ph, 7, 0xFF101016, 0xFF2E2E3E);

		drawHeader(g, game);
		if (game.phase() == BattleshipGame.Phase.PLACEMENT) {
			drawPlacement(g, game);
		} else {
			drawBattle(g, game);
		}
		drawBottomBar(g, game);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g) {
		super.extractRenderState(g);
	}

	private int button(GuiGraphicsExtractor g, int x, int y, int w, int h, String label, @Nullable Runnable action, boolean accent, boolean selectedBtn) {
		boolean enabled = action != null;
		boolean hov = enabled && mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + h;
		int fill = selectedBtn ? Ui.C_ACCENT : accent ? 0xFF2F6B3A : 0xFF22222E;
		if (hov) fill = Ui.mix(fill, 0xFFFFFFFF, 0.15f);
		if (!enabled) fill = 0xFF1A1A22;
		Ui.rrb(g, x, y, w, h, 4, fill, selectedBtn || accent ? Ui.mix(fill, 0xFFFFFFFF, 0.25f) : 0xFF34344A);
		int col = enabled ? Ui.C_TEXT : 0xFF5A5A6C;
		g.text(font, label, x + (w - font.width(label)) / 2, y + (h - 8) / 2, col, false);
		if (enabled) hits.add(new Hit(x, y, w, h, action));
		return x + w;
	}

	private void drawHeader(GuiGraphicsExtractor g, BattleshipGame game) {
		g.text(font, "Ocean Battleship", px + 10, py + 8, Ui.C_TEXT, false);
		String phase = switch (game.phase()) {
			case PLACEMENT -> "Place your fleet";
			case BATTLE -> aiTurnAt > 0 ? "Enemy is firing..." : "Your turn" + (game.salvo() ? " (" + game.playerShotsLeft() + " shot" + (game.playerShotsLeft() == 1 ? "" : "s") + " left)" : "");
			case OVER -> game.playerWon() ? "Victory!" : "Defeat";
		};
		int pc = game.phase() == BattleshipGame.Phase.OVER ? (game.playerWon() ? Ui.C_GOOD : Ui.C_BAD) : Ui.C_SUB;
		g.text(font, phase, px + 16 + font.width("Ocean Battleship"), py + 8, pc, false);

		int rx = px + pw - 8;
		int bw = 14;
		rx -= bw;
		button(g, rx, py + 5, bw, 14, "X", this::onClose, false, false);
		bw = font.width("Settings") + 10;
		rx -= bw + 4;
		button(g, rx, py + 5, bw, 14, "Settings", () -> {
			OceanBattleshipClient.saveConfig();
			Minecraft.getInstance().gui.setScreen(new SettingsScreen(this));
		}, false, false);
		bw = font.width("New Match") + 10;
		rx -= bw + 4;
		button(g, rx, py + 5, bw, 14, "New Match", this::newMatch, false, false);
		bw = font.width("Online 1v1") + 10;
		rx -= bw + 4;
		button(g, rx, py + 5, bw, 14, Online.queued ? "Queue..." : "Online 1v1", () -> Minecraft.getInstance().gui.setScreen(new BattleshipOnlineScreen(this)), false, BattleshipOnline.match != null);
	}

	private int cellSize(int availW, int availH) {
		return Math.max(8, Math.min(availW / 11, availH / 11));
	}

	/** Draws a 10x10 grid with labels. mode: 0 placement (own ships), 1 own fleet in battle, 2 enemy waters. */
	private void drawGrid(GuiGraphicsExtractor g, Board b, int gx, int gy, int cs, int mode, BattleshipGame game) {
		BattleshipConfig c = cfg();
		int ocean = Ui.withAlpha(c.oceanColor, 255);
		int ocean2 = Ui.mix(ocean, 0xFF000000, 0.18f);
		int ship = Ui.withAlpha(c.shipColor, 255);
		int hit = Ui.withAlpha(c.hitColor, 255);
		int ox = gx + cs, oy = gy + cs;
		for (int i = 0; i < 10; i++) {
			String col = String.valueOf((char) ('A' + i));
			g.text(font, col, ox + i * cs + (cs - font.width(col)) / 2, gy + (cs - 8) / 2, Ui.C_SUB, false);
			String row = String.valueOf(i + 1);
			g.text(font, row, gx + cs - font.width(row) - 2, oy + i * cs + (cs - 8) / 2, Ui.C_SUB, false);
		}
		// hover preview cells
		boolean[] preview = new boolean[Board.CELLS];
		boolean previewValid = false;
		if (mode == 0) {
			hoverCol = -1;
			hoverRow = -1;
			for (int r = 0; r < 10; r++) {
				for (int cc = 0; cc < 10; cc++) {
					int x = ox + cc * cs, y = oy + r * cs;
					if (mouseX >= x && mouseX < x + cs && mouseY >= y && mouseY < y + cs) {
						hoverCol = cc;
						hoverRow = r;
					}
				}
			}
		}
		if (mode == 0 && hoverCol >= 0) {
			ShipType t = selected;
			int occ = b.shipIndexAt(Board.cell(hoverCol, hoverRow));
			if (!(occ >= 0 && ShipType.values()[occ] != t)) {
				previewValid = b.canPlace(t, hoverCol, hoverRow, horizontal);
				for (int i = 0; i < t.length; i++) {
					int cc = horizontal ? hoverCol + i : hoverCol;
					int rr = horizontal ? hoverRow : hoverRow + i;
					if (Board.inBounds(cc, rr)) preview[Board.cell(cc, rr)] = true;
				}
			}
		}
		for (int r = 0; r < 10; r++) {
			for (int cc = 0; cc < 10; cc++) {
				int cell = Board.cell(cc, r);
				int x = ox + cc * cs, y = oy + r * cs;
				int base = ((cc + r) & 1) == 0 ? ocean : ocean2;
				g.fill(x, y, x + cs, y + cs, base);
				g.fill(x, y, x + cs, y + 1, Ui.mix(base, 0xFF000000, 0.35f));
				g.fill(x, y, x + 1, y + cs, Ui.mix(base, 0xFF000000, 0.35f));

				int si = b.shipIndexAt(cell);
				boolean showShip = mode != 2 || (si >= 0 && b.ship(ShipType.values()[si]).isSunk()) || game.phase() == BattleshipGame.Phase.OVER && si >= 0;
				if (si >= 0 && showShip) {
					drawPlanks(g, x, y, cs, ship, b.ship(ShipType.values()[si]).horizontal);
				}
				int shot = b.shotAt(cell);
				if (mode != 0) {
					if (shot == Board.MISS) {
						drawSplash(g, x, y, cs);
					} else if (shot == Board.HIT) {
						drawHit(g, x, y, cs, hit);
					}
				}
				if (si >= 0 && b.ship(ShipType.values()[si]).isSunk() && mode != 0) {
					// sunk outline
					drawSunkOutline(g, b.ship(ShipType.values()[si]), cell, x, y, cs);
				}
				if (preview[cell]) {
					int pc = previewValid ? 0x8855DD77 : 0x99EE4444;
					g.fill(x + 1, y + 1, x + cs, y + cs, pc);
				}
				if (mode == 2 && game.phase() == BattleshipGame.Phase.BATTLE && aiTurnAt == 0 && shot == Board.UNKNOWN
					&& mouseX >= x && mouseX < x + cs && mouseY >= y && mouseY < y + cs) {
					g.fill(x + 1, y + 1, x + cs, y + cs, 0x40FFFFFF);
				}
			}
		}
		// outer border
		g.fill(ox - 1, oy - 1, ox + 10 * cs + 1, oy, 0xFF3A3A50);
		g.fill(ox - 1, oy + 10 * cs, ox + 10 * cs + 1, oy + 10 * cs + 1, 0xFF3A3A50);
		g.fill(ox - 1, oy - 1, ox, oy + 10 * cs + 1, 0xFF3A3A50);
		g.fill(ox + 10 * cs, oy - 1, ox + 10 * cs + 1, oy + 10 * cs + 1, 0xFF3A3A50);

		if (mode == 0) {
			for (int r = 0; r < 10; r++) {
				for (int cc = 0; cc < 10; cc++) {
					int x = ox + cc * cs, y = oy + r * cs;
					final int fc = cc, fr = r;
					hits.add(new Hit(x, y, cs, cs, () -> placeAt(fc, fr), this::rotate));
				}
			}
			} else if (mode == 2) {
			for (int r = 0; r < 10; r++) {
				for (int cc = 0; cc < 10; cc++) {
					int x = ox + cc * cs, y = oy + r * cs;
					final int cell = Board.cell(cc, r);
					hits.add(new Hit(x, y, cs, cs, () -> fireAt(cell)));
				}
			}
		}
	}

	private void drawPlanks(GuiGraphicsExtractor g, int x, int y, int cs, int ship, boolean horiz) {
		int dark = Ui.mix(ship, 0xFF000000, 0.35f);
		int light = Ui.mix(ship, 0xFFFFFFFF, 0.18f);
		g.fill(x + 2, y + 2, x + cs - 1, y + cs - 1, ship);
		if (horiz) {
			g.fill(x + 2, y + 2 + (cs - 3) / 2, x + cs - 1, y + 3 + (cs - 3) / 2, dark);
			g.fill(x + 2, y + 2, x + cs - 1, y + 3, light);
		} else {
			g.fill(x + 2 + (cs - 3) / 2, y + 2, x + 3 + (cs - 3) / 2, y + cs - 1, dark);
			g.fill(x + 2, y + 2, x + 3, y + cs - 1, light);
		}
	}

	private void drawSplash(GuiGraphicsExtractor g, int x, int y, int cs) {
		int cx = x + cs / 2, cy = y + cs / 2;
		int s = Math.max(1, cs / 6);
		g.fill(cx - s, cy - s, cx + s + 1, cy + s + 1, 0xFFD8F1FF);
		g.fill(cx - 2 * s - 1, cy, cx - 2 * s, cy + 1, 0xFFB0DCF5);
		g.fill(cx + 2 * s + 1, cy, cx + 2 * s + 2, cy + 1, 0xFFB0DCF5);
		g.fill(cx, cy - 2 * s - 1, cx + 1, cy - 2 * s, 0xFFB0DCF5);
	}

	private void drawHit(GuiGraphicsExtractor g, int x, int y, int cs, int hit) {
		int cx = x + cs / 2, cy = y + cs / 2;
		int s = Math.max(2, cs / 3);
		// burst
		g.fill(cx - s, cy - 1, cx + s + 1, cy + 2, hit);
		g.fill(cx - 1, cy - s, cx + 2, cy + s + 1, hit);
		g.fill(cx - s + 1, cy - s + 1, cx - s + 3, cy - s + 3, Ui.mix(hit, 0xFFFFFFFF, 0.3f));
		g.fill(cx + s - 2, cy + s - 2, cx + s, cy + s, Ui.mix(hit, 0xFFFFFFFF, 0.3f));
		g.fill(cx - 1, cy - 1, cx + 2, cy + 2, 0xFFFFE08A);
	}

	private void drawSunkOutline(GuiGraphicsExtractor g, Board.Ship s, int cell, int x, int y, int cs) {
		int col = 0xFFFF3B3B;
		boolean horiz = s.horizontal;
		int idx = -1;
		for (int i = 0; i < s.cells.length; i++) if (s.cells[i] == cell) idx = i;
		g.fill(x + 1, y + 1, x + cs, y + 2, col);
		g.fill(x + 1, y + cs - 1, x + cs, y + cs, col);
		g.fill(x + 1, y + 1, x + 2, y + cs, col);
		g.fill(x + cs - 1, y + 1, x + cs, y + cs, col);
		// darken inner gaps between segments? keep simple
		if (idx == 0 || idx == s.cells.length - 1) {
			// end caps slightly brighter
		}
		if (horiz) {
			// nothing
		}
	}

	private void drawPlacement(GuiGraphicsExtractor g, BattleshipGame game) {
		Board b = game.playerBoard();
		int top = py + 24;
		int bottom = py + ph - 40;
		int cs = cellSize(pw / 2 + 20, bottom - top);
		int gridW = 11 * cs;
		int gx = px + 12;
		int gy = top + Math.max(0, (bottom - top - 11 * cs) / 2);
		drawGrid(g, b, gx, gy, cs, 0, game);

		int sx = gx + gridW + 14;
		int sw = px + pw - 8 - sx;
		int y = top + 2;
		g.text(font, "Ships", sx, y, Ui.C_TEXT, false);
		y += 12;
		for (ShipType t : ShipType.values()) {
			boolean placed = b.isPlaced(t);
			boolean sel = t == selected;
			boolean hov = mouseX >= sx && mouseX < sx + sw && mouseY >= y && mouseY < y + 16;
			Ui.rrb(g, sx, y, sw, 16, 3, sel ? 0xFF26365A : hov ? 0xFF20202C : 0xFF181821, sel ? Ui.C_ACCENT : 0xFF2A2A3A);
			// mini ship
			int shipCol = Ui.withAlpha(cfg().shipColor, 255);
			for (int i = 0; i < t.length; i++) {
				g.fill(sx + 4 + i * 5, y + 5, sx + 8 + i * 5, y + 11, placed ? shipCol : (sel ? 0xFF8FB4F0 : 0xFF4A4A5E));
			}
			String lbl = t.label;
			g.text(font, lbl, sx + 33, y + 4, placed ? Ui.C_GOOD : Ui.C_TEXT, false);
			String st = placed ? "set" : t.length + "";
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
		// controls
		int half = (sw - 4) / 2;
		button(g, sx, y, half, 16, "Rotate (R)", this::rotate, false, false);
		button(g, sx + half + 4, y, sw - half - 4, 16, horizontal ? "Horizontal" : "Vertical", this::rotate, false, false);
		y += 19;
		button(g, sx, y, half, 16, "Auto-Place", () -> {
			game.autoPlace();
			click();
		}, false, false);
		button(g, sx + half + 4, y, sw - half - 4, 16, "Clear", () -> {
			game.clearPlacement();
			selected = ShipType.GALLEON;
			click();
		}, false, false);
		y += 19;
		boolean can = game.canStart();
		button(g, sx, y, sw, 18, "Start Battle", can ? () -> {
			game.startBattle();
			sound(SoundEvents.NOTE_BLOCK_CHIME.value(), 1.0f, 0.6f);
		} : null, true, false);
		y += 24;
		String hint1 = "Hover to preview, click to place.";
		String hint2 = "Click a placed ship to move it.";
		if (sw >= font.width(hint1)) {
			g.text(font, hint1, sx, y, Ui.C_SUB, false);
			y += 10;
			g.text(font, hint2, sx, y, Ui.C_SUB, false);
		}
	}

	private void drawBattle(GuiGraphicsExtractor g, BattleshipGame game) {
		int top = py + 34;
		int bottom = py + ph - 40;
		int gap = 16;
		int cs = cellSize((pw - 24 - gap) / 2, bottom - top);
		int gridW = 11 * cs;
		int total = gridW * 2 + gap;
		int gx1 = px + (pw - total) / 2;
		int gx2 = gx1 + gridW + gap;
		int gy = top + Math.max(0, (bottom - top - 11 * cs) / 2);
		Board pb = game.playerBoard(), eb = game.enemyBoard();
		String l1 = "Your Fleet (" + pb.shipsRemaining() + "/5)";
		String l2 = "Enemy Waters (" + eb.shipsRemaining() + "/5)";
		g.text(font, l1, gx1 + (gridW - font.width(l1)) / 2, gy - 10, Ui.C_TEXT, false);
		g.text(font, l2, gx2 + (gridW - font.width(l2)) / 2, gy - 10, Ui.C_TEXT, false);
		drawGrid(g, pb, gx1, gy, cs, 1, game);
		drawGrid(g, eb, gx2, gy, cs, 2, game);

		if (game.phase() == BattleshipGame.Phase.OVER) {
			String msg = game.playerWon() ? "Victory! Enemy fleet sunk in " + game.playerShots() + " shots" : "Defeat! Your fleet was sunk";
			int mw = font.width(msg) + 16;
			int mx0 = px + (pw - mw) / 2;
			int my0 = gy + 11 * cs + 2;
			if (my0 + 14 > py + ph - 40) my0 = gy + 5 * cs;
			Ui.rrb(g, mx0, my0, mw, 14, 4, 0xE0181821, game.playerWon() ? Ui.C_GOOD : Ui.C_BAD);
			g.text(font, msg, mx0 + 8, my0 + 3, game.playerWon() ? Ui.C_GOOD : Ui.C_BAD, false);
		}
	}

	private void drawBottomBar(GuiGraphicsExtractor g, BattleshipGame game) {
		int y = py + ph - 36;
		g.fill(px + 6, y - 3, px + pw - 6, y - 2, 0xFF26263A);
		int x = px + 8;
		g.text(font, "AI:", x, y + 4, Ui.C_SUB, false);
		x += font.width("AI:") + 4;
		for (Difficulty d : Difficulty.values()) {
			int w = font.width(d.label) + 10;
			final Difficulty fd = d;
			button(g, x, y, w, 15, d.label, () -> {
				game.setDifficulty(fd);
				cfg().setDifficulty(fd);
				OceanBattleshipClient.saveConfig();
				click();
			}, false, game.difficulty() == d);
			x += w + 3;
		}
		x += 6;
		String sl = "Salvo: " + (game.salvo() ? "ON" : "OFF");
		int sw = font.width("Salvo: OFF") + 10;
		boolean canToggle = game.phase() == BattleshipGame.Phase.PLACEMENT;
		button(g, x, y, sw, 15, sl, canToggle ? () -> {
			game.setSalvo(!game.salvo());
			cfg().salvoMode = game.salvo();
			OceanBattleshipClient.saveConfig();
			click();
		} : null, false, game.salvo());
		x += sw + 8;

		// last log line on the right
		List<String> log = game.log();
		if (!log.isEmpty()) {
			String last = log.get(log.size() - 1);
			int avail = px + pw - 8 - x;
			if (avail > 30) {
				last = font.plainSubstrByWidth(last, avail);
				g.text(font, last, px + pw - 8 - font.width(last), y + 4, Ui.C_SUB, false);
			}
		}
		// stats line
		BattleshipConfig c = cfg();
		String stats = "Played " + c.gamesPlayed + "  Wins " + c.wins + "  Losses " + c.losses + "  Streak " + c.currentStreak
			+ "  Best " + c.bestStreak + "  Shots " + game.playerShots() + "  Accuracy " + game.accuracy() + "%";
		g.text(font, font.plainSubstrByWidth(stats, pw - 16), px + 8, y + 20, Ui.C_SUB, false);
	}
}
