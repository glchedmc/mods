package dev.glchd.fullchunkrender;

/** Mod Hub (F8) master on/off. Called by reflection; see ui-kit/MOD-CONTROL.md. */
public final class HubControl {
	private HubControl() {
	}

	public static boolean isEnabled() {
		return FcrConfig.get().enabled;
	}

	public static void setEnabled(boolean on) {
		FcrConfig.get().enabled = on;
		FcrConfig.save();
	}
}
