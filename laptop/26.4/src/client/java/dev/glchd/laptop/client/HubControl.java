package dev.glchd.laptop.client;

/** Mod Hub (F8) master on/off. Called by reflection. */
public final class HubControl {
	private HubControl() {
	}

	public static boolean isEnabled() {
		return LaptopData.get().enabled;
	}

	public static void setEnabled(boolean on) {
		LaptopData.get().enabled = on;
		LaptopData.save();
	}
}
