package dev.glchd.festivemobhats.client;

import dev.glchd.festivemobhats.core.MobHatsConfig;
import net.fabricmc.loader.api.FabricLoader;

/** Loads/saves config/festivemobhats.json. */
public final class MobHatsStore {
	private static MobHatsConfig instance;

	private MobHatsStore() {
	}

	public static MobHatsConfig get() {
		if (instance == null) {
			load();
		}
		return instance;
	}

	public static void load() {
		instance = MobHatsConfig.load(FabricLoader.getInstance().getConfigDir().resolve("festivemobhats.json"));
	}

	public static void save() {
		try {
			get().save(FabricLoader.getInstance().getConfigDir().resolve("festivemobhats.json"));
		} catch (Exception e) {
			FestiveMobHatsClient.LOGGER.warn("Could not save Festive Mob Hats settings", e);
		}
	}
}
