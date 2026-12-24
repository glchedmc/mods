package dev.glchd.mobtowerdefense.core;

import java.util.ArrayList;
import java.util.List;

/**
 * The 3 selectable maps. Each is a 14x9 tile grid with a winding path given as corner waypoints (tile coordinates).
 * Enemies walk the polyline through the waypoint tile centres; tiles the path crosses cannot hold towers.
 */
public enum TdMap {
	PLAINS_VILLAGE("Plains Village", new int[][]{{0, 2}, {4, 2}, {4, 6}, {8, 6}, {8, 1}, {11, 1}, {11, 7}, {13, 7}},
		0xFF5E9E3E, 0xFF6CAB48, 0xFFC8A86A, 0xFFA8884E, 0xFF8A6A3A),
	NETHER_FORTRESS("Nether Fortress", new int[][]{{0, 7}, {2, 7}, {2, 2}, {6, 2}, {6, 5}, {9, 5}, {9, 1}, {12, 1}, {12, 6}, {13, 6}},
		0xFF3A1414, 0xFF451A18, 0xFF6A2424, 0xFF501A1A, 0xFFFF6A1A),
	DEEP_DARK("Deep Dark", new int[][]{{0, 4}, {3, 4}, {3, 1}, {7, 1}, {7, 7}, {5, 7}, {5, 4}, {10, 4}, {10, 7}, {13, 7}},
		0xFF14202A, 0xFF18262F, 0xFF2A3A44, 0xFF1E2C36, 0xFF2AD0C8);

	public static final int COLS = 14;
	public static final int ROWS = 9;

	public final String label;
	public final int[][] corners;
	public final int groundA, groundB, pathColor, pathEdge, accent;

	/** Waypoint centres in tile units. */
	public final float[] wx, wy;
	/** Cumulative distance at each waypoint. */
	public final float[] cum;
	public final float length;
	private final boolean[] pathTiles = new boolean[COLS * ROWS];

	TdMap(String label, int[][] corners, int groundA, int groundB, int pathColor, int pathEdge, int accent) {
		this.label = label;
		this.corners = corners;
		this.groundA = groundA;
		this.groundB = groundB;
		this.pathColor = pathColor;
		this.pathEdge = pathEdge;
		this.accent = accent;
		int n = corners.length;
		wx = new float[n];
		wy = new float[n];
		cum = new float[n];
		for (int i = 0; i < n; i++) {
			wx[i] = corners[i][0] + 0.5f;
			wy[i] = corners[i][1] + 0.5f;
			if (i > 0) {
				cum[i] = cum[i - 1] + Math.abs(wx[i] - wx[i - 1]) + Math.abs(wy[i] - wy[i - 1]);
			}
		}
		length = cum[n - 1];
		for (int i = 1; i < n; i++) {
			int x0 = Math.min(corners[i - 1][0], corners[i][0]), x1 = Math.max(corners[i - 1][0], corners[i][0]);
			int y0 = Math.min(corners[i - 1][1], corners[i][1]), y1 = Math.max(corners[i - 1][1], corners[i][1]);
			for (int x = x0; x <= x1; x++) {
				for (int y = y0; y <= y1; y++) {
					if (x >= 0 && y >= 0 && x < COLS && y < ROWS) {
						pathTiles[y * COLS + x] = true;
					}
				}
			}
		}
	}

	public boolean inBounds(int tx, int ty) {
		return tx >= 0 && ty >= 0 && tx < COLS && ty < ROWS;
	}

	public boolean isPath(int tx, int ty) {
		return !inBounds(tx, ty) || pathTiles[ty * COLS + tx];
	}

	public boolean canBuild(int tx, int ty) {
		return inBounds(tx, ty) && !pathTiles[ty * COLS + tx];
	}

	public int pathTileCount() {
		int c = 0;
		for (boolean b : pathTiles) {
			if (b) {
				c++;
			}
		}
		return c;
	}

	/** Segment index containing distance d. */
	public int segment(float d) {
		int n = cum.length;
		for (int i = 1; i < n - 1; i++) {
			if (d < cum[i]) {
				return i - 1;
			}
		}
		return n - 2;
	}

	/** Position along the path at distance d: {x, y} in tile units. */
	public float[] posAt(float d) {
		d = Math.max(0, Math.min(length, d));
		int s = segment(d);
		float segLen = cum[s + 1] - cum[s];
		float t = segLen <= 0 ? 0 : (d - cum[s]) / segLen;
		return new float[]{wx[s] + (wx[s + 1] - wx[s]) * t, wy[s] + (wy[s + 1] - wy[s]) * t};
	}

	/** Unit direction of travel at distance d: {dx, dy}. */
	public float[] dirAt(float d) {
		int s = segment(Math.max(0, Math.min(length, d)));
		float dx = Math.signum(wx[s + 1] - wx[s]);
		float dy = Math.signum(wy[s + 1] - wy[s]);
		return new float[]{dx, dy};
	}

	/** Tiles crossed by the path in order (for tests / drawing). */
	public List<int[]> pathTilesInOrder() {
		List<int[]> out = new ArrayList<>();
		for (int i = 1; i < corners.length; i++) {
			int x = corners[i - 1][0], y = corners[i - 1][1];
			int sx = Integer.signum(corners[i][0] - x), sy = Integer.signum(corners[i][1] - y);
			if (i == 1) {
				out.add(new int[]{x, y});
			}
			while (x != corners[i][0] || y != corners[i][1]) {
				x += sx;
				y += sy;
				out.add(new int[]{x, y});
			}
		}
		return out;
	}

	public static TdMap byOrdinal(int i) {
		TdMap[] v = values();
		return i >= 0 && i < v.length ? v[i] : PLAINS_VILLAGE;
	}
}
