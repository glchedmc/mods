package dev.glchd.mobtowerdefense.client;

/** Mod Hub (F8) master on/off. Called by reflection. */
public final class HubControl {
	private HubControl() {}

	public static boolean isEnabled() {
		return MobTowerDefenseClient.config().enabled;
	}

	public static void setEnabled(boolean on) {
		MobTowerDefenseClient.config().enabled = on;
		MobTowerDefenseClient.saveConfig();
	}
}
