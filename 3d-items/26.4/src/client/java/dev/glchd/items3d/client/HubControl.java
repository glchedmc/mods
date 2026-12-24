package dev.glchd.items3d.client;

/** Mod Hub master on/off. Called by reflection. */
public final class HubControl {
	private HubControl() {}

	public static boolean isEnabled() {
		return Items3dClient.config().enabled;
	}

	public static void setEnabled(boolean on) {
		Items3dClient.config().enabled = on;
		Items3dClient.saveConfig();
	}
}
