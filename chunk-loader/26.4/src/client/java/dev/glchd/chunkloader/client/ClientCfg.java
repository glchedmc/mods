package dev.glchd.chunkloader.client;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.nio.file.Files;
import java.nio.file.Path;
import net.fabricmc.loader.api.FabricLoader;

/** Client-only settings (config/chunk-loader.json). The list of chunks is NOT here: it lives in the world save. */
public final class ClientCfg {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static ClientCfg instance = new ClientCfg();

	/** Master switch (Mod Hub): off = menu key and outline do nothing. Chunks already kept loaded stay loaded. */
	public boolean enabled = true;
	/** Draw a faint outline around the kept chunks. */
	public boolean outline = false;

	public static ClientCfg get() {
		return instance;
	}

	private static Path file() {
		return FabricLoader.getInstance().getConfigDir().resolve("chunk-loader.json");
	}

	public static void load() {
		try {
			Path f = file();
			if (Files.exists(f)) {
				ClientCfg c = GSON.fromJson(Files.readString(f), ClientCfg.class);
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
