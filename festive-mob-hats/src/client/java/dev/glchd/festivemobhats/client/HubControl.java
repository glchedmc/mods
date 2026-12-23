package dev.glchd.festivemobhats.client;

import net.minecraft.client.gui.screens.Screen;

/** Mod Hub (F8) master on/off. Called by reflection. */
public final class HubControl {
	private HubControl() {
	}

	public static boolean isEnabled() {
		return MobHatsStore.get().enabled;
	}

	public static void setEnabled(boolean on) {
		MobHatsStore.get().enabled = on;
		MobHatsStore.save();
	}

	public static Screen openSettings(Screen parent) {
		return new MobHatsScreen(parent);
	}
}
