package dev.glchd.chess.client;

import dev.glchd.chess.client.ui.Ui;
import dev.glchd.chess.core.ChessEngine;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.jspecify.annotations.Nullable;

/**
 * True 3D perspective chessboard and 3D standing Minecraft mob models (18 selectable mobs, all textured with
 * real vanilla Minecraft mob textures). Both armies face each other across the board (respecting board flip),
 * using authentic front, top, side, and back UVs. Pure GuiGraphicsExtractor fills -> works on 26.3 and 26.4.
 */
public final class Board3D {
	// Camera in board space: board lies on Y = 0, X in [-4, 4], Z in [-4, 4] (Z = -4 far, Z = +4 near).
	private static final float CAM_X = -0.56f;
	private static final float CAM_Y = 8.85f;
	private static final float CAM_Z = 8.95f;
	private static final float TGT_X = 0.0f;
	private static final float TGT_Y = 0.24f;
	private static final float TGT_Z = -0.05f;

	private static final float FX, FY, FZ;
	private static final float RX, RY, RZ;
	private static final float UX, UY, UZ;

	static {
		float fx0 = TGT_X - CAM_X, fy0 = TGT_Y - CAM_Y, fz0 = TGT_Z - CAM_Z;
		float fl = (float) Math.sqrt(fx0 * fx0 + fy0 * fy0 + fz0 * fz0);
		FX = fx0 / fl;
		FY = fy0 / fl;
		FZ = fz0 / fl;
		float rl = (float) Math.sqrt(FZ * FZ + FX * FX);
		RX = -FZ / rl;
		RY = 0f;
		RZ = FX / rl;
		UX = RY * FZ - RZ * FY;
		UY = RZ * FX - RX * FZ;
		UZ = RX * FY - RY * FX;
	}

	private Board3D() {
	}

	private static float cx(int bx, int size) {
		return bx + size * 0.495f;
	}

	private static float cy(int by, int size) {
		return by + size * 0.455f;
	}

	private static float sc(int size) {
		return size * 1.105f;
	}

	private static float projX(float x, float y, float z, float cx, float sc) {
		float dx = x - CAM_X, dy = y - CAM_Y, dz = z - CAM_Z;
		float vz = dx * FX + dy * FY + dz * FZ;
		float vx = dx * RX + dy * RY + dz * RZ;
		return cx + (vx / vz) * sc;
	}

	private static float projY(float x, float y, float z, float cy, float sc) {
		float dx = x - CAM_X, dy = y - CAM_Y, dz = z - CAM_Z;
		float vz = dx * FX + dy * FY + dz * FZ;
		float vy = dx * UX + dy * UY + dz * UZ;
		return cy - (vy / vz) * sc;
	}

	private static float distSq(float x, float y, float z) {
		float dx = x - CAM_X, dy = y - CAM_Y, dz = z - CAM_Z;
		return dx * dx + dy * dy + dz * dz;
	}

	/** Exact inverse-perspective ray-plane pick on the Y = 0 board surface. */
	public static int squareAt(int bx, int by, int size, double mx, double my, boolean flip) {
		float cx = cx(bx, size), cy = cy(by, size), sc = sc(size);
		float nx = (float) ((mx - cx) / sc);
		float ny = (float) ((cy - my) / sc);
		float dx = FX + nx * RX + ny * UX;
		float dy = FY + nx * RY + ny * UY;
		float dz = FZ + nx * RZ + ny * UZ;
		if (dy >= -1e-4f) {
			return -1;
		}
		float t = -CAM_Y / dy;
		if (t <= 0f) {
			return -1;
		}
		float hx = CAM_X + t * dx;
		float hz = CAM_Z + t * dz;
		int col = (int) Math.floor(hx + 4f);
		int row = (int) Math.floor(hz + 4f);
		if (col < 0 || col > 7 || row < 0 || row > 7) {
			return -1;
		}
		int file = flip ? 7 - col : col;
		int rank = flip ? row : 7 - row;
		return rank * 8 + file;
	}

	/** Draws the full 3D perspective chessboard, highlights, coordinates, legal hints, and 3D standing mob pieces. */
	public static void draw(
			GuiGraphicsExtractor g,
			Font font,
			int bx,
			int by,
			int size,
			ChessEngine e,
			@Nullable ChessGame game,
			ChessConfig cfg,
			boolean flip,
			int selected,
			int hover,
			int dragFrom,
			boolean dragMoved,
			int mx,
			int my,
			List<Integer> targets) {
		BoardTheme theme = cfg.theme();
		float cx = cx(bx, size), cy = cy(by, size), sc = sc(size);

		Ui.rr(g, bx - 3, by - 3, size + 6, size + 6, 4, 0xFF0E0E15);
		Ui.rr(g, bx - 2, by - 2, size + 4, size + 4, 3, 0xFF14141F);

		drawBoardSlab(g, theme, cx, cy, sc);

		int last = game != null && cfg.highlightLastMove ? e.lastMove() : 0;
		int checkSq = game != null && e.inCheck() ? e.kingSquare(e.sideToMove()) : -1;
		if (game != null && game.over && game.winner != 2 && game.reason.equals("Checkmate")) {
			checkSq = e.kingSquare(game.winner ^ 1);
		}
		for (int row = 0; row < 8; row++) {
			for (int col = 0; col < 8; col++) {
				int file = flip ? 7 - col : col;
				int rank = flip ? row : 7 - row;
				int s = rank * 8 + file;
				boolean light = ((file + rank) & 1) == 1;
				float x0 = col - 4f, x1 = x0 + 1f;
				float z0 = row - 4f, z1 = z0 + 1f;
				float depthShade = (7 - row) * 0.013f;
				int base = Ui.mix(light ? theme.light : theme.dark, 0xFF080810, depthShade);
				fillQuad3D(g, x0, 0f, z0, x1, 0f, z0, x1, 0f, z1, x0, 0f, z1, base, cx, cy, sc);
				if (theme.style == BoardTheme.Style.PLANKS) {
					int seam = Ui.mix(base, 0xFF000000, 0.16f);
					fillQuad3D(g, x0, 0f, z0 + 0.48f, x1, 0f, z0 + 0.48f, x1, 0f, z0 + 0.53f, x0, 0f, z0 + 0.53f, seam, cx, cy, sc);
				} else {
					int edge = Ui.mix(base, light ? 0xFFFFFFFF : 0xFF000000, 0.09f);
					fillQuad3D(g, x0, 0f, z0, x1, 0f, z0, x1, 0f, z0 + 0.07f, x0, 0f, z0 + 0.07f, edge, cx, cy, sc);
				}
				if (last != 0 && (ChessEngine.from(last) == s || ChessEngine.to(last) == s)) {
					fillQuad3D(g, x0, 0f, z0, x1, 0f, z0, x1, 0f, z1, x0, 0f, z1, 0x60FFE45C, cx, cy, sc);
				}
				if (s == selected) {
					fillQuad3D(g, x0, 0f, z0, x1, 0f, z0, x1, 0f, z1, x0, 0f, z1, 0x744F8CFF, cx, cy, sc);
				}
				if (s == checkSq) {
					fillQuad3D(g, x0, 0f, z0, x1, 0f, z0, x1, 0f, z1, x0, 0f, z1, 0x80FF2020, cx, cy, sc);
				}
				if (hover == s && game != null && game.canMoveNow() && (targets.contains(s) || isMine(game, e.piece(s)))) {
					fillQuad3D(g, x0, 0f, z0, x1, 0f, z0, x1, 0f, z1, x0, 0f, z1, 0x28FFFFFF, cx, cy, sc);
				}
			}
		}

		if (cfg.legalHints && game != null && selected >= 0) {
			for (int t : targets) {
				int f = ChessEngine.file(t), r = ChessEngine.rank(t);
				int col = flip ? 7 - f : f;
				int row = flip ? r : 7 - r;
				float x0 = col - 4f, z0 = row - 4f;
				boolean capture = e.piece(t) != 0 || (Math.abs(e.piece(selected)) == ChessEngine.PAWN && t == e.epSquare());
				if (capture) {
					int colRing = 0xAA101010;
					fillQuad3D(g, x0 + 0.06f, 0.004f, z0 + 0.06f, x0 + 0.94f, 0.004f, z0 + 0.06f, x0 + 0.94f, 0.004f, z0 + 0.16f, x0 + 0.06f, 0.004f, z0 + 0.16f, colRing, cx, cy, sc);
					fillQuad3D(g, x0 + 0.06f, 0.004f, z0 + 0.84f, x0 + 0.94f, 0.004f, z0 + 0.84f, x0 + 0.94f, 0.004f, z0 + 0.94f, x0 + 0.06f, 0.004f, z0 + 0.94f, colRing, cx, cy, sc);
					fillQuad3D(g, x0 + 0.06f, 0.004f, z0 + 0.16f, x0 + 0.16f, 0.004f, z0 + 0.16f, x0 + 0.16f, 0.004f, z0 + 0.84f, x0 + 0.06f, 0.004f, z0 + 0.84f, colRing, cx, cy, sc);
					fillQuad3D(g, x0 + 0.84f, 0.004f, z0 + 0.16f, x0 + 0.94f, 0.004f, z0 + 0.16f, x0 + 0.94f, 0.004f, z0 + 0.84f, x0 + 0.84f, 0.004f, z0 + 0.84f, colRing, cx, cy, sc);
				} else {
					fillQuad3D(g, x0 + 0.34f, 0.004f, z0 + 0.34f, x0 + 0.66f, 0.004f, z0 + 0.34f, x0 + 0.66f, 0.004f, z0 + 0.66f, x0 + 0.34f, 0.004f, z0 + 0.66f, 0x70101010, cx, cy, sc);
				}
			}
		}

		if (cfg.coordinates && size >= 140) {
			int labelCol = Ui.mix(theme.light, 0xFFFFFFFF, 0.35f);
			for (int i = 0; i < 8; i++) {
				int fileSq = flip ? 7 - i : i;
				int rankSq = flip ? i : 7 - i;
				String fl = String.valueOf((char) ('a' + fileSq));
				float fx = projX(i - 3.5f, -0.14f, 4.30f, cx, sc);
				float fy = projY(i - 3.5f, -0.14f, 4.30f, cy, sc);
				smallText(g, font, fl, fx - font.width(fl) * 0.32f, fy - 2.5f, labelCol);

				String rl = String.valueOf(rankSq + 1);
				float rx = projX(-4.22f, 0.02f, i - 3.5f, cx, sc);
				float ry = projY(-4.22f, 0.02f, i - 3.5f, cy, sc);
				smallText(g, font, rl, rx - font.width(rl) * 0.35f, ry - 3f, labelCol);
			}
		}

		List<int[]> order = new ArrayList<>(32);
		for (int row = 0; row < 8; row++) {
			for (int col = 0; col < 8; col++) {
				int file = flip ? 7 - col : col;
				int rank = flip ? row : 7 - row;
				int s = rank * 8 + file;
				int pc = e.piece(s);
				if (pc == 0 || (s == dragFrom && dragMoved)) {
					continue;
				}
				order.add(new int[]{col, row, pc});
			}
		}
		order.sort((a, b) -> Float.compare(distSq(b[0] - 3.5f, 0f, b[1] - 3.5f), distSq(a[0] - 3.5f, 0f, a[1] - 3.5f)));
		for (int[] item : order) {
			float wx = item[0] - 3.5f;
			float wz = item[1] - 3.5f;
			drawPiece3D(g, font, item[2], wx, 0f, wz, cfg, flip, cx, cy, sc);
		}

		if (dragFrom >= 0 && dragMoved && game != null) {
			g.nextStratum();
			int pc = e.piece(dragFrom);
			float nx = (mx - cx) / sc;
			float ny = (cy - my) / sc;
			float dx = FX + nx * RX + ny * UX;
			float dy = FY + nx * RY + ny * UY;
			float dz = FZ + nx * RZ + ny * UZ;
			if (dy < -0.05f) {
				float t = (0.55f - CAM_Y) / dy;
				float hx = Math.max(-4.5f, Math.min(4.5f, CAM_X + t * dx));
				float hz = Math.max(-4.5f, Math.min(4.5f, CAM_Z + t * dz));
				drawPiece3D(g, font, pc, hx, 0.55f, hz, cfg, flip, cx, cy, sc);
			} else {
				PieceArt.draw(g, font, pc, mx - 18, my - 18, 36, cfg.minecraftPieces, cfg.rankBadges, false);
			}
		}
	}

	private static boolean isMine(ChessGame game, int piece) {
		if (piece == 0) {
			return false;
		}
		int color = ChessEngine.colorOf(piece);
		return game.mode == ChessGame.Mode.LOCAL ? color == game.engine.sideToMove() : color == game.myColor && color == game.engine.sideToMove();
	}

	private static void drawBoardSlab(GuiGraphicsExtractor g, BoardTheme theme, float cx, float cy, float sc) {
		float r = 4.34f;
		float d = -0.44f;
		fillQuad3D(g, -r + 0.15f, d - 0.08f, -r + 0.15f, r + 0.25f, d - 0.08f, -r + 0.15f, r + 0.25f, d - 0.08f, r + 0.25f, -r + 0.15f, d - 0.08f, r + 0.25f, 0x55000000, cx, cy, sc);

		int rimTop = Ui.mix(theme.dark, 0xFF000000, 0.36f);
		int rimLight = Ui.mix(theme.light, 0xFF000000, 0.45f);
		int frontCol = Ui.mix(theme.dark, 0xFF000000, 0.50f);
		int frontTrim = Ui.mix(theme.dark, 0xFF000000, 0.25f);
		int sideCol = Ui.mix(theme.dark, 0xFF000000, 0.64f);

		fillQuad3D(g, -r, -0.01f, -r, r, -0.01f, -r, r, -0.01f, r, -r, -0.01f, r, rimTop, cx, cy, sc);
		fillQuad3D(g, -4.06f, -0.005f, -4.06f, 4.06f, -0.005f, -4.06f, 4.06f, -0.005f, 4.06f, -4.06f, -0.005f, 4.06f, rimLight, cx, cy, sc);
		fillQuad3D(g, r, 0f, -r, r, 0f, r, r, d, r, r, d, -r, sideCol, cx, cy, sc);
		fillQuad3D(g, -r, 0f, r, r, 0f, r, r, d, r, -r, d, r, frontCol, cx, cy, sc);
		fillQuad3D(g, -r, 0f, r, r, 0f, r, r, -0.08f, r, -r, -0.08f, r, frontTrim, cx, cy, sc);
	}

	// ============================================================================================ 3D Voxel / Textured Box Engine
	private record Uv(MobTextures.@Nullable Tex tex, int u, int v, int uw, int vh, int fallback, int maxGrid) {
	}

	private record Face(
			float x0, float y0, float z0,
			float x1, float y1, float z1,
			float x2, float y2, float z2,
			float x3, float y3, float z3,
			float distSq,
			float shade,
			@Nullable Uv uv,
			int solidColor) {
	}

	private static final class Mesh {
		final List<Face> faces = new ArrayList<>(56);
		final float pivotX, pivotZ;
		final boolean faceAway;

		Mesh(float pivotX, float pivotZ, boolean faceAway) {
			this.pivotX = pivotX;
			this.pivotZ = pivotZ;
			this.faceAway = faceAway;
		}

		void box(float x0, float y0, float z0, float x1, float y1, float z1, int baseColor) {
			boxTex(x0, y0, z0, x1, y1, z1, baseColor, null, null, null, null);
		}

		void boxTex(
				float x0, float y0, float z0,
				float x1, float y1, float z1,
				int baseColor,
				@Nullable Uv frontUv,
				@Nullable Uv topUv,
				@Nullable Uv sideUv) {
			boxTex(x0, y0, z0, x1, y1, z1, baseColor, frontUv, topUv, sideUv, sideUv);
		}

		/**
		 * Adds a 3D box with real vanilla Minecraft UVs for front (+Z local), top (+Y), side (±X), and back (-Z local).
		 * When faceAway is true, the box is rotated 180° around (pivotX, pivotZ) so the piece faces across the board
		 * toward the opponent and shows its authentic back UV toward the camera!
		 */
		void boxTex(
				float x0, float y0, float z0,
				float x1, float y1, float z1,
				int baseColor,
				@Nullable Uv frontUv,
				@Nullable Uv topUv,
				@Nullable Uv sideUv,
				@Nullable Uv backUv) {
			float wx0 = x0, wx1 = x1, wz0 = z0, wz1 = z1;
			Uv plusZUv = frontUv;
			Uv minusZUv = backUv != null ? backUv : sideUv;
			if (faceAway) {
				wx0 = 2f * pivotX - x1;
				wx1 = 2f * pivotX - x0;
				wz0 = 2f * pivotZ - z1;
				wz1 = 2f * pivotZ - z0;
				plusZUv = backUv != null ? backUv : sideUv;
				minusZUv = frontUv;
			}
			float mx = (wx0 + wx1) * 0.5f, my = (y0 + y1) * 0.5f, mz = (wz0 + wz1) * 0.5f;
			// Top (+Y)
			if (CAM_Y > y1) {
				if (faceAway) {
					faces.add(new Face(wx1, y1, wz1, wx0, y1, wz1, wx0, y1, wz0, wx1, y1, wz0, distSq(mx, y1, mz), 1.14f, topUv, shadeColor(baseColor, 1.14f)));
				} else {
					faces.add(new Face(wx0, y1, wz0, wx1, y1, wz0, wx1, y1, wz1, wx0, y1, wz1, distSq(mx, y1, mz), 1.14f, topUv, shadeColor(baseColor, 1.14f)));
				}
			}
			// World +Z face (facing camera)
			if (CAM_Z > wz1) {
				faces.add(new Face(wx0, y1, wz1, wx1, y1, wz1, wx1, y0, wz1, wx0, y0, wz1, distSq(mx, my, wz1), 1.00f, plusZUv, baseColor));
			}
			// World -Z face (facing away from camera)
			if (CAM_Z < wz0) {
				faces.add(new Face(wx1, y1, wz0, wx0, y1, wz0, wx0, y0, wz0, wx1, y0, wz0, distSq(mx, my, wz0), 0.72f, minusZUv, shadeColor(baseColor, 0.72f)));
			}
			// Left (-X)
			if (CAM_X < wx0) {
				faces.add(new Face(wx0, y1, wz0, wx0, y1, wz1, wx0, y0, wz1, wx0, y0, wz0, distSq(wx0, my, mz), 0.86f, sideUv, shadeColor(baseColor, 0.86f)));
			}
			// Right (+X)
			if (CAM_X > wx1) {
				faces.add(new Face(wx1, y1, wz1, wx1, y1, wz0, wx1, y0, wz0, wx1, y0, wz1, distSq(wx1, my, mz), 0.76f, sideUv, shadeColor(baseColor, 0.76f)));
			}
		}

		void render(GuiGraphicsExtractor g, float cx, float cy, float sc) {
			faces.sort(Comparator.comparingDouble((Face f) -> f.distSq).reversed());
			for (Face f : faces) {
				if (f.uv != null && f.uv.tex != null) {
					drawTexturedQuad3D(g, f, cx, cy, sc);
				} else {
					int col = f.uv != null ? shadeColor(f.uv.fallback, f.shade) : f.solidColor;
					fillQuad3D(g, f.x0, f.y0, f.z0, f.x1, f.y1, f.z1, f.x2, f.y2, f.z2, f.x3, f.y3, f.z3, col, cx, cy, sc);
				}
			}
		}
	}

	private static void drawPiece3D(
			GuiGraphicsExtractor g,
			Font font,
			int piece,
			float wx,
			float wy,
			float wz,
			ChessConfig cfg,
			boolean flip,
			float cx,
			float cy,
			float sc) {
		boolean white = piece > 0;
		int type = Math.abs(piece);
		// Both armies face each other across the board! Near/bottom side faces away (-Z); far/top side faces forward (+Z).
		boolean faceAway = (white != flip);

		if (wy < 0.05f) {
			fillQuad3D(g, wx - 0.34f, 0.003f, wz - 0.36f, wx + 0.44f, 0.003f, wz - 0.36f, wx + 0.44f, 0.003f, wz + 0.36f, wx - 0.34f, 0.003f, wz + 0.36f, 0x48000000, cx, cy, sc);
		}

		Mesh m = new Mesh(wx, wz, faceAway);
		int pedMain = white ? 0xFFF2ECE0 : 0xFF231C2B;
		int pedTrim = white ? 0xFFD8AE4A : 0xFFB83440;
		m.box(wx - 0.39f, wy + 0.00f, wz - 0.39f, wx + 0.39f, wy + 0.08f, wz + 0.39f, pedTrim);
		m.box(wx - 0.35f, wy + 0.08f, wz - 0.35f, wx + 0.35f, wy + 0.14f, wz + 0.35f, pedMain);

		float base = wy + 0.14f;
		if (cfg.minecraftPieces) {
			buildMobPiece(m, wx, base, wz, cfg.mobFor(piece), white);
		} else {
			buildClassicPiece(m, wx, base, wz, type, white);
		}
		m.render(g, cx, cy, sc);

		if (cfg.rankBadges) {
			String l = " PNBRQK".substring(type, type + 1);
			float bx0 = projX(wx + 0.34f, wy + 0.10f, wz + 0.36f, cx, sc);
			float by0 = projY(wx + 0.34f, wy + 0.10f, wz + 0.36f, cy, sc);
			smallText(g, font, l, bx0 - 2.5f, by0 - 5f, white ? 0xFFFFF3C4 : 0xFFFF9C9C);
		}
	}

	// ============================================================================================ 18 Selectable Standing Minecraft Mobs
	private static void buildMobPiece(Mesh m, float wx, float y, float wz, MobPiece mob, boolean white) {
		switch (mob) {
			case VILLAGER -> buildVillager(m, wx, y, wz);
			case ZOMBIE -> buildZombie(m, wx, y, wz);
			case HORSE -> buildHorse(m, wx, y, wz, false);
			case SKELETON_HORSE -> buildHorse(m, wx, y, wz, true);
			case EVOKER -> buildEvoker(m, wx, y, wz);
			case WITCH -> buildWitch(m, wx, y, wz);
			case IRON_GOLEM -> buildIronGolem(m, wx, y, wz);
			case PIGLIN -> buildPiglin(m, wx, y, wz);
			case ALBINO_DRAGON -> buildDragon(m, wx, y, wz, true);
			case ENDER_DRAGON -> buildDragon(m, wx, y, wz, false);
			case TECHNOBLADE -> buildTechnoblade(m, wx, y, wz, white);
			case CREEPER -> buildCreeper(m, wx, y, wz);
			case SKELETON -> buildSkeleton(m, wx, y, wz, false);
			case WITHER_SKELETON -> buildSkeleton(m, wx, y, wz, true);
			case ENDERMAN -> buildEnderman(m, wx, y, wz);
			case PILLAGER -> buildPillager(m, wx, y, wz);
			case STEVE -> buildPlayer(m, wx, y, wz, false);
			case ALEX -> buildPlayer(m, wx, y, wz, true);
		}
	}

	private static void buildVillager(Mesh m, float wx, float y, float wz) {
		MobTextures.Tex t = MobTextures.get(MobTextures.Kind.VILLAGER);
		m.boxTex(wx - 0.21f, y, wz - 0.12f, wx + 0.21f, y + 0.56f, wz + 0.12f, 0xFF7B5434,
			new Uv(t, 22, 26, 8, 12, 0xFF7B5434, 8), null,
			new Uv(t, 16, 26, 6, 12, 0xFF6B4628, 6), new Uv(t, 36, 26, 8, 12, 0xFF6B4628, 8));
		m.boxTex(wx - 0.27f, y + 0.28f, wz + 0.04f, wx + 0.27f, y + 0.45f, wz + 0.19f, 0xFF6F4A2C,
			new Uv(t, 44, 26, 8, 4, 0xFF6F4A2C, 6), null, null);
		m.box(wx - 0.22f, y + 0.52f, wz - 0.13f, wx + 0.22f, y + 0.57f, wz + 0.13f, 0xFFF2ECE0);
		m.boxTex(wx - 0.23f, y + 0.57f, wz - 0.22f, wx + 0.23f, y + 1.07f, wz + 0.22f, 0xFFC89468,
			new Uv(t, 8, 8, 8, 10, 0xFFC89468, 10),
			new Uv(t, 8, 0, 8, 8, 0xFFC89468, 8),
			new Uv(t, 0, 8, 8, 10, 0xFFB88458, 8),
			new Uv(t, 24, 8, 8, 10, 0xFFB88458, 8));
		m.boxTex(wx - 0.06f, y + 0.55f, wz + 0.22f, wx + 0.06f, y + 0.77f, wz + 0.31f, 0xFFB27B52,
			new Uv(t, 26, 2, 2, 4, 0xFFB27B52, 4), null, new Uv(t, 24, 2, 2, 4, 0xFFA06B44, 4));
	}

	private static void buildZombie(Mesh m, float wx, float y, float wz) {
		MobTextures.Tex t = MobTextures.get(MobTextures.Kind.ZOMBIE);
		m.boxTex(wx - 0.20f, y, wz - 0.11f, wx + 0.20f, y + 0.56f, wz + 0.11f, 0xFF2A9AA0,
			new Uv(t, 20, 20, 8, 12, 0xFF2A9AA0, 8), null,
			new Uv(t, 16, 20, 4, 12, 0xFF238288, 6), new Uv(t, 32, 20, 8, 12, 0xFF238288, 8));
		Uv arm = new Uv(t, 44, 20, 4, 12, 0xFF5A9848, 6);
		m.boxTex(wx - 0.31f, y + 0.38f, wz - 0.06f, wx - 0.20f, y + 0.53f, wz + 0.34f, 0xFF5A9848, arm, arm, arm);
		m.boxTex(wx + 0.20f, y + 0.38f, wz - 0.06f, wx + 0.31f, y + 0.53f, wz + 0.34f, 0xFF5A9848, arm, arm, arm);
		m.boxTex(wx - 0.23f, y + 0.56f, wz - 0.23f, wx + 0.23f, y + 1.02f, wz + 0.23f, 0xFF5B9E48,
			new Uv(t, 8, 8, 8, 8, 0xFF5B9E48, 8),
			new Uv(t, 8, 0, 8, 8, 0xFF508E3E, 8),
			new Uv(t, 0, 8, 8, 8, 0xFF4C863A, 8),
			new Uv(t, 24, 8, 8, 8, 0xFF4C863A, 8));
	}

	private static void buildHorse(Mesh m, float wx, float y, float wz, boolean skeleton) {
		MobTextures.Tex t = MobTextures.get(skeleton ? MobTextures.Kind.SKELETON_HORSE : MobTextures.Kind.HORSE);
		int bodyCol = skeleton ? 0xFFDCDAD0 : 0xFF966238;
		int maneCol = skeleton ? 0xFF8C8A80 : 0xFF3A2414;
		int saddleCol = skeleton ? 0xFF38202C : 0xFFF0EAE0;

		m.box(wx - 0.22f, y, wz - 0.16f, wx + 0.22f, y + 0.36f, wz + 0.16f, bodyCol);
		m.box(wx - 0.23f, y + 0.14f, wz - 0.17f, wx + 0.23f, y + 0.26f, wz + 0.17f, saddleCol);
		m.boxTex(wx - 0.16f, y + 0.34f, wz - 0.14f, wx + 0.16f, y + 0.80f, wz + 0.14f, bodyCol,
			new Uv(t, 7, 42, 4, 10, bodyCol, 6), null, new Uv(t, 0, 42, 7, 10, bodyCol, 6));
		// Distinctive mane down the back of the neck (looks great from behind!)
		m.box(wx - 0.06f, y + 0.34f, wz - 0.22f, wx + 0.06f, y + 0.96f, wz - 0.14f, maneCol);
		m.boxTex(wx - 0.19f, y + 0.78f, wz - 0.16f, wx + 0.19f, y + 1.12f, wz + 0.18f, bodyCol,
			new Uv(t, 7, 20, 6, 5, bodyCol, 6),
			new Uv(t, 7, 13, 6, 7, bodyCol, 6),
			new Uv(t, 0, 20, 7, 5, bodyCol, 7),
			new Uv(t, 19, 20, 6, 5, bodyCol, 6));
		m.boxTex(wx - 0.14f, y + 0.78f, wz + 0.18f, wx + 0.14f, y + 1.00f, wz + 0.38f, bodyCol,
			new Uv(t, 5, 30, 4, 5, bodyCol, 5),
			new Uv(t, 5, 25, 4, 5, bodyCol, 5),
			new Uv(t, 0, 30, 5, 5, bodyCol, 5));
		m.box(wx - 0.17f, y + 1.12f, wz - 0.10f, wx - 0.08f, y + 1.28f, wz - 0.01f, bodyCol);
		m.box(wx + 0.08f, y + 1.12f, wz - 0.10f, wx + 0.17f, y + 1.28f, wz - 0.01f, bodyCol);
	}

	private static void buildEvoker(Mesh m, float wx, float y, float wz) {
		MobTextures.Tex t = MobTextures.get(MobTextures.Kind.EVOKER);
		m.boxTex(wx - 0.22f, y, wz - 0.13f, wx + 0.22f, y + 0.66f, wz + 0.13f, 0xFF3A3E4A,
			new Uv(t, 6, 44, 8, 16, 0xFF3A3E4A, 8), null,
			new Uv(t, 16, 26, 6, 12, 0xFF2E323E, 6), new Uv(t, 20, 44, 8, 16, 0xFF2E323E, 8));
		m.box(wx - 0.23f, y + 0.02f, wz - 0.14f, wx + 0.23f, y + 0.09f, wz + 0.14f, 0xFFE2B83E);
		m.box(wx - 0.24f, y + 0.58f, wz - 0.14f, wx + 0.24f, y + 0.66f, wz + 0.14f, 0xFFF2ECE0);
		m.boxTex(wx - 0.28f, y + 0.34f, wz + 0.04f, wx + 0.28f, y + 0.52f, wz + 0.19f, 0xFF3A3E4A,
			new Uv(t, 44, 26, 8, 4, 0xFF3A3E4A, 6), null, null);
		m.boxTex(wx - 0.23f, y + 0.66f, wz - 0.22f, wx + 0.23f, y + 1.18f, wz + 0.22f, 0xFFB8B8AE,
			new Uv(t, 8, 8, 8, 10, 0xFFB8B8AE, 10),
			new Uv(t, 8, 0, 8, 8, 0xFFA4A49A, 8),
			new Uv(t, 0, 8, 8, 10, 0xFFA4A49A, 8),
			new Uv(t, 24, 8, 8, 10, 0xFFA4A49A, 8));
		m.boxTex(wx - 0.06f, y + 0.64f, wz + 0.22f, wx + 0.06f, y + 0.86f, wz + 0.31f, 0xFFA2A298,
			new Uv(t, 26, 2, 2, 4, 0xFFA2A298, 4), null, null);
	}

	private static void buildWitch(Mesh m, float wx, float y, float wz) {
		MobTextures.Tex t = MobTextures.get(MobTextures.Kind.WITCH);
		m.boxTex(wx - 0.22f, y, wz - 0.13f, wx + 0.22f, y + 0.64f, wz + 0.13f, 0xFF562878,
			new Uv(t, 22, 26, 8, 12, 0xFF562878, 8), null,
			new Uv(t, 16, 26, 6, 12, 0xFF421D5E, 6), new Uv(t, 36, 26, 8, 12, 0xFF421D5E, 8));
		m.box(wx - 0.27f, y + 0.34f, wz + 0.04f, wx + 0.27f, y + 0.50f, wz + 0.18f, 0xFF4E236E);
		m.boxTex(wx - 0.22f, y + 0.64f, wz - 0.21f, wx + 0.22f, y + 1.12f, wz + 0.21f, 0xFFC2A088,
			new Uv(t, 8, 8, 8, 10, 0xFFC2A088, 10),
			new Uv(t, 8, 0, 8, 8, 0xFF2B2430, 8),
			new Uv(t, 0, 8, 8, 10, 0xFFB08E78, 8),
			new Uv(t, 24, 8, 8, 10, 0xFFB08E78, 8));
		m.boxTex(wx - 0.06f, y + 0.62f, wz + 0.21f, wx + 0.06f, y + 0.84f, wz + 0.30f, 0xFFB08A72,
			new Uv(t, 26, 2, 2, 4, 0xFFB08A72, 4), null, null);
		m.box(wx - 0.33f, y + 1.12f, wz - 0.32f, wx + 0.33f, y + 1.19f, wz + 0.32f, 0xFF201C26);
		m.box(wx - 0.23f, y + 1.19f, wz - 0.22f, wx + 0.23f, y + 1.27f, wz + 0.22f, 0xFF3E8E46);
		m.box(wx - 0.07f, y + 1.19f, wz + 0.20f, wx + 0.07f, y + 1.28f, wz + 0.25f, 0xFFF0C438);
		m.box(wx - 0.18f, y + 1.27f, wz - 0.18f, wx + 0.18f, y + 1.44f, wz + 0.16f, 0xFF24202C);
		m.box(wx - 0.10f, y + 1.44f, wz - 0.16f, wx + 0.12f, y + 1.56f, wz + 0.06f, 0xFF24202C);
		m.box(wx - 0.03f, y + 1.56f, wz - 0.18f, wx + 0.09f, y + 1.65f, wz - 0.05f, 0xFF2C2636);
	}

	private static void buildIronGolem(Mesh m, float wx, float y, float wz) {
		MobTextures.Tex t = MobTextures.get(MobTextures.Kind.IRON_GOLEM);
		m.boxTex(wx - 0.29f, y + 0.10f, wz - 0.16f, wx + 0.29f, y + 0.76f, wz + 0.16f, 0xFFD2D2CE,
			new Uv(t, 11, 51, 18, 12, 0xFFD2D2CE, 10),
			new Uv(t, 11, 40, 18, 11, 0xFFDCDCD8, 8),
			new Uv(t, 0, 51, 11, 12, 0xFFB8B8B4, 6),
			new Uv(t, 40, 51, 18, 12, 0xFFC4C4C0, 10));
		m.box(wx - 0.22f, y, wz - 0.12f, wx - 0.05f, y + 0.14f, wz + 0.12f, 0xFFB4B4B0);
		m.box(wx + 0.05f, y, wz - 0.12f, wx + 0.22f, y + 0.14f, wz + 0.12f, 0xFFB4B4B0);
		Uv armUv = new Uv(t, 66, 27, 4, 24, 0xFFC8C8C4, 6);
		m.boxTex(wx - 0.41f, y + 0.06f, wz - 0.12f, wx - 0.29f, y + 0.74f, wz + 0.12f, 0xFFC8C8C4, armUv, null, armUv);
		m.boxTex(wx + 0.29f, y + 0.06f, wz - 0.12f, wx + 0.41f, y + 0.74f, wz + 0.12f, 0xFFC8C8C4, armUv, null, armUv);
		m.boxTex(wx - 0.22f, y + 0.76f, wz - 0.21f, wx + 0.22f, y + 1.24f, wz + 0.21f, 0xFFD4D4D0,
			new Uv(t, 8, 8, 8, 10, 0xFFD4D4D0, 10),
			new Uv(t, 8, 0, 8, 8, 0xFFE0E0DC, 8),
			new Uv(t, 0, 8, 8, 10, 0xFFB8B8B4, 8),
			new Uv(t, 24, 8, 8, 10, 0xFFC4C4C0, 8));
		m.boxTex(wx - 0.06f, y + 0.73f, wz + 0.21f, wx + 0.06f, y + 0.96f, wz + 0.30f, 0xFFB8B8B4,
			new Uv(t, 26, 2, 2, 4, 0xFFB8B8B4, 4), null, null);
	}

	private static void buildPiglin(Mesh m, float wx, float y, float wz) {
		MobTextures.Tex t = MobTextures.get(MobTextures.Kind.PIGLIN);
		m.boxTex(wx - 0.23f, y, wz - 0.13f, wx + 0.23f, y + 0.68f, wz + 0.13f, 0xFF7B4A2D,
			new Uv(t, 20, 20, 8, 12, 0xFF7B4A2D, 8), null,
			new Uv(t, 16, 20, 4, 12, 0xFF633A22, 6), new Uv(t, 32, 20, 8, 12, 0xFF633A22, 8));
		Uv armUv = new Uv(t, 44, 20, 4, 12, 0xFFE4A288, 6);
		m.boxTex(wx - 0.35f, y + 0.14f, wz - 0.10f, wx - 0.23f, y + 0.66f, wz + 0.10f, 0xFFE4A288, armUv, null, armUv);
		m.boxTex(wx + 0.23f, y + 0.14f, wz - 0.10f, wx + 0.35f, y + 0.66f, wz + 0.10f, 0xFFE4A288, armUv, null, armUv);
		m.boxTex(wx - 0.28f, y + 0.68f, wz - 0.22f, wx + 0.28f, y + 1.14f, wz + 0.22f, 0xFFE8A288,
			new Uv(t, 10, 8, 10, 8, 0xFFE8A288, 10),
			new Uv(t, 10, 0, 10, 8, 0xFFDC967C, 8),
			new Uv(t, 0, 8, 8, 8, 0xFFD08A72, 8),
			new Uv(t, 28, 8, 10, 8, 0xFFD08A72, 8));
		m.boxTex(wx - 0.12f, y + 0.69f, wz + 0.22f, wx + 0.12f, y + 0.90f, wz + 0.32f, 0xFFF2B29C,
			new Uv(t, 32, 2, 4, 4, 0xFFF2B29C, 4), null, null);
		m.box(wx - 0.16f, y + 0.71f, wz + 0.22f, wx - 0.11f, y + 0.81f, wz + 0.31f, 0xFFF4F0E4);
		m.box(wx + 0.11f, y + 0.71f, wz + 0.22f, wx + 0.16f, y + 0.81f, wz + 0.31f, 0xFFF4F0E4);
		m.box(wx - 0.35f, y + 0.78f, wz - 0.08f, wx - 0.28f, y + 1.04f, wz + 0.08f, 0xFFD68E76);
		m.box(wx + 0.28f, y + 0.78f, wz - 0.08f, wx + 0.35f, y + 1.04f, wz + 0.08f, 0xFFD68E76);
	}

	private static void buildDragon(Mesh m, float wx, float y, float wz, boolean albino) {
		MobTextures.Tex t = MobTextures.get(albino ? MobTextures.Kind.ALBINO_DRAGON : MobTextures.Kind.ENDER_DRAGON);
		int scale = albino ? 0xFFF0EDE6 : 0xFF282634;
		int scaleDark = albino ? 0xFFC6C8D4 : 0xFF1A1822;
		int horn = albino ? 0xFFDAD8D0 : 0xFF565468;
		int wingBone = albino ? 0xFFC8CBD6 : 0xFF424052;
		int wingMem = albino ? 0xFFF6F4F0 : 0xFF241E2E;

		// Spread 3D Dragon Wings (look majestic both from front and behind!)
		Uv wingUv = new Uv(t, 0, 144, 56, 56, wingMem, 6);
		m.boxTex(wx - 0.58f, y + 0.42f, wz - 0.16f, wx - 0.18f, y + 1.12f, wz - 0.08f, wingMem, wingUv, null, null, wingUv);
		m.box(wx - 0.60f, y + 1.08f, wz - 0.17f, wx - 0.18f, y + 1.16f, wz - 0.06f, wingBone);
		m.boxTex(wx + 0.18f, y + 0.42f, wz - 0.16f, wx + 0.58f, y + 1.12f, wz - 0.08f, wingMem, wingUv, null, null, wingUv);
		m.box(wx + 0.18f, y + 1.08f, wz - 0.17f, wx + 0.60f, y + 1.16f, wz - 0.06f, wingBone);

		// Dragon dorsal spine spikes & tail (visible and dramatic from behind!)
		m.box(wx - 0.05f, y + 0.02f, wz - 0.34f, wx + 0.05f, y + 0.16f, wz - 0.15f, scaleDark);
		m.box(wx - 0.04f, y + 0.32f, wz - 0.22f, wx + 0.04f, y + 0.48f, wz - 0.14f, horn);
		m.box(wx - 0.04f, y + 0.62f, wz - 0.20f, wx + 0.04f, y + 0.76f, wz - 0.12f, horn);

		// Standing Dragon torso & neck
		m.boxTex(wx - 0.22f, y, wz - 0.15f, wx + 0.22f, y + 0.56f, wz + 0.15f, scale,
			new Uv(t, 24, 0, 24, 24, scale, 6), null,
			new Uv(t, 0, 24, 24, 24, scaleDark, 6), new Uv(t, 24, 0, 24, 24, scaleDark, 6));
		m.box(wx - 0.15f, y + 0.56f, wz - 0.12f, wx + 0.15f, y + 0.80f, wz + 0.12f, scaleDark);
		m.box(wx - 0.18f, y + 0.54f, wz - 0.14f, wx + 0.18f, y + 0.61f, wz + 0.14f, 0xFFE8BC38);

		// Real Minecraft Dragon Head + Snout + Horns
		m.boxTex(wx - 0.25f, y + 0.78f, wz - 0.24f, wx + 0.25f, y + 1.28f, wz + 0.24f, scale,
			new Uv(t, 128, 46, 16, 16, scale, 8),
			new Uv(t, 128, 30, 16, 16, scale, 6),
			new Uv(t, 112, 46, 16, 16, scaleDark, 6),
			new Uv(t, 160, 46, 16, 16, scaleDark, 6));
		m.boxTex(wx - 0.18f, y + 0.84f, wz + 0.24f, wx + 0.18f, y + 1.04f, wz + 0.44f, scale,
			new Uv(t, 192, 60, 12, 5, scale, 6),
			new Uv(t, 192, 44, 12, 16, scale, 6),
			new Uv(t, 176, 60, 16, 5, scaleDark, 6));
		m.box(wx - 0.16f, y + 0.77f, wz + 0.22f, wx + 0.16f, y + 0.84f, wz + 0.40f, scaleDark);
		m.box(wx - 0.21f, y + 1.28f, wz - 0.12f, wx - 0.11f, y + 1.48f, wz + 0.02f, horn);
		m.box(wx + 0.11f, y + 1.28f, wz - 0.12f, wx + 0.21f, y + 1.48f, wz + 0.02f, horn);
	}

	private static void buildTechnoblade(Mesh m, float wx, float y, float wz, boolean white) {
		MobTextures.Tex pig = MobTextures.get(MobTextures.Kind.PIG);
		int cape = white ? 0xFFF4EFE2 : 0xFF201E2A;
		int capeTrim = white ? 0xFFE6BA38 : 0xFFB82834;
		int tunic = white ? 0xFF3E4C9A : 0xFF2E2A48;

		// Majestic royal draped cape behind torso (with gold/crimson border — looks awesome from behind!)
		m.box(wx - 0.28f, y + 0.02f, wz - 0.20f, wx + 0.28f, y + 0.74f, wz - 0.12f, cape);
		m.box(wx - 0.29f, y + 0.02f, wz - 0.21f, wx + 0.29f, y + 0.11f, wz - 0.11f, capeTrim);
		m.box(wx - 0.05f, y + 0.12f, wz - 0.21f, wx + 0.05f, y + 0.68f, wz - 0.19f, capeTrim);
		// Royal tunic torso + sleeves
		m.box(wx - 0.23f, y, wz - 0.12f, wx + 0.23f, y + 0.74f, wz + 0.12f, tunic);
		m.box(wx - 0.05f, y + 0.04f, wz + 0.11f, wx + 0.05f, y + 0.72f, wz + 0.14f, 0xFFF0C438);
		m.box(wx - 0.24f, y + 0.67f, wz - 0.14f, wx + 0.24f, y + 0.75f, wz + 0.14f, capeTrim);
		m.box(wx - 0.34f, y + 0.18f, wz - 0.10f, wx - 0.23f, y + 0.72f, wz + 0.10f, cape);
		m.box(wx + 0.23f, y + 0.18f, wz - 0.10f, wx + 0.34f, y + 0.72f, wz + 0.10f, cape);
		m.box(wx - 0.34f, y + 0.14f, wz - 0.09f, wx - 0.23f, y + 0.24f, wz + 0.09f, 0xFFF0A2A2);
		m.box(wx + 0.23f, y + 0.14f, wz - 0.09f, wx + 0.34f, y + 0.24f, wz + 0.09f, 0xFFF0A2A2);

		// Real Minecraft Pig Head (front, top, side, and back UVs!)
		m.boxTex(wx - 0.26f, y + 0.74f, wz - 0.25f, wx + 0.26f, y + 1.26f, wz + 0.25f, 0xFFF2A4A4,
			new Uv(pig, 8, 8, 8, 8, 0xFFF2A4A4, 8),
			new Uv(pig, 8, 0, 8, 8, 0xFFE89898, 8),
			new Uv(pig, 0, 8, 8, 8, 0xFFE09090, 8),
			new Uv(pig, 24, 8, 8, 8, 0xFFE69696, 8));
		// Protruding 3D Pig Snout
		m.boxTex(wx - 0.13f, y + 0.79f, wz + 0.25f, wx + 0.13f, y + 0.99f, wz + 0.35f, 0xFFF7B8B8,
			new Uv(pig, 17, 17, 4, 3, 0xFFF7B8B8, 4),
			new Uv(pig, 17, 16, 4, 1, 0xFFF2A8A8, 4),
			new Uv(pig, 16, 17, 1, 3, 0xFFE49898, 3));

		// 3D Golden Jeweled Technoblade Crown (jewels on both front & back band so it shines from either side!)
		int gold = 0xFFF6C830;
		m.box(wx - 0.28f, y + 1.25f, wz - 0.27f, wx + 0.28f, y + 1.38f, wz + 0.27f, gold);
		m.box(wx - 0.27f, y + 1.38f, wz + 0.14f, wx - 0.17f, y + 1.52f, wz + 0.26f, gold);
		m.box(wx - 0.06f, y + 1.38f, wz + 0.14f, wx + 0.06f, y + 1.56f, wz + 0.26f, gold);
		m.box(wx + 0.17f, y + 1.38f, wz + 0.14f, wx + 0.27f, y + 1.52f, wz + 0.26f, gold);
		m.box(wx - 0.27f, y + 1.38f, wz - 0.26f, wx - 0.17f, y + 1.51f, wz - 0.14f, gold);
		m.box(wx - 0.06f, y + 1.38f, wz - 0.26f, wx + 0.06f, y + 1.55f, wz - 0.14f, gold);
		m.box(wx + 0.17f, y + 1.38f, wz - 0.26f, wx + 0.27f, y + 1.51f, wz - 0.14f, gold);
		// Front jewels
		m.box(wx - 0.21f, y + 1.28f, wz + 0.26f, wx - 0.11f, y + 1.36f, wz + 0.30f, 0xFF3478F0);
		m.box(wx - 0.05f, y + 1.28f, wz + 0.26f, wx + 0.05f, y + 1.37f, wz + 0.30f, 0xFFE22834);
		m.box(wx + 0.11f, y + 1.28f, wz + 0.26f, wx + 0.21f, y + 1.36f, wz + 0.30f, 0xFF30B84C);
		// Back jewels
		m.box(wx - 0.21f, y + 1.28f, wz - 0.30f, wx - 0.11f, y + 1.36f, wz - 0.26f, 0xFF30B84C);
		m.box(wx - 0.05f, y + 1.28f, wz - 0.30f, wx + 0.05f, y + 1.37f, wz - 0.26f, 0xFFE22834);
		m.box(wx + 0.11f, y + 1.28f, wz - 0.30f, wx + 0.21f, y + 1.36f, wz - 0.26f, 0xFF3478F0);
	}

	private static void buildCreeper(Mesh m, float wx, float y, float wz) {
		MobTextures.Tex t = MobTextures.get(MobTextures.Kind.CREEPER);
		// 4 blocky Creeper feet
		Uv leg = new Uv(t, 4, 20, 4, 6, 0xFF4CA844, 4);
		m.boxTex(wx - 0.20f, y, wz + 0.06f, wx - 0.02f, y + 0.22f, wz + 0.22f, 0xFF4CA844, leg, null, leg);
		m.boxTex(wx + 0.02f, y, wz + 0.06f, wx + 0.20f, y + 0.22f, wz + 0.22f, 0xFF4CA844, leg, null, leg);
		m.boxTex(wx - 0.20f, y, wz - 0.22f, wx - 0.02f, y + 0.22f, wz - 0.06f, 0xFF4CA844, leg, null, leg);
		m.boxTex(wx + 0.02f, y, wz - 0.22f, wx + 0.20f, y + 0.22f, wz - 0.06f, 0xFF4CA844, leg, null, leg);
		// Standing Creeper torso
		m.boxTex(wx - 0.19f, y + 0.22f, wz - 0.11f, wx + 0.19f, y + 0.72f, wz + 0.11f, 0xFF56B84C,
			new Uv(t, 20, 20, 8, 12, 0xFF56B84C, 8), null,
			new Uv(t, 16, 20, 4, 12, 0xFF48A040, 6), new Uv(t, 32, 20, 8, 12, 0xFF48A040, 8));
		// Iconic Creeper 8x8 head
		m.boxTex(wx - 0.24f, y + 0.72f, wz - 0.23f, wx + 0.24f, y + 1.18f, wz + 0.23f, 0xFF56B84C,
			new Uv(t, 8, 8, 8, 8, 0xFF56B84C, 8),
			new Uv(t, 8, 0, 8, 8, 0xFF50AE46, 8),
			new Uv(t, 0, 8, 8, 8, 0xFF48A040, 8),
			new Uv(t, 24, 8, 8, 8, 0xFF48A040, 8));
	}

	private static void buildSkeleton(Mesh m, float wx, float y, float wz, boolean wither) {
		MobTextures.Tex t = MobTextures.get(wither ? MobTextures.Kind.WITHER_SKELETON : MobTextures.Kind.SKELETON);
		int col = wither ? 0xFF34343A : 0xFFDCDCD6;
		float hBoost = wither ? 0.10f : 0f;
		// Ribcage torso
		m.boxTex(wx - 0.19f, y, wz - 0.10f, wx + 0.19f, y + 0.60f + hBoost, wz + 0.10f, col,
			new Uv(t, 20, 20, 8, 12, col, 8), null,
			new Uv(t, 16, 20, 4, 12, col, 6), new Uv(t, 32, 20, 8, 12, col, 8));
		// Slim bony arms
		m.box(wx - 0.28f, y + 0.16f, wz - 0.05f, wx - 0.19f, y + 0.58f + hBoost, wz + 0.05f, col);
		m.box(wx + 0.19f, y + 0.16f, wz - 0.05f, wx + 0.28f, y + 0.58f + hBoost, wz + 0.05f, col);
		// Real 8x8 Skeleton / Wither Skeleton skull
		m.boxTex(wx - 0.23f, y + 0.60f + hBoost, wz - 0.23f, wx + 0.23f, y + 1.06f + hBoost, wz + 0.23f, col,
			new Uv(t, 8, 8, 8, 8, col, 8),
			new Uv(t, 8, 0, 8, 8, col, 8),
			new Uv(t, 0, 8, 8, 8, col, 8),
			new Uv(t, 24, 8, 8, 8, col, 8));
	}

	private static void buildEnderman(Mesh m, float wx, float y, float wz) {
		MobTextures.Tex t = MobTextures.get(MobTextures.Kind.ENDERMAN);
		// Tall sleek obsidian Enderman torso & slender long arms
		m.box(wx - 0.18f, y, wz - 0.09f, wx + 0.18f, y + 0.80f, wz + 0.09f, 0xFF16161C);
		m.box(wx - 0.26f, y + 0.10f, wz - 0.05f, wx - 0.18f, y + 0.78f, wz + 0.05f, 0xFF1A1A22);
		m.box(wx + 0.18f, y + 0.10f, wz - 0.05f, wx + 0.26f, y + 0.78f, wz + 0.05f, 0xFF1A1A22);
		// Real Enderman 8x8 head with glowing purple eyes!
		m.boxTex(wx - 0.23f, y + 0.80f, wz - 0.23f, wx + 0.23f, y + 1.26f, wz + 0.23f, 0xFF181820,
			new Uv(t, 8, 8, 8, 8, 0xFF181820, 8),
			new Uv(t, 8, 0, 8, 8, 0xFF14141A, 8),
			new Uv(t, 0, 8, 8, 8, 0xFF14141A, 8),
			new Uv(t, 24, 8, 8, 8, 0xFF14141A, 8));
	}

	private static void buildPillager(Mesh m, float wx, float y, float wz) {
		MobTextures.Tex t = MobTextures.get(MobTextures.Kind.PILLAGER);
		m.boxTex(wx - 0.22f, y, wz - 0.13f, wx + 0.22f, y + 0.62f, wz + 0.13f, 0xFF5A4038,
			new Uv(t, 22, 26, 8, 12, 0xFF5A4038, 8), null,
			new Uv(t, 16, 26, 6, 12, 0xFF4A342C, 6), new Uv(t, 36, 26, 8, 12, 0xFF4A342C, 8));
		m.box(wx - 0.32f, y + 0.20f, wz - 0.09f, wx - 0.22f, y + 0.60f, wz + 0.09f, 0xFF4E3830);
		m.box(wx + 0.22f, y + 0.20f, wz - 0.09f, wx + 0.32f, y + 0.60f, wz + 0.09f, 0xFF4E3830);
		m.boxTex(wx - 0.23f, y + 0.62f, wz - 0.22f, wx + 0.23f, y + 1.12f, wz + 0.22f, 0xFFA8A8A0,
			new Uv(t, 8, 8, 8, 10, 0xFFA8A8A0, 10),
			new Uv(t, 8, 0, 8, 8, 0xFF989890, 8),
			new Uv(t, 0, 8, 8, 10, 0xFF989890, 8),
			new Uv(t, 24, 8, 8, 10, 0xFF989890, 8));
		m.boxTex(wx - 0.06f, y + 0.60f, wz + 0.22f, wx + 0.06f, y + 0.82f, wz + 0.31f, 0xFF96968E,
			new Uv(t, 26, 2, 2, 4, 0xFF96968E, 4), null, null);
	}

	private static void buildPlayer(Mesh m, float wx, float y, float wz, boolean alex) {
		MobTextures.Tex t = MobTextures.get(alex ? MobTextures.Kind.ALEX : MobTextures.Kind.STEVE);
		int shirt = alex ? 0xFF5EA846 : 0xFF2EA8B4;
		int skin = alex ? 0xFFE4B898 : 0xFFC8946C;
		m.boxTex(wx - 0.21f, y, wz - 0.11f, wx + 0.21f, y + 0.60f, wz + 0.11f, shirt,
			new Uv(t, 20, 20, 8, 12, shirt, 8), null,
			new Uv(t, 16, 20, 4, 12, shirt, 6), new Uv(t, 32, 20, 8, 12, shirt, 8));
		float armW = alex ? 0.09f : 0.11f;
		Uv armUv = new Uv(t, 44, 20, alex ? 3 : 4, 12, skin, 6);
		m.boxTex(wx - 0.21f - armW, y + 0.14f, wz - 0.09f, wx - 0.21f, y + 0.58f, wz + 0.09f, skin, armUv, null, armUv);
		m.boxTex(wx + 0.21f, y + 0.14f, wz - 0.09f, wx + 0.21f + armW, y + 0.58f, wz + 0.09f, skin, armUv, null, armUv);
		m.boxTex(wx - 0.23f, y + 0.60f, wz - 0.23f, wx + 0.23f, y + 1.06f, wz + 0.23f, skin,
			new Uv(t, 8, 8, 8, 8, skin, 8),
			new Uv(t, 8, 0, 8, 8, skin, 8),
			new Uv(t, 0, 8, 8, 8, skin, 8),
			new Uv(t, 24, 8, 8, 8, skin, 8));
	}

	// ============================================================================================ Classic 3D Staunton Sculptures
	private static void buildClassicPiece(Mesh m, float wx, float y, float wz, int type, boolean white) {
		int body = white ? 0xFFF2ECE0 : 0xFF322E3C;
		int accent = white ? 0xFFD8CEBC : 0xFF4A4458;
		switch (type) {
			case ChessEngine.PAWN -> {
				m.box(wx - 0.22f, y, wz - 0.22f, wx + 0.22f, y + 0.16f, wz + 0.22f, accent);
				m.box(wx - 0.14f, y + 0.16f, wz - 0.14f, wx + 0.14f, y + 0.56f, wz + 0.14f, body);
				m.box(wx - 0.19f, y + 0.56f, wz - 0.19f, wx + 0.19f, y + 0.88f, wz + 0.19f, body);
			}
			case ChessEngine.ROOK -> {
				m.box(wx - 0.24f, y, wz - 0.24f, wx + 0.24f, y + 0.18f, wz + 0.24f, accent);
				m.box(wx - 0.19f, y + 0.18f, wz - 0.19f, wx + 0.19f, y + 0.84f, wz + 0.19f, body);
				m.box(wx - 0.25f, y + 0.84f, wz - 0.25f, wx + 0.25f, y + 0.96f, wz + 0.25f, accent);
				m.box(wx - 0.25f, y + 0.96f, wz - 0.25f, wx - 0.10f, y + 1.12f, wz - 0.10f, body);
				m.box(wx + 0.10f, y + 0.96f, wz - 0.25f, wx + 0.25f, y + 1.12f, wz - 0.10f, body);
				m.box(wx - 0.25f, y + 0.96f, wz + 0.10f, wx - 0.10f, y + 1.12f, wz + 0.25f, body);
				m.box(wx + 0.10f, y + 0.96f, wz + 0.10f, wx + 0.25f, y + 1.12f, wz + 0.25f, body);
			}
			case ChessEngine.KNIGHT -> {
				m.box(wx - 0.24f, y, wz - 0.24f, wx + 0.24f, y + 0.18f, wz + 0.24f, accent);
				m.box(wx - 0.17f, y + 0.18f, wz - 0.18f, wx + 0.17f, y + 0.72f, wz + 0.12f, body);
				m.box(wx - 0.16f, y + 0.72f, wz - 0.16f, wx + 0.16f, y + 1.06f, wz + 0.22f, body);
				m.box(wx - 0.13f, y + 0.76f, wz + 0.18f, wx + 0.13f, y + 0.96f, wz + 0.34f, accent);
			}
			case ChessEngine.BISHOP -> {
				m.box(wx - 0.24f, y, wz - 0.24f, wx + 0.24f, y + 0.16f, wz + 0.24f, accent);
				m.box(wx - 0.15f, y + 0.16f, wz - 0.15f, wx + 0.15f, y + 0.78f, wz + 0.15f, body);
				m.box(wx - 0.20f, y + 0.78f, wz - 0.20f, wx + 0.20f, y + 1.10f, wz + 0.20f, body);
				m.box(wx - 0.08f, y + 1.10f, wz - 0.08f, wx + 0.08f, y + 1.24f, wz + 0.08f, accent);
			}
			case ChessEngine.QUEEN -> {
				m.box(wx - 0.26f, y, wz - 0.26f, wx + 0.26f, y + 0.18f, wz + 0.26f, accent);
				m.box(wx - 0.17f, y + 0.18f, wz - 0.17f, wx + 0.17f, y + 0.94f, wz + 0.17f, body);
				m.box(wx - 0.24f, y + 0.94f, wz - 0.24f, wx + 0.24f, y + 1.10f, wz + 0.24f, 0xFFE6BA38);
				m.box(wx - 0.22f, y + 1.10f, wz + 0.12f, wx - 0.12f, y + 1.28f, wz + 0.22f, 0xFFE6BA38);
				m.box(wx + 0.12f, y + 1.10f, wz + 0.12f, wx + 0.22f, y + 1.28f, wz + 0.22f, 0xFFE6BA38);
				m.box(wx - 0.06f, y + 1.10f, wz - 0.06f, wx + 0.06f, y + 1.34f, wz + 0.06f, 0xFFE6BA38);
			}
			case ChessEngine.KING -> {
				m.box(wx - 0.27f, y, wz - 0.27f, wx + 0.27f, y + 0.20f, wz + 0.27f, accent);
				m.box(wx - 0.18f, y + 0.20f, wz - 0.18f, wx + 0.18f, y + 1.04f, wz + 0.18f, body);
				m.box(wx - 0.24f, y + 1.04f, wz - 0.24f, wx + 0.24f, y + 1.16f, wz + 0.24f, 0xFFE6BA38);
				m.box(wx - 0.05f, y + 1.16f, wz - 0.05f, wx + 0.05f, y + 1.48f, wz + 0.05f, 0xFFE6BA38);
				m.box(wx - 0.15f, y + 1.28f, wz - 0.05f, wx + 0.15f, y + 1.38f, wz + 0.05f, 0xFFE6BA38);
			}
		}
	}

	// ============================================================================================ Rasterizer Helpers
	private static void drawTexturedQuad3D(GuiGraphicsExtractor g, Face f, float cx, float cy, float sc) {
		Uv uv = f.uv;
		if (uv == null || uv.tex == null) {
			return;
		}
		float sx0 = projX(f.x0, f.y0, f.z0, cx, sc), sy0 = projY(f.x0, f.y0, f.z0, cy, sc);
		float sx1 = projX(f.x1, f.y1, f.z1, cx, sc), sy1 = projY(f.x1, f.y1, f.z1, cy, sc);
		float sx2 = projX(f.x2, f.y2, f.z2, cx, sc), sy2 = projY(f.x2, f.y2, f.z2, cy, sc);
		float sx3 = projX(f.x3, f.y3, f.z3, cx, sc), sy3 = projY(f.x3, f.y3, f.z3, cy, sc);

		int cols = Math.max(1, Math.min(uv.uw, uv.maxGrid));
		int rows = Math.max(1, Math.min(uv.vh, uv.maxGrid));
		float invC = 1f / cols;
		float invR = 1f / rows;

		for (int r = 0; r < rows; r++) {
			float v0 = r * invR;
			float v1 = (r + 1) * invR;
			int ty = uv.v + (r * uv.vh) / rows;
			int c = 0;
			while (c < cols) {
				int tx = uv.u + (c * uv.uw) / cols;
				int raw = uv.tex.pixel(tx, ty);
				int a = (raw >>> 24) & 0xFF;
				int col = a < 40 ? shadeColor(uv.fallback, f.shade) : shadeColor(raw | 0xFF000000, f.shade);
				int start = c;
				c++;
				while (c < cols) {
					int nextRaw = uv.tex.pixel(uv.u + (c * uv.uw) / cols, ty);
					int na = (nextRaw >>> 24) & 0xFF;
					int ncol = na < 40 ? shadeColor(uv.fallback, f.shade) : shadeColor(nextRaw | 0xFF000000, f.shade);
					if (ncol != col) {
						break;
					}
					c++;
				}
				float u0 = start * invC;
				float u1 = c * invC;
				float qx0 = bilerp(sx0, sx1, sx3, sx2, u0, v0);
				float qy0 = bilerp(sy0, sy1, sy3, sy2, u0, v0);
				float qx1 = bilerp(sx0, sx1, sx3, sx2, u1, v0);
				float qy1 = bilerp(sy0, sy1, sy3, sy2, u1, v0);
				float qx2 = bilerp(sx0, sx1, sx3, sx2, u1, v1);
				float qy2 = bilerp(sy0, sy1, sy3, sy2, u1, v1);
				float qx3 = bilerp(sx0, sx1, sx3, sx2, u0, v1);
				float qy3 = bilerp(sy0, sy1, sy3, sy2, u0, v1);
				fillQuad2D(g, qx0, qy0, qx1, qy1, qx2, qy2, qx3, qy3, col);
			}
		}
	}

	private static float bilerp(float p00, float p10, float p01, float p11, float u, float v) {
		float top = p00 + (p10 - p00) * u;
		float bot = p01 + (p11 - p01) * u;
		return top + (bot - top) * v;
	}

	private static void fillQuad3D(
			GuiGraphicsExtractor g,
			float x0, float y0, float z0,
			float x1, float y1, float z1,
			float x2, float y2, float z2,
			float x3, float y3, float z3,
			int color,
			float cx, float cy, float sc) {
		fillQuad2D(
			g,
			projX(x0, y0, z0, cx, sc), projY(x0, y0, z0, cy, sc),
			projX(x1, y1, z1, cx, sc), projY(x1, y1, z1, cy, sc),
			projX(x2, y2, z2, cx, sc), projY(x2, y2, z2, cy, sc),
			projX(x3, y3, z3, cx, sc), projY(x3, y3, z3, cy, sc),
			color);
	}

	private static void fillQuad2D(
			GuiGraphicsExtractor g,
			float x0, float y0,
			float x1, float y1,
			float x2, float y2,
			float x3, float y3,
			int color) {
		float minY = Math.min(Math.min(y0, y1), Math.min(y2, y3));
		float maxY = Math.max(Math.max(y0, y1), Math.max(y2, y3));
		int iy0 = (int) Math.floor(minY);
		int iy1 = (int) Math.ceil(maxY);
		if (iy1 <= iy0) {
			int rx0 = Math.round(Math.min(Math.min(x0, x1), Math.min(x2, x3)));
			int rx1 = Math.round(Math.max(Math.max(x0, x1), Math.max(x2, x3)));
			if (rx1 <= rx0) {
				rx1 = rx0 + 1;
			}
			g.fill(rx0, iy0, rx1, iy0 + 1, color);
			return;
		}
		for (int y = iy0; y < iy1; y++) {
			float sy = y + 0.5f;
			float lx = Float.POSITIVE_INFINITY;
			float rx = Float.NEGATIVE_INFINITY;
			if ((y0 <= sy && y1 > sy) || (y1 <= sy && y0 > sy)) {
				float ix = x0 + (sy - y0) * (x1 - x0) / (y1 - y0);
				if (ix < lx) lx = ix;
				if (ix > rx) rx = ix;
			}
			if ((y1 <= sy && y2 > sy) || (y2 <= sy && y1 > sy)) {
				float ix = x1 + (sy - y1) * (x2 - x1) / (y2 - y1);
				if (ix < lx) lx = ix;
				if (ix > rx) rx = ix;
			}
			if ((y2 <= sy && y3 > sy) || (y3 <= sy && y2 > sy)) {
				float ix = x2 + (sy - y2) * (x3 - x2) / (y3 - y2);
				if (ix < lx) lx = ix;
				if (ix > rx) rx = ix;
			}
			if ((y3 <= sy && y0 > sy) || (y0 <= sy && y3 > sy)) {
				float ix = x3 + (sy - y3) * (x0 - x3) / (y0 - y3);
				if (ix < lx) lx = ix;
				if (ix > rx) rx = ix;
			}
			if (lx <= rx) {
				int ix0 = (int) Math.floor(lx);
				int ix1 = (int) Math.ceil(rx);
				if (ix1 > ix0) {
					g.fill(ix0, y, ix1, y + 1, color);
				}
			}
		}
	}

	private static int shadeColor(int argb, float factor) {
		int a = (argb >>> 24) & 0xFF;
		int r = Math.min(255, Math.max(0, Math.round(((argb >>> 16) & 0xFF) * factor)));
		int gg = Math.min(255, Math.max(0, Math.round(((argb >>> 8) & 0xFF) * factor)));
		int b = Math.min(255, Math.max(0, Math.round((argb & 0xFF) * factor)));
		return (a << 24) | (r << 16) | (gg << 8) | b;
	}

	private static void smallText(GuiGraphicsExtractor g, Font font, String s, float x, float y, int color) {
		g.pose().pushMatrix();
		g.pose().translate(x, y);
		g.pose().scale(0.72f, 0.72f);
		g.text(font, s, 0, 0, color, true);
		g.pose().popMatrix();
	}
}
