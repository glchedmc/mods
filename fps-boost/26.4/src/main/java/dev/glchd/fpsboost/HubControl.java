package dev.glchd.fpsboost;

/** Mod Hub (F8) master on/off. Called by reflection; see ui-kit/MOD-CONTROL.md. */
public final class HubControl {
	private HubControl() {
	}

	public static boolean isEnabled() {
		return FpsConfig.get().enabled;
	}

	public static void setEnabled(boolean on) {
		FpsConfig.get().enabled = on;
		FpsConfig.save();
		MaxPower.sync();
	}
}
