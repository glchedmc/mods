package dev.glchd.chess.client;

import dev.glchd.chess.client.ui.Ui;
import dev.glchd.chess.core.ChessEngine;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/**
 * Hand-made pixel-art pieces, drawn with plain fills (no textures needed).
 * Minecraft set (HD 24x24 since v1.0.3) - Overworld (White): Villager pawn, Horse knight, Evoker bishop, Iron Golem rook,
 * Albino Dragon queen, Technoblade pig king. Nether / mobs (Black): Zombie pawn, Skeleton Horse knight, Witch bishop, Piglin rook,
 * Ender Dragon queen, Technoblade pig king. Every mob has a team outline (ivory for White, near-black for Black) and a
 * team sash, plus the side-coloured pedestal, so the two sides are easy to tell apart.
 * Classic set: Staunton-style silhouettes. Each piece sits on a side-coloured pedestal so the colour is always clear.
 */
public final class PieceArt {
	private static final Map<Character, Integer> PAL = new HashMap<>();

	static {
		PAL.put('A', 0xFF141414); // black (eyes)
		PAL.put('W', 0xFFFFFFFF);
		PAL.put('S', 0xFFC8956B); // skin
		PAL.put('s', 0xFFA8754F);
		PAL.put('H', 0xFF3A2614); // villager brow
		PAL.put('h', 0xFFE0782A); // Alex hair
		PAL.put('B', 0xFF3B5BA8); // blue
		PAL.put('b', 0xFF2EA8B0); // cyan shirt
		PAL.put('E', 0xFF2FA84A); // green / emerald
		PAL.put('G', 0xFFF2C230); // gold
		PAL.put('g', 0xFFB8861E);
		PAL.put('I', 0xFFC8C8C8); // iron
		PAL.put('i', 0xFF9A9A9A);
		PAL.put('V', 0xFF4C7A2A); // vines
		PAL.put('R', 0xFFD8262C); // red / ruby
		PAL.put('N', 0xFF9C6A48); // villager nose
		PAL.put('n', 0xFF6B4A2B); // robe brown
		PAL.put('!', 0xFF7A2E3A); // nostril
		PAL.put('@', 0xFFC060F0); // ender dragon eyes
		PAL.put('c', 0xFF3A2614); // dark brown
		PAL.put('C', 0xFF8A5A30); // horse
		PAL.put('Z', 0xFF5E9E4A); // zombie
		PAL.put('z', 0xFF3E6E30);
		PAL.put('P', 0xFFF0A0A0); // pig / piglin
		PAL.put('p', 0xFFC87878);
		PAL.put('X', 0xFFE2E2D2); // bone
		PAL.put('x', 0xFF9E9E90);
		PAL.put('M', 0xFF5A2A7A); // witch purple
		PAL.put('m', 0xFF3A1650);
		PAL.put('D', 0xFF34343F); // dragon
		PAL.put('d', 0xFF44444F);
		PAL.put('Q', 0xFFFBD0D0); // pig snout highlight
		PAL.put('O', 0xFF2B2B2B); // wither
		PAL.put('o', 0xFF4E4E4E);
		PAL.put('Y', 0xFFC6C6BC); // evoker skin
		PAL.put('k', 0xFF4A4A58);
		PAL.put('T', 0xFF8E8E84);
		// HD palette (v1.0.3)
		PAL.put('#', 0x00000000); // team outline, resolved per side in color()
		PAL.put('t', 0xFFDCAB82); // skin highlight
		PAL.put('v', 0xFF7A4E30); // nose shadow
		PAL.put('a', 0xFF7DBE66); // zombie highlight
		PAL.put('5', 0xFF4ED0D6); // cyan highlight
		PAL.put('f', 0xFFB07A48); // horse light
		PAL.put('F', 0xFF6A4224); // horse shade
		PAL.put('j', 0xFF2A1A0C); // mane dark
		PAL.put('0', 0xFFD8D2B4); // robe shade
		PAL.put('y', 0xFFEDE8D4); // light
		PAL.put('U', 0xFFE6C48F); // hair highlight
		PAL.put('q', 0xFFF4AAAA); // pig light
		PAL.put('u', 0xFFE8889A); // blush
		PAL.put('%', 0xFFE4E4E4); // iron highlight
		PAL.put('$', 0xFF6E6E6E); // iron dark
		PAL.put('^', 0xFF6FA040); // vine light
		PAL.put('r', 0xFF8E8E84); // grey shade
		PAL.put('O', 0xFFB08A62); // evoker nose
		PAL.put('d', 0xFF4E4E5C); // dragon light
		PAL.put('e', 0xFF1C1C24); // dragon dark
		PAL.put('L', 0xFFF4EFE2); // white-team cape
		PAL.put('l', 0xFFBFB6A0); // white-team cape shade
		PAL.put('w', 0xFFFFFFFF);
		PAL.put('1', 0xFF23232E); // black-team cape
		PAL.put('J', 0xFF121218); // black-team cape shade
		PAL.put('k', 0xFF4A4A58); // black-team cape highlight
		PAL.put('7', 0xFF3B3F8F); // royal tunic
		PAL.put('8', 0xFF5558B0);
		PAL.put('6', 0xFF26285E);
		PAL.put('3', 0xFF2F6FE0); // sapphire
		PAL.put('4', 0xFF6FA0FF);
		PAL.put('9', 0xFF8A1018); // ruby shade
		PAL.put('2', 0xFFE8E8F0);
	}

	// index [type] (1..6): 1 pawn, 2 knight, 3 bishop, 4 rook, 5 queen, 6 king. HD 24x24 art (v1.0.3).
	private static final String[][] HD_WHITE = {
		null,
		{ // WP
			"........................",
			"........................",
			"....################....",
			"....#tsssssssssssss#....",
			"....#tsssssssssssss#....",
			"....#tSSSSSSSSSSSSs#....",
			"....#tSSSSSSSSSSSSs#....",
			"....#HHHHHHHHHHHHHH#....",
			"....#HHHHHSSSNHHHHH#....",
			"....#tWWEENNNvEEWWs#....",
			"....#tWWEENNNvEEWWs#....",
			"....#tSSSSNNNvSSSSs#....",
			"....#tSSSSNNNvSSSSs#....",
			"....#tSSSSNvvvSSSSs#....",
			"....#tSSSsSSSSsSSSs#....",
			"...##ssssssssssssss##...",
			"...#CCCCCCCCCCCCCCCc#...",
			"...#Cnnnnnnccnnnnnnc#...",
			"...#Cnnnnnnccnnnnnnc#...",
			"...#Cnnnnnnccnnnnnnc#...",
			"...#Cnnnnnnccnnnnnnc#...",
			"...#wwwwwwwGgwwwwwww#...",
			"...#LLLLLLLggLLLLLLL#...",
			"...#cccccccccccccccc#..."},
		{ // WN
			".............#####......",
			".............#fff###....",
			"...........###fFfcc#....",
			".....#######cccFfcc####.",
			".....#CCCCCCcccffccccj#.",
			".....#ffffffcccfffcccj#.",
			".#####ffffWAffffffcccj#.",
			".#CCCCCfffAAffffffcccj#.",
			".#FffffffffffffFFFcccj#.",
			".#FAfffffffffffFFFcccj#.",
			".#FffffffffffffFFFcccj#.",
			".#FFFffffffffCffffcccj#.",
			".####FFFFFFFFCffffcccj#.",
			"....#########Cffffcccj#.",
			"............#Cffffcccj#.",
			"............#fffffcccj#.",
			"............#fffffcccj#.",
			"............#fffffcccj#.",
			"............#fffffcccj#.",
			"..........###fffffcccj#.",
			"..........#Ggwwwwwwwww#.",
			"..........#ggLLLLLLL###.",
			"..........##ffffffff#...",
			"...........#ffffffff#..."},
		{ // WB
			"..........####..........",
			".....######GG######.....",
			"....##WWWWWWWWWWWW##....",
			"....#yWyyyyyyyyyy00#....",
			"....#yyyyyyyyyyyy00#....",
			"....#yyyyyyyyyyyr00#....",
			"....#yyyYYYYYYYYr00#....",
			"....#yyrWErrrrEWr00#....",
			"....#yyrWErOOrEWr00#....",
			"....#yyyYYYOOYYYr00#....",
			"....#yyyYYYOOYYYr00#....",
			"....#yyyYYYOvYYYr00#....",
			"....#yyyYYYYYYYYr00#....",
			"...##yyrrrrrrrrrr00##...",
			"...#W000000000000000#...",
			"...#W000000000000000#...",
			"...#WyyyyyyGGyyyyyy0#...",
			"...#W000000GG0000000#...",
			"...#W000000GG0000000#...",
			"...#WrrrrrrGGrrrrrr0#...",
			"...#WyyyyyyGGyyyyyy0#...",
			"...#wwwwwwwGgwwwwwww#...",
			"...#LLLLLLLggLLLLLLL#...",
			"...#0000000GG0000000#..."},
		{ // WR
			"........................",
			"........................",
			"........................",
			"..####################..",
			"..#%%%%%%%%%%%%%%%%%%#..",
			"..#%IIIIIIIIIIIIIIIIi#..",
			"..#%VIIIIIIIIIIIIIIIi#..",
			"..#%ViiiiiiiiiiiiiiIi#..",
			"..#%IViiiiiiiiiiiiiIi#..",
			"###%II$AA$IIii$AA$IIi###",
			"#Ii%VI$AA$IIii$AA$IIii$#",
			"#Ii%IIIIIIIIiiIIIII^ii$#",
			"#Ii%IIIIIIIIiiIIII^Iii$#",
			"#Ii%IIIIIIIIiiIIIII^ii$#",
			"#Ii%VIIIII$$$$IIIIIIii$#",
			"#Ii%IVIIIIIIIIIIIIIIii$#",
			"#Ii%VIIIIIIIIIIIIIIIii$#",
			"#Ii%IIiIiiiiiiiVIII^ii$#",
			"#Ii%IIIiIIIIIIIIII^Iii$#",
			"#Ii%IIIIIIIIIIIIIII^ii$#",
			"#Ii%IIIIVIIIIIIIiIIIii$#",
			"#wwwwwwwwwwGgwwwwwwwwww#",
			"###LLLLLLLLggLLLLLLLL###",
			"..#iiiiiiiiiiiiiiiiii#.."},
		{ // WQ - Albino Dragon
			"....#W##........##W#....",
			"....#WI#........#IW#....",
			"....##I##.......#I##....",
			"....##WI#########IW#....",
			"###.#WWWWWWWWWWWWWW#.###",
			"WW###W222222222222I###WW",
			"WWI##W22WWWWWWWW22I##IWW",
			"WWIIWW@uu@2222@uu@WIIWWW",
			"WWIIWWuWWu2222uWWuWIIWWW",
			"#WWIIW22WWWWWWWW22IWWII#",
			"##WWII22WWWWWWWW22IIW###",
			".##WWII2I222222I2IIW##..",
			"..###WIIW222222WIIW##...",
			"....#IWIIIIIIIIIIWI#....",
			"....###222222222I###....",
			".....#WW2222222IWW#.....",
			".....##W2IIIIII2W##.....",
			".....##W22222222W##.....",
			".....#WW2222222IWW#.....",
			".....##W2IIIIII2W##.....",
			"......#W2222222IW#......",
			"......#wwwwGgwwww#......",
			"......#LLLLggLLLL#......",
			"......#II222222II#......"},
		{ // WK
			"...#YG#####YG#####YG#...",
			"...#Gg##G##Gg##G##Gg#...",
			"..##GgGGGGGGgGGGGGGg##..",
			"..#YYYYYYYYYYYYYYYYYg#..",
			"..#GYG34GYGR9GYGEeGGg#..",
			"..#gggggggggggggggggg#..",
			"..##qqqqqqqqqqqqqqqq##..",
			".###qPPPPPPPPPPPPPPp###.",
			"##ppqPppppPPPPppppPppp##",
			"#pppqPWWWAPPPPAWWWPpppp#",
			"#pqpqPWWWAPPPPAWWWPppqp#",
			"#pqpqPPPQQQQQQQQPPPppqp#",
			"##qpquPPQq!qq!qpPPuppq##",
			".##pquPPQq!qq!qpPPupp##.",
			"..##qPPPQq!qq!qpPPPp##..",
			"...#qPPPqpppppppPPPp#...",
			"...#qPPPPPPppPPPPPPp#...",
			"####Pppppppppppppppp####",
			"#GGGGGGGGGGGGGGGGGGGGGG#",
			"#wwLLL87777GG77776LLLll#",
			"#wwLLL87777GG77776LLLll#",
			"#wALLL87777GG77776LLAll#",
			"#wwALL87777GG77776LLLAl#",
			"#lllll87777GG77776lllll#"}
	};

	private static final String[][] HD_BLACK = {
		null,
		{ // BP
			"........................",
			"........................",
			"....################....",
			"....#azzzzaaaazzzaz#....",
			"....#azzzzZZZZZZZZz#....",
			"....#aZZZZZZZZZZZZz#....",
			"....#aZZZZZZZZZZzZz#....",
			"....#aZZZZZZZZZZZZz#....",
			"....#aZZZZZZZZZZZZz#....",
			"....#aAAAZZZZZZAAAz#....",
			"....#aAAAZZZZZZAAAz#....",
			"....#aZZZZzzzzZZZZz#....",
			"....#aZZZZzzzzZZzZz#....",
			"....#aZzzAAzzAAzZZz#....",
			"....#aZZzAAzzAAzZZz#....",
			"...##zzzzzzzzzzzzzz##...",
			"...#555555ZZZZ55555B#...",
			"...#5bbbbbZZZZbbbbbB#...",
			"...#5bbbbbZZZZbbbbbB#...",
			"...#5bbbbbbbbbbbbbbB#...",
			"...#5bbbbbbbbbbbbbbB#...",
			"...#kkkkkkkGgkkkkkkk#...",
			"...#1111111gg1111111#...",
			"...#BBBBBBBBBBBBBBBB#..."},
		{ // BN
			".............#####......",
			".............#XXX###....",
			".............#XxXTT#....",
			".....#########XxXTT####.",
			".....#yyyyyyyyXXXTTTTx#.",
			".....#XXXXXXXXXXXXTTTx#.",
			".#####XXxXAAXXXXXXTTTx#.",
			".#yyyyyXXXAAXXXXXXTTTx#.",
			".#xXXXXXXXXXXXXxxxTTTx#.",
			".#xAXXXxXXXXXXXxxxTTTx#.",
			".#xXXAxAxXXXXXXxxxTTTx#.",
			".#xxxXXXXXXXXyXXXXTTTx#.",
			".####xxxxxxxxyXXXXTTTx#.",
			"....#########yxxxxxTTx#.",
			"............#yXXXXTTTx#.",
			"............#XXXxXTTTx#.",
			"............#XXXXXTTTx#.",
			"............#XxxxxxTTx#.",
			"............#XXXXXTTTx#.",
			"..........###XXxXXTTTx#.",
			"..........#Ggkkkkkkkkk#.",
			"..........#gg1111111###.",
			"..........##XXXXXxXX#...",
			"...........#XXXXXXXX#..."},
		{ // BB
			"........#PMMMM#.........",
			".......##PMMMM##........",
			".......#MMMMMMM#........",
			"......##MMMMMMM###......",
			"......#GGGGEEGGGG#......",
			"...####MMMMEEMMMM####...",
			"...#MMMMMMMMMMMMMMMM#...",
			"...#mmmmmmmmmmmmmmmm#...",
			"...###nn########nn###...",
			".....#nnZZZZZZZZnn#.....",
			".....#nnQmaaaamQnn#.....",
			".....#nnQmaZZamQnn#.....",
			".....#nnaaaZZaaann#.....",
			".....#nnaaVZZaaann#.....",
			".....#nnaaaZzaaann#.....",
			"...###nnzzzzzzzznn###...",
			"...#PPPPPPPPPPPPPPPm#...",
			"...#PMMMMMMMMMMMMMMm#...",
			"...#PMMMMMMMMMMMMMMm#...",
			"...#PMMMMMMMMMMMMMMm#...",
			"...#cccccccGGccccccc#...",
			"...#kkkkkkkGgkkkkkkk#...",
			"...#1111111gg1111111#...",
			"...#mmmmmmmmmmmmmmmm#..."},
		{ // BR
			"........................",
			"........................",
			"........................",
			"...##################...",
			"####qqqqqqqqqqqqqqqp####",
			"#pp#qPPPPPPPPPPPPPPp#pp#",
			"#pppqPPPPPPPPPPPPPPpppp#",
			"#pppqPWAWPPPPPPWAWPpppp#",
			"#qppqPWAWPPPPPPWAWPpppq#",
			"##ppqPPPQQQQQQQQPPPppp##",
			".##GqPPPQq!qq!qpPPPpG##.",
			"..##qPPPQq!qq!qpPPPp##..",
			"...#qPyXQq!qq!qpXXPp#...",
			"...#qPXXqpppppppXXPp#...",
			"...#qPXXPPPPPPPPXxPp#...",
			"...#pppppppppppppppp#...",
			"...#CCCCCCCCCCCCCCCc#...",
			"...#CnnnnnnGGnnnnnnc#...",
			"...#CnnnnnnGGnnnnnnc#...",
			"...#Cnnnnnnnnnnnnnnc#...",
			"...#Cnnnnnnnnnnnnnnc#...",
			"...#kkkkkkkGgkkkkkkk#...",
			"...#1111111gg1111111#...",
			"...#cccccccccccccccc#..."},
		{ // BQ
			"....#d##........##d#....",
			"....#dd#........#dd#....",
			"....##d##.......#d##....",
			"....##dd#########dd#....",
			"###.#dddddddddddddd#.###",
			"dd###dDDDDDDDDDDDDe###dd",
			"ddd##dDDDDDDDDDDDDe##ddd",
			"ddddddWmm@DDDD@mmWeddddd",
			"dddddd@mm@DDDD@mm@eddddd",
			"#dddddDDDDDDDDDDDDedddd#",
			"##ddddDDDDDDDDDDDDedd###",
			".##dddddeddddddedded##..",
			"..###dddWddddddWdde##...",
			"....#edeeeeeeeeeede#....",
			"....###ddddddddde###....",
			".....#ddDddddddDed#.....",
			".....##dDeeeeeeDe##.....",
			".....##dDddddddDe##.....",
			".....#ddDddddddDed#.....",
			".....##dDeeeeeeDe##.....",
			"......#dDddddddDe#......",
			"......#kkkkGgkkkk#......",
			"......#1111gg1111#......",
			"......#eeddddddee#......"},
		{ // BK
			"...#YG#####YG#####YG#...",
			"...#Gg##G##Gg##G##Gg#...",
			"..##GgGGGGGGgGGGGGGg##..",
			"..#YYYYYYYYYYYYYYYYYg#..",
			"..#GYG34GYGR9GYGEeGGg#..",
			"..#gggggggggggggggggg#..",
			"..##qqqqqqqqqqqqqqqq##..",
			".###qPPPPPPPPPPPPPPp###.",
			"##ppqPppppPPPPppppPppp##",
			"#pppqPWWWAPPPPAWWWPpppp#",
			"#pqpqPWWWAPPPPAWWWPppqp#",
			"#pqpqPPPQQQQQQQQPPPppqp#",
			"##qpquPPQq!qq!qpPPuppq##",
			".##pquPPQq!qq!qpPPupp##.",
			"..##qPPPQq!qq!qpPPPp##..",
			"...#qPPPqpppppppPPPp#...",
			"...#qPPPPPPppPPPPPPp#...",
			"####Pppppppppppppppp####",
			"#GGGGGGGGGGGGGGGGGGGGGG#",
			"#kk11187777GG77776111JJ#",
			"#kk11187777GG77776111JJ#",
			"#kK11187777GG7777611KJJ#",
			"#kkK1187777GG77776111KJ#",
			"#JJJJJ87777GG77776JJJJJ#"}
	};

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

	public static final String[] MC_NAMES_WHITE = {"", "Villager", "Horse", "Evoker", "Iron Golem", "Albino Dragon", "Technoblade"};
	public static final String[] MC_NAMES_BLACK = {"", "Zombie", "Skeleton Horse", "Witch", "Piglin", "Ender Dragon", "Technoblade"};
	public static final String[] PIECE_NAMES = {"", "Pawn", "Knight", "Bishop", "Rook", "Queen", "King"};

	private PieceArt() {
	}

	public static String describe(int piece, boolean minecraft) {
		int t = Math.abs(piece);
		String side = piece > 0 ? "White " : "Black ";
		if (!minecraft) {
			return side + PIECE_NAMES[t];
		}
		return ChessConfig.get().mobFor(piece).label + " (" + side + PIECE_NAMES[t] + ")";
	}

	/** Draws a piece filling a size x size box. small = captured-tray size (no pedestal or badge). */
	public static void draw(GuiGraphicsExtractor g, Font font, int piece, float x, float y, float size, boolean minecraft, boolean badge, boolean small) {
		if (piece == 0) {
			return;
		}
		int t = Math.abs(piece);
		boolean white = piece > 0;
		MobPiece mob = minecraft ? ChessConfig.get().mobFor(piece) : null;
		String[] spr = minecraft ? spriteForMob(mob, white) : CLASSIC[t];
		if (minecraft && spr == null) {
			drawTextured2D(g, font, mob, white, t, x, y, size, badge, small);
			return;
		}
		int fill = white ? 0xFFF3EFE6 : 0xFF2C2A33;
		int outline = white ? 0xFF1C1C1C : 0xFFCFCFD8;
		int n = spr.length; // 24 for the HD Minecraft set, 12 for the classic set
		float px = size * (small ? 0.083f : 0.068f) * 12f / n;
		float sw = px * n;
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
		// soft drop shadow (two offset layers for depth), then the sprite (runs of equal colour are merged into one fill)
		for (int pass = 0; pass < 3; pass++) {
			for (int r = 0; r < n; r++) {
				String row = spr[r];
				int c = 0;
				while (c < n) {
					char ch = row.charAt(c);
					if (ch == '.') {
						c++;
						continue;
					}
					int start = c;
					int col = color(ch, fill, outline, white);
					while (c < n && row.charAt(c) != '.' && (pass < 2 || color(row.charAt(c), fill, outline, white) == col)) {
						c++;
					}
					if (pass == 0) {
						g.fill(start + 2, r + 2, c + 2, r + 3, 0x28000000);
					} else if (pass == 1) {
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


	private static String[] spriteForMob(MobPiece mob, boolean white) {
		return switch (mob) {
			case VILLAGER -> HD_WHITE[1];
			case HORSE -> HD_WHITE[2];
			case EVOKER -> HD_WHITE[3];
			case IRON_GOLEM -> HD_WHITE[4];
			case ALBINO_DRAGON -> HD_WHITE[5];
			case ZOMBIE -> HD_BLACK[1];
			case SKELETON_HORSE -> HD_BLACK[2];
			case WITCH -> HD_BLACK[3];
			case PIGLIN -> HD_BLACK[4];
			case ENDER_DRAGON -> HD_BLACK[5];
			case TECHNOBLADE -> white ? HD_WHITE[6] : HD_BLACK[6];
			default -> null; // Creeper, Skeleton, Wither Skeleton, Enderman, Pillager, Steve, Alex -> live vanilla texture 2D draw
		};
	}

	/** Draws a real vanilla Minecraft mob head + shoulders in 2D mode (for Creeper, Skeleton, Enderman, Steve, Alex, etc.). */
	private static void drawTextured2D(GuiGraphicsExtractor g, Font font, MobPiece mob, boolean white, int type, float x, float y, float size, boolean badge, boolean small) {
		if (!small) {
			int pw = Math.round(size * 0.74f), ph = Math.max(2, Math.round(size * 0.13f));
			int bx = Math.round(x + (size - pw) / 2f), by = Math.round(y + size * 0.84f);
			Ui.rr(g, bx, by + 1, pw, ph, 2, 0x55000000);
			Ui.rrb(g, bx, by, pw, ph, 2, white ? 0xFFEDE6D6 : 0xFF2A1E2C, white ? 0xFFB8945F : 0xFFB03434);
		}
		MobTextures.Kind kind = switch (mob) {
			case CREEPER -> MobTextures.Kind.CREEPER;
			case SKELETON -> MobTextures.Kind.SKELETON;
			case WITHER_SKELETON -> MobTextures.Kind.WITHER_SKELETON;
			case ENDERMAN -> MobTextures.Kind.ENDERMAN;
			case PILLAGER -> MobTextures.Kind.PILLAGER;
			case STEVE -> MobTextures.Kind.STEVE;
			case ALEX -> MobTextures.Kind.ALEX;
			default -> MobTextures.Kind.STEVE;
		};
		MobTextures.Tex tex = MobTextures.get(kind);
		int hu = 8, hv = 8, hw = 8, hh = (mob == MobPiece.PILLAGER ? 10 : 8);
		float boxW = size * (small ? 0.76f : 0.62f);
		float boxH = boxW * (hh / 8f);
		float ox = x + (size - boxW) / 2f;
		float oy = y + (small ? (size - boxH) / 2f : size * 0.12f);
		int teamOutline = white ? 0xFFF8F4EA : 0xFF0C0C10;
		g.fill(Math.round(ox) - 1, Math.round(oy) - 1, Math.round(ox + boxW) + 1, Math.round(oy + boxH) + 1, teamOutline);
		if (tex != null) {
			float pxW = boxW / hw;
			float pxH = boxH / hh;
			for (int r = 0; r < hh; r++) {
				for (int c = 0; c < hw; c++) {
					int col = tex.pixel(hu + c, hv + r);
					if (((col >>> 24) & 0xFF) < 40) {
						col = 0xFF808080;
					}
					g.fill(Math.round(ox + c * pxW), Math.round(oy + r * pxH), Math.round(ox + (c + 1) * pxW), Math.round(oy + (r + 1) * pxH), col | 0xFF000000);
				}
			}
		} else {
			g.fill(Math.round(ox), Math.round(oy), Math.round(ox + boxW), Math.round(oy + boxH), white ? 0xFFE8E4DC : 0xFF3A3A44);
		}
		if (badge && !small && size >= 20) {
			String l = " PNBRQK".substring(type, type + 1);
			float s = size >= 30 ? 0.75f : 0.6f;
			g.pose().pushMatrix();
			g.pose().translate(x + size - 1 - font.width(l) * s - 1, y + 1);
			g.pose().scale(s, s);
			g.text(font, l, 0, 0, white ? 0xFFFFF3C4 : 0xFFFF9C9C, true);
			g.pose().popMatrix();
		}
	}

	private static int color(char ch, int fill, int outline, boolean white) {
		if (ch == '#') {
			return white ? 0xFFF8F4EA : 0xFF0C0C10; // team outline: ivory for White, near-black for Black
		}
		if (ch == 'F') {
			return fill;
		}
		if (ch == 'K') {
			return outline;
		}
		Integer c = PAL.get(ch);
		return c == null ? 0xFFFF00FF : c;
	}

	/** Self-check: HD Minecraft sprites are 24x24, classic sprites 12x12, and only known colours are used. */
	public static String validate() {
		String[][][] sets = {HD_WHITE, HD_BLACK, CLASSIC};
		for (int si = 0; si < sets.length; si++) {
			String[][] set = sets[si];
			int n = si < 2 ? 24 : 12;
			for (int t = 1; t <= 6; t++) {
				if (set[t].length != n) {
					return "rows " + t;
				}
				for (String row : set[t]) {
					if (row.length() != n) {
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
