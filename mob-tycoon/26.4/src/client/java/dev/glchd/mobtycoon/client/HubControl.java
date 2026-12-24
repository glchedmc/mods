package dev.glchd.mobtycoon.client;

/** Mod Hub (F8) master on/off. Called by reflection. */
public final class HubControl {
	private HubControl() {}

	public static boolean isEnabled() {
		return MobTycoonClient.config().enabled;
	}

	public static void setEnabled(boolean on) {
		MobTycoonClient.config().enabled = on;
		MobTycoonClient.saveConfig();
	}
}
