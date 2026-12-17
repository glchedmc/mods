package dev.glchd.chess.client;

import dev.glchd.chess.client.ui.Ui;
import dev.glchd.chess.core.ChessEngine;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/**
 * Hand-made 12x12 pixel-art pieces, drawn with plain fills (no textures needed).
 * Minecraft set - Overworld (White): Villager pawn, Iron Golem rook, Horse knight, Evoker bishop, Alex queen, Steve king.
 * Nether / mobs (Black): Zombie pawn, Piglin rook, Skeleton Horse knight, Witch bishop, Ender Dragon queen, Wither king.
 * Classic set: Staunton-style silhouettes. Each piece sits on a side-coloured pedestal so the colour is always clear.
 */
public final class PieceArt {
	private static final Map<Character, Integer> PAL = new HashMap<>();

	static {
		PAL.put('A', 0xFF141414); // black (eyes)
		PAL.put('W', 0xFFFFFFFF);
		PAL.put('S', 0xFFC8956B); // skin
		PAL.put('s', 0xFFA8754F);
		PAL.put('H', 0xFF4A3220); // brown hair
		PAL.put('h', 0xFFE0782A); // Alex hair
		PAL.put('B', 0xFF3B5BA8); // blue
		PAL.put('b', 0xFF2EA8B0); // cyan shirt
		PAL.put('E', 0xFF3E9A48); // green
		PAL.put('G', 0xFFF2C230); // gold
		PAL.put('g', 0xFFB8861E);
		PAL.put('I', 0xFFDAD5CC); // iron
		PAL.put('i', 0xFFA8A39A);
		PAL.put('V', 0xFF4C7A2A); // vines
		PAL.put('R', 0xFFC02828); // red
		PAL.put('N', 0xFF9C6A48); // villager nose
		PAL.put('n', 0xFF6B4A2B); // robe brown
		PAL.put('c', 0xFF3A2614); // dark brown
		PAL.put('C', 0xFF8A5A30); // horse
		PAL.put('Z', 0xFF5E9E4A); // zombie
		PAL.put('z', 0xFF3E6E30);
		PAL.put('P', 0xFFE79A9A); // piglin
		PAL.put('p', 0xFFC06C6C);
		PAL.put('X', 0xFFE2E2D2); // bone
		PAL.put('x', 0xFF9E9E90);
		PAL.put('M', 0xFF5A2A7A); // witch purple
		PAL.put('m', 0xFF3A1650);
		PAL.put('D', 0xFF1E1E26); // dragon
		PAL.put('d', 0xFF44444F);
		PAL.put('Q', 0xFFD070FF); // ender purple
		PAL.put('O', 0xFF2B2B2B); // wither
		PAL.put('o', 0xFF4E4E4E);
		PAL.put('Y', 0xFFB4B4AA); // evoker skin
		PAL.put('k', 0xFFECE6D8); // evoker light robe
		PAL.put('T', 0xFF8E8E84);
	}

	// index [type] (1..6), White Minecraft set
	private static final String[][] MC_WHITE = {
		null,
		{ // Villager
			"............",
			"............",
			"...HHHHHH...",
			"...SSSSSS...",
			"...cccccc...",
			"...WESSEW...",
			"...SSNNSS...",
			"...SSNNSS...",
			"....SNNS....",
			"...nnnnnn...",
			"..nnnnnnnn..",
			"..nnnnnnnn.."},
		{ // Horse
			"............",
			"......cc....",
			".....cCCc...",
			"....CCCCCc..",
			"...CCACCCc..",
			"..CCCCCCCc..",
			".CCCCCCCCc..",
			".sCCc.CCCc..",
			"..ss..CCCc..",
			"......CCCCc.",
			".....CCCCCc.",
			"....CCCCCCC."},
		{ // Evoker
			".....kk.....",
			"....kGGk....",
			"...kYYYYk...",
			"...YAAAAY...",
			"...YWAAWY...",
			"...YYNNYY...",
			"...YYNNYY...",
			"....YYYY....",
			"...kkGGkk...",
			"..kkkGGkkk..",
			"..kkkGGkkk..",
			"..kkkkkkkk.."},
		{ // Iron Golem
			"............",
			"..IIIIIIII..",
			"..IIIIIIII..",
			"..iAAiiAAi..",
			"..IRIIIIRI..",
			"..IIIiiIII..",
			"..IIIiiIII..",
			"..VIIiiIIV..",
			"..VIIIIIIV..",
			".IIIIIIIIII.",
			".IIIIVIIIII.",
			".IIIIIIIIII."},
		{ // Alex with tiara
			"..G.G..G.G..",
			"..GGGGGGGG..",
			"..hhhhhhhh..",
			"..hhhhhhhh..",
			"..hSSSSSSh..",
			"..hWESSEWh..",
			"..hSSSSSSh..",
			"..hSSssSSh..",
			"..hSSSSSSh..",
			"...EEEEEE...",
			"..EEEEEEEE..",
			"..EEEEEEEE.."},
		{ // Steve with crown
			"..G..GG..G..",
			"..GGGGGGGG..",
			"..GRGGGGRG..",
			"..HHHHHHHH..",
			"..HSSSSSSH..",
			"..SWBSSBWS..",
			"..SSSssSSS..",
			"..SSHHHHSS..",
			"..SSSSSSSS..",
			"...bbbbbb...",
			"..bbbbbbbb..",
			"..bbbbbbbb.."}};

	private static final String[][] MC_BLACK = {
		null,
		{ // Zombie
			"............",
			"............",
			"...zzzzzz...",
			"...ZZZZZZ...",
			"...ZZZZZZ...",
			"...AAZZAA...",
			"...ZZzzZZ...",
			"...ZzzzzZ...",
			"....ZZZZ....",
			"...bbbbbb...",
			"..bbbbbbbb..",
			"..BBBBBBBB.."},
		{ // Skeleton horse
			"............",
			"......xx....",
			".....xXXx...",
			"....XXXXXx..",
			"...XXAXXXx..",
			"..XXXXXXXx..",
			".XXxXXXXXx..",
			".AXXx.XXXx..",
			"..xx..XxXx..",
			"......XXXXx.",
			".....XxXxXx.",
			"....XXXXXXX."},
		{ // Witch
			".....mm.....",
			"....mMMm....",
			"....MMEM....",
			"...MMMMMM...",
			"..mmmmmmmm..",
			"...SSSSSS...",
			"...AASSAA...",
			"...SSNNSS...",
			"...SSNNSS...",
			"....SEES....",
			"..MMMMMMMM..",
			"..MMMMMMMM.."},
		{ // Piglin
			"............",
			"..PPPPPPPP..",
			".pPPPPPPPPp.",
			".pPWAPPAWPp.",
			"..PPPPPPPP..",
			"..PPppppPP..",
			"..PPpAApPP..",
			"..PPppppPP..",
			"..GPPPPPPG..",
			"..nnnnnnnn..",
			".nnnGnnGnnn.",
			".nnnnnnnnnn."},
		{ // Ender Dragon
			"..d......d..",
			"..dd....dd..",
			"..DDDDDDDD..",
			"..DDDDDDDD..",
			"..DQQDDQQD..",
			"..DDDDDDDD..",
			"..dDDDDDDd..",
			".DDDDDDDDDD.",
			".DddDDDDddD.",
			".DDDDDDDDDD.",
			"..dWdDDdWd..",
			"...DDDDDD..."},
		{ // Wither
			"...G.GG.G...",
			"....OOOO....",
			"....OAAO....",
			"OOO.OOOO.OOO",
			"OAO.OooO.OAO",
			"OOO.OOOO.OOO",
			"..oooooooo..",
			".....oo.....",
			"...oooooo...",
			".....oo.....",
			"...oooooo...",
			".....oo....."}};

	private static final String[][] CLASSIC = {
		null,
		{
			"............",
			"............",
			".....KK.....",
			"....KFFK....",
			"....KFFK....",
			".....KK.....",
			"....KFFK....",
			"....KFFK....",
			"...KFFFFK...",
			"..KFFFFFFK..",
			"..KKKKKKKK..",
			"............"},
		{
			"............",
			"....KK......",
			"...KFFKK....",
			"..KFFFFFK...",
			".KFAFFFFFK..",
			".KFFFFFFFK..",
			"..KKKFFFFK..",
			"....KFFFFK..",
			"...KFFFFFK..",
			"..KFFFFFFFK.",
			"..KKKKKKKKK.",
			"............"},
		{
			".....KK.....",
			"....KFFK....",
			"....KFKK....",
			"...KFFKFK...",
			"...KFFFFK...",
			"...KFFFFK...",
			"....KFFK....",
			".....KK.....",
			"....KFFK....",
			"..KFFFFFFK..",
			"..KKKKKKKK..",
			"............"},
		{
			"............",
			"..KKKKKKKK..",
			"..KFKFFKFK..",
			"..KFFFFFFK..",
			"...KFFFFK...",
			"...KFFFFK...",
			"...KFFFFK...",
			"...KFFFFK...",
			"..KFFFFFFK..",
			".KFFFFFFFFK.",
			".KKKKKKKKKK.",
			"............"},
		{
			"............",
			".K..K..K..K.",
			".KKKKFFKKKK.",
			".KFFFFFFFFK.",
			"..KFFFFFFK..",
			"...KFFFFK...",
			"...KFFFFK...",
			"...KFFFFK...",
			"..KFFFFFFK..",
			".KFFFFFFFFK.",
			".KKKKKKKKKK.",
			"............"},
		{
			".....KK.....",
			"....KKKK....",
			".....KK.....",
			"..KKKFFKKK..",
			"..KFFFFFFK..",
			"...KFFFFK...",
			"...KFFFFK...",
			"...KFFFFK...",
			"..KFFFFFFK..",
			".KFFFFFFFFK.",
			".KKKKKKKKKK.",
			"............"}};

	public static final String[] MC_NAMES_WHITE = {"", "Villager", "Horse", "Evoker", "Iron Golem", "Alex", "Steve"};
	public static final String[] MC_NAMES_BLACK = {"", "Zombie", "Skeleton Horse", "Witch", "Piglin", "Ender Dragon", "Wither"};
	public static final String[] PIECE_NAMES = {"", "Pawn", "Knight", "Bishop", "Rook", "Queen", "King"};

	private PieceArt() {
	}

	public static String describe(int piece, boolean minecraft) {
		int t = Math.abs(piece);
		String side = piece > 0 ? "White " : "Black ";
		if (!minecraft) {
			return side + PIECE_NAMES[t];
		}
		return (piece > 0 ? MC_NAMES_WHITE[t] : MC_NAMES_BLACK[t]) + " (" + side + PIECE_NAMES[t] + ")";
	}

	/** Draws a piece filling a size x size box. small = captured-tray size (no pedestal or badge). */
	public static void draw(GuiGraphicsExtractor g, Font font, int piece, float x, float y, float size, boolean minecraft, boolean badge, boolean small) {
		if (piece == 0) {
			return;
		}
		int t = Math.abs(piece);
		boolean white = piece > 0;
		String[] spr = minecraft ? (white ? MC_WHITE : MC_BLACK)[t] : CLASSIC[t];
		int fill = white ? 0xFFF3EFE6 : 0xFF2C2A33;
		int outline = white ? 0xFF1C1C1C : 0xFFCFCFD8;
		float px = size * (small ? 0.083f : 0.068f);
		float sw = px * 12;
		float ox = x + (size - sw) / 2f;
		float oy = y + (small ? (size - sw) / 2f : size * 0.06f);
		if (!small) {
			// pedestal in the side colour
			int pw = Math.round(size * 0.74f), ph = Math.max(2, Math.round(size * 0.13f));
			int bx = Math.round(x + (size - pw) / 2f), by = Math.round(y + size * 0.84f);
			Ui.rr(g, bx, by + 1, pw, ph, 2, 0x55000000);
			Ui.rrb(g, bx, by, pw, ph, 2, white ? 0xFFEDE6D6 : 0xFF2A1E2C, white ? 0xFFB8945F : 0xFFB03434);
		}
		g.pose().pushMatrix();
		g.pose().translate(ox, oy);
		g.pose().scale(px, px);
		// soft drop shadow, then the sprite (runs of equal colour are merged into one fill)
		for (int pass = 0; pass < 2; pass++) {
			for (int r = 0; r < 12; r++) {
				String row = spr[r];
				int c = 0;
				while (c < 12) {
					char ch = row.charAt(c);
					if (ch == '.') {
						c++;
						continue;
					}
					int start = c;
					int col = color(ch, fill, outline);
					while (c < 12 && row.charAt(c) != '.' && (pass == 0 || color(row.charAt(c), fill, outline) == col)) {
						c++;
					}
					if (pass == 0) {
						g.fill(start + 1, r + 1, c + 1, r + 2, 0x50000000);
					} else {
						g.fill(start, r, c, r + 1, col);
					}
				}
			}
		}
		g.pose().popMatrix();
		if (badge && !small && size >= 20) {
			String l = " PNBRQK".substring(t, t + 1);
			float s = size >= 30 ? 0.75f : 0.6f;
			g.pose().pushMatrix();
			g.pose().translate(x + size - 1 - font.width(l) * s - 1, y + 1);
			g.pose().scale(s, s);
			g.text(font, l, 0, 0, white ? 0xFFFFF3C4 : 0xFFFF9C9C, true);
			g.pose().popMatrix();
		}
	}

	private static int color(char ch, int fill, int outline) {
		if (ch == 'F') {
			return fill;
		}
		if (ch == 'K') {
			return outline;
		}
		Integer c = PAL.get(ch);
		return c == null ? 0xFFFF00FF : c;
	}

	/** Self-check used by the self-test: every sprite is 12x12 and only uses known colours. */
	public static String validate() {
		String[][][] sets = {MC_WHITE, MC_BLACK, CLASSIC};
		for (String[][] set : sets) {
			for (int t = 1; t <= 6; t++) {
				if (set[t].length != 12) {
					return "rows " + t;
				}
				for (String row : set[t]) {
					if (row.length() != 12) {
						return "width " + t + " '" + row + "'";
					}
					for (char ch : row.toCharArray()) {
						if (ch != '.' && ch != 'F' && ch != 'K' && !PAL.containsKey(ch)) {
							return "colour " + ch;
						}
					}
				}
			}
		}
		return "ok";
	}

	static int pieceFor(int color, int type) {
		return color == ChessEngine.WHITE ? type : -type;
	}
}
