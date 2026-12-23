package dev.glchd.holiday.client;

import dev.glchd.holiday.client.ui.ThemedScreen;
import dev.glchd.holiday.core.HolidayConfig;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import org.jspecify.annotations.Nullable;

/** Dark clickable settings screen (also used by Mod Hub and Mod Menu, and opened by /holiday). */
public final class HolidaySettingsScreen extends ThemedScreen {
	public HolidaySettingsScreen(@Nullable Screen parent) {
		super("Holiday Snow and Lights", parent);
	}

	@Override
	protected String subtitle() {
		return "Settings";
	}

	@Override
	protected String footerRight() {
		return "config/holiday_snow_and_lights.json";
	}

	@Override
	protected int preferredWidth() {
		return 520;
	}

	@Override
	protected int preferredHeight() {
		return 330;
	}

	@Override
	protected void save() {
		HolidayConfigStore.save();
	}

	@Override
	protected boolean isOpenKey(KeyEvent event) {
		return HolidayClient.OPEN != null && HolidayClient.OPEN.matches(event);
	}

	@Override
	protected void build() {
		HolidayConfig c = HolidayConfigStore.get();
		master(() -> c.enabled, v -> c.enabled = v, "Turn all holiday effects on or off (also in Mod Hub, or /holiday toggle)");

		Section snow = section("Snowfall");
		toggle(snow, "Festive snowfall", () -> c.snow, v -> c.snow = v, "Gentle snowflakes around you in any biome, whatever the weather (/holiday snow)");
		slider(snow, "Snow density", 0.1, 3.0, 0.1, () -> c.snowDensity, v -> c.snowDensity = Math.round(v * 10) / 10.0, "x", null);
		toggle(snow, "Only outdoors (under open sky)", () -> c.snowOnlyOutdoors, v -> c.snowOnlyOutdoors = v, "Off: snow falls everywhere, even indoors and underground");
		toggle(snow, "Only in the Overworld", () -> c.snowOnlyOverworld, v -> c.snowOnlyOverworld = v, null);
		toggle(snow, "Skip when it is already snowing", () -> c.snowSkipWhenSnowing, v -> c.snowSkipWhenSnowing = v, "Avoids doubling up on vanilla snow");

		Section lights = section("Twinkling Lights");
		toggle(lights, "Holiday lights", () -> c.lights, v -> c.lights = v, "Glowing, twinkling bulbs on nearby spruce leaves, lanterns, fences and spruce logs (/holiday lights)");
		slider(lights, "Radius", 8, 48, 1, () -> c.lightsRadius, v -> c.lightsRadius = (int) Math.round(v), "blocks", null);
		slider(lights, "Light density", 0.25, 2.0, 0.05, () -> c.lightsDensity, v -> c.lightsDensity = Math.round(v * 20) / 20.0, "x", null);
		slider(lights, "Twinkle speed", 0.25, 3.0, 0.05, () -> c.twinkleSpeed, v -> c.twinkleSpeed = Math.round(v * 20) / 20.0, "x", null);
		segmented(lights, "Colors", HolidayConfig.PRESETS, () -> c.lightPreset, v -> c.lightPreset = v, "Classic Christmas, Winter Frost, Warm Gold, or your own 4 custom colors");
		toggle(lights, "On spruce leaves", () -> c.lightsOnLeaves, v -> c.lightsOnLeaves = v, null);
		toggle(lights, "On lanterns", () -> c.lightsOnLanterns, v -> c.lightsOnLanterns = v, null);
		toggle(lights, "On fences", () -> c.lightsOnFences, v -> c.lightsOnFences = v, null);
		toggle(lights, "On spruce logs", () -> c.lightsOnLogs, v -> c.lightsOnLogs = v, null);
		color(lights, "Custom color 1", () -> c.customColor1, v -> c.customColor1 = v, 0xFF2D3C, "Used when Colors is Custom");
		color(lights, "Custom color 2", () -> c.customColor2, v -> c.customColor2 = v, 0x2FBF5A, "Used when Colors is Custom");
		color(lights, "Custom color 3", () -> c.customColor3, v -> c.customColor3 = v, 0xFFD24A, "Used when Colors is Custom");
		color(lights, "Custom color 4", () -> c.customColor4, v -> c.customColor4 = v, 0x7FD4FF, "Used when Colors is Custom");

		Section hats = section("Santa Hats");
		toggle(hats, "Santa hats", () -> c.hats, v -> c.hats = v, "/holiday hats");
		toggle(hats, "Santa hats on players", () -> c.hatsOnPlayers, v -> c.hatsOnPlayers = v, null);
		toggle(hats, "Santa hats on mobs", () -> c.hatsOnMobs, v -> c.hatsOnMobs = v, null);
		toggle(hats, "Show on self (third person)", () -> c.hatOnSelf, v -> c.hatOnSelf = v, null);
		slider(hats, "Hat size", 0.5, 2.0, 0.05, () -> c.hatSize, v -> c.hatSize = Math.round(v * 20) / 20.0, "x", null);

		Section hud = section("Countdown HUD");
		toggle(hud, "Show countdown HUD", () -> c.hud, v -> c.hud = v, "Countdown to Christmas, Merry Christmas on Dec 25, then countdown to New Year's");
		segmented(hud, "Corner", HolidayConfig.CORNERS, () -> c.corner, v -> c.corner = v, null);
		slider(hud, "X offset", 0, 200, 1, () -> c.offsetX, v -> c.offsetX = (int) Math.round(v), "px", null);
		slider(hud, "Y offset", 0, 200, 1, () -> c.offsetY, v -> c.offsetY = (int) Math.round(v), "px", null);
		slider(hud, "Scale", 0.5, 2.0, 0.05, () -> c.hudScale, v -> c.hudScale = Math.round(v * 100) / 100.0, "x", null);
		color(hud, "Accent", () -> c.hudAccent, v -> c.hudAccent = v, 0xE23B3B, null);
		info(hud, "Now", HolidayHud::text);

		Section chime = section("Holiday Chime");
		buttons(chime, new String[]{"Play Holiday Chime"}, new Runnable[]{HolidayChime::play}, new String[]{"Jingle Bells opening on note-block bells (/holiday chime)"});
		slider(chime, "Chime volume", 0.0, 1.0, 0.05, () -> c.chimeVolume, v -> c.chimeVolume = Math.round(v * 20) / 20.0, "", null);

		Section about = section("About");
		note(about, "Everything is drawn only on your screen, so it works on any server and nobody else sees it.");
		note(about, "Commands: /holiday or /festive (opens this screen), /holiday toggle, snow, hats, lights, chime");
		if (HolidayClient.OPEN != null) {
			keyInfo(about, "Settings key", HolidayClient.OPEN);
		}
	}
}
