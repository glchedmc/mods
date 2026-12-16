package dev.glchd.phone.client;

import java.util.HashMap;
import java.util.Map;
import net.minecraft.network.chat.Component;

/**
 * Connect Four against a friend over the hidden whisper channel. Packets "gv": n = new game (sender starts),
 * m<col> = move, q = quit. The challenger plays red and moves first.
 */
public final class Games {
	public static final class C4 {
		public final String peer;
		/** 0 empty, 1 me, 2 them. board[col][row], row 0 = bottom. */
		public final int[][] board = new int[7][6];
		public boolean myTurn;
		public boolean meRed;
		public int winner; // 0 none, 1 me, 2 them, 3 draw
		public boolean over;
		public String note = "";

		C4(String peer) {
			this.peer = peer;
		}
	}

	private static final Map<String, C4> GAMES = new HashMap<>();
	public static String invite = "";

	private Games() {
	}

	public static C4 get(String peer) {
		return GAMES.get(PhoneData.key(peer));
	}

	public static C4 start(String peer) {
		C4 g = new C4(peer);
		g.myTurn = true;
		g.meRed = true;
		GAMES.put(PhoneData.key(peer), g);
		PhoneNet.send(peer, "gv", "n");
		return g;
	}

	public static boolean drop(C4 g, int col, int who) {
		for (int r = 0; r < 6; r++) {
			if (g.board[col][r] == 0) {
				g.board[col][r] = who;
				check(g, col, r);
				return true;
			}
		}
		return false;
	}

	public static void myMove(C4 g, int col) {
		if (g.over || !g.myTurn || col < 0 || col > 6) {
			return;
		}
		if (drop(g, col, 1)) {
			g.myTurn = false;
			PhoneNet.send(g.peer, "gv", "m" + col);
		}
	}

	public static void quit(C4 g) {
		PhoneNet.sendSignal(g.peer, "gv", "q");
		GAMES.remove(PhoneData.key(g.peer));
	}

	static void receive(String from, String text) {
		String k = PhoneData.key(from);
		if (text.equals("n")) {
			C4 g = new C4(from);
			g.myTurn = false;
			g.meRed = false;
			GAMES.put(k, g);
			invite = from;
			PhoneNet.notify(Component.literal("Games"), Component.literal(from + " wants to play Connect Four"), 1.4f);
			PhoneScreen.onGameInvite(from);
			return;
		}
		C4 g = GAMES.get(k);
		if (g == null) {
			return;
		}
		if (text.equals("q")) {
			g.over = true;
			g.note = from + " left the game";
			return;
		}
		if (text.startsWith("m") && text.length() == 2 && !g.myTurn && !g.over) {
			int col = text.charAt(1) - '0';
			if (col >= 0 && col < 7 && drop(g, col, 2)) {
				g.myTurn = true;
			}
		}
	}

	private static void check(C4 g, int col, int row) {
		int who = g.board[col][row];
		int[][] dirs = {{1, 0}, {0, 1}, {1, 1}, {1, -1}};
		for (int[] dd : dirs) {
			int n = 1;
			for (int s = -1; s <= 1; s += 2) {
				int c = col + dd[0] * s, r = row + dd[1] * s;
				while (c >= 0 && c < 7 && r >= 0 && r < 6 && g.board[c][r] == who) {
					n++;
					c += dd[0] * s;
					r += dd[1] * s;
				}
			}
			if (n >= 4) {
				g.winner = who;
				g.over = true;
				return;
			}
		}
		boolean full = true;
		for (int c = 0; c < 7; c++) {
			if (g.board[c][5] == 0) {
				full = false;
			}
		}
		if (full) {
			g.winner = 3;
			g.over = true;
		}
	}
}
