package dev.glchd.reciperush.client;

/** Mod Hub (F8) master on/off. Called by reflection. */
public final class HubControl {
	private HubControl() {}

	public static boolean isEnabled() {
		return RecipeRushClient.config().enabled;
	}

	public static void setEnabled(boolean on) {
		RecipeRushClient.config().enabled = on;
		RecipeRushClient.saveConfig();
	}
}
