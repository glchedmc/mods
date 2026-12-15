package dev.glchd.spawntimer;

/** Mod Hub (F8) master on/off. Same flag as this mod's toggle key. Called by reflection; see ui-kit/MOD-CONTROL.md. */
public final class HubControl {
	private HubControl() {
	}

	public static boolean isEnabled() {
		return SpawnTimerConfig.get().enabled;
	}

	public static void setEnabled(boolean on) {
		SpawnTimerConfig.get().enabled = on;
		SpawnTimerConfig.save();
	}
}
