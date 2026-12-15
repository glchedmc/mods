package dev.glchd.sortstorm.search;

import dev.glchd.sortstorm.SortStormMod;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.loader.api.FabricLoader;

/**
 * Handles the old standalone "Inventory and Chest Search" jar being installed next to this mod.
 * The search is built in now, so the merged mod wins: the old mod's own switch is turned off in memory
 * (never written to its file) so nothing is outlined twice. The game keeps starting; the settings screen
 * and the log tell the player to delete the old jar.
 */
public final class LegacyGuard {
	public static final String OLD_ID = "inventory_and_chest_search";
	private static final String OLD_CONFIG = "dev.glchd.invsearch.SearchConfig";
	private static int ticks = 0;
	private static boolean warned = false;
	/** Set by tests to pretend the old mod is present (the class lookup then fails quietly). */
	public static boolean forceInstalled = false;

	private LegacyGuard() {
	}

	public static boolean oldModInstalled() {
		return forceInstalled || FabricLoader.getInstance().isModLoaded(OLD_ID);
	}

	public static void init() {
		if (!oldModInstalled()) {
			return;
		}
		SortStormMod.LOGGER.warn("The old standalone 'Inventory and Chest Search' mod is also installed. Search is built into Inventory & Chest Sorter now, "
			+ "so the built-in search is used and the old mod's search is switched off. You can delete the old inventory-and-chest-search jar.");
		warned = true;
		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			if (++ticks % 20 == 0) {
				silenceOld();
			}
		});
	}

	/** Turns the old mod's master switch off in memory (it can be switched back on in Mod Hub; this runs again a second later). */
	public static boolean silenceOld() {
		try {
			Class<?> cfg = Class.forName(OLD_CONFIG);
			Method get = cfg.getMethod("get");
			Object inst = get.invoke(null);
			Field f = cfg.getField("enabled");
			if (f.getBoolean(inst)) {
				f.setBoolean(inst, false);
			}
			return true;
		} catch (Throwable t) {
			return false;
		}
	}

	public static boolean warned() {
		return warned;
	}
}
