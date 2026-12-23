package dev.glchd.weatherforecast.client;

import net.minecraft.client.gui.screens.Screen;

/** Mod Hub (F8) master on/off. Called by reflection. */
public final class HubControl {
	private HubControl() {
	}

	public static boolean isEnabled() {
		return WeatherConfig.get().enabled;
	}

	public static void setEnabled(boolean on) {
		WeatherConfig.get().enabled = on;
		WeatherConfig.save();
	}

	public static Screen openSettings(Screen parent) {
		return new WeatherSettingsScreen(parent);
	}
}
