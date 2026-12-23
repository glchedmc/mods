package dev.glchd.holidaycosmetics.client;

import net.minecraft.client.gui.screens.Screen;

/** Mod Hub (F8) master on/off. Called by reflection. */
public final class HubControl {
	private HubControl() {
	}

	public static boolean isEnabled() {
		return CosmeticsStore.get().enabled;
	}

	public static void setEnabled(boolean on) {
		CosmeticsStore.get().enabled = on;
		CosmeticsStore.save();
	}

	public static Screen openSettings(Screen parent) {
		return new CosmeticsScreen(parent);
	}
}
