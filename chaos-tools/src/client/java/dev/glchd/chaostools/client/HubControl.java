package dev.glchd.chaostools.client;

import dev.glchd.chaostools.ChaosConfig;

/** Mod Hub (F8) master on/off. Called by reflection; see ui-kit/MOD-CONTROL.md. */
public final class HubControl {
	private HubControl() {
	}

	public static boolean isEnabled() {
		return ChaosConfig.get().enabled;
	}

	public static void setEnabled(boolean on) {
		ChaosConfig.get().enabled = on;
		ChaosConfig.save();
	}
}
