package dev.glchd.skinchanger;

/** Mod Hub (F8) master on/off. Called by reflection; see ui-kit/MOD-CONTROL.md. */
public final class HubControl {
	private HubControl() {
	}

	public static boolean isEnabled() {
		return Cfg.get().enabled;
	}

	public static void setEnabled(boolean on) {
		Cfg.get().enabled = on;
		Cfg.save();
		if (!on) {
			SkinOverride.clear();
		}
	}
}
