package mc.glched.crateglow;

/** Mod Hub (F8) master on/off. Same flag as this mod's toggle key. Called by reflection; see ui-kit/MOD-CONTROL.md. */
public final class HubControl {
	private HubControl() {
	}

	public static boolean isEnabled() {
		return CrateGlowConfig.enabled;
	}

	public static void setEnabled(boolean on) {
		CrateGlowConfig.enabled = on;
		CrateGlowConfig.save();
	}
}
