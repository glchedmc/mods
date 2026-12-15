package mc.glched.clearskies;

/** Mod Hub (F8) master on/off. Same flag as this mod's toggle key. Called by reflection; see ui-kit/MOD-CONTROL.md. */
public final class HubControl {
	private HubControl() {
	}

	public static boolean isEnabled() {
		return ClearSkiesConfig.enabled;
	}

	public static void setEnabled(boolean on) {
		ClearSkiesConfig.enabled = on;
		ClearSkiesConfig.save();
	}
}
