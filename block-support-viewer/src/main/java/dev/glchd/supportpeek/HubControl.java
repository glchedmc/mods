package dev.glchd.supportpeek;

/** Mod Hub (F8) master on/off. Same flag as this mod's toggle key. Called by reflection; see ui-kit/MOD-CONTROL.md. */
public final class HubControl {
	private HubControl() {
	}

	public static boolean isEnabled() {
		return SupportConfig.get().hudEnabled;
	}

	public static void setEnabled(boolean on) {
		SupportConfig.get().hudEnabled = on;
		SupportConfig.save();
	}
}
