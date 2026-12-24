package dev.glchd.ingameuno.client;

/** Mod Hub (F8) master on/off. Called by reflection. */
public final class HubControl {
	private HubControl() {}

	public static boolean isEnabled() {
		return InGameUnoClient.config().enabled;
	}

	public static void setEnabled(boolean on) {
		InGameUnoClient.config().enabled = on;
		InGameUnoClient.saveConfig();
	}
}
