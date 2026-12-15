package dev.glchd.autoeat;

/** Mod Hub (F8) master on/off. Called by reflection; see ui-kit/MOD-CONTROL.md. */
public final class HubControl {
	private HubControl() {
	}

	public static boolean isEnabled() {
		return AutoEatConfig.get().enabled;
	}

	public static void setEnabled(boolean on) {
		AutoEatConfig.get().enabled = on;
		AutoEatConfig.save();
	}
}
