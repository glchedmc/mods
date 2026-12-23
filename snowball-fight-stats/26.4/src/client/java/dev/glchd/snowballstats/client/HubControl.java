package dev.glchd.snowballstats.client;

/** Mod Hub (F8) master on/off. Called by reflection; see ui-kit/MOD-CONTROL.md. */
public final class HubControl {
	private HubControl() {
	}

	public static boolean isEnabled() {
		return SnowballFightStatsClient.config().enabled;
	}

	public static void setEnabled(boolean on) {
		SnowballFightStatsClient.config().enabled = on;
		SnowballFightStatsClient.saveConfig();
	}
}
