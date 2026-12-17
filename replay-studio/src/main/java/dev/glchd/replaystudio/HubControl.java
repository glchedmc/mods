package dev.glchd.replaystudio;

/** Mod Hub (F8) master on/off. Called by reflection; see ui-kit/MOD-CONTROL.md. */
public final class HubControl {
	private HubControl() {
	}

	public static boolean isEnabled() {
		return Config.get().enabled;
	}

	public static void setEnabled(boolean on) {
		Config.get().enabled = on;
		Config.save();
	}
}
