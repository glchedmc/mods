package dev.glchd.santasleigh.client;

import net.minecraft.client.gui.screens.Screen;

/** Mod Hub (F8) master on/off. Called by reflection. */
public final class HubControl {
	private HubControl() {
	}

	public static boolean isEnabled() {
		return SleighStore.get().enabled;
	}

	public static void setEnabled(boolean on) {
		SleighStore.get().enabled = on;
		SleighStore.save();
	}

	public static Screen openSettings(Screen parent) {
		return new SleighScreen(parent);
	}
}
