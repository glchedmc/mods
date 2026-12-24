package dev.glchd.ingamewordle.client;

import dev.glchd.ingamewordle.client.ui.ThemedScreen;
import dev.glchd.ingamewordle.core.WordleConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import org.jspecify.annotations.Nullable;

/** Dark clickable settings screen for In-Game Wordle. */
public final class SettingsScreen extends ThemedScreen {
	public SettingsScreen(@Nullable Screen parent) {
		super("In-Game Wordle", parent);
	}

	private static WordleConfig c() {
		return InGameWordleClient.config();
	}

	@Override
	protected String subtitle() {
		return "Daily, Unlimited & Minecraft Wordle";
	}

	@Override
	protected String footerRight() {
		return "config/ingamewordle.json";
	}

	@Override
	protected int preferredWidth() {
		return 480;
	}

	@Override
	protected int preferredHeight() {
		return 330;
	}

	@Override
	protected void save() {
		InGameWordleClient.saveConfig();
	}

	@Override
	protected boolean isOpenKey(KeyEvent event) {
		return InGameWordleClient.SETTINGS_KEY != null && InGameWordleClient.SETTINGS_KEY.matches(event);
	}

	@Override
	protected void build() {
		master(() -> c().enabled, v -> c().enabled = v, "Turn the mod on or off (also in Mod Hub, F8).");

		Section play = section("Gameplay");
		toggle(play, "Hard Mode", () -> c().hardMode, v -> c().hardMode = v,
			"Any revealed green or yellow hints must be reused in subsequent guesses.");
		toggle(play, "High-Contrast palette", () -> c().highContrast, v -> c().highContrast = v,
			"Colorblind-friendly orange & blue tiles instead of green & yellow (also used when copying results).");
		toggle(play, "UI sound effects", () -> c().soundEffects, v -> c().soundEffects = v,
			"Soft click and chime sounds when typing, submitting, and winning.");
		toggle(play, "Show stats on finish", () -> c().showStatsOnFinish, v -> c().showStatsOnFinish = v,
			"Automatically show your streak and guess distribution when a game ends.");
		buttons(play, new String[]{"Play Wordle"}, new Runnable[]{() -> {
			save();
			Minecraft.getInstance().gui.setScreen(new WordleScreen(parent, null));
		}}, new String[]{"Open the In-Game Wordle board."});

		Section colors = section("Custom Tile Colors");
		color(colors, "Correct (Green)", () -> c().correctColor, v -> c().correctColor = v, WordleConfig.DEF_CORRECT,
			"Tile & key color for letters in the right spot (used when High-Contrast is off).");
		color(colors, "Present (Yellow)", () -> c().presentColor, v -> c().presentColor = v, WordleConfig.DEF_PRESENT,
			"Tile & key color for letters in the word in the wrong spot (used when High-Contrast is off).");
		color(colors, "Absent (Gray)", () -> c().absentColor, v -> c().absentColor = v, WordleConfig.DEF_ABSENT,
			"Tile & key color for letters not in the word.");

		Section stats = section("Stats & Streaks");
		info(stats, "Games played", () -> String.valueOf(c().played));
		info(stats, "Win rate", () -> c().winPercent() + "% (" + c().wins + " wins)");
		info(stats, "Current streak", () -> String.valueOf(c().currentStreak));
		info(stats, "Max streak", () -> String.valueOf(c().maxStreak));
		buttons(stats, new String[]{"Reset Stats"}, new Runnable[]{() -> {
			c().resetStats();
			save();
		}}, new String[]{"Reset played, wins, streaks, and 1-6 guess distribution to zero."});

		Section help = section("Commands & Keybinds");
		note(help, "/wordle opens the game. /wordle daily, unlimited, or minecraft picks a mode. /wordle online and /wordle queue open multiplayer. /wordle settings opens this screen.");
		keyInfo(help, "Open Wordle", InGameWordleClient.OPEN_KEY);
		keyInfo(help, "Open Settings", InGameWordleClient.SETTINGS_KEY);
	}
}
