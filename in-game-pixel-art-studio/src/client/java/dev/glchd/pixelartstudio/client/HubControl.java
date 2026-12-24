package dev.glchd.pixelartstudio.client;

/** Mod Hub (F8) master on/off. Called by reflection. */
public final class HubControl {
	private HubControl() {}

	public static boolean isEnabled() {
		return PixelArtStudioClient.config().enabled;
	}

	public static void setEnabled(boolean on) {
		PixelArtStudioClient.config().enabled = on;
		PixelArtStudioClient.saveConfig();
	}
}
