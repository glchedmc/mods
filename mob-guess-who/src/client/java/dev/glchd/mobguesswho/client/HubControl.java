package dev.glchd.mobguesswho.client;

import net.minecraft.client.gui.screens.Screen;

/** Mod Hub (F8) master on/off. Called by reflection; see ui-kit/MOD-CONTROL.md. */
public final class HubControl {
	private HubControl() {
	}

	public static boolean isEnabled() {
		return MobGuessWhoClient.config().enabled;
	}

	public static void setEnabled(boolean on) {
		MobGuessWhoClient.config().enabled = on;
		MobGuessWhoClient.saveConfig();
	}

	public static Screen openSettings(Screen parent) {
		return new SettingsScreen(parent);
	}
}
