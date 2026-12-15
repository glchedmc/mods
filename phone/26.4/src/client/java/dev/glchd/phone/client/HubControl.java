package dev.glchd.phone.client;

/** Mod Hub (F8) master on/off. Called by reflection; see ui-kit/MOD-CONTROL.md. */
public final class HubControl {
	private HubControl() {
	}

	public static boolean isEnabled() {
		return PhoneData.get().enabled;
	}

	public static void setEnabled(boolean on) {
		PhoneData.get().enabled = on;
		PhoneData.save();
	}
}
