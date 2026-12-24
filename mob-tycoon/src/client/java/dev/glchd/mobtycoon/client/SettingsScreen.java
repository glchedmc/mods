package dev.glchd.mobtycoon.client;

import dev.glchd.mobtycoon.client.ui.ThemedScreen;
import dev.glchd.mobtycoon.core.NumFmt;
import dev.glchd.mobtycoon.core.Tycoon;
import dev.glchd.mobtycoon.core.TycoonConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import org.jspecify.annotations.Nullable;

/** Dark clickable settings screen for Mob Tycoon. */
public final class SettingsScreen extends ThemedScreen {
	private static final String[] WHISPERS = {"/msg", "/tell", "/w"};
	private boolean confirmReset;
	private long confirmUntil;

	public SettingsScreen(@Nullable Screen parent) {
		super("Mob Tycoon", parent);
	}

	private static TycoonConfig c() {
		return MobTycoonClient.config();
	}

	@Override
	protected String subtitle() {
		return "Idle tycoon with real Minecraft mob workers";
	}

	@Override
	protected String footerRight() {
		return "config/mobtycoon.json";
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
		MobTycoonClient.saveConfig();
	}

	@Override
	protected boolean isOpenKey(KeyEvent event) {
		return MobTycoonClient.SETTINGS_KEY != null && MobTycoonClient.SETTINGS_KEY.matches(event);
	}

	@Override
	protected void build() {
		master(() -> c().enabled, v -> c().enabled = v, "Turn the mod on or off (also in Mod Hub, F8).");

		Section look = section("Display & Sound");
		toggle(look, "Sound effects", () -> c().soundEffects, v -> c().soundEffects = v, "Mining hits, XP orbs, level ups, purchases and event sounds.");
		toggle(look, "Floating numbers", () -> c().floatingNumbers, v -> c().floatingNumbers = v, "Show +emerald popups and sparkles when you mine.");
		segmented(look, "Number format", new String[]{"1.23M", "Full"}, () -> c().shortNumbers ? 0 : 1, v -> c().shortNumbers = v == 0,
			"Short (K/M/B/T) or full numbers with separators.");

		Section online = section("Online");
		toggle(online, "Allow challenges", () -> c().allowChallenges, v -> c().allowChallenges = v,
			"Let other players challenge you to Tycoon Sprints. Queue pairings still work.");
		segmented(online, "Whisper command", WHISPERS, () -> c().whisperCmd, v -> c().whisperCmd = v,
			"Command used to send hidden online packets. /msg works on almost every server.");

		Section play = section("Play");
		buttons(play, new String[]{"Open Mob Tycoon"}, new Runnable[]{
			() -> {
				save();
				Minecraft.getInstance().gui.setScreen(new MobTycoonScreen(parent, 0));
			}
		}, new String[]{"Open your tycoon."});

		Section stats = section("Your Tycoon");
		info(stats, "Emeralds", () -> NumFmt.fmt(MobTycoonClient.solo().emeralds, c().shortNumbers));
		info(stats, "Earned this run", () -> NumFmt.fmt(MobTycoonClient.solo().runEarned, c().shortNumbers));
		info(stats, "Earned all-time", () -> NumFmt.fmt(MobTycoonClient.solo().totalEarned, c().shortNumbers));
		info(stats, "Prestige stars", () -> String.valueOf(MobTycoonClient.solo().stars));
		info(stats, "Prestiges", () -> String.valueOf(MobTycoonClient.solo().prestiges));
		info(stats, "Sprint wins / played", () -> c().sprintWins + " / " + c().sprintsPlayed);
		info(stats, "Best sprint net worth", () -> NumFmt.fmt(c().bestSprintWorth, c().shortNumbers));
		row(stats, 19, (g, x, y, w) -> {
			boolean armed = confirmReset && System.currentTimeMillis() < confirmUntil;
			chip(g, x + 8, y + 2, w - 16, 14, armed ? "Click again to confirm reset" : "Reset Solo Save", armed, () -> {
				if (confirmReset && System.currentTimeMillis() < confirmUntil) {
					confirmReset = false;
					MobTycoonClient.resetSolo();
				} else {
					confirmReset = true;
					confirmUntil = System.currentTimeMillis() + 4000;
				}
			}, "Deletes your solo tycoon progress (emeralds, workers, pickaxes, stars). Click twice to confirm.");
		});

		Section help = section("Commands & Keybinds");
		note(help, "/tycoon opens your tycoon. /tycoon queue joins matchmaking. /tycoon online opens the online tab. /tycoon settings opens this screen.");
		note(help, "/tycoon challenge <player>, /tycoon accept <player>, /tycoon decline <player>.");
		keyInfo(help, "Open Mob Tycoon", MobTycoonClient.OPEN_KEY);
		keyInfo(help, "Open Settings", MobTycoonClient.SETTINGS_KEY);
	}
}
