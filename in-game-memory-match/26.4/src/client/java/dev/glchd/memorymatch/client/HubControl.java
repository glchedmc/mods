package dev.glchd.memorymatch.client;

import net.minecraft.client.gui.screens.Screen;

/** Mod Hub (F8) master on/off. Called by reflection; see ui-kit/MOD-CONTROL.md. */
public final class HubControl {
	private HubControl() {
	}

	public static boolean isEnabled() {
		return MemoryMatchClient.config().enabled;
	}

	public static void setEnabled(boolean on) {
		MemoryMatchClient.config().enabled = on;
		MemoryMatchClient.saveConfig();
	}

	public static Screen openSettings(Screen parent) {
		return new SettingsScreen(parent);
	}
}
