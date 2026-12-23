package dev.glchd.chess.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.glchd.chess.client.ui.Ui;
import dev.glchd.chess.core.ChessAi;
import dev.glchd.chess.core.ChessEngine;
import dev.glchd.chess.core.ChessStats;
import dev.glchd.chess.core.TimeControl;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/** The Chess screen: board + side panel (Play), online players and challenges (Players), and Stats & History. */
public final class ChessScreen extends Screen {
	private enum Tab {
		PLAY("Play"), PLAYERS("Players"), STATS("Stats");

		final String label;

		Tab(String label) {
			this.label = label;
		}
	}

	private static final ChessEngine PREVIEW = new ChessEngine();
	private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("MMM d", Locale.ROOT).withZone(ZoneId.systemDefault());
	private static final String[] TC_SHORT = {"None", "1+0", "3+2", "5+0", "10+0"};

	private final @Nullable Screen parent;
	private Tab tab = Tab.PLAY;
	private boolean setup;
	/** 0 = vs AI, 1 = Local 2-Player, 2 = Online. */
	private int setupMode;
	private int selected = -1;
	private int promoFrom = -1, promoTo = -1;
	private int dragFrom = -1;
	private boolean dragMoved;
	private boolean manualFlip;
	private boolean musicPopup;
	private int moveScroll;
	private boolean movePinned = true;
	private int listScroll, histScroll;
	private long resignArmedAt;
	private boolean bannerHidden;
	private @Nullable ChessGame bannerFor;

	// layout
	private int px, py, pw, ph, bodyY, bodyH;
	private int bx, by, sq;
	private int rx, ry, rw, rh;
	private final int[] moveRect = new int[4], listRect = new int[4], histRect = new int[4];
	private int moveContent, listContent, histContent;
	private int mx, my;

	private record Hit(int x, int y, int w, int h, Runnable run, @Nullable List<String> tip) {
		boolean contains(double x0, double y0) {
			return x0 >= x && x0 < x + w && y0 >= y && y0 < y + h;
		}
	}

	private final List<Hit> hits = new ArrayList<>();
	private final List<Hit> popupHits = new ArrayList<>();
	private boolean drawingPopup;
	private final int[] popupRect = new int[4];

	public ChessScreen(@Nullable Screen parent) {
		super(Component.literal("Minecraft Chess"));
		this.parent = parent;
		ChessGame g = ChessGame.current;
		setup = g == null;
		setupMode = 0;
	}

	public void showStats() {
		tab = Tab.STATS;
	}

	public void showPlay() {
		tab = Tab.PLAY;
		setup = false;
		selected = -1;
		promoFrom = -1;
		movePinned = true;
	}

	// ============================================================================================ lifecycle
	@Override
	protected void init() {
		pw = Math.min(width - 8, 560);
		ph = Math.min(height - 8, 330);
		px = (width - pw) / 2;
		py = (height - ph) / 2;
		bodyY = py + 26;
		bodyH = ph - 26 - 8;
		int boardMax = Math.min(bodyH, (int) (pw * 0.6f));
		sq = Math.max(10, boardMax / 8);
		bx = px + 8;
		by = bodyY + (bodyH - sq * 8) / 2;
		rx = bx + sq * 8 + 10;
		rw = px + pw - 8 - rx;
		ry = bodyY;
		rh = bodyH;
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public void onClose() {
		Minecraft.getInstance().gui.setScreen(parent);
	}

	@Override
	public void removed() {
		ChessConfig.save();
	}

	private ChessConfig cfg() {
		return ChessConfig.get();
	}

	private @Nullable ChessGame game() {
		return setup ? null : ChessGame.current;
	}

	private boolean flipped() {
		ChessGame g = ChessGame.current;
		boolean auto = !setup && g != null && g.myColor == ChessEngine.BLACK && cfg().autoFlip;
		return auto ^ manualFlip;
	}

	// ============================================================================================ drawing
	@Override
	public void extractBackground(GuiGraphicsExtractor g) { int mouseX = g.mouseX(); int mouseY = g.mouseY(); float a = g.partialTicks();
		g.fill(0, 0, width, height, Ui.C_DIM);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g) { int mouseX = g.mouseX(); int mouseY = g.mouseY(); float a = g.partialTicks();
		super.extractRenderState(g);
		mx = mouseX;
		my = mouseY;
		hits.clear();
		popupHits.clear();
		drawingPopup = false;
		Ui.rrb(g, px - 1, py - 1, pw + 2, ph + 2, 6, Ui.C_PANEL, Ui.C_PANEL_BORDER);
		drawHeader(g);
		switch (tab) {
			case PLAY -> drawPlay(g);
			case PLAYERS -> drawPlayers(g);
			case STATS -> drawStats(g);
		}
		drawInviteBanner(g);
		if (musicPopup) {
			g.nextStratum();
			drawingPopup = true;
			drawMusicPopup(g);
		} else if (promoFrom >= 0) {
			g.nextStratum();
			drawingPopup = true;
			drawPromotion(g);
		}
		drawTooltip(g);
	}

	private void drawHeader(GuiGraphicsExtractor g) {
		Ui.rr(g, px + 8, py + 8, 3, 12, 1, Ui.C_ACCENT);
		Component title = Component.literal("Minecraft Chess").withStyle(ChatFormatting.BOLD);
		g.text(font, title, px + 16, py + 10, Ui.C_TEXT, false);
		int x = px + 16 + font.width(title) + 10;
		for (Tab t : Tab.values()) {
			int w = font.width(t.label) + 14;
			chip(g, x, py + 6, w, 15, t.label, tab == t, () -> {
				tab = t;
				listScroll = 0;
				histScroll = 0;
			}, null);
			x += w + 3;
		}
		int sw = font.width("Settings") + 14;
		chip(g, x, py + 6, sw, 15, "Settings", false, () -> Minecraft.getInstance().gui.setScreen(new ChessSettingsScreen(this)), "Music, board theme, pieces, sounds, online options");
		int vx = x + sw + 3;
		String vLabel = cfg().view3d ? "3D" : "2D";
		int vw = font.width(vLabel) + 12;
		chip(g, vx, py + 6, vw, 15, vLabel, cfg().view3d, () -> {
			cfg().view3d = !cfg().view3d;
			ChessConfig.save();
		}, "Switch between 3D perspective board with 3D mob models and flat 2D board");
		// close
		int cx = px + pw - 22;
		boolean closeHover = in(cx, py + 6, 14, 14);
		Ui.rr(g, cx, py + 6, 14, 14, 4, closeHover ? 0xFF5A2D35 : 0xFF23232F);
		g.text(font, "\u00d7", cx + 4, py + 9, closeHover ? 0xFFFF8080 : Ui.C_SUB, false);
		hit(cx, py + 6, 14, 14, this::onClose, "Close (Esc)");
		// music button
		ChessMusic.Track t = ChessMusic.current();
		String label = (t.sound() == null ? "\u266A Off" : "\u266A " + t.name());
		int mw = Math.min(100, Math.max(56, font.width(label) + 14));
		int mxx = cx - 6 - mw;
		if (mxx > vx + vw + 6) {
			chip(g, mxx, py + 6, mw, 15, label, musicPopup, () -> musicPopup = !musicPopup, "Music: pick a track and volume (Pigstep by default)");
			popupRect[0] = mxx;
			popupRect[1] = py + 23;
		}
	}

	// ------------------------------------------------------------------------------------------- play tab
	private void drawPlay(GuiGraphicsExtractor g) {
		drawBoard(g);
		ChessGame game = game();
		if (game == null) {
			drawSetup(g);
		} else {
			drawSidePanel(g, game);
			drawResultBanner(g, game);
		}
	}

	private void drawBoard(GuiGraphicsExtractor g) {
		ChessGame game = game();
		ChessEngine e = game == null ? PREVIEW : game.engine;
		ChessConfig c = cfg();
		BoardTheme theme = c.theme();
		boolean flip = flipped();
		int size = sq * 8;
		Ui.rr(g, bx - 3, by - 3, size + 6, size + 6, 4, 0xFF0B0B10);
		Ui.rr(g, bx - 2, by - 2, size + 4, size + 4, 3, Ui.mix(theme.dark, 0xFF000000, 0.35f));
		int last = game != null && c.highlightLastMove ? e.lastMove() : 0;
		int checkSq = game != null && e.inCheck() ? e.kingSquare(e.sideToMove()) : -1;
		if (game != null && game.over && game.winner != 2 && game.reason.equals("Checkmate")) {
			checkSq = e.kingSquare(game.winner ^ 1);
		}
		List<Integer> targets = new ArrayList<>();
		if (game != null && selected >= 0) {
			for (int m : e.legalFrom(selected)) {
				targets.add(ChessEngine.to(m));
			}
		}
		int hover = squareAt(mx, my);
		if (c.view3d) {
			Board3D.draw(g, font, bx, by, size, e, game, c, flip, selected, hover, dragFrom, dragMoved, mx, my, targets);
			return;
		}
		for (int s = 0; s < 64; s++) {
			int f = ChessEngine.file(s), r = ChessEngine.rank(s);
			int x = sqX(s, flip), y = sqY(s, flip);
			boolean light = ((f + r) & 1) == 1;
			drawSquare(g, x, y, light ? theme.light : theme.dark, theme, s, light);
			if (last != 0 && (ChessEngine.from(last) == s || ChessEngine.to(last) == s)) {
				g.fill(x, y, x + sq, y + sq, 0x5CFFE45C);
			}
			if (s == selected) {
				g.fill(x, y, x + sq, y + sq, 0x704F8CFF);
			}
			if (s == checkSq) {
				for (int i = 0; i < 4; i++) {
					int in = i * Math.max(1, sq / 10);
					Ui.rr(g, x + in, y + in, sq - in * 2, sq - in * 2, Math.max(0, 4 - i), 0x38FF2020);
				}
			}
			if (hover == s && game != null && game.canMoveNow() && promoFrom < 0 && (targets.contains(s) || isMine(game, e.piece(s)))) {
				g.fill(x, y, x + sq, y + sq, 0x22FFFFFF);
			}
		}
		// coordinates
		if (c.coordinates && sq >= 14) {
			for (int i = 0; i < 8; i++) {
				int fileSq = flip ? 7 - i : i;
				int rankSq = flip ? i : 7 - i;
				int lx = bx + i * sq, ly = by + i * sq;
				// file letters along the bottom row, rank numbers down the left column
				boolean lightB = ((fileSq + (flip ? 7 : 0)) & 1) == 1;
				String fl = String.valueOf((char) ('a' + fileSq));
				smallText(g, fl, lx + sq - font.width(fl) * 0.75f - 2, by + 7 * sq + sq - 8, lightB ? theme.dark : theme.light);
				int leftFile = flip ? 7 : 0;
				boolean lightL = ((leftFile + rankSq) & 1) == 1;
				smallText(g, String.valueOf(rankSq + 1), bx + 2, ly + 2, lightL ? theme.dark : theme.light);
			}
		}
		// pieces
		for (int s = 0; s < 64; s++) {
			int pc = e.piece(s);
			if (pc == 0 || s == dragFrom && dragMoved) {
				continue;
			}
			PieceArt.draw(g, font, pc, sqX(s, flip), sqY(s, flip), sq, c.minecraftPieces, c.rankBadges, false);
		}
		// legal move hints
		if (c.legalHints && game != null && selected >= 0) {
			for (int t : targets) {
				int x = sqX(t, flip), y = sqY(t, flip);
				boolean capture = e.piece(t) != 0 || (Math.abs(e.piece(selected)) == ChessEngine.PAWN && t == e.epSquare());
				if (capture) {
					int th = Math.max(2, sq / 9), len = Math.max(4, sq / 3);
					int col = 0x99101010;
					g.fill(x, y, x + len, y + th, col);
					g.fill(x, y, x + th, y + len, col);
					g.fill(x + sq - len, y, x + sq, y + th, col);
					g.fill(x + sq - th, y, x + sq, y + len, col);
					g.fill(x, y + sq - th, x + len, y + sq, col);
					g.fill(x, y + sq - len, x + th, y + sq, col);
					g.fill(x + sq - len, y + sq - th, x + sq, y + sq, col);
					g.fill(x + sq - th, y + sq - len, x + sq, y + sq, col);
				} else {
					int d = Math.max(4, sq / 3);
					Ui.rr(g, x + (sq - d) / 2, y + (sq - d) / 2, d, d, d / 2, 0x66101010);
				}
			}
		}
		// dragged piece follows the mouse
		if (dragFrom >= 0 && dragMoved && game != null) {
			g.nextStratum();
			PieceArt.draw(g, font, e.piece(dragFrom), mx - sq / 2f, my - sq / 2f, sq, c.minecraftPieces, c.rankBadges, false);
		}
	}

	private void drawSquare(GuiGraphicsExtractor g, int x, int y, int base, BoardTheme theme, int s, boolean light) {
		g.fill(x, y, x + sq, y + sq, base);
		int h = s * 2654435761L > 0 ? (int) (s * 2654435761L) : (int) (-s * 2654435761L);
		if (theme.style == BoardTheme.Style.PLANKS) {
			// four planks per block with seams and grain, like Minecraft wood planks
			int band = Math.max(2, sq / 4);
			for (int i = 0; i < 4; i++) {
				int yy = y + i * band;
				int shade = ((h >> (i * 3)) & 3) - 1;
				int col = Ui.mix(base, shade > 0 ? 0xFFFFFFFF : 0xFF000000, Math.abs(shade) * 0.05f);
				g.fill(x, yy, x + sq, Math.min(y + sq, yy + band), col);
				g.fill(x, Math.min(y + sq - 1, yy + band - 1), x + sq, Math.min(y + sq, yy + band), Ui.mix(base, 0xFF000000, 0.22f));
				int seam = x + ((h >> (i * 4 + 2)) & 7) * sq / 8;
				if (i % 2 == 1) {
					g.fill(seam, yy, seam + 1, Math.min(y + sq, yy + band), Ui.mix(base, 0xFF000000, 0.18f));
				}
				int grain = x + 2 + ((h >> (i * 5 + 1)) & 15) * (sq - 6) / 16;
				g.fill(grain, yy + band / 2, grain + Math.max(2, sq / 6), yy + band / 2 + 1, Ui.mix(base, 0xFF000000, 0.10f));
			}
		} else {
			// speckled stone (quartz, deepslate, prismarine, blackstone)
			int dots = 6;
			int dot = Math.max(1, sq / 10);
			for (int i = 0; i < dots; i++) {
				int hx = (h >> (i * 5)) & 31, hy = (h >> (i * 5 + 2)) & 31;
				int ddx = x + 1 + hx * (sq - dot - 2) / 31, ddy = y + 1 + hy * (sq - dot - 2) / 31;
				boolean darker = (i & 1) == 0;
				g.fill(ddx, ddy, ddx + dot * (i % 3 == 0 ? 2 : 1), ddy + dot, Ui.mix(base, darker ? 0xFF000000 : 0xFFFFFFFF, light ? 0.07f : 0.09f));
			}
			g.fill(x, y, x + sq, y + 1, Ui.mix(base, 0xFFFFFFFF, 0.06f));
			g.fill(x, y + sq - 1, x + sq, y + sq, Ui.mix(base, 0xFF000000, 0.10f));
		}
	}

	private void smallText(GuiGraphicsExtractor g, String s, float x, float y, int color) {
		g.pose().pushMatrix();
		g.pose().translate(x, y);
		g.pose().scale(0.75f, 0.75f);
		g.text(font, s, 0, 0, color, false);
		g.pose().popMatrix();
	}

	private int sqX(int s, boolean flip) {
		int f = ChessEngine.file(s);
		return bx + (flip ? 7 - f : f) * sq;
	}

	private int sqY(int s, boolean flip) {
		int r = ChessEngine.rank(s);
		return by + (flip ? r : 7 - r) * sq;
	}

	private int squareAt(double x, double y) {
		if (tab != Tab.PLAY) {
			return -1;
		}
		if (cfg().view3d) {
			return Board3D.squareAt(bx, by, sq * 8, x, y, flipped());
		}
		if (x < bx || y < by || x >= bx + sq * 8 || y >= by + sq * 8) {
			return -1;
		}
		int c = (int) ((x - bx) / sq), r = (int) ((y - by) / sq);
		boolean flip = flipped();
		int f = flip ? 7 - c : c;
		int rank = flip ? r : 7 - r;
		return rank * 8 + f;
	}

	private boolean isMine(ChessGame game, int piece) {
		if (piece == 0) {
			return false;
		}
		int color = ChessEngine.colorOf(piece);
		return game.mode == ChessGame.Mode.LOCAL ? color == game.engine.sideToMove() : color == game.myColor && color == game.engine.sideToMove();
	}

	// ------------------------------------------------------------------------------------------- side panel
	private void drawSidePanel(GuiGraphicsExtractor g, ChessGame game) {
		boolean flip = flipped();
		int topColor = flip ? ChessEngine.WHITE : ChessEngine.BLACK;
		int cardH = 32;
		drawPlayerCard(g, game, topColor, rx, ry, rw, cardH);
		int y = ry + cardH + 4;
		// status line
		int stm = game.engine.sideToMove();
		int dot = game.over ? Ui.C_SUB : (stm == ChessEngine.WHITE ? 0xFFF3EFE6 : 0xFF2C2A33);
		Ui.rrb(g, rx + 2, y + 2, 7, 7, 3, dot, 0xFF808090);
		int stCol = game.over ? Ui.C_WARN : game.engine.inCheck() ? Ui.C_BAD : game.canMoveNow() ? Ui.C_GOOD : Ui.C_TEXT;
		g.text(font, clip(game.statusLine(), rw - 14), rx + 13, y + 1, stCol, false);
		y += 12;
		String info = game.mode.label + (game.mode == ChessGame.Mode.AI && game.aiLevel != null ? " " + game.aiLevel.label : "") + " \u00b7 " + game.tc.label;
		g.text(font, clip(info, rw - 4), rx + 2, y, Ui.C_SUB, false);
		y += 11;
		if (game.drawOffered && !game.over) {
			Ui.rrb(g, rx, y, rw, 18, 4, 0xFF2A2A1C, 0xFF6A6A30);
			g.text(font, clip(game.opponent + " offers a draw", rw - 100), rx + 5, y + 5, Ui.C_WARN, false);
			button(g, rx + rw - 92, y + 2, 44, 14, "Accept", 3, true, game::acceptDraw, null);
			button(g, rx + rw - 46, y + 2, 44, 14, "Decline", 2, true, game::declineDraw, null);
			y += 21;
		} else if (System.currentTimeMillis() < game.noticeUntil) {
			g.text(font, clip(game.notice, rw - 4), rx + 2, y, Ui.C_WARN, false);
			y += 11;
		}
		int bottomCardY = ry + rh - 20 - 4 - cardH;
		// move list
		int listY = y + 2, listH = bottomCardY - 4 - listY;
		if (listH > 20) {
			drawMoveList(g, game, rx, listY, rw, listH);
		}
		drawPlayerCard(g, game, topColor ^ 1, rx, bottomCardY, rw, cardH);
		// buttons
		int by0 = ry + rh - 20;
		int n = 4;
		int bw = (rw - (n - 1) * 3) / n;
		if (game.over) {
			button(g, rx, by0, bw, 18, "Rematch", 1, true, () -> rematch(game), "Play again with colours swapped");
			button(g, rx + (bw + 3), by0, bw, 18, "New Game", 0, true, () -> {
				setup = true;
				setupMode = game.mode == ChessGame.Mode.LOCAL ? 1 : game.mode == ChessGame.Mode.ONLINE ? 2 : 0;
			}, null);
			button(g, rx + 2 * (bw + 3), by0, bw, 18, "Flip", 0, true, () -> manualFlip = !manualFlip, "Turn the board around");
			button(g, rx + 3 * (bw + 3), by0, bw, 18, "Close", 0, true, () -> {
				ChessGame.current = null;
				setup = true;
			}, "Clear the finished game");
		} else {
			boolean armed = System.currentTimeMillis() - resignArmedAt < 3000;
			button(g, rx, by0, bw, 18, "Draw", 0, true, game::offerDraw,
				game.mode == ChessGame.Mode.LOCAL ? "End the game as a draw" : "Offer a draw to your opponent");
			button(g, rx + (bw + 3), by0, bw, 18, armed ? "Sure?" : "Resign", 2, true, () -> {
				if (System.currentTimeMillis() - resignArmedAt < 3000) {
					game.resign();
					resignArmedAt = 0;
				} else {
					resignArmedAt = System.currentTimeMillis();
				}
			}, "Click twice to resign");
			button(g, rx + 2 * (bw + 3), by0, bw, 18, "Flip", 0, true, () -> manualFlip = !manualFlip, "Turn the board around");
			button(g, rx + 3 * (bw + 3), by0, bw, 18, "New", 0, true, () -> {
				setup = true;
				setupMode = game.mode == ChessGame.Mode.LOCAL ? 1 : game.mode == ChessGame.Mode.ONLINE ? 2 : 0;
			}, "Set up a new game (the current one is resigned when you start it)");
		}
	}

	private void drawPlayerCard(GuiGraphicsExtractor g, ChessGame game, int color, int x, int y, int w, int h) {
		boolean toMove = !game.over && game.engine.sideToMove() == color;
		Ui.rrb(g, x, y, w, h, 5, Ui.C_CARD, toMove ? Ui.C_ACCENT : Ui.C_CARD_BORDER);
		PieceArt.draw(g, font, color == ChessEngine.WHITE ? ChessEngine.KING : -ChessEngine.KING, x + 3, y + 4, 22, cfg().minecraftPieces, false, true);
		String name = game.sideName(color);
		String rating = game.sideRating(color);
		int clockW = game.tc.timed() ? 46 : 0;
		int textW = w - 30 - clockW - 6;
		Component nc = Component.literal(clip(name, textW - (rating.isEmpty() ? 0 : font.width(rating) + 6))).withStyle(ChatFormatting.BOLD);
		g.text(font, nc, x + 28, y + 5, Ui.C_TEXT, false);
		if (!rating.isEmpty()) {
			g.text(font, rating, x + 28 + font.width(nc) + 4, y + 5, Ui.C_SUB, false);
		}
		// captured pieces (taken by this side) and material lead
		List<Integer> caps = game.engine.capturedBy(color);
		caps.sort((a, b) -> Integer.compare(Math.abs(b), Math.abs(a)));
		int cx = x + 28;
		int maxX = x + 28 + textW - 18;
		for (int p : caps) {
			if (cx > maxX) {
				break;
			}
			PieceArt.draw(g, font, p, cx, y + 17, 10, cfg().minecraftPieces, false, true);
			cx += 7;
		}
		int bal = game.engine.materialBalance() * (color == ChessEngine.WHITE ? 1 : -1);
		if (bal > 0) {
			g.text(font, "+" + bal, cx + 4, y + 19, Ui.C_GOOD, false);
		}
		if (clockW > 0) {
			long left = game.timeLeft(color);
			boolean running = game.clock.running() == color && !game.over;
			boolean low = left < 20_000;
			int bg = running ? (low ? 0xFF7A2020 : Ui.C_ACCENT) : 0xFF1E1E2A;
			int cxx = x + w - clockW - 4;
			Ui.rrb(g, cxx, y + 7, clockW, 18, 4, bg, running ? 0xFF9FC0FF : Ui.C_CARD_BORDER);
			String t = TimeControl.format(left);
			g.text(font, t, cxx + (clockW - font.width(t)) / 2, y + 12, low && !running ? Ui.C_BAD : 0xFFFFFFFF, false);
		}
	}

	private void drawMoveList(GuiGraphicsExtractor g, ChessGame game, int x, int y, int w, int h) {
		Ui.rrb(g, x, y, w, h, 4, 0xFF13131A, Ui.C_CARD_BORDER);
		moveRect[0] = x;
		moveRect[1] = y;
		moveRect[2] = w;
		moveRect[3] = h;
		int rows = (game.sans.size() + 1) / 2;
		int rowH = 11;
		moveContent = rows * rowH + 4;
		int maxScroll = Math.max(0, moveContent - h);
		if (movePinned) {
			moveScroll = maxScroll;
		}
		moveScroll = Math.max(0, Math.min(maxScroll, moveScroll));
		if (rows == 0) {
			g.text(font, clip(game.canMoveNow() ? "Make your first move" : "Waiting for the first move...", w - 10), x + 6, y + 5, Ui.C_SUB, false);
			return;
		}
		g.enableScissor(x + 1, y + 1, x + w - 1, y + h - 1);
		int colW = (w - 30) / 2;
		for (int i = 0; i < rows; i++) {
			int yy = y + 3 + i * rowH - moveScroll;
			if (yy + rowH < y || yy > y + h) {
				continue;
			}
			if ((i & 1) == 1) {
				g.fill(x + 1, yy - 1, x + w - 1, yy + rowH - 1, 0x0CFFFFFF);
			}
			g.text(font, (i + 1) + ".", x + 4, yy + 1, Ui.C_SUB, false);
			for (int k = 0; k < 2; k++) {
				int ply = i * 2 + k;
				if (ply >= game.sans.size()) {
					break;
				}
				int tx = x + 26 + k * colW;
				if (ply == game.sans.size() - 1) {
					Ui.rr(g, tx - 2, yy - 1, Math.min(colW - 2, font.width(game.sans.get(ply)) + 4), rowH, 2, 0x664F8CFF);
				}
				g.text(font, clip(game.sans.get(ply), colW - 4), tx, yy + 1, Ui.C_TEXT, false);
			}
		}
		g.disableScissor();
		scrollbar(g, x + w - 4, y + 2, h - 4, moveContent, moveScroll);
	}

	private void drawResultBanner(GuiGraphicsExtractor g, ChessGame game) {
		if (bannerFor != game) {
			bannerFor = game;
			bannerHidden = false;
		}
		if (!game.over || bannerHidden) {
			return;
		}
		int size = sq * 8;
		int w = Math.min(size - 20, 190), h = 62;
		int x = bx + (size - w) / 2, y = by + (size - h) / 2;
		String head;
		int col;
		if (game.winner == 2) {
			head = "Draw";
			col = 0xFFD0D0E0;
		} else if (game.mode == ChessGame.Mode.LOCAL) {
			head = (game.winner == ChessEngine.WHITE ? "White" : "Black") + " wins!";
			col = Ui.C_WARN;
		} else if (game.winner == game.myColor) {
			head = "Victory!";
			col = Ui.C_GOOD;
		} else {
			head = "Defeat";
			col = Ui.C_BAD;
		}
		g.nextStratum();
		Ui.rrb(g, x, y, w, h, 6, 0xF0101016, col);
		float s = 1.6f;
		Component hc = Component.literal(head).withStyle(ChatFormatting.BOLD);
		g.pose().pushMatrix();
		g.pose().translate(x + w / 2f - font.width(hc) * s / 2f, y + 8);
		g.pose().scale(s, s);
		g.text(font, hc, 0, 0, col, true);
		g.pose().popMatrix();
		String sub = clip(game.reason + " \u00b7 " + (game.engine.plies() + 1) / 2 + " moves", w - 10);
		g.text(font, sub, x + (w - font.width(sub)) / 2, y + 28, Ui.C_TEXT, false);
		if (game.mode != ChessGame.Mode.LOCAL) {
			String elo = (game.eloDelta >= 0 ? "+" : "") + game.eloDelta + " Elo \u2192 " + ChessConfig.stats().rating;
			g.text(font, elo, x + (w - font.width(elo)) / 2, y + 40, game.eloDelta > 0 ? Ui.C_GOOD : game.eloDelta < 0 ? Ui.C_BAD : Ui.C_SUB, false);
		}
		hit(x + w - 12, y + 2, 10, 10, () -> bannerHidden = true, "Hide");
		g.text(font, "\u00d7", x + w - 10, y + 3, Ui.C_SUB, false);
		hit(x, y, w, h, () -> bannerHidden = true, null);
	}

	// ------------------------------------------------------------------------------------------- new game setup
	private void drawSetup(GuiGraphicsExtractor g) {
		ChessConfig c = cfg();
		int x = rx, y = ry, w = rw;
		Ui.rrb(g, x, y, w, rh, 6, Ui.C_CARD, Ui.C_CARD_BORDER);
		x += 8;
		w -= 16;
		y += 8;
		g.text(font, Component.literal("New Game").withStyle(ChatFormatting.BOLD), x, y, Ui.C_TEXT, false);
		ChessStats st = ChessConfig.stats();
		String rs = "Rating " + st.rating;
		g.text(font, rs, x + w - font.width(rs), y, Ui.C_SUB, false);
		y += 14;
		label(g, "Mode", x, y);
		y += 10;
		String[] modes = {"vs AI", "Local 2P", "Online"};
		String[] modeTips = {"Play the built-in AI (rated)", "Two players on this computer (unrated)", "Challenge players on your server"};
		y = chips(g, x, y, w, modes, setupMode, i -> setupMode = i, modeTips);
		if (setupMode == 0) {
			label(g, "Difficulty", x, y);
			y += 10;
			ChessAi.Level[] lv = ChessAi.Level.values();
			y = chips(g, x, y, w, new String[]{"Easy", "Medium", "Hard"}, c.ai().ordinal(), i -> c.aiLevel = lv[i].name(),
				new String[]{"Beginner (~800)", "Club player (~1200)", "Strong (~1600), thinks up to 4 moves deep"});
		}
		label(g, "Clock", x, y);
		y += 10;
		TimeControl[] tcs = TimeControl.values();
		String[] tcTips = new String[tcs.length];
		for (int i = 0; i < tcs.length; i++) {
			tcTips[i] = tcs[i].label;
		}
		y = chips(g, x, y, w, TC_SHORT, c.tc().ordinal(), i -> c.timeControl = tcs[i].id, tcTips);
		if (setupMode != 1) {
			label(g, "Play as", x, y);
			y += 10;
			String[] cols = {"w", "r", "b"};
			y = chips(g, x, y, w, new String[]{"White", "Random", "Black"}, List.of(cols).indexOf(c.color), i -> c.color = cols[i], null);
		}
		y += 4;
		ChessGame cur = ChessGame.current;
		boolean running = cur != null && !cur.over;
		if (setupMode == 2) {
			button(g, x, y, w, 20, ChessNet.online() ? "Find a player \u2192" : "Join a server to play online", 1, true, () -> tab = Tab.PLAYERS, "Open the Players tab");
		} else {
			button(g, x, y, w, 20, "\u25B6 Start Game", 1, true, this::startFromSetup, running ? "Your current game will be resigned" : null);
		}
		y += 24;
		if (cur != null) {
			button(g, x, y, w, 16, running ? "Back to current game" : "Back to last game", 0, true, () -> setup = false, null);
			y += 20;
		}
		if (running && y + 10 < ry + rh) {
			g.text(font, clip("Starting a new game resigns the current one.", w), x, y, Ui.C_WARN, false);
		}
	}

	private void startFromSetup() {
		ChessConfig c = cfg();
		TimeControl tc = c.tc();
		if (setupMode == 1) {
			ChessGame.startLocal(tc);
		} else {
			ChessGame.startAi(c.ai(), tc, ChessGame.pickColor(c.color));
		}
		showPlay();
	}

	private void rematch(ChessGame game) {
		switch (game.mode) {
			case LOCAL -> {
				ChessGame.startLocal(game.tc);
				showPlay();
			}
			case AI -> {
				ChessGame.startAi(game.aiLevel == null ? cfg().ai() : game.aiLevel, game.tc, game.myColor ^ 1);
				showPlay();
			}
			case ONLINE -> {
				if (!ChessNet.isOnline(game.opponent)) {
					game.note(game.opponent + " is not online");
				} else if (Online.challenge(game.opponent, game.tc, game.myColor == ChessEngine.WHITE ? "b" : "w", true)) {
					game.note("Rematch offered to " + game.opponent);
				}
			}
		}
	}

	// ------------------------------------------------------------------------------------------- players tab
	private void drawPlayers(GuiGraphicsExtractor g) {
		ChessConfig c = cfg();
		int x = px + 8, y = bodyY + 2, w = pw - 16;
		if (!ChessNet.online()) {
			Ui.rrb(g, x, y, w, 70, 6, Ui.C_CARD, Ui.C_CARD_BORDER);
			g.text(font, Component.literal("Play people online").withStyle(ChatFormatting.BOLD), x + 10, y + 10, Ui.C_TEXT, false);
			int yy = y + 24;
			for (String line : wrap("Join a multiplayer server to challenge other players — Play vs AI and Local 2-Player work right here from the title screen!", w - 20)) {
				g.text(font, line, x + 10, yy, Ui.C_SUB, false);
				yy += 10;
			}
			String sub = "On a server (DonutSMP too), everyone there with Minecraft Chess shows up here. Moves travel as hidden /msg whispers, so no server plugin is needed.";
			for (String line : wrap(sub, w - 20)) {
			g.text(font, line, x + 10, yy, Ui.C_SUB, false);
			yy += 10;
		}
		button(g, x + 10, yy + 6, 120, 18, "Play vs AI", 1, true, () -> {
				tab = Tab.PLAY;
				setup = true;
				setupMode = 0;
			}, null);
			return;
		}
		// controls
		label(g, "Clock", x, y + 4);
		TimeControl[] tcs = TimeControl.values();
		int cx = x + 32;
		for (int i = 0; i < tcs.length; i++) {
			int idx = i;
			int cw = font.width(TC_SHORT[i]) + 10;
			chip(g, cx, y, cw, 14, TC_SHORT[i], c.tc().ordinal() == i, () -> {
				c.timeControl = tcs[idx].id;
				ChessConfig.save();
			}, tcs[i].label);
			cx += cw + 2;
		}
		cx += 8;
		label(g, "Play as", cx, y + 4);
		cx += font.width("Play as") + 6;
		String[] cols = {"w", "r", "b"};
		String[] colLabels = {"White", "Random", "Black"};
		for (int i = 0; i < 3; i++) {
			int idx = i;
			int cw = font.width(colLabels[i]) + 10;
			chip(g, cx, y, cw, 14, colLabels[i], c.color.equals(cols[i]), () -> {
				c.color = cols[idx];
				ChessConfig.save();
			}, null);
			cx += cw + 2;
		}
		y += 18;
		List<String> names = ChessNet.onlineNames();
		int withMod = 0;
		for (String n : names) {
			if (c.knows(n)) {
				withMod++;
			}
		}
		Online.Invite quick = null;
		for (Online.Invite i : Online.outgoing) {
			if (i.quick) {
				quick = i;
			}
		}
		if (quick != null) {
			Online.Invite q = quick;
			button(g, x, y, 110, 16, "Cancel Quick Match", 2, true, () -> Online.cancel(q), "Waiting for " + String.join(", ", q.targets));
		} else {
			int known = withMod;
			button(g, x, y, 110, 16, "\u26A1 Quick Match", 1, known > 0, () -> {
				int n = Online.quickMatch(c.tc());
				if (n == 0) {
					ChessClient.msg("Nobody online is known to have Minecraft Chess yet - use Ping or Challenge.");
				}
			}, known > 0 ? "Invite up to 6 online players who have the mod; first to accept plays you" : "No one here is known to have the mod yet. Ping or challenge someone first.");
		}
		chip(g, x + 114, y + 1, 150, 14, "Looking for match: " + (c.lookingForMatch ? "ON" : "OFF"), c.lookingForMatch, () -> {
			c.lookingForMatch = !c.lookingForMatch;
			ChessConfig.save();
		}, "Automatically accept the next challenge or quick match");
		String cnt = names.size() + " online \u00b7 " + withMod + " with Chess";
		g.text(font, cnt, x + w - font.width(cnt), y + 4, Ui.C_SUB, false);
		y += 20;
		// invites
		if (Online.joining != null) {
			Ui.rrb(g, x, y, w, 16, 4, 0xFF1C2433, 0xFF3A5A8A);
			g.text(font, clip("Joining " + Online.joining.player + "'s game...", w - 10), x + 6, y + 4, Ui.C_TEXT, false);
			y += 19;
		}
		for (Online.Invite inv : new ArrayList<>(Online.outgoing)) {
			if (inv.quick) {
				continue;
			}
			Ui.rrb(g, x, y, w, 16, 4, 0xFF1A1A24, Ui.C_CARD_BORDER);
			g.text(font, clip("Waiting for " + inv.player + " to accept (" + inv.tc.label + ")...", w - 70), x + 6, y + 4, Ui.C_SUB, false);
			button(g, x + w - 56, y + 1, 54, 14, "Cancel", 2, true, () -> Online.cancel(inv), null);
			y += 19;
		}
		// player list
		listRect[0] = x;
		listRect[1] = y;
		listRect[2] = w;
		listRect[3] = bodyY + bodyH - y;
		int lh = listRect[3];
		Ui.rrb(g, x, y, w, lh, 5, 0xFF13131A, Ui.C_CARD_BORDER);
		if (names.isEmpty()) {
			g.text(font, "No other players online.", x + 8, y + 8, Ui.C_SUB, false);
			return;
		}
		// players with the mod first
		names.sort((a, b) -> Boolean.compare(c.knows(b), c.knows(a)));
		int rowH = 20;
		listContent = names.size() * rowH + 4;
		listScroll = Math.max(0, Math.min(Math.max(0, listContent - lh), listScroll));
		g.enableScissor(x + 1, y + 1, x + w - 1, y + lh - 1);
		int saveTop = y;
		for (int i = 0; i < names.size(); i++) {
			String n = names.get(i);
			int yy = y + 2 + i * rowH - listScroll;
			if (yy + rowH < saveTop || yy > saveTop + lh) {
				continue;
			}
			boolean visible = yy >= saveTop && yy + rowH <= saveTop + lh;
			if (in(x, yy, w, rowH)) {
				g.fill(x + 1, yy, x + w - 1, yy + rowH, Ui.C_HOVER);
			}
			boolean has = c.knows(n);
			g.text(font, Component.literal(n).withStyle(ChatFormatting.BOLD), x + 8, yy + 6, Ui.C_TEXT, false);
			int tx = x + 8 + font.width(Component.literal(n).withStyle(ChatFormatting.BOLD)) + 6;
			if (has) {
				Ui.rr(g, tx, yy + 4, font.width("\u265F Chess") + 6, 11, 3, 0xFF1F3A26);
				g.text(font, "\u265F Chess", tx + 3, yy + 6, Ui.C_GOOD, false);
				tx += font.width("\u265F Chess") + 12;
			}
			ChessStats.HeadToHead h2h = ChessConfig.stats().against(n);
			if (h2h != null) {
				g.text(font, "You " + h2h.line(), tx, yy + 6, Ui.C_SUB, false);
			}
			if (!visible) {
				continue;
			}
			Online.Invite in = Online.incomingFrom(n);
			Online.Invite out = Online.outgoingTo(n);
			int bxx = x + w - 8 - 70;
			if (in != null) {
				button(g, bxx - 56, yy + 2, 52, 16, "Decline", 2, true, () -> Online.decline(in), null);
				button(g, bxx, yy + 2, 70, 16, "Accept", 3, true, () -> Online.accept(in), in.tc.label + ", you play " + in.receiverColorLabel());
			} else {
				if (!has) {
					boolean pinged = Online.pinged.contains(n.toLowerCase(Locale.ROOT));
					button(g, bxx - 46, yy + 2, 42, 16, pinged ? "..." : "Ping", 0, !pinged, () -> Online.ping(n), "Check whether " + n + " has Minecraft Chess (one hidden whisper)");
				}
				button(g, bxx, yy + 2, 70, 16, out != null ? "Invited" : "Challenge", 1, out == null && !Online.busy(), () -> {
					if (Online.challenge(n, c.tc(), c.color, false)) {
						ChessClient.msg("Challenge sent to " + n + " (" + c.tc().label + ").");
					}
				}, "Challenge " + n + " (" + c.tc().label + ", you play " + (c.color.equals("w") ? "White" : c.color.equals("b") ? "Black" : "Random") + ")");
			}
		}
		g.disableScissor();
		scrollbar(g, x + w - 4, y + 2, lh - 4, listContent, listScroll);
	}

	// ------------------------------------------------------------------------------------------- stats tab
	private void drawStats(GuiGraphicsExtractor g) {
		ChessStats st = ChessConfig.stats();
		int x = px + 8, y = bodyY + 2, w = pw - 16;
		int tw = (w - 9) / 4, th = 36;
		String streak = st.streak > 0 ? "W" + st.streak : st.streak < 0 ? "L" + (-st.streak) : "-";
		tile(g, x, y, tw, th, String.valueOf(st.rating), "Elo (peak " + st.peakRating + ")", Ui.C_ACCENT);
		tile(g, x + (tw + 3), y, tw, th, st.wins + "-" + st.losses + "-" + st.draws, "W-L-D (" + st.games() + " games)", Ui.C_GOOD);
		tile(g, x + 2 * (tw + 3), y, tw, th, String.format(Locale.ROOT, "%.0f%%", st.winRate()), "Win rate", Ui.C_WARN);
		tile(g, x + 3 * (tw + 3), y, tw, th, streak, "Streak (best W" + st.bestStreak + ")", 0xFFC080FF);
		y += th + 6;
		int h = bodyY + bodyH - y;
		int lw = Math.max(120, w * 2 / 5);
		// head to head
		Ui.rrb(g, x, y, lw, h, 5, 0xFF13131A, Ui.C_CARD_BORDER);
		g.text(font, Component.literal("Head-to-head").withStyle(ChatFormatting.BOLD), x + 6, y + 5, Ui.C_TEXT, false);
		List<ChessStats.HeadToHead> list = new ArrayList<>(st.h2h.values());
		list.sort((a, b) -> Integer.compare(b.wins + b.losses + b.draws, a.wins + a.losses + a.draws));
		int yy = y + 18;
		if (list.isEmpty()) {
			for (String line : wrap("Play rated games (vs AI or online) to build your record against each opponent.", lw - 12)) {
				g.text(font, line, x + 6, yy, Ui.C_SUB, false);
				yy += 10;
			}
		}
		for (ChessStats.HeadToHead hh : list) {
			if (yy + 14 > y + h) {
				break;
			}
			int total = Math.max(1, hh.wins + hh.losses + hh.draws);
			g.text(font, clip(hh.name, lw - 70), x + 6, yy, Ui.C_TEXT, false);
			String line = hh.line();
			g.text(font, line, x + lw - 6 - font.width(line), yy, Ui.C_SUB, false);
			int barW = lw - 12;
			int ww = barW * hh.wins / total, dw = barW * hh.draws / total;
			g.fill(x + 6, yy + 10, x + 6 + barW, yy + 12, 0xFF3A2026);
			g.fill(x + 6, yy + 10, x + 6 + ww, yy + 12, Ui.C_GOOD);
			g.fill(x + 6 + ww, yy + 10, x + 6 + ww + dw, yy + 12, 0xFF8D8DA3);
			yy += 17;
		}
		// history
		int hx = x + lw + 6, hw = w - lw - 6;
		Ui.rrb(g, hx, y, hw, h, 5, 0xFF13131A, Ui.C_CARD_BORDER);
		g.text(font, Component.literal("Match history").withStyle(ChatFormatting.BOLD), hx + 6, y + 5, Ui.C_TEXT, false);
		button(g, hx + hw - 60, y + 3, 56, 12, "Reset...", 2, true, () -> Minecraft.getInstance().gui.setScreen(new ChessSettingsScreen(this)), "Reset is in Settings > Stats");
		int top = y + 18;
		histRect[0] = hx;
		histRect[1] = top;
		histRect[2] = hw;
		histRect[3] = y + h - top - 2;
		int rowH = 22;
		histContent = st.history.size() * rowH;
		histScroll = Math.max(0, Math.min(Math.max(0, histContent - histRect[3]), histScroll));
		if (st.history.isEmpty()) {
			g.text(font, "No games yet - go play!", hx + 6, top + 2, Ui.C_SUB, false);
		}
		g.enableScissor(hx + 1, top, hx + hw - 1, top + histRect[3]);
		for (int i = 0; i < st.history.size(); i++) {
			ChessStats.Match m = st.history.get(i);
			int ry0 = top + i * rowH - histScroll;
			if (ry0 + rowH < top || ry0 > top + histRect[3]) {
				continue;
			}
			int col = m.result.equals("W") ? Ui.C_GOOD : m.result.equals("L") ? Ui.C_BAD : 0xFFB0B0C0;
			Ui.rr(g, hx + 6, ry0 + 2, 14, 17, 3, Ui.withAlpha(col, 0x40));
			g.text(font, m.result, hx + 10, ry0 + 6, col, false);
			String delta = m.rated ? (m.eloDelta >= 0 ? "+" : "") + m.eloDelta : "unrated";
			String date = DATE.format(Instant.ofEpochMilli(m.date));
			int rightW = Math.max(font.width(delta), font.width(date)) + 6;
			g.text(font, clip("vs " + m.opponent + (m.color == null || m.color.equals("-") ? "" : m.color.equals("w") ? " (White)" : " (Black)"), hw - 32 - rightW), hx + 24, ry0 + 2, Ui.C_TEXT, false);
			String sub = m.mode + " \u00b7 " + m.timeControl + " \u00b7 " + m.moves + " moves \u00b7 " + m.reason;
			g.text(font, clip(sub, hw - 32 - rightW), hx + 24, ry0 + 12, Ui.C_SUB, false);
			g.text(font, delta, hx + hw - 6 - font.width(delta), ry0 + 2, m.eloDelta > 0 ? Ui.C_GOOD : m.eloDelta < 0 ? Ui.C_BAD : Ui.C_SUB, false);
			g.text(font, date, hx + hw - 6 - font.width(date), ry0 + 12, Ui.C_SUB, false);
		}
		g.disableScissor();
		scrollbar(g, hx + hw - 4, top, histRect[3], histContent, histScroll);
	}

	private void tile(GuiGraphicsExtractor g, int x, int y, int w, int h, String value, String label, int accent) {
		Ui.rrb(g, x, y, w, h, 5, Ui.C_CARD, Ui.C_CARD_BORDER);
		Ui.rr(g, x + 3, y + 5, 2, h - 10, 1, accent);
		Component v = Component.literal(value).withStyle(ChatFormatting.BOLD);
		float s = Math.min(1.5f, (w - 14) / (float) Math.max(1, font.width(v)));
		g.pose().pushMatrix();
		g.pose().translate(x + 10, y + 5);
		g.pose().scale(s, s);
		g.text(font, v, 0, 0, 0xFFFFFFFF, false);
		g.pose().popMatrix();
		g.text(font, clip(label, w - 14), x + 10, y + h - 12, Ui.C_SUB, false);
	}

	// ------------------------------------------------------------------------------------------- overlays
	private void drawInviteBanner(GuiGraphicsExtractor g) {
		if (Online.incoming.isEmpty() || tab == Tab.PLAYERS) {
			return;
		}
		Online.Invite inv = Online.incoming.get(Online.incoming.size() - 1);
		int w = Math.min(pw - 40, 340), h = 22;
		int x = px + (pw - w) / 2, y = py + ph - h - 6;
		g.nextStratum();
		Ui.rrb(g, x, y, w, h, 6, 0xF0182030, Ui.C_ACCENT);
		String what = inv.rematch ? " wants a rematch" : inv.quick ? " - quick match" : " challenges you";
		String text = "\u265F " + inv.player + what + " \u00b7 " + inv.tc.label + " \u00b7 you play " + inv.receiverColorLabel();
		g.text(font, clip(text, w - 120), x + 8, y + 7, Ui.C_TEXT, false);
		button(g, x + w - 110, y + 3, 52, 16, "Accept", 3, true, () -> Online.accept(inv), "Rated " + inv.rating);
		button(g, x + w - 55, y + 3, 50, 16, "Decline", 2, true, () -> Online.decline(inv), null);
	}

	private void drawMusicPopup(GuiGraphicsExtractor g) {
		List<ChessMusic.Track> tracks = ChessMusic.TRACKS;
		int cols = 2, cw = 92, rowH = 13;
		int rows = (tracks.size() + cols - 1) / cols;
		int w = cols * cw + 12, h = 20 + rows * rowH + 26;
		int x = Math.min(popupRect[0], px + pw - w - 4), y = popupRect[1];
		popupRect[0] = x;
		popupRect[2] = w;
		popupRect[3] = h;
		Ui.rrb(g, x, y, w, h, 6, 0xF8101016, 0xFF3A3A50);
		g.text(font, Component.literal("\u266A Music").withStyle(ChatFormatting.BOLD), x + 6, y + 6, Ui.C_TEXT, false);
		String now = ChessMusic.isPlaying() ? "playing" : "stopped";
		g.text(font, now, x + w - 6 - font.width(now), y + 6, ChessMusic.isPlaying() ? Ui.C_GOOD : Ui.C_SUB, false);
		ChessMusic.Track cur = ChessMusic.current();
		for (int i = 0; i < tracks.size(); i++) {
			ChessMusic.Track t = tracks.get(i);
			int tx = x + 6 + (i % cols) * cw, ty = y + 18 + (i / cols) * rowH;
			boolean sel = t == cur;
			boolean hov = in(tx, ty, cw - 4, rowH - 1);
			if (sel || hov) {
				Ui.rr(g, tx, ty, cw - 4, rowH - 1, 3, sel ? Ui.C_ACCENT : 0xFF2B2B3B);
			}
			String name = (t.id().equals("pigstep") ? "\u2605 " : "") + t.name();
			g.text(font, clip(name, cw - 10), tx + 4, ty + 2, sel || hov ? 0xFFFFFFFF : Ui.C_TEXT, false);
			hit(tx, ty, cw - 4, rowH - 1, () -> ChessMusic.select(t.id()), t.sound() == null ? "No music" : t.name() + " - " + t.artist());
		}
		// volume
		ChessConfig c = cfg();
		int vy = y + h - 20;
		g.text(font, "Volume", x + 6, vy + 3, Ui.C_SUB, false);
		int tx0 = x + 48, tw = w - 48 - 40;
		Ui.rr(g, tx0, vy + 5, tw, 4, 2, Ui.C_TRACK);
		int fillW = tw * c.musicVolume / 100;
		Ui.rr(g, tx0, vy + 5, fillW, 4, 2, Ui.C_ACCENT);
		Ui.rr(g, tx0 + fillW - 3, vy + 3, 7, 8, 3, 0xFFFFFFFF);
		String pct = c.musicVolume + "%";
		g.text(font, pct, x + w - 6 - font.width(pct), vy + 3, Ui.C_TEXT, false);
		hit(tx0 - 4, vy, tw + 8, 14, () -> setVolumeFromMouse(tx0, tw), "Click or drag to set the music volume");
	}

	private void setVolumeFromMouse(int tx0, int tw) {
		ChessConfig c = cfg();
		c.musicVolume = Math.max(0, Math.min(100, Math.round((mx - tx0) * 100f / tw / 5f) * 5));
		ChessConfig.save();
	}

	private void drawPromotion(GuiGraphicsExtractor g) {
		ChessGame game = game();
		if (game == null) {
			promoFrom = -1;
			return;
		}
		boolean flip = flipped();
		int color = game.engine.sideToMove();
		int x = sqX(promoTo, flip), y0 = sqY(promoTo, flip);
		boolean down = y0 == by;
		g.fill(bx, by, bx + sq * 8, by + sq * 8, 0x88000000);
		int[] types = {ChessEngine.QUEEN, ChessEngine.ROOK, ChessEngine.BISHOP, ChessEngine.KNIGHT};
		popupRect[0] = x;
		popupRect[1] = down ? y0 : y0 - 3 * sq;
		popupRect[2] = sq;
		popupRect[3] = sq * 4;
		Ui.rrb(g, x - 2, popupRect[1] - 2, sq + 4, sq * 4 + 4, 4, 0xFFEDEDF2, Ui.C_ACCENT);
		for (int i = 0; i < 4; i++) {
			int y = down ? y0 + i * sq : y0 - i * sq;
			int type = types[i];
			if (in(x, y, sq, sq)) {
				g.fill(x, y, x + sq, y + sq, 0x334F8CFF);
			}
			PieceArt.draw(g, font, color == ChessEngine.WHITE ? type : -type, x, y, sq, cfg().minecraftPieces, cfg().rankBadges, false);
			hit(x, y, sq, sq, () -> {
				int m = ChessEngine.move(promoFrom, promoTo, type, ChessEngine.FLAG_NONE);
				promoFrom = -1;
				selected = -1;
				game.userMove(m);
				movePinned = true;
			}, "Promote to " + PieceArt.describe(color == ChessEngine.WHITE ? type : -type, cfg().minecraftPieces));
		}
	}

	// ============================================================================================ widgets
	private void label(GuiGraphicsExtractor g, String s, int x, int y) {
		g.text(font, s, x, y, Ui.C_SUB, false);
	}

	private interface IntSet {
		void set(int i);
	}

	private int chips(GuiGraphicsExtractor g, int x, int y, int w, String[] labels, int sel, IntSet set, String @Nullable [] tips) {
		int n = labels.length;
		int cw = (w - (n - 1) * 3) / n;
		for (int i = 0; i < n; i++) {
			int idx = i;
			chip(g, x + i * (cw + 3), y, cw, 15, labels[i], i == sel, () -> {
				set.set(idx);
				ChessConfig.save();
			}, tips == null ? null : tips[i]);
		}
		return y + 19;
	}

	private void chip(GuiGraphicsExtractor g, int x, int y, int w, int h, String label, boolean selected, Runnable run, @Nullable String tip) {
		boolean hov = in(x, y, w, h) && popupAllows();
		int fill = selected ? Ui.C_ACCENT : (hov ? 0xFF2B2B3B : 0xFF1E1E2A);
		int border = selected ? 0xFF7FAAFF : (hov ? 0xFF4A4A62 : Ui.C_CARD_BORDER);
		Ui.rrb(g, x, y, w, h, 4, fill, border);
		String t = clip(label, w - 4);
		g.text(font, t, x + (w - font.width(t)) / 2, y + (h - 8) / 2, selected || hov ? 0xFFFFFFFF : Ui.C_TEXT, false);
		hit(x, y, w, h, run, tip);
	}

	/** style: 0 normal, 1 accent, 2 danger, 3 good. */
	private void button(GuiGraphicsExtractor g, int x, int y, int w, int h, String label, int style, boolean enabled, Runnable run, @Nullable String tip) {
		boolean hov = enabled && in(x, y, w, h) && popupAllows();
		int base = switch (style) {
			case 1 -> 0xFF2F5FBF;
			case 2 -> 0xFF5A2630;
			case 3 -> 0xFF22603A;
			default -> 0xFF23232F;
		};
		int fill = !enabled ? 0xFF1A1A22 : hov ? Ui.mix(base, 0xFFFFFFFF, 0.15f) : base;
		int border = !enabled ? Ui.C_CARD_BORDER : Ui.mix(base, 0xFFFFFFFF, hov ? 0.4f : 0.2f);
		Ui.rrb(g, x, y, w, h, 4, fill, border);
		String t = clip(label, w - 4);
		g.text(font, t, x + (w - font.width(t)) / 2, y + (h - 8) / 2, enabled ? 0xFFFFFFFF : 0xFF6A6A7A, false);
		if (enabled) {
			hit(x, y, w, h, run, tip);
		} else if (tip != null) {
			hit(x, y, w, h, () -> {
			}, tip);
		}
	}

	private void scrollbar(GuiGraphicsExtractor g, int x, int y, int h, int total, int scr) {
		if (total <= h) {
			return;
		}
		Ui.rr(g, x, y, 3, h, 1, 0xFF1D1D28);
		int bh = Math.max(14, h * h / total);
		int byy = y + (int) ((long) (h - bh) * scr / Math.max(1, total - h));
		Ui.rr(g, x, byy, 3, bh, 1, 0xFF5A5A72);
	}

	private boolean popupAllows() {
		return drawingPopup || !(musicPopup || promoFrom >= 0);
	}

	private void hit(int x, int y, int w, int h, Runnable run, @Nullable String tip) {
		(drawingPopup ? popupHits : hits).add(new Hit(x, y, w, h, run, tip == null ? null : List.of(tip)));
	}

	private boolean in(int x, int y, int w, int h) {
		return mx >= x && mx < x + w && my >= y && my < y + h;
	}

	private void drawTooltip(GuiGraphicsExtractor g) {
		List<Hit> src = musicPopup || promoFrom >= 0 ? popupHits : hits;
		Hit over = find(src, mx, my);
		if (over == null || over.tip() == null) {
			int s = squareAt(mx, my);
			ChessGame game = game();
			ChessEngine e = game == null ? PREVIEW : game.engine;
			if (s < 0 || e.piece(s) == 0 || musicPopup || promoFrom >= 0 || dragFrom >= 0) {
				return;
			}
			over = new Hit(0, 0, 0, 0, () -> {
			}, List.of(PieceArt.describe(e.piece(s), cfg().minecraftPieces) + " on " + ChessEngine.sqName(s)));
		}
		List<String> tip = over.tip();
		int w = 0;
		for (String s : tip) {
			w = Math.max(w, font.width(s));
		}
		int h = tip.size() * 10 + 6;
		int x = Math.max(2, Math.min(mx + 10, width - w - 10));
		int y = Math.min(my + 10, height - h - 4);
		g.nextStratum();
		Ui.rrb(g, x, y, w + 8, h, 4, 0xF0101018, 0xFF3A3A50);
		for (int i = 0; i < tip.size(); i++) {
			g.text(font, tip.get(i), x + 4, y + 4 + i * 10, 0xFFFFFFFF, false);
		}
	}

	private static @Nullable Hit find(List<Hit> list, double x, double y) {
		for (int i = list.size() - 1; i >= 0; i--) {
			if (list.get(i).contains(x, y)) {
				return list.get(i);
			}
		}
		return null;
	}

	private String clip(String s, int maxW) {
		if (maxW <= 0) {
			return "";
		}
		if (font.width(s) <= maxW) {
			return s;
		}
		String e = "\u2026";
		int n = s.length();
		while (n > 0 && font.width(s.substring(0, n) + e) > maxW) {
			n--;
		}
		return s.substring(0, n) + e;
	}

	private List<String> wrap(String text, int maxW) {
		List<String> out = new ArrayList<>();
		StringBuilder line = new StringBuilder();
		for (String word : text.split(" ")) {
			String test = line.isEmpty() ? word : line + " " + word;
			if (font.width(test) > maxW && !line.isEmpty()) {
				out.add(line.toString());
				line = new StringBuilder(word);
			} else {
				line = new StringBuilder(test);
			}
		}
		if (!line.isEmpty()) {
			out.add(line.toString());
		}
		return out;
	}

	// ============================================================================================ input
	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		double x = event.x(), y = event.y();
		mx = (int) x;
		my = (int) y;
		boolean left = event.button() == InputConstants.MOUSE_BUTTON_LEFT;
		boolean right = event.button() == InputConstants.MOUSE_BUTTON_RIGHT;
		if (musicPopup || promoFrom >= 0) {
			Hit h = find(popupHits, x, y);
			if (h != null && left) {
				h.run().run();
				if (musicPopup && h.tip() != null && h.tip().get(0).startsWith("Click or drag")) {
					draggingVolume = true;
				}
				return true;
			}
			boolean inside = x >= popupRect[0] && x < popupRect[0] + popupRect[2] && y >= popupRect[1] && y < popupRect[1] + popupRect[3];
			if (!inside) {
				if (musicPopup) {
					musicPopup = false;
					Hit under = find(hits, x, y);
					if (under != null && under.tip() != null && under.tip().get(0).startsWith("Music:")) {
						return true;
					}
				} else {
					promoFrom = -1;
					selected = -1;
				}
			}
			return true;
		}
		Hit h = find(hits, x, y);
		if (h != null) {
			if (left) {
				h.run().run();
			} else if (right && h.tip() != null && h.tip().get(0).startsWith("Music:")) {
				ChessMusic.cycle(1);
			}
			return true;
		}
		int s = squareAt(x, y);
		if (s >= 0 && left) {
			boardPress(s);
			return true;
		}
		if (s >= 0 && right) {
			selected = -1;
			return true;
		}
		return super.mouseClicked(event, doubleClick);
	}

	private boolean draggingVolume;

	private void boardPress(int s) {
		ChessGame game = game();
		if (game == null || !game.canMoveNow()) {
			selected = -1;
			return;
		}
		if (selected >= 0 && tryMove(game, selected, s)) {
			return;
		}
		if (isMine(game, game.engine.piece(s))) {
			selected = s == selected ? -1 : s;
			if (selected >= 0) {
				dragFrom = s;
				dragMoved = false;
			}
		} else {
			selected = -1;
		}
	}

	/** Plays from -> to if legal (opening the promotion picker when needed). */
	private boolean tryMove(ChessGame game, int from, int to) {
		List<Integer> moves = new ArrayList<>();
		for (int m : game.engine.legalFrom(from)) {
			if (ChessEngine.to(m) == to) {
				moves.add(m);
			}
		}
		if (moves.isEmpty()) {
			return false;
		}
		if (moves.size() > 1) {
			promoFrom = from;
			promoTo = to;
			selected = from;
			return true;
		}
		game.userMove(moves.get(0));
		selected = -1;
		movePinned = true;
		return true;
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
		mx = (int) event.x();
		my = (int) event.y();
		if (draggingVolume && musicPopup) {
			int tx0 = popupRect[0] + 48, tw = popupRect[2] - 48 - 40;
			setVolumeFromMouse(tx0, tw);
			return true;
		}
		if (dragFrom >= 0) {
			dragMoved = true;
			return true;
		}
		return super.mouseDragged(event, dx, dy);
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		draggingVolume = false;
		if (dragFrom >= 0) {
			int from = dragFrom;
			boolean moved = dragMoved;
			dragFrom = -1;
			dragMoved = false;
			ChessGame game = game();
			int s = squareAt(event.x(), event.y());
			if (moved && game != null && s >= 0 && s != from && game.canMoveNow()) {
				if (!tryMove(game, from, s)) {
					selected = from;
				}
			}
			return true;
		}
		return super.mouseReleased(event);
	}

	@Override
	public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
		int step = (int) Math.round(-scrollY * 22);
		if (tab == Tab.PLAY && inRect(moveRect, x, y)) {
			moveScroll = Math.max(0, Math.min(Math.max(0, moveContent - moveRect[3]), moveScroll + step));
			movePinned = moveScroll >= moveContent - moveRect[3];
			return true;
		}
		if (tab == Tab.PLAYERS && inRect(listRect, x, y)) {
			listScroll = Math.max(0, listScroll + step);
			return true;
		}
		if (tab == Tab.STATS && inRect(histRect, x, y)) {
			histScroll = Math.max(0, histScroll + step);
			return true;
		}
		return true;
	}

	private static boolean inRect(int[] r, double x, double y) {
		return x >= r[0] && x < r[0] + r[2] && y >= r[1] && y < r[1] + r[3];
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		int k = event.key();
		if (k == InputConstants.KEY_ESCAPE) {
			if (musicPopup) {
				musicPopup = false;
				return true;
			}
			if (promoFrom >= 0) {
				promoFrom = -1;
				selected = -1;
				return true;
			}
			onClose();
			return true;
		}
		if (ChessClient.OPEN != null && ChessClient.OPEN.matches(event)) {
			onClose();
			return true;
		}
		if (k == InputConstants.KEY_F && tab == Tab.PLAY) {
			manualFlip = !manualFlip;
			return true;
		}
		if (k == InputConstants.KEY_M) {
			ChessMusic.cycle(1);
			return true;
		}
		return super.keyPressed(event);
	}
}
