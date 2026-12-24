package dev.glchd.ingameuno.client;

import dev.glchd.ingameuno.client.ui.ThemedScreen;
import dev.glchd.ingameuno.core.UnoConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import org.jspecify.annotations.Nullable;

/** Dark clickable settings screen for In-Game Uno. */
public final class SettingsScreen extends ThemedScreen {
	private static final String[] SPEEDS = {"Slow", "Normal", "Fast"};
	private static final String[] DIFFS = {"Casual", "Smart"};

	public SettingsScreen(@Nullable Screen parent) {
		super("In-Game Uno", parent);
	}

	private static UnoConfig c() {
		return InGameUnoClient.config();
	}

	@Override
	protected String subtitle() {
		return "Uno vs. 3 AI opponents";
	}

	@Override
	protected String footerRight() {
		return "config/ingameuno.json";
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
		InGameUnoClient.saveConfig();
		if (Minecraft.getInstance() != null) {
			InGameUnoClient.game().setRules(c().rules());
		}
	}

	@Override
	protected boolean isOpenKey(KeyEvent event) {
		return InGameUnoClient.SETTINGS_KEY != null && InGameUnoClient.SETTINGS_KEY.matches(event);
	}

	@Override
	protected void build() {
		master(() -> c().enabled, v -> c().enabled = v, "Turn the mod on or off (also in Mod Hub, F8).");

		Section rules = section("Rules");
		toggle(rules, "Stack Draw +2/+4", () -> c().stackDraw, v -> c().stackDraw = v,
			"When hit by a +2 or Wild +4, you may play a draw card to pass the stacked total on. A +2 cannot be stacked on a +4.");
		toggle(rules, "Draw Until Playable", () -> c().drawUntilPlayable, v -> c().drawUntilPlayable = v,
			"On: keep drawing until you draw a card you can play. Off: draw one card and pass if you can't play it.");
		toggle(rules, "UNO! penalty", () -> c().unoPenalty, v -> c().unoPenalty = v,
			"Forgetting to press UNO! before the next player acts costs 2 cards.");
		toggle(rules, "Sound effects", () -> c().soundEffects, v -> c().soundEffects = v,
			"Card, draw, UNO and win sounds.");

		Section ai = section("Opponents");
		segmented(ai, "AI Speed", SPEEDS, () -> c().aiSpeed, v -> c().aiSpeed = v, "How long each AI opponent thinks before acting.");
		segmented(ai, "AI Difficulty", DIFFS, () -> c().aiDifficulty, v -> c().aiDifficulty = v,
			"Smart AI saves wilds, punishes opponents with few cards using action cards, and picks its strongest color on Wilds.");

		Section play = section("Match");
		buttons(play, new String[]{"Play Uno", "New Match"}, new Runnable[]{
			() -> {
				save();
				Minecraft.getInstance().gui.setScreen(new UnoScreen(parent, false));
			},
			() -> {
				save();
				Minecraft.getInstance().gui.setScreen(new UnoScreen(parent, true));
			}
		}, new String[]{"Open the current Uno table.", "Deal a fresh match."});

		Section stats = section("Stats");
		info(stats, "Games played", () -> String.valueOf(c().gamesPlayed));
		info(stats, "Wins", () -> c().wins + " (" + c().winPercent() + "%)");
		info(stats, "Current win streak", () -> String.valueOf(c().currentStreak));
		info(stats, "Best win streak", () -> String.valueOf(c().bestStreak));
		info(stats, "Total cards played", () -> String.valueOf(c().totalCardsPlayed));
		info(stats, "UNOs called", () -> String.valueOf(c().unosCalled));
		buttons(stats, new String[]{"Reset Stats"}, new Runnable[]{() -> {
			c().resetStats();
			save();
		}}, new String[]{"Reset all Uno stats to zero."});

		Section help = section("Commands & Keybinds");
		note(help, "/uno opens the table. /uno new deals a fresh match. /uno online and /uno queue open multiplayer. /uno settings opens this screen.");
		keyInfo(help, "Open Uno", InGameUnoClient.OPEN_KEY);
		keyInfo(help, "Open Settings", InGameUnoClient.SETTINGS_KEY);
	}
}
