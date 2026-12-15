package dev.glchd.schematicbuilder;

/** Mod Hub (F8) master on/off. Called by reflection; see ui-kit/MOD-CONTROL.md. */
public final class HubControl {
	private HubControl() {
	}

	public static boolean isEnabled() {
		return BuilderConfig.get().enabled;
	}

	public static void setEnabled(boolean on) {
		BuilderConfig.get().enabled = on;
		BuilderConfig.save();
	}
}
