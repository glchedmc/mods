package dev.glchd.holidaymusic.client;

import dev.glchd.holidaymusic.core.MusicConfig;
import net.fabricmc.loader.api.FabricLoader;

/** Loads/saves config/holiday_music_player.json. */
public final class MusicConfigStore {
	private static MusicConfig instance;

	private MusicConfigStore() {
	}

	public static MusicConfig get() {
		if (instance == null) {
			load();
		}
		return instance;
	}

	public static void load() {
		instance = MusicConfig.load(FabricLoader.getInstance().getConfigDir().resolve("holiday_music_player.json"));
	}

	public static void save() {
		try {
			get().save(FabricLoader.getInstance().getConfigDir().resolve("holiday_music_player.json"));
		} catch (Exception e) {
			HolidayMusicClient.LOGGER.warn("Could not save Holiday Music Player settings", e);
		}
	}
}
