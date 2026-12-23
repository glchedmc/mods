package dev.glchd.spotifyvc.client;

import dev.glchd.spotifyvc.core.SvcConfig;
import net.fabricmc.loader.api.FabricLoader;

/** Loads/saves config/spotify_voice_chat.json. */
public final class SpotifyConfig {
	private static SvcConfig instance;

	private SpotifyConfig() {
	}

	public static SvcConfig get() {
		if (instance == null) {
			load();
		}
		return instance;
	}

	public static void load() {
		instance = SvcConfig.load(FabricLoader.getInstance().getConfigDir().resolve("spotify_voice_chat.json"));
	}

	public static synchronized void save() {
		try {
			get().save(FabricLoader.getInstance().getConfigDir().resolve("spotify_voice_chat.json"));
		} catch (Exception e) {
			SpotifyVoiceChatClient.LOGGER.warn("Could not save Spotify Voice Chat settings");
		}
	}
}
