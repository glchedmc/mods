package mc.glched.sightline;

/** Mod Hub (F8) master on/off. Same flag as this mod's toggle key. Called by reflection; see ui-kit/MOD-CONTROL.md. */
public final class HubControl {
	private HubControl() {
	}

	public static boolean isEnabled() {
		return SightLineConfig.get().hudEnabled;
	}

	public static void setEnabled(boolean on) {
		SightLineConfig.get().hudEnabled = on;
		SightLineConfig.save();
	}
}
