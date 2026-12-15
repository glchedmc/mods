package dev.glchd.fpsboost;

import java.lang.reflect.Method;
import net.fabricmc.loader.api.FabricLoader;

/** Talks to Distant Horizons' public API by reflection (no compile dependency). Every call is guarded. */
public final class DhBridge {
	private DhBridge() {
	}

	public static boolean loaded() {
		return FabricLoader.getInstance().isModLoaded("distanthorizons");
	}

	private static Object graphics() throws Exception {
		Class<?> delayed = Class.forName("com.seibel.distanthorizons.api.DhApi$Delayed");
		Object configs = delayed.getField("configs").get(null);
		if (configs == null) {
			return null;
		}
		Method m = Class.forName("com.seibel.distanthorizons.api.interfaces.config.IDhApiConfig").getMethod("graphics");
		return m.invoke(configs);
	}

	private static Object value(String name) throws Exception {
		Object g = graphics();
		if (g == null) {
			return null;
		}
		return Class.forName("com.seibel.distanthorizons.api.interfaces.config.client.IDhApiGraphicsConfig").getMethod(name).invoke(g);
	}

	private static Object get(String name) {
		if (!loaded()) {
			return null;
		}
		try {
			Object v = value(name);
			if (v == null) {
				return null;
			}
			return Class.forName("com.seibel.distanthorizons.api.interfaces.config.IDhApiConfigValue").getMethod("getValue").invoke(v);
		} catch (Throwable t) {
			FpsBoost.LOGGER.debug("DH get {} failed: {}", name, t.toString());
			return null;
		}
	}

	private static boolean set(String name, Object val) {
		if (!loaded()) {
			return false;
		}
		try {
			Object v = value(name);
			if (v == null) {
				return false;
			}
			Object r = Class.forName("com.seibel.distanthorizons.api.interfaces.config.IDhApiConfigValue").getMethod("setValue", Object.class).invoke(v, val);
			return Boolean.TRUE.equals(r);
		} catch (Throwable t) {
			FpsBoost.LOGGER.warn("Distant Horizons setting {} failed: {}", name, t.toString());
			return false;
		}
	}

	/** LOD render radius in chunks, or -1 if DH is missing/not ready. */
	public static int lodRadius() {
		Object v = get("chunkRenderDistance");
		return v instanceof Integer i ? i : -1;
	}

	public static Boolean renderingEnabled() {
		Object v = get("renderingEnabled");
		return v instanceof Boolean b ? b : null;
	}

	public static boolean setLodRadius(int chunks) {
		return set("chunkRenderDistance", chunks);
	}

	public static boolean setRenderingEnabled(boolean on) {
		return set("renderingEnabled", on);
	}
}
