package dev.glchd.santasleigh.client;

import dev.glchd.santasleigh.core.SleighConfig;
import net.fabricmc.loader.api.FabricLoader;

/** Loads/saves config/santasleigh.json. */
public final class SleighStore {
	private static SleighConfig instance;

	private SleighStore() {
	}

	public static SleighConfig get() {
		if (instance == null) {
			load();
		}
		return instance;
	}

	public static void load() {
		instance = SleighConfig.load(FabricLoader.getInstance().getConfigDir().resolve("santasleigh.json"));
	}

	public static void save() {
		try {
			get().save(FabricLoader.getInstance().getConfigDir().resolve("santasleigh.json"));
		} catch (Exception e) {
			SantaSleighClient.LOGGER.warn("Could not save Santa Sleigh Sky settings", e);
		}
	}
}
