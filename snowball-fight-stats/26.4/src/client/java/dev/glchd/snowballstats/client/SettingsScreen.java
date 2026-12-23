package dev.glchd.snowballstats.client;

import dev.glchd.snowballstats.client.ui.ThemedScreen;
import dev.glchd.snowballstats.core.SnowConfig;
import net.minecraft.client.gui.screens.Screen;
import org.jspecify.annotations.Nullable;

/** Dark clickable settings screen (also opened by Mod Hub and Mod Menu). */
public final class SettingsScreen extends ThemedScreen {
	public SettingsScreen(@Nullable Screen parent) {
		super("Snowball Fight Stats", parent);
	}

	private static SnowConfig c() {
		return SnowballFightStatsClient.config();
	}

	@Override
	protected String subtitle() {
		return "snowball tracker and scoreboard";
	}

	@Override
	protected String footerRight() {
		return "config/snowball_fight_stats.json";
	}

	@Override
	protected int preferredWidth() {
		return 460;
	}

	@Override
	protected int preferredHeight() {
		return 320;
	}

	@Override
	protected void save() {
		Tracker.save();
	}

	@Override
	protected void build() {
		master(() -> c().enabled, v -> c().enabled = v, "Turn the whole mod on or off (also in Mod Hub, F8).");

		Section stats = section("Stats");
		info(stats, "Thrown", () -> Long.toString(Tracker.STATS.thrown));
		info(stats, "Hits / misses", () -> Tracker.STATS.hits + " / " + Tracker.STATS.misses);
		info(stats, "Accuracy", () -> Tracker.STATS.accuracyText());
		info(stats, "Streak / best", () -> Tracker.STATS.streak + " / " + Tracker.STATS.bestStreak);
		buttons(stats, new String[] {"Reset Stats"}, new Runnable[] {Tracker::reset}, new String[] {"Set thrown, hits, misses, streak and best streak back to 0."});

		Section hud = section("Scoreboard HUD");
		toggle(hud, "Show scoreboard HUD", () -> c().hudEnabled, v -> c().hudEnabled = v, "Also toggled by /snowballstats toggle.");
		segmented(hud, "Corner", SnowConfig.CORNERS, () -> c().corner, i -> c().corner = i, "Where the scoreboard sits on screen.");
		segmented(hud, "Accent color", SnowConfig.ACCENT_NAMES, () -> c().accent, i -> c().accent = i, "Color of the accent bar and accuracy text.");
		toggle(hud, "Hide until first throw", () -> c().hideWhenIdle, v -> c().hideWhenIdle = v, "Only show the scoreboard once you have thrown a snowball (since the last reset).");

		Section fx = section("Hit effects");
		toggle(fx, "Frost-burst particles on hits", () -> c().hitParticles, v -> c().hitParticles = v, "Snowflakes burst on the player or mob you hit.");
		toggle(fx, "Chime sound on hits", () -> c().hitSound, v -> c().hitSound = v, "A soft chime that rises a little with your streak.");

		Section tr = section("Tracking");
		toggle(tr, "Count hits on mobs", () -> c().countMobHits, v -> c().countMobHits = v, "Off = only hits on other players count; hitting a mob counts as a miss.");
		note(tr, "Only snowballs you throw yourself are counted. Hits are detected on your client, so lag or server quirks can occasionally miscount one.");
		keyInfo(tr, "Open settings", SnowballFightStatsClient.SETTINGS);
	}
}
