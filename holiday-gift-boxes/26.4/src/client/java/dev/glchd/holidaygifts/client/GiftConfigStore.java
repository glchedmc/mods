package dev.glchd.holidaygifts.client;

import dev.glchd.holidaygifts.core.GiftConfig;
import net.fabricmc.loader.api.FabricLoader;

/** Loads/saves config/holiday_gift_boxes.json. */
public final class GiftConfigStore {
	private static GiftConfig instance;

	private GiftConfigStore() {
	}

	public static GiftConfig get() {
		if (instance == null) {
			load();
		}
		return instance;
	}

	public static void load() {
		instance = GiftConfig.load(FabricLoader.getInstance().getConfigDir().resolve("holiday_gift_boxes.json"));
	}

	public static void save() {
		try {
			get().save(FabricLoader.getInstance().getConfigDir().resolve("holiday_gift_boxes.json"));
		} catch (Exception e) {
			GiftClient.LOGGER.warn("Could not save Holiday Gift Boxes settings", e);
		}
	}
}
