package dev.glchd.weatherforecast.client;

import dev.glchd.weatherforecast.client.ui.ThemedScreen;
import dev.glchd.weatherforecast.core.WfConfig;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import org.jspecify.annotations.Nullable;

/** Dark clickable settings screen (also used by Mod Hub and Mod Menu). */
public final class WeatherSettingsScreen extends ThemedScreen {
	public WeatherSettingsScreen(@Nullable Screen parent) {
		super("Weather Forecast", parent);
	}

	@Override
	protected String subtitle() {
		return "Settings";
	}

	@Override
	protected String footerRight() {
		return "config/weather_forecast.json";
	}

	@Override
	protected int preferredWidth() {
		return 500;
	}

	@Override
	protected int preferredHeight() {
		return 320;
	}

	@Override
	protected void save() {
		WeatherConfig.save();
	}

	@Override
	protected boolean isOpenKey(KeyEvent event) {
		return WeatherForecastClient.OPEN != null && WeatherForecastClient.OPEN.matches(event);
	}

	@Override
	protected void build() {
		WfConfig c = WeatherConfig.get();
		master(() -> c.enabled, v -> c.enabled = v, "Turn Weather Forecast on or off (also in Mod Hub)");

		Section hud = section("HUD");
		toggle(hud, "Show HUD", () -> c.hudEnabled, v -> c.hudEnabled = v, null);
		segmented(hud, "Corner", WfConfig.CORNERS, () -> c.corner, v -> c.corner = v, "Which corner the weather card sits in");
		slider(hud, "X offset", 0, 200, 1, () -> c.offsetX, v -> c.offsetX = (int) Math.round(v), "px", null);
		slider(hud, "Y offset", 0, 200, 1, () -> c.offsetY, v -> c.offsetY = (int) Math.round(v), "px", null);
		slider(hud, "Scale", 0.5, 2.0, 0.05, () -> c.scale, v -> c.scale = Math.round(v * 100) / 100.0, "x", null);
		segmented(hud, "Mode", new String[]{"Detailed", "Compact"}, () -> c.compact ? 1 : 0, v -> c.compact = v == 1, "Compact: just one line, e.g. \"Snow in 4m 12s\"");
		toggle(hud, "Show thunderstorm line", () -> c.showThunder, v -> c.showThunder = v, null);
		toggle(hud, "Show when clear and far from rain", () -> c.showWhenClear, v -> c.showWhenClear = v, "Off: hide the card while it is clear until rain/snow is within the warning time");
		toggle(hud, "Show in Nether / End", () -> c.showInOtherDimensions, v -> c.showInOtherDimensions = v, "Off: hide the card outside the Overworld");

		Section col = section("Colors");
		color(col, "Accent", () -> c.accentColor, v -> c.accentColor = v, 0x4F8CFF, null);
		color(col, "Rain", () -> c.rainColor, v -> c.rainColor = v, 0x5AA9FF, null);
		color(col, "Snow", () -> c.snowColor, v -> c.snowColor = v, 0xDFF3FF, null);
		color(col, "Thunder", () -> c.thunderColor, v -> c.thunderColor = v, 0xC89BFF, null);

		Section al = section("Alerts");
		toggle(al, "Weather alerts", () -> c.alerts, v -> c.alerts = v, "Warn before rain/snow starts or stops (singleplayer), and when rain starts or clears (servers)");
		slider(al, "Warning lead time", 0.25, 10, 0.25, () -> c.warningMinutes, v -> c.warningMinutes = v, "min", "Singleplayer: warn this long before rain/snow starts or stops");
		toggle(al, "Chat message", () -> c.alertChat, v -> c.alertChat = v, null);
		toggle(al, "Sound", () -> c.alertSound, v -> c.alertSound = v, null);
		toggle(al, "Highlight HUD card", () -> c.alertHighlight, v -> c.alertHighlight = v, null);

		Section about = section("How it works");
		note(about, "Singleplayer: exact countdown read from your world's weather timers.");
		note(about, "Multiplayer servers never send future weather times, so the HUD shows the current weather, how long it has lasted, the vanilla estimate (marked Est.), and alerts the moment rain starts or clears.");
		note(about, "Commands: /weatherforecast or /wf");
		if (WeatherForecastClient.OPEN != null) {
			keyInfo(about, "Settings key", WeatherForecastClient.OPEN);
		}
	}
}
