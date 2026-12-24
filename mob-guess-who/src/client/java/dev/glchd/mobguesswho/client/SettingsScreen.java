package dev.glchd.mobguesswho.client;

import dev.glchd.mobguesswho.client.ui.ThemedScreen;
import dev.glchd.mobguesswho.core.GuessAi;
import dev.glchd.mobguesswho.core.GwConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import org.jspecify.annotations.Nullable;

/** Dark clickable settings screen for Mob Guess Who. */
public final class SettingsScreen extends ThemedScreen {
	public SettingsScreen(@Nullable Screen parent) {
		super("Mob Guess Who", parent);
	}

	private static GwConfig c() {
		return MobGuessWhoClient.config();
	}

	@Override
	protected String subtitle() {
		return "24 mobs, trait questions, vs AI or online";
	}

	@Override
	protected String footerRight() {
		return "config/mobguesswho.json";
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
		MobGuessWhoClient.saveConfig();
	}

	@Override
	protected void build() {
		master(() -> c().enabled, v -> c().enabled = v, "Turn the mod on or off (also in Mod Hub, F8).");

		Section play = section("Gameplay");
		segmented(play, "AI difficulty", GuessAi.Difficulty.values(), () -> c().difficultyEnum(), d -> {
			c().difficulty = d.name();
		}, "Easy: random questions. Normal: mostly smart questions. Smart: always asks the question that splits the remaining mobs closest to 50/50.");
		toggle(play, "Manual Flip mode", () -> c().manualFlip, v -> c().manualFlip = v,
			"Off: eliminated cards flip down automatically. On: you flip cards down yourself by clicking them.");
		toggle(play, "Animated mob models", () -> c().animateMobs, v -> c().animateMobs = v,
			"Mob models on the cards gently turn on a turntable.");
		toggle(play, "Sound effects", () -> c().sounds, v -> c().sounds = v, "Clicks, answers and win/lose sounds.");
		buttons(play, new String[]{"Play Mob Guess Who", "New Game"}, new Runnable[]{
			() -> { save(); Minecraft.getInstance().gui.setScreen(new GuessWhoScreen(parent)); },
			() -> { save(); MobGuessWhoClient.newAiGame(c().difficultyEnum()); Minecraft.getInstance().gui.setScreen(new GuessWhoScreen(parent)); }
		}, new String[]{"Open the Mob Guess Who board.", "Start a fresh game vs the AI."});

		Section online = section("Online");
		toggle(online, "Allow challenges", () -> c().allowChallenges, v -> c().allowChallenges = v,
			"Let other players challenge you to online matches.");
		textField(online, "Whisper command", () -> c().whisper, v -> c().whisper = v, "msg", 12,
			"The private-message command used for hidden online packets (msg, tell or w).");

		Section stats = section("Stats");
		info(stats, "Games played", () -> String.valueOf(c().gamesPlayed));
		info(stats, "Wins / Losses", () -> c().wins + " / " + c().losses);
		info(stats, "Wins vs AI", () -> String.valueOf(c().aiWins));
		info(stats, "Online wins / losses", () -> c().onlineWins + " / " + c().onlineLosses);
		info(stats, "Current win streak", () -> String.valueOf(c().currentStreak));
		info(stats, "Best win streak", () -> String.valueOf(c().bestStreak));
		info(stats, "Fewest questions to win", () -> c().fewestQuestionsToWin == 0 ? "-" : String.valueOf(c().fewestQuestionsToWin));
		buttons(stats, new String[]{"Reset Stats"}, new Runnable[]{() -> { c().resetStats(); save(); }}, new String[]{"Clear all Mob Guess Who stats."});

		Section help = section("Commands & Keybinds");
		note(help, "/guesswho opens the game. /guesswho queue joins the online matchmaking queue. /guesswho new starts a fresh game vs AI. /guesswho settings opens this screen. /guesswho challenge <player> challenges a player.");
		keyInfo(help, "Open Mob Guess Who", MobGuessWhoClient.OPEN_KEY);
	}
}
