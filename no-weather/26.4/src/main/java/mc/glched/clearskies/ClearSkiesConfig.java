package mc.glched.clearskies;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import java.nio.file.Files;
import java.nio.file.Path;
import net.fabricmc.loader.api.FabricLoader;

/**
 * No Weather settings, saved to config/clear-skies.json (new in 1.1.0). Defaults keep the original behaviour: no weather at all.
 * On a dedicated server only the file matters (the menu is client-only).
 */
public final class ClearSkiesConfig {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	/** Master switch: off = vanilla weather everywhere. */
	public static boolean enabled = true;
	/** Stop rain / thunder in worlds this game runs (singleplayer, LAN host, or a server with the mod). */
	public static boolean stopWorldWeather = true;
	/** No lightning strikes (only matters when world weather is allowed). */
	public static boolean noLightning = true;
	/** Hide rain / snow particles and sky darkening on your screen, even on servers where it rains. */
	public static boolean hideVisuals = true;
	/** Mute rain sounds and splash effects on your side. */
	public static boolean muteSounds = true;

	private ClearSkiesConfig() {
	}

	public static boolean world() {
		return enabled && stopWorldWeather;
	}

	public static boolean lightning() {
		return enabled && (stopWorldWeather || noLightning);
	}

	public static boolean visuals() {
		return enabled && hideVisuals;
	}

	public static boolean sounds() {
		return enabled && muteSounds;
	}

	private static Path file() {
		return FabricLoader.getInstance().getConfigDir().resolve("clear-skies.json");
	}

	public static void load() {
		Path f = file();
		if (Files.isRegularFile(f)) {
			try {
				JsonObject j = GSON.fromJson(Files.readString(f), JsonObject.class);
				if (j != null) {
					enabled = bool(j, "enabled", enabled);
					stopWorldWeather = bool(j, "stopWorldWeather", stopWorldWeather);
					noLightning = bool(j, "noLightning", noLightning);
					hideVisuals = bool(j, "hideVisuals", hideVisuals);
					muteSounds = bool(j, "muteSounds", muteSounds);
				}
			} catch (Exception e) {
				ClearSkies.LOGGER.warn("Could not read {}, using defaults: {}", f, e.toString());
			}
		}
		save();
	}

	private static boolean bool(JsonObject j, String k, boolean d) {
		return j.has(k) ? j.get(k).getAsBoolean() : d;
	}

	public static void save() {
		JsonObject j = new JsonObject();
		j.addProperty("enabled", enabled);
		j.addProperty("stopWorldWeather", stopWorldWeather);
		j.addProperty("noLightning", noLightning);
		j.addProperty("hideVisuals", hideVisuals);
		j.addProperty("muteSounds", muteSounds);
		try {
			Files.createDirectories(file().getParent());
			Files.writeString(file(), GSON.toJson(j));
		} catch (Exception e) {
			ClearSkies.LOGGER.warn("Could not save config: {}", e.toString());
		}
	}
}
