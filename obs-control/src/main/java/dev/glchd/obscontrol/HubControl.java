package dev.glchd.obscontrol;

/** Mod Hub (F8) master on/off. Called by reflection; see ui-kit/MOD-CONTROL.md. */
public final class HubControl {
	private HubControl() {
	}

	public static boolean isEnabled() {
		return ObsConfig.get().enabled;
	}

	public static void setEnabled(boolean on) {
		ObsConfig.get().enabled = on;
		ObsConfig.save();
	}
}
