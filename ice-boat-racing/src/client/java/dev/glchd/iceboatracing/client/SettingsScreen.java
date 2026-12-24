package dev.glchd.iceboatracing.client;

import dev.glchd.iceboatracing.client.ui.ThemedScreen;
import dev.glchd.iceboatracing.core.RaceConfig;
import dev.glchd.iceboatracing.core.Race;
import dev.glchd.iceboatracing.core.Track;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import org.jspecify.annotations.Nullable;

/** Dark clickable settings screen for Ice Boat Racing. */
public final class SettingsScreen extends ThemedScreen {
	public SettingsScreen(@Nullable Screen parent) {
		super("Ice Boat Racing", parent);
	}

	private static RaceConfig c() {
		return IceBoatRacingClient.config();
	}

	@Override
	protected String subtitle() {
		return "Top-down blue-ice boat drift racing";
	}

	@Override
	protected String footerRight() {
		return "config/iceboatracing.json";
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
		IceBoatRacingClient.saveConfig();
	}

	@Override
	protected void build() {
		master(() -> c().enabled, v -> c().enabled = v, "Turn the mod on or off (also in Mod Hub, F8).");

		Section boat = section("Boat");
		segmented(boat, "Boat wood", RaceConfig.WOODS, () -> c().woodIndex(), i -> c().boatWood = RaceConfig.WOODS[Math.floorMod(i, RaceConfig.WOODS.length)],
			"Wood type of your boat: Oak, Spruce, Birch, Cherry or Bamboo.");
		slider(boat, "Steering sensitivity", 0.5, 1.5, 0.05, () -> c().steeringSensitivity, v -> c().steeringSensitivity = v, "x",
			"How quickly the boat turns. 1.00x is the default.");

		Section race = section("Race");
		toggle(race, "Personal best ghost", () -> c().ghost, v -> c().ghost = v,
			"Show a translucent cyan ghost boat replaying your best run on this track.");
		toggle(race, "Drift particles", () -> c().particles, v -> c().particles = v,
			"Icy snow spray while drifting, boost flames and wall-bump puffs.");
		toggle(race, "Sound effects", () -> c().sounds, v -> c().sounds = v,
			"Countdown note-block tones, boost, wall bumps, laps and finish sounds.");
		buttons(race, new String[]{"Race", "Online Races"}, new Runnable[]{
			() -> { save(); Minecraft.getInstance().gui.setScreen(new RaceScreen(parent, false)); },
			() -> { save(); Minecraft.getInstance().gui.setScreen(new RaceScreen(parent, true)); }
		}, new String[]{"Open the track select and race.", "Join the matchmaking queue or challenge a player."});

		Section rec = section("Records");
		for (int i = 0; i < Track.COUNT; i++) {
			final int t = i;
			info(rec, Track.NAMES[t] + " best race", () -> c().bestRace(t) > 0 ? Race.formatTime(c().bestRace(t)) : "-");
			info(rec, Track.NAMES[t] + " best lap", () -> c().bestLap(t) > 0 ? Race.formatTime(c().bestLap(t)) : "-");
		}
		info(rec, "Races finished", () -> String.valueOf(c().racesFinished));
		info(rec, "Online wins / losses", () -> c().onlineWins + " / " + c().onlineLosses);
		buttons(rec, new String[]{"Clear Records"}, new Runnable[]{() -> { c().clearRecords(); save(); }}, new String[]{"Delete all best times and ghost recordings."});

		Section help = section("Controls & Commands");
		note(help, "W / Up: accelerate. S / Down: brake and reverse. A / D or Left / Right: steer. Space: handbrake (tight drift). R: restart. Esc: pause.");
		note(help, "/boatrace opens the game. /boatrace queue joins matchmaking. /boatrace online opens online races. /boatrace settings opens this screen. /boatrace challenge <player>, /boatrace accept <player>, /boatrace decline <player>.");
		keyInfo(help, "Open Ice Boat Racing", IceBoatRacingClient.OPEN_KEY);
	}
}
