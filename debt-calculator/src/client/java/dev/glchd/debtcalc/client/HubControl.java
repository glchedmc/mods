package dev.glchd.debtcalc.client;

/** Mod Hub (F8) master on/off. Called by reflection; see ui-kit/MOD-CONTROL.md. */
public final class HubControl {
	private HubControl() {
	}

	public static boolean isEnabled() {
		return DebtData.get().enabled;
	}

	public static void setEnabled(boolean on) {
		DebtData.get().enabled = on;
		DebtData.save();
	}
}
