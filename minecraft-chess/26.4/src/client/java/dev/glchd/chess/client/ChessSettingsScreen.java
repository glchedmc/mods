package dev.glchd.chess.client;

import dev.glchd.chess.client.ui.ThemedScreen;
import dev.glchd.chess.client.ui.Ui;
import dev.glchd.chess.core.ChessAi;
import dev.glchd.chess.core.TimeControl;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import org.jspecify.annotations.Nullable;

/** Dark settings screen (also used by Mod Hub and Mod Menu). Music keeps playing here so you can preview tracks. */
public final class ChessSettingsScreen extends ThemedScreen {
	private long resetArmedAt;

	public ChessSettingsScreen(@Nullable Screen parent) {
		super("Minecraft Chess", parent);
	}

	@Override
	protected String subtitle() {
		return "Settings";
	}

	@Override
	protected String footerRight() {
		return "config/minecraft_chess.json";
	}

	@Override
	protected int preferredWidth() {
		return 520;
	}

	@Override
	protected int preferredHeight() {
		return 320;
	}

	@Override
	protected void save() {
		ChessConfig.save();
	}

	@Override
	protected boolean isOpenKey(KeyEvent event) {
		return ChessClient.OPEN != null && ChessClient.OPEN.matches(event);
	}

	@Override
	protected void build() {
		ChessConfig c = ChessConfig.get();
		master(() -> c.enabled, v -> c.enabled = v, "Turn Minecraft Chess on or off (also in Mod Hub)");

		Section music = section("Music");
		int perRow = 3;
		int rows = (ChessMusic.TRACKS.size() + perRow - 1) / perRow;
		row(music, rows * 16 + 4, (g, x, y, w) -> {
			int cw = (w - 16 - (perRow - 1) * 4) / perRow;
			for (int i = 0; i < ChessMusic.TRACKS.size(); i++) {
				ChessMusic.Track t = ChessMusic.TRACKS.get(i);
				int cx = x + 8 + (i % perRow) * (cw + 4);
				int cy = y + 2 + (i / perRow) * 16;
				String label = (t.id().equals("pigstep") ? "\u2605 " : "") + t.name().replace(" (Music Box)", " (Box)");
				chip(g, cx, cy, cw, 14, label, c.track.equals(t.id()), () -> {
					ChessMusic.select(t.id());
					save();
				}, t.sound() == null ? "No music while playing" : t.name() + (t.artist().isEmpty() ? "" : " - " + t.artist()) + (t.id().equals("pigstep") ? " (default)" : ""));
			}
		});
		slider(music, "Music volume", 0, 100, 5, () -> c.musicVolume, v -> c.musicVolume = (int) Math.round(v), "%", "Plays on the Jukebox/Note Blocks volume channel. 0 = off");
		note(music, "Music plays only while the Chess screen is open and stops the moment you close it.");

		Section board = section("Board & pieces");
		BoardTheme[] themes = BoardTheme.values();
		segmented(board, "Board", new String[]{"Oak", "Quartz", "Birch", "Prism"}, () -> c.boardTheme, v -> c.boardTheme = v,
			"Oak & Dark Oak / Quartz & Deepslate / Birch & Spruce / Prismarine & Blackstone");
		info(board, "Theme", () -> themes[Math.floorMod(c.boardTheme, themes.length)].label);
		segmented(board, "Pieces", new String[]{"Minecraft", "Classic"}, () -> c.minecraftPieces ? 0 : 1, v -> c.minecraftPieces = v == 0,
			"Minecraft: Villager, Iron Golem, Horse, Evoker, Alex, Technoblade pig vs Zombie, Piglin, Skeleton Horse, Witch, Ender Dragon, Technoblade pig");
		toggle(board, "Rank badges (K Q R B N P)", () -> c.rankBadges, v -> c.rankBadges = v, "Small letter in the corner of each piece");
		toggle(board, "Coordinates (a-h, 1-8)", () -> c.coordinates, v -> c.coordinates = v, null);
		toggle(board, "Legal move hints", () -> c.legalHints, v -> c.legalHints = v, "Dots for moves, rings for captures");
		toggle(board, "Highlight last move", () -> c.highlightLastMove, v -> c.highlightLastMove = v, null);
		toggle(board, "Flip board when playing Black", () -> c.autoFlip, v -> c.autoFlip = v, null);
		toggle(board, "Move sounds", () -> c.moveSounds, v -> c.moveSounds = v, "Wood/stone place on moves, hit on captures, bell on check, fanfare on a win");

		Section game = section("New game defaults");
		ChessAi.Level[] levels = ChessAi.Level.values();
		segmented(game, "AI level", new String[]{"Easy", "Medium", "Hard"}, () -> c.ai().ordinal(), v -> c.aiLevel = levels[v].name(), "Easy ~800, Medium ~1200, Hard ~1600 rating");
		TimeControl[] tcs = TimeControl.values();
		segmented(game, "Clock", new String[]{"None", "1+0", "3+2", "5+0", "10+0"}, () -> c.tc().ordinal(), v -> c.timeControl = tcs[v].id, "Untimed, Bullet 1+0, Blitz 3+2, Blitz 5+0, Rapid 10+0");
		String[] colors = {"w", "r", "b"};
		segmented(game, "Play as", new String[]{"White", "Random", "Black"}, () -> List.of(colors).indexOf(c.color), v -> c.color = colors[v], null);

		Section online = section("Online");
		toggle(online, "Allow challenges", () -> c.allowChallenges, v -> c.allowChallenges = v, "When off, challenges are declined automatically (rematches still come through)");
		toggle(online, "Looking for a match (auto-accept)", () -> c.lookingForMatch, v -> c.lookingForMatch = v, "Instantly accept the next challenge or quick match");
		segmented(online, "Whisper", new String[]{"/msg", "/w", "/tell", "/m"}, () -> c.whisperCmd, v -> c.whisperCmd = v, "The private-message command your server uses");
		note(online, "Online play sends hidden /msg whispers, so it works on any server with no plugin. Both players need this mod.");
		toggle(online, "Chess button on the title screen", () -> c.titleButton, v -> c.titleButton = v, "Shows a Chess button on the main menu, next to Minecraft Wrapped's button");
		if (ChessClient.OPEN != null) {
			keyInfo(online, "Open key", ChessClient.OPEN);
		}

		Section stats = section("Stats");
		info(stats, "Rating", () -> ChessConfig.stats().rating + " (peak " + ChessConfig.stats().peakRating + ")");
		info(stats, "Record", () -> ChessConfig.stats().wins + "W " + ChessConfig.stats().losses + "L " + ChessConfig.stats().draws + "D");
		buttons(stats, new String[]{"Open Chess", "Reset stats"}, new Runnable[]{
			() -> Minecraft.getInstance().gui.setScreen(new ChessScreen(null)),
			() -> {
				long now = System.currentTimeMillis();
				if (now - resetArmedAt < 4000) {
					ChessConfig.get().stats = new dev.glchd.chess.core.ChessStats();
					save();
					resetArmedAt = 0;
				} else {
					resetArmedAt = now;
				}
			}}, new String[]{"Play chess", "Click twice within 4 seconds to wipe rating, record and history"});
		row(stats, 12, (g, x, y, w) -> {
			if (System.currentTimeMillis() - resetArmedAt < 4000) {
				g.text(font, "Click Reset again to confirm", x + 8, y + 2, Ui.C_BAD, false);
			}
		});
	}
}
