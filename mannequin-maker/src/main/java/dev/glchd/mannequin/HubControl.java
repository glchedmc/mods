package dev.glchd.mannequin;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.nio.file.Files;
import java.nio.file.Path;
import net.fabricmc.loader.api.FabricLoader;

/**
 * Mod Hub (F8) master on/off for the client side (the F6 menu key), saved to
 * config/mannequin_maker-client.json. Server commands are unaffected. See ui-kit/MOD-CONTROL.md.
 */
public final class HubControl {
	private static Boolean enabled;

	private HubControl() {
	}

	public static boolean isEnabled() {
		if (enabled == null) {
			enabled = load();
		}
		return enabled;
	}

	public static void setEnabled(boolean on) {
		enabled = on;
		try {
			JsonObject o = new JsonObject();
			o.addProperty("enabled", on);
			Files.createDirectories(file().getParent());
			Files.writeString(file(), o.toString());
		} catch (Exception e) {
			MannequinMaker.LOGGER.warn("Could not save {}: {}", file(), e.toString());
		}
	}

	private static Path file() {
		return FabricLoader.getInstance().getConfigDir().resolve("mannequin_maker-client.json");
	}

	private static boolean load() {
		try {
			if (Files.isRegularFile(file())) {
				JsonObject o = JsonParser.parseString(Files.readString(file())).getAsJsonObject();
				if (o.has("enabled")) {
					return o.get("enabled").getAsBoolean();
				}
			}
		} catch (Exception e) {
			MannequinMaker.LOGGER.warn("Could not read {}: {}", file(), e.toString());
		}
		return true;
	}
}
