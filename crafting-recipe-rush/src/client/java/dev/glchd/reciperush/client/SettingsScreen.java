package dev.glchd.reciperush.client;

import dev.glchd.reciperush.client.ui.ThemedScreen;
import dev.glchd.reciperush.core.RrConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import org.jspecify.annotations.Nullable;

/** Dark clickable settings screen for Crafting Recipe Rush. */
public final class SettingsScreen extends ThemedScreen {
	public SettingsScreen(@Nullable Screen parent) {
		super("Crafting Recipe Rush", parent);
	}

	private static void setDiff(int d) {
		c().difficulty = d;
		RecipeRushClient.saveConfig();
	}

	private static RrConfig c() {
		return RecipeRushClient.config();
	}

	@Override
	protected String subtitle() {
		return "Speedrun, Endless Streak, Hardcore & Online 1v1 Race";
	}

	@Override
	protected String footerRight() {
		return "config/reciperush.json";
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
		RecipeRushClient.saveConfig();
	}

	@Override
	protected boolean isOpenKey(KeyEvent event) {
		return RecipeRushClient.SETTINGS_KEY != null && RecipeRushClient.SETTINGS_KEY.matches(event);
	}

	@Override
	protected void build() {
		master(() -> c().enabled, v -> c().enabled = v, "Turn the mod on or off (also in Mod Hub, F8).");

		Section play = section("Gameplay");
			buttons(play, new String[]{"Difficulty: All", "Easy only", "Medium only", "Hard only"}, new Runnable[]{
			() -> setDiff(-1), () -> setDiff(0), () -> setDiff(1), () -> setDiff(2)
		}, new String[]{"All recipes in Speedrun and Endless.", "Easy recipes only.", "Medium recipes only.", "Hard recipes only. Hardcore always uses Hard recipes."});
		info(play, "Current difficulty filter", () -> c().difficultyName());
		toggle(play, "Extra ingredients in palette", () -> c().distractors, v -> c().distractors = v,
			"Adds a few wrong ingredients to the palette for Medium and Hard recipes.");
		toggle(play, "Ingredient hints", () -> c().showHints, v -> c().showHints = v,
			"Shows a small ghost of the recipe layout (or the ingredient list for shapeless recipes) under the target.");
		toggle(play, "Sound effects", () -> c().soundEffects, v -> c().soundEffects = v,
			"Clicks, crafting sounds and the chime when you craft the target.");
		buttons(play, new String[]{"Play Recipe Rush"}, new Runnable[]{() -> {
			save();
			Minecraft.getInstance().gui.setScreen(new RecipeRushScreen(parent instanceof RecipeRushScreen ? null : parent, false));
		}}, new String[]{"Open the Crafting Recipe Rush board."});

		Section stats = section("Best Scores & Stats");
		info(stats, "Best 60s Speedrun", () -> c().bestSpeedrun + " crafted");
		info(stats, "Best Endless streak", () -> String.valueOf(c().bestEndlessStreak));
		info(stats, "Best Hardcore streak", () -> String.valueOf(c().bestHardcoreStreak));
		info(stats, "Total recipes crafted", () -> String.valueOf(c().totalCrafted));
		info(stats, "Games played", () -> String.valueOf(c().gamesPlayed));
		info(stats, "Online record", () -> c().onlineWins + "W " + c().onlineLosses + "L " + c().onlineDraws + "D");
		buttons(stats, new String[]{"Reset Stats"}, new Runnable[]{() -> {
			c().resetStats();
			save();
		}}, new String[]{"Reset best scores, streaks, totals and the online record to zero."});

		Section help = section("Commands & Keybinds");
		note(help, "/reciperush opens the game. /reciperush new starts fresh. /reciperush online and /reciperush queue open multiplayer. /reciperush challenge, accept or decline <player>. /reciperush settings opens this screen.");
		note(help, "In game: 1-9 select an ingredient, left-click or drag to place, right-click clears a slot, C clears the grid, Tab skips.");
		keyInfo(help, "Open Recipe Rush", RecipeRushClient.OPEN_KEY);
		keyInfo(help, "Open Settings", RecipeRushClient.SETTINGS_KEY);
	}
}
