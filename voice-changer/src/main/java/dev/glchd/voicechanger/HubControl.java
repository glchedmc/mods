package dev.glchd.voicechanger;

/** Mod Hub (F8) master on/off. Called by reflection; see ui-kit/MOD-CONTROL.md. */
public final class HubControl {
	private HubControl() {
	}

	public static boolean isEnabled() {
		return VcConfig.get().enabled;
	}

	public static void setEnabled(boolean on) {
		VcConfig.get().enabled = on;
		VcConfig.save();
	}
}
