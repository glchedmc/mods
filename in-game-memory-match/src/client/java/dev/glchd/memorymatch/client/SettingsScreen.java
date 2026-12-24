package dev.glchd.memorymatch.client;

import dev.glchd.memorymatch.client.ui.ThemedScreen;
import dev.glchd.memorymatch.core.MemoryConfig;
import dev.glchd.memorymatch.core.MemoryDeck;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import org.jspecify.annotations.Nullable;

/** Dark clickable settings screen for In-Game Memory Match. */
public final class SettingsScreen extends ThemedScreen {
	private long resetArmedAt;

	public SettingsScreen(@Nullable Screen parent) {
		super("In-Game Memory Match", parent);
	}

	private static MemoryConfig c() {
		return MemoryMatchClient.config();
	}

	@Override
	protected String subtitle() {
		return "3D mob & item card matching, solo or online 1v1";
	}

	@Override
	protected String footerRight() {
		return "config/memorymatch.json";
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
		MemoryMatchClient.saveConfig();
	}

	@Override
	protected void build() {
		master(() -> c().enabled, v -> c().enabled = v, "Turn the mod on or off (also in Mod Hub, F8).");

		Section play = section("Gameplay");
		segmented(play, "Default board size", new String[]{"4x4 Easy", "6x4 Normal", "6x6 Hard"}, () -> c().size().ordinal(), i -> {
			c().defaultSize = MemoryDeck.BoardSize.values()[i].name();
		}, "Easy 4x4 (8 pairs), Normal 6x4 (12 pairs) or Hard 6x6 (18 pairs). Online, the host's board size is used.");
		segmented(play, "Default theme", new String[]{"3D Mobs", "Items", "Mixed"}, () -> c().theme().ordinal(), i -> {
			c().defaultTheme = MemoryDeck.Theme.values()[i].name();
		}, "3D Mobs: real 3D vanilla mob models. Items: real vanilla item icons. Mixed: mobs and items together.");
		toggle(play, "Flip animation", () -> c().flipAnimation, v -> c().flipAnimation = v, "Smooth card-flip squeeze animation.");
		toggle(play, "Sound effects", () -> c().sounds, v -> c().sounds = v, "Flip, match, mismatch and win sounds.");
		buttons(play, new String[]{"Play Solo", "Play Online"}, new Runnable[]{
			() -> { save(); Minecraft.getInstance().gui.setScreen(new MemoryMatchScreen(parent)); },
			() -> { save(); Minecraft.getInstance().gui.setScreen(new MemoryOnlineScreen(parent)); }
		}, new String[]{"Open the solo memory board.", "Open the online lobby (queue and challenges)."});

		Section online = section("Online");
		toggle(online, "Allow challenges", () -> c().allowChallenges, v -> c().allowChallenges = v,
			"Let other players challenge you to online matches.");
		textField(online, "Whisper command", () -> c().whisper, v -> c().whisper = v, "msg", 12,
			"The private-message command used for hidden online packets (msg, tell or w).");

		Section stats = section("Personal Bests & Stats");
		MemoryDeck.BoardSize[] sizes = MemoryDeck.BoardSize.values();
		for (int i = 0; i < 3; i++) {
			int k = i;
			info(stats, sizes[i].label + " " + sizes[i].dims() + " best time / fewest moves",
				() -> MemoryConfig.formatTime(c().bestTimeMs[k]) + " / " + (c().bestMoves[k] == 0 ? "-" : c().bestMoves[k]));
		}
		info(stats, "Boards cleared", () -> String.valueOf(c().gamesCompleted));
		info(stats, "Best combo", () -> c().bestCombo >= 2 ? "x" + c().bestCombo : "-");
		info(stats, "Online wins / losses / ties", () -> c().onlineWins + " / " + c().onlineLosses + " / " + c().onlineTies);
		boolean armed = System.currentTimeMillis() - resetArmedAt < 4000;
		buttons(stats, new String[]{armed ? "Click again to reset" : "Reset Stats"}, new Runnable[]{() -> {
			if (System.currentTimeMillis() - resetArmedAt < 4000) {
				c().resetStats();
				save();
				resetArmedAt = 0;
			} else {
				resetArmedAt = System.currentTimeMillis();
			}
		}}, new String[]{"Clear all personal bests and stats (click twice to confirm)."});

		Section help = section("Commands & Keybinds");
		note(help, "/memory opens the game. /memory queue joins the online matchmaking queue. /memory online opens the online lobby. /memory settings opens this screen. /memory challenge <player> challenges a player; /memory accept <player> or /memory decline <player> answers a challenge. /memory new starts a fresh solo board.");
		keyInfo(help, "Open In-Game Memory Match", MemoryMatchClient.OPEN_KEY);
	}
}
