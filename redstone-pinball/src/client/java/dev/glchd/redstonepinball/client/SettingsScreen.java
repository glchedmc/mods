package dev.glchd.redstonepinball.client;

import dev.glchd.redstonepinball.client.ui.ThemedScreen;
import dev.glchd.redstonepinball.core.PinballConfig;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import org.jspecify.annotations.Nullable;

/** Dark clickable settings screen for Redstone Pinball. */
public final class SettingsScreen extends ThemedScreen {
	public SettingsScreen(@Nullable Screen parent) {
		super("Redstone Pinball", parent);
	}

	private static PinballConfig c() {
		return RedstonePinballClient.config();
	}

	@Override
	protected String subtitle() {
		return "Arcade pinball, stats & online score battles";
	}

	@Override
	protected String footerRight() {
		return "config/redstonepinball.json";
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
		RedstonePinballClient.saveConfig();
	}

	@Override
	protected void build() {
		master(() -> c().enabled, v -> c().enabled = v, "Turn the mod on or off (also in Mod Hub).");

		Section play = section("Gameplay");
		toggle(play, "Sound effects", () -> c().soundEffects, v -> c().soundEffects = v,
			"Flipper, bumper, plunger, multiball and game-over sounds.");
		toggle(play, "Nudging (W / Up)", () -> c().nudgeEnabled, v -> c().nudgeEnabled = v,
			"Lets you nudge the table to steer the ball. Three nudges in a row tilt the table and disable the flippers for that ball.");
		buttons(play, new String[] {"Play Pinball", "Online Score Battle"}, new Runnable[] {
			() -> { save(); Minecraft.getInstance().gui.setScreen(new PinballScreen(parent instanceof PinballScreen ? null : parent)); },
			() -> { save(); Minecraft.getInstance().gui.setScreen(new PinballOnlineScreen(parent instanceof PinballScreen ? null : parent)); }
		}, new String[] {"Open the Redstone Pinball table.", "Open the online lobby with Join Queue and challenges."});

		Section stats = section("High Scores & Stats");
		info(stats, "High score", () -> String.format(Locale.ROOT, "%,d", c().highScore));
		info(stats, "Top scores", () -> {
			if (c().highScores == null || c().highScores.isEmpty()) return "none yet";
			StringBuilder sb = new StringBuilder();
			for (int i = 0; i < c().highScores.size(); i++) {
				if (i > 0) sb.append(", ");
				sb.append(String.format(Locale.ROOT, "%,d", c().highScores.get(i)));
			}
			return sb.toString();
		});
		info(stats, "Games played", () -> String.valueOf(c().gamesPlayed));
		info(stats, "Best combo", () -> "x" + c().bestCombo);
		info(stats, "Best multiball", () -> c().bestMultiball > 1 ? c().bestMultiball + "-ball" : "none yet");
		info(stats, "Best multiplier", () -> c().bestMultiplier + "x");
		info(stats, "Total score", () -> String.format(Locale.ROOT, "%,d", c().totalScore));
		info(stats, "Online record", () -> c().onlineWins + "W / " + c().onlineLosses + "L / " + c().onlineDraws + "D");
		info(stats, "Best online score", () -> String.format(Locale.ROOT, "%,d", c().bestOnlineScore));
		buttons(stats, new String[] {"Reset Stats"}, new Runnable[] {() -> { c().resetStats(); save(); }}, new String[] {"Reset high scores, stats and the online record to zero."});

		Section help = section("Commands & Keybinds");
		note(help, "/pinball opens the table. /pinball new starts a fresh game. /pinball online opens the Online 1v1 Score Battle lobby, /pinball queue joins matchmaking, /pinball challenge <player>, /pinball accept <player>, /pinball decline <player>, /pinball settings opens this screen.");
		note(help, "Controls: hold Space or Down to pull the plunger and release to launch. A / Left arrow or Left Shift = left flipper, D / Right arrow or Right Shift = right flipper. W / Up nudges. P pauses.");
		keyInfo(help, "Open Pinball", RedstonePinballClient.OPEN_KEY);
	}
}
