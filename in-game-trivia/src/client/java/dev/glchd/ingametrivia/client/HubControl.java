package dev.glchd.ingametrivia.client;

/** Mod Hub (F8) master on/off. Called by reflection. */
public final class HubControl {
	private HubControl() {}

	public static boolean isEnabled() {
		return InGameTriviaClient.config().enabled;
	}

	public static void setEnabled(boolean on) {
		InGameTriviaClient.config().enabled = on;
		InGameTriviaClient.saveConfig();
	}
}
