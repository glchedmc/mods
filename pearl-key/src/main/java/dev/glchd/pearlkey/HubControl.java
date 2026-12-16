package dev.glchd.pearlkey;

/** Mod Hub (F8) master on/off. Called by reflection; see ui-kit/MOD-CONTROL.md. */
public final class HubControl {
	private HubControl() {
	}

	public static boolean isEnabled() {
		return PearlConfig.get().enabled;
	}

	public static void setEnabled(boolean on) {
		PearlConfig.get().enabled = on;
		PearlConfig.save();
	}
}
