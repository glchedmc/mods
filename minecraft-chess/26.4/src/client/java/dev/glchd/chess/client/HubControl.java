package dev.glchd.chess.client;

import net.minecraft.client.gui.screens.Screen;

/** Mod Hub (F8) master on/off. Called by reflection; see ui-kit/MOD-CONTROL.md. */
public final class HubControl {
	private HubControl() {
	}

	public static boolean isEnabled() {
		return ChessConfig.get().enabled;
	}

	public static void setEnabled(boolean on) {
		ChessConfig.get().enabled = on;
		ChessConfig.save();
	}

	public static Screen openSettings(Screen parent) {
		return new ChessSettingsScreen(parent);
	}
}
