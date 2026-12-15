package dev.glchd.steedscope;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.nio.file.Files;
import java.nio.file.Path;
import net.fabricmc.loader.api.FabricLoader;

public final class SteedScopeConfig {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static SteedScopeConfig INSTANCE = new SteedScopeConfig();

	public boolean enabled = true;
	public boolean showHud = true;
	public boolean showWhileRiding = true;
	public boolean showWhenLooking = true;
	public boolean floatingLabels = false;
	public boolean unitsBlocksPerSec = true;
	public Corner corner = Corner.TOP_LEFT;
	public float scale = 1.0f;
	public int accentColor = 0xE8C05C;
	public float lookRange = 10.0f;
	public float labelRange = 24.0f;

	public enum Corner {
		TOP_LEFT,
		TOP_RIGHT,
		BOTTOM_LEFT,
		BOTTOM_RIGHT
	}

	public static SteedScopeConfig get() {
		return INSTANCE;
	}

	private static Path file() {
		return FabricLoader.getInstance().getConfigDir().resolve("steed-scope.json");
	}

	public static void load() {
		Path f = file();
		if (Files.exists(f)) {
			try {
				SteedScopeConfig c = GSON.fromJson(Files.readString(f), SteedScopeConfig.class);
				if (c != null) {
					INSTANCE = c;
				}
			} catch (Exception e) {
				SteedScopeMod.LOGGER.warn("Could not read {}, using defaults: {}", f, e.toString());
			}
		}
		INSTANCE.sanitize();
		save();
	}

	public void sanitize() {
		if (corner == null) {
			corner = Corner.TOP_LEFT;
		}
		scale = Math.max(0.5f, Math.min(2.0f, scale));
		accentColor &= 0xFFFFFF;
		lookRange = Math.max(4.0f, Math.min(16.0f, lookRange));
		labelRange = Math.max(8.0f, Math.min(48.0f, labelRange));
	}

	public static void save() {
		INSTANCE.sanitize();
		try {
			Files.createDirectories(file().getParent());
			Files.writeString(file(), GSON.toJson(INSTANCE));
		} catch (Exception e) {
			SteedScopeMod.LOGGER.warn("Could not save config: {}", e.toString());
		}
	}
}
