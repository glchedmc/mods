package dev.glchd.winteraurora.client;

import dev.glchd.winteraurora.core.AuroraConfig;
import net.fabricmc.loader.api.FabricLoader;

/** Loads/saves config/winter_sky_and_aurora.json. */
public final class AuroraConfigStore {
	private static AuroraConfig instance;

	private AuroraConfigStore() {
	}

	public static AuroraConfig get() {
		if (instance == null) {
			load();
		}
		return instance;
	}

	public static void load() {
		instance = AuroraConfig.load(FabricLoader.getInstance().getConfigDir().resolve("winter_sky_and_aurora.json"));
	}

	public static void save() {
		try {
			get().save(FabricLoader.getInstance().getConfigDir().resolve("winter_sky_and_aurora.json"));
		} catch (Exception e) {
			WinterAuroraClient.LOGGER.warn("Could not save Winter Sky and Aurora settings", e);
		}
	}
}
