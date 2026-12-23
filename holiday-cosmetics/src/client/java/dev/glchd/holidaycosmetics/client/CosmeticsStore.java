package dev.glchd.holidaycosmetics.client;

import dev.glchd.holidaycosmetics.core.CosmeticsConfig;
import net.fabricmc.loader.api.FabricLoader;

/** Loads/saves config/holiday_cosmetics.json. */
public final class CosmeticsStore {
	private static CosmeticsConfig instance;

	private CosmeticsStore() {
	}

	public static CosmeticsConfig get() {
		if (instance == null) {
			load();
		}
		return instance;
	}

	public static void load() {
		instance = CosmeticsConfig.load(FabricLoader.getInstance().getConfigDir().resolve("holiday_cosmetics.json"));
	}

	public static void save() {
		try {
			get().save(FabricLoader.getInstance().getConfigDir().resolve("holiday_cosmetics.json"));
		} catch (Exception e) {
			HolidayCosmeticsClient.LOGGER.warn("Could not save Holiday Cosmetics settings", e);
		}
	}
}
