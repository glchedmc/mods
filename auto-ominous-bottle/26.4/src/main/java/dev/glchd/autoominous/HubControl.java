package dev.glchd.autoominous;

/** Mod Hub (F8) master on/off. Called by reflection; see ui-kit/MOD-CONTROL.md. */
public final class HubControl {
	private HubControl() {
	}

	public static boolean isEnabled() {
		return AutoOminousConfig.get().enabled;
	}

	public static void setEnabled(boolean on) {
		AutoOminousConfig.get().enabled = on;
		AutoOminousConfig.save();
	}
}
