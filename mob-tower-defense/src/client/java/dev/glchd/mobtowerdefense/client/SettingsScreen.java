package dev.glchd.mobtowerdefense.client;

import dev.glchd.mobtowerdefense.client.ui.ThemedScreen;
import dev.glchd.mobtowerdefense.core.MtdConfig;
import dev.glchd.mobtowerdefense.core.TdMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import org.jspecify.annotations.Nullable;

/** Dark clickable settings screen for Mob Tower Defense. */
public final class SettingsScreen extends ThemedScreen {
	private static final String[] WHISPERS = {"/msg", "/tell", "/w"};

	public SettingsScreen(@Nullable Screen parent) {
		super("Mob Tower Defense", parent);
	}

	private static MtdConfig c() {
		return MobTowerDefenseClient.config();
	}

	@Override
	protected String subtitle() {
		return "Tower defense with real Minecraft mobs";
	}

	@Override
	protected String footerRight() {
		return "config/mobtowerdefense.json";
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
		MobTowerDefenseClient.saveConfig();
	}

	@Override
	protected boolean isOpenKey(KeyEvent event) {
		return MobTowerDefenseClient.SETTINGS_KEY != null && MobTowerDefenseClient.SETTINGS_KEY.matches(event);
	}

	@Override
	protected void build() {
		master(() -> c().enabled, v -> c().enabled = v, "Turn the mod on or off (also in Mod Hub, F8).");

		Section game = section("Gameplay");
		toggle(game, "Sound effects", () -> c().soundEffects, v -> c().soundEffects = v, "Build, leak, wave and win/lose sounds.");
		toggle(game, "Auto-Wave by default", () -> c().autoWaveDefault, v -> c().autoWaveDefault = v,
			"Start new solo games with Auto-Wave on (next wave starts automatically).");

		Section online = section("Online");
		toggle(online, "Allow challenges", () -> c().allowChallenges, v -> c().allowChallenges = v,
			"Let other players challenge you to Versus matches. Queue pairings still work.");
		segmented(online, "Whisper command", WHISPERS, () -> c().whisperCmd, v -> c().whisperCmd = v,
			"Command used to send hidden online packets. /msg works on almost every server.");

		Section play = section("Play");
		buttons(play, new String[]{"Open Mob Tower Defense"}, new Runnable[]{
			() -> {
				save();
				Minecraft.getInstance().gui.setScreen(new MobTdScreen(parent, false));
			}
		}, new String[]{"Open the game lobby."});

		Section stats = section("Stats & High Scores");
		info(stats, "Games played", () -> String.valueOf(c().gamesPlayed));
		info(stats, "Victories", () -> String.valueOf(c().victories));
		info(stats, "Total kills", () -> String.valueOf(c().totalKills));
		info(stats, "Best Endless wave", () -> String.valueOf(c().bestWaveEndless));
		info(stats, "Versus wins / played", () -> c().versusWins + " / " + c().versusPlayed);
		for (TdMap m : TdMap.values()) {
			info(stats, m.label, () -> "score " + c().get(c().bestScore, m) + ", wave " + c().get(c().bestWave, m) + ", wins " + c().get(c().mapWins, m));
		}
		buttons(stats, new String[]{"Reset Stats"}, new Runnable[]{() -> {
			c().resetStats();
			save();
		}}, new String[]{"Reset all stats and high scores to zero."});

		Section help = section("Commands & Keybinds");
		note(help, "/mobtd opens the game. /mobtd queue joins matchmaking. /mobtd new opens the lobby for a new game. /mobtd settings opens this screen.");
		note(help, "In game: 1-5 pick a tower, Space starts the next wave or pauses, F toggles 1x/2x speed.");
		keyInfo(help, "Open Mob Tower Defense", MobTowerDefenseClient.OPEN_KEY);
		keyInfo(help, "Open Settings", MobTowerDefenseClient.SETTINGS_KEY);
	}
}
