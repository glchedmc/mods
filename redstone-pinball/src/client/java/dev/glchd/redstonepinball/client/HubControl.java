package dev.glchd.redstonepinball.client;

/** Mod Hub (F8) master on/off. Called by reflection. */
public final class HubControl {
	private HubControl() {}

	public static boolean isEnabled() {
		return RedstonePinballClient.config().enabled;
	}

	public static void setEnabled(boolean on) {
		RedstonePinballClient.config().enabled = on;
		RedstonePinballClient.saveConfig();
	}
}
