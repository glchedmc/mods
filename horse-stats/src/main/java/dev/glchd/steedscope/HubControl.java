package dev.glchd.steedscope;

/** Mod Hub (F8) master on/off. Same flag as this mod's toggle key. Called by reflection; see ui-kit/MOD-CONTROL.md. */
public final class HubControl {
	private HubControl() {
	}

	public static boolean isEnabled() {
		return SteedScopeConfig.get().enabled;
	}

	public static void setEnabled(boolean on) {
		SteedScopeConfig.get().enabled = on;
		SteedScopeConfig.save();
	}
}
