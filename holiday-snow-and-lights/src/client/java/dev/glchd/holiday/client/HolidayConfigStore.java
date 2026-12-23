package dev.glchd.holiday.client;

import dev.glchd.holiday.core.HolidayConfig;
import net.fabricmc.loader.api.FabricLoader;

/** Loads/saves config/holiday_snow_and_lights.json. */
public final class HolidayConfigStore {
	private static HolidayConfig instance;

	private HolidayConfigStore() {
	}

	public static HolidayConfig get() {
		if (instance == null) {
			load();
		}
		return instance;
	}

	public static void load() {
		instance = HolidayConfig.load(FabricLoader.getInstance().getConfigDir().resolve("holiday_snow_and_lights.json"));
	}

	public static void save() {
		try {
			get().save(FabricLoader.getInstance().getConfigDir().resolve("holiday_snow_and_lights.json"));
		} catch (Exception e) {
			HolidayClient.LOGGER.warn("Could not save Holiday Snow and Lights settings", e);
		}
	}
}
