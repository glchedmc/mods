package dev.glchd.wrapped.client;

import net.minecraft.client.gui.screens.Screen;

/** Mod Hub (F8) master on/off. Called by reflection; see ui-kit/MOD-CONTROL.md. */
public final class HubControl {
	private HubControl() {
	}

	public static boolean isEnabled() {
		return WrappedConfig.get().enabled;
	}

	public static void setEnabled(boolean on) {
		WrappedConfig.get().enabled = on;
		WrappedConfig.save();
	}

	public static Screen openSettings(Screen parent) {
		return new WrappedSettingsScreen(parent);
	}
}
