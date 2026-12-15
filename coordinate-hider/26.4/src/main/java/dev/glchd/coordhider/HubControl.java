package dev.glchd.coordhider;

/** Mod Hub (F8) master on/off. Same flag as this mod's toggle key. Called by reflection; see ui-kit/MOD-CONTROL.md. */
public final class HubControl {
	private HubControl() {
	}

	public static boolean isEnabled() {
		return CoordHiderConfig.get().enabled;
	}

	public static void setEnabled(boolean on) {
		CoordHiderConfig.get().enabled = on;
		CoordHiderConfig.save();
	}
}
