package dev.glchd.ingamewordle.client;

/** Mod Hub (F8) master on/off. Called by reflection. */
public final class HubControl {
	private HubControl() {}

	public static boolean isEnabled() {
		return InGameWordleClient.config().enabled;
	}

	public static void setEnabled(boolean on) {
		InGameWordleClient.config().enabled = on;
		InGameWordleClient.saveConfig();
	}
}
