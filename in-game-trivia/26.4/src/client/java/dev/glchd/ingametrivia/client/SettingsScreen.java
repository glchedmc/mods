package dev.glchd.ingametrivia.client;

import dev.glchd.ingametrivia.client.ui.ThemedScreen;
import dev.glchd.ingametrivia.core.QuestionBank;
import dev.glchd.ingametrivia.core.TriviaConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import org.jspecify.annotations.Nullable;

/** Dark clickable settings screen for In-Game Trivia. */
public final class SettingsScreen extends ThemedScreen {
	public SettingsScreen(@Nullable Screen parent) {
		super("In-Game Trivia", parent);
	}

	private static TriviaConfig c() {
		return InGameTriviaClient.config();
	}

	@Override
	protected String subtitle() {
		return "Quiz settings, stats & high scores";
	}

	@Override
	protected String footerRight() {
		return "config/ingametrivia.json";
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
		InGameTriviaClient.saveConfig();
	}

	@Override
	protected void build() {
		master(() -> c().enabled, v -> c().enabled = v, "Turns In-Game Trivia on or off (also controlled by Mod Hub).");

		Section play = section("Gameplay");
		segmented(play, "Timer per question", new String[] {"10s", "15s", "20s", "30s"},
			() -> { for (int i = 0; i < TriviaConfig.TIMER_CHOICES.length; i++) if (TriviaConfig.TIMER_CHOICES[i] == c().timerSeconds) return i; return 1; },
			i -> c().timerSeconds = TriviaConfig.TIMER_CHOICES[Math.max(0, Math.min(3, i))],
			"Countdown for each question. Faster answers earn a bigger speed bonus.");
		segmented(play, "Difficulty", new String[] {"Mixed", "Easy", "Medium", "Hard"}, () -> c().difficulty, v -> c().difficulty = v,
			"Filter questions by difficulty tier in solo modes.");
		toggle(play, "Sound effects", () -> c().soundEffects, v -> c().soundEffects = v, "Clicks, correct/wrong sounds and victory fanfares.");
		toggle(play, "Auto-advance after reveal", () -> c().autoAdvance, v -> c().autoAdvance = v, "Move on automatically a few seconds after the answer is revealed.");

		Section cats = section("Category Filter (Quick 10 & Endless)");
		for (QuestionBank.Category cat : QuestionBank.Category.values()) {
			final int bit = 1 << cat.ordinal();
			toggle(cats, cat.label, () -> (c().categoryMask & bit) != 0, v -> {
				if (v) c().categoryMask |= bit; else c().categoryMask &= ~bit;
				if (c().categoryMask == 0) c().categoryMask = bit;
			}, "Include " + cat.label + " questions.");
		}

		Section stats = section("Stats & High Scores");
		info(stats, "Games played", () -> String.valueOf(c().gamesPlayed));
		info(stats, "Questions answered", () -> c().questionsAnswered + " (" + c().accuracy() + "% correct)");
		info(stats, "Best Quick 10 score", () -> String.valueOf(c().bestQuickScore));
		info(stats, "Best Endless streak", () -> String.valueOf(c().bestEndlessStreak));
		info(stats, "Best Endless score", () -> String.valueOf(c().bestEndlessScore));
		info(stats, "Longest streak", () -> String.valueOf(c().longestStreak));
		info(stats, "Online record", () -> c().onlineWins + "W / " + c().onlineLosses + "L / " + c().onlineDraws + "D");
		info(stats, "Best online score", () -> String.valueOf(c().bestOnlineScore));
		for (QuestionBank.Category cat : QuestionBank.Category.values()) {
			info(stats, cat.label, () -> c().categorySummary(cat));
		}
		buttons(stats, new String[] {"Reset Stats"}, new Runnable[] {() -> { c().resetStats(); save(); }}, new String[] {"Reset all stats and high scores to zero."});

		Section go = section("Play");
		buttons(go, new String[] {"Play Trivia", "Online Battle"}, new Runnable[] {
			() -> { save(); Minecraft.getInstance().gui.setScreen(new TriviaScreen(parent, null)); },
			() -> { save(); Minecraft.getInstance().gui.setScreen(new TriviaOnlineScreen(parent)); }
		}, new String[] {"Open the In-Game Trivia menu.", "Open the online lobby with Join Queue and challenges."});

		Section help = section("Commands & Keybinds");
		note(help, "/trivia opens the menu. /trivia new starts a fresh round, /trivia queue joins matchmaking, /trivia online opens the lobby, /trivia challenge <player>, /trivia accept|decline <player>, /trivia settings opens this screen. Answer with keys 1-4 or by clicking.");
		keyInfo(help, "Open Trivia", InGameTriviaClient.OPEN_KEY);
		keyInfo(help, "Open Settings", InGameTriviaClient.SETTINGS_KEY);
	}
}
