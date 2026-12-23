package dev.glchd.weatherforecast.client;

import dev.glchd.weatherforecast.core.WfConfig;
import net.fabricmc.loader.api.FabricLoader;

/** Loads/saves config/weather_forecast.json. */
public final class WeatherConfig {
	private static WfConfig instance;

	private WeatherConfig() {
	}

	public static WfConfig get() {
		if (instance == null) {
			load();
		}
		return instance;
	}

	public static void load() {
		instance = WfConfig.load(FabricLoader.getInstance().getConfigDir().resolve("weather_forecast.json"));
	}

	public static void save() {
		try {
			get().save(FabricLoader.getInstance().getConfigDir().resolve("weather_forecast.json"));
		} catch (Exception e) {
			WeatherForecastClient.LOGGER.warn("Could not save Weather Forecast settings", e);
		}
	}
}
