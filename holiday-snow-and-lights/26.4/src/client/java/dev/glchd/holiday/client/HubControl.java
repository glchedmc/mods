package dev.glchd.holiday.client;

import net.minecraft.client.gui.screens.Screen;

/** Mod Hub (F8) master on/off. Called by reflection. */
public final class HubControl {
	private HubControl() {
	}

	public static boolean isEnabled() {
		return HolidayConfigStore.get().enabled;
	}

	public static void setEnabled(boolean on) {
		HolidayConfigStore.get().enabled = on;
		HolidayConfigStore.save();
	}

	public static Screen openSettings(Screen parent) {
		return new HolidaySettingsScreen(parent);
	}
}
