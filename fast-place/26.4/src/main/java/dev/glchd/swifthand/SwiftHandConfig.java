package dev.glchd.swifthand;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.nio.file.Files;
import java.nio.file.Path;
import net.fabricmc.loader.api.FabricLoader;

public final class SwiftHandConfig {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static SwiftHandConfig INSTANCE = new SwiftHandConfig();

	public boolean enabled = true;
	public int delayTicks = 0;
	public boolean blocksOnly = true;
	public boolean showHud = true;
	public int hudColor = 0xF4C14D;
	public int hudX = 6;
	public int hudY = 6;
	public float hudOpacity = 0.9f;

	public static SwiftHandConfig get() {
		return INSTANCE;
	}

	private static Path file() {
		return FabricLoader.getInstance().getConfigDir().resolve("swift-hand.json");
	}

	public static void load() {
		Path f = file();
		if (Files.exists(f)) {
			try {
				SwiftHandConfig c = GSON.fromJson(Files.readString(f), SwiftHandConfig.class);
				if (c != null) {
					INSTANCE = c;
				}
			} catch (Exception e) {
				SwiftHandMod.LOGGER.warn("Could not read {}, using defaults: {}", f, e.toString());
			}
		}
		INSTANCE.sanitize();
		save();
	}

	public void sanitize() {
		delayTicks = Math.max(0, Math.min(4, delayTicks));
		hudOpacity = Math.max(0.2f, Math.min(1f, hudOpacity));
		hudX = Math.max(0, Math.min(800, hudX));
		hudY = Math.max(0, Math.min(450, hudY));
		hudColor &= 0xFFFFFF;
	}

	public static void save() {
		INSTANCE.sanitize();
		try {
			Files.createDirectories(file().getParent());
			Files.writeString(file(), GSON.toJson(INSTANCE));
		} catch (Exception e) {
			SwiftHandMod.LOGGER.warn("Could not save config: {}", e.toString());
		}
	}
}
