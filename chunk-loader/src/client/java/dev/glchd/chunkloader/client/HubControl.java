package dev.glchd.chunkloader.client;

/** Mod Hub (F8) master on/off. Called by reflection; see ui-kit/MOD-CONTROL.md. */
public final class HubControl {
	private HubControl() {
	}

	public static boolean isEnabled() {
		return ClientCfg.get().enabled;
	}

	public static void setEnabled(boolean on) {
		ClientCfg.get().enabled = on;
		ClientCfg.save();
	}
}
