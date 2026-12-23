package dev.glchd.spotifyvc.client;

import net.minecraft.client.gui.screens.Screen;

/** Mod Hub master on/off. Called by reflection. */
public final class HubControl {
	private HubControl() {
	}

	public static boolean isEnabled() {
		return SpotifyConfig.get().enabled;
	}

	public static void setEnabled(boolean on) {
		SpotifyConfig.get().enabled = on;
		SpotifyConfig.save();
	}

	public static Screen openSettings(Screen parent) {
		return new SpotifyScreen(parent);
	}
}
