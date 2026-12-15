package dev.glchd.structureprinter.client;

/** Mod Hub (F8) switch: turns the printer visuals (gantry + outline) on this game on or off. */
public final class HubControl {
	private HubControl() {}

	public static boolean isEnabled() {
		return ClientConfig.get().visuals;
	}

	public static void setEnabled(boolean on) {
		ClientConfig.get().visuals = on;
		ClientConfig.save();
	}
}
