package dev.glchd.holidaymusic.client;

import net.minecraft.client.gui.screens.Screen;

/** Mod Hub (F8) master on/off. Called by reflection. */
public final class HubControl {
	private HubControl() {
	}

	public static boolean isEnabled() {
		return MusicConfigStore.get().enabled;
	}

	public static void setEnabled(boolean on) {
		MusicConfigStore.get().enabled = on;
		if (!on && MusicPlayer.seq().isPlaying()) {
			MusicPlayer.pause();
		}
		MusicConfigStore.save();
	}

	public static Screen openSettings(Screen parent) {
		return new HolidayMusicScreen(parent);
	}
}
