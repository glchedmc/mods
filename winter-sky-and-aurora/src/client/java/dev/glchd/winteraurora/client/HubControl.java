package dev.glchd.winteraurora.client;

import net.minecraft.client.gui.screens.Screen;

/** Mod Hub (F8) master on/off. Called by reflection. */
public final class HubControl {
	private HubControl() {
	}

	public static boolean isEnabled() {
		return AuroraConfigStore.get().enabled;
	}

	public static void setEnabled(boolean on) {
		AuroraConfigStore.get().enabled = on;
		AuroraConfigStore.save();
	}

	public static Screen openSettings(Screen parent) {
		return new AuroraSettingsScreen(parent);
	}
}
