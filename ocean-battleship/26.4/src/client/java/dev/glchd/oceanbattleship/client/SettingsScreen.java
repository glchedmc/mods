package dev.glchd.oceanbattleship.client;

import dev.glchd.oceanbattleship.client.ui.ThemedScreen;
import dev.glchd.oceanbattleship.core.BattleshipConfig;
import dev.glchd.oceanbattleship.core.Difficulty;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import org.jspecify.annotations.Nullable;

/** Dark clickable settings screen for Ocean Battleship. */
public final class SettingsScreen extends ThemedScreen {
	public SettingsScreen(@Nullable Screen parent) {
		super("Ocean Battleship", parent);
	}

	private static BattleshipConfig c() {
		return OceanBattleshipClient.config();
	}

	@Override
	protected String subtitle() {
		return "Wooden fleets on a 10x10 ocean";
	}

	@Override
	protected String footerRight() {
		return "config/oceanbattleship.json";
	}

	@Override
	protected int preferredWidth() {
		return 480;
	}

	@Override
	protected int preferredHeight() {
		return 340;
	}

	@Override
	protected void save() {
		OceanBattleshipClient.saveConfig();
	}

	@Override
	protected void build() {
		master(() -> c().enabled, v -> c().enabled = v, "Turn the mod on or off (also in Mod Hub, F8).");

		Section play = section("Gameplay");
		segmented(play, "AI difficulty", Difficulty.values(), () -> c().difficultyEnum(), d -> {
			c().setDifficulty(d);
			OceanBattleshipClient.game().setDifficulty(d);
		}, "Easy: random shots. Medium: hunt-and-target. Hard: checkerboard hunting + probability targeting.");
		toggle(play, "Salvo Mode", () -> c().salvoMode, v -> c().salvoMode = v,
			"Fire one shot per remaining ship each turn instead of one shot per turn. Applies to new matches.");
		toggle(play, "Sound effects", () -> c().sounds, v -> c().sounds = v,
			"Splashes, hits, sinking and victory sounds.");
		buttons(play, new String[]{"Play Battleship", "New Match"}, new Runnable[]{
			() -> { save(); Minecraft.getInstance().gui.setScreen(new BattleshipScreen(parent)); },
			() -> { save(); OceanBattleshipClient.newGame(); Minecraft.getInstance().gui.setScreen(new BattleshipScreen(parent)); }
		}, new String[]{"Open the Ocean Battleship board.", "Start a fresh match."});

		Section colors = section("Colors");
		color(colors, "Ocean", () -> c().oceanColor, v -> c().oceanColor = v, BattleshipConfig.DEF_OCEAN, "Base color of the ocean tiles.");
		color(colors, "Hit", () -> c().hitColor, v -> c().hitColor = v, BattleshipConfig.DEF_HIT, "Color of hit / fire markers.");
		color(colors, "Ship (oak planks)", () -> c().shipColor, v -> c().shipColor = v, BattleshipConfig.DEF_SHIP, "Color of your wooden ship segments.");

		Section stats = section("Stats");
		info(stats, "Games played", () -> String.valueOf(c().gamesPlayed));
		info(stats, "Wins / Losses", () -> c().wins + " / " + c().losses);
		info(stats, "Win rate", () -> (c().gamesPlayed == 0 ? 0 : Math.round(100.0 * c().wins / c().gamesPlayed)) + "%");
		info(stats, "Current win streak", () -> String.valueOf(c().currentStreak));
		info(stats, "Best win streak", () -> String.valueOf(c().bestStreak));
		info(stats, "Fewest shots to win", () -> c().fewestShotsToWin == 0 ? "-" : String.valueOf(c().fewestShotsToWin));
		info(stats, "Accuracy", () -> String.format("%.1f%% (%d/%d hits)", c().accuracyPercent(), c().totalHits, c().totalShots));
		buttons(stats, new String[]{"Reset Stats"}, new Runnable[]{() -> { c().resetStats(); save(); }}, new String[]{"Clear all Battleship stats."});

		Section help = section("Commands & Keybinds");
		note(help, "/battleship opens the game. /battleship new starts a match. /battleship online and /battleship queue open 1v1 multiplayer. /battleship settings opens this screen. Press R or right-click to rotate.");
		keyInfo(help, "Open Ocean Battleship", OceanBattleshipClient.OPEN_KEY);
	}
}
