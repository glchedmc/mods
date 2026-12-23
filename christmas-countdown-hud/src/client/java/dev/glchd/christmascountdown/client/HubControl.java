package dev.glchd.christmascountdown.client;

/** Mod Hub (F8) master on/off. Called by reflection; see ui-kit/MOD-CONTROL.md. */
public final class HubControl {
	private HubControl() {
	}

	public static boolean isEnabled() {
		return ChristmasCountdownClient.config().enabled;
	}

	public static void setEnabled(boolean on) {
		ChristmasCountdownClient.config().enabled = on;
		ChristmasCountdownClient.saveConfig();
	}
}
