package dev.glchd.structureprinter.client;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.nio.file.Files;
import java.nio.file.Path;
import net.fabricmc.loader.api.FabricLoader;

/** Client look settings (config/structure-printer-client.json). The printer itself is server side. */
public final class ClientConfig {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static ClientConfig instance = new ClientConfig();

	/** Mod Hub master switch: draw the gantry and outlines. Printing on the server is not affected. */
	public boolean visuals = true;
	public boolean showOutline = true;
	public boolean showGantry = true;
	public int renderDistance = 192;

	public static ClientConfig get() {
		return instance;
	}

	private static Path file() {
		return FabricLoader.getInstance().getConfigDir().resolve("structure-printer-client.json");
	}

	public static void load() {
		try {
			if (Files.exists(file())) {
				ClientConfig c = GSON.fromJson(Files.readString(file()), ClientConfig.class);
				if (c != null) {
					instance = c;
				}
			}
		} catch (Exception ignored) {
		}
	}

	public static void save() {
		try {
			Files.writeString(file(), GSON.toJson(instance));
		} catch (Exception ignored) {
		}
	}
}
