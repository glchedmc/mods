package dev.glchd.oceanbattleship.client;

/** Mod Hub (F8) master on/off. Called by reflection. */
public final class HubControl {
	private HubControl() {}

	public static boolean isEnabled() {
		return OceanBattleshipClient.config().enabled;
	}

	public static void setEnabled(boolean on) {
		OceanBattleshipClient.config().enabled = on;
		OceanBattleshipClient.saveConfig();
	}
}
