package dev.glchd.holidaygifts.client;

import net.minecraft.client.gui.screens.Screen;

/** Mod Hub (F8) master on/off. Called by reflection. */
public final class HubControl {
	private HubControl() {
	}

	public static boolean isEnabled() {
		return GiftConfigStore.get().enabled;
	}

	public static void setEnabled(boolean on) {
		GiftConfigStore.get().enabled = on;
		GiftConfigStore.save();
	}

	public static Screen openSettings(Screen parent) {
		return new GiftSettingsScreen(parent);
	}
}
