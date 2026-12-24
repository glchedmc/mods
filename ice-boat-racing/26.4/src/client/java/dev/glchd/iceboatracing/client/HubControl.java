package dev.glchd.iceboatracing.client;

/** Mod Hub (F8) master on/off. Called by reflection. */
public final class HubControl {
	private HubControl() {}

	public static boolean isEnabled() {
		return IceBoatRacingClient.config().enabled;
	}

	public static void setEnabled(boolean on) {
		IceBoatRacingClient.config().enabled = on;
		IceBoatRacingClient.saveConfig();
	}
}
