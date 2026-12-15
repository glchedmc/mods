package mc.glched.groveguess;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.nio.file.Files;
import java.nio.file.Path;
import net.fabricmc.loader.api.FabricLoader;

/** Mod Hub (F8) master on/off, saved to config/grove-guess.json. See ui-kit/MOD-CONTROL.md. */
public final class HubControl {
	private HubControl() {
	}

	public static boolean isEnabled() {
		return GroveGuessClient.enabled;
	}

	public static void setEnabled(boolean on) {
		GroveGuessClient.enabled = on;
		saveEnabled();
	}

	private static Path file() {
		return FabricLoader.getInstance().getConfigDir().resolve("grove-guess.json");
	}

	static boolean loadEnabled() {
		try {
			if (Files.isRegularFile(file())) {
				JsonObject o = JsonParser.parseString(Files.readString(file())).getAsJsonObject();
				if (o.has("enabled")) {
					return o.get("enabled").getAsBoolean();
				}
			}
		} catch (Exception e) {
			GroveGuessClient.LOGGER.warn("Could not read grove-guess.json: {}", e.toString());
		}
		return true;
	}

	static void saveEnabled() {
		try {
			JsonObject o = new JsonObject();
			o.addProperty("enabled", GroveGuessClient.enabled);
			Files.createDirectories(file().getParent());
			Files.writeString(file(), o.toString());
		} catch (Exception e) {
			GroveGuessClient.LOGGER.warn("Could not save grove-guess.json: {}", e.toString());
		}
	}
}
