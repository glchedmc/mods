package dev.glchd.spawntimer;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.nio.file.Files;
import java.nio.file.Path;
import net.fabricmc.loader.api.FabricLoader;

public final class SpawnTimerConfig {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static SpawnTimerConfig INSTANCE = new SpawnTimerConfig();

	public boolean enabled = true;
	public boolean showLabels = true;
	public boolean showSphere = false;
	public int radius = 48;
	public float panelOpacity = 0.85f;
	public int accentColor = 0x4F8CFF;
	public int okColor = 0x60F070;
	public int warnColor = 0xFFD84A;
	public int sphereColor = 0x4F8CFF;

	public static SpawnTimerConfig get() {
		return INSTANCE;
	}

	private static Path file() {
		return FabricLoader.getInstance().getConfigDir().resolve("mob-spawn-timer.json");
	}

	public static void load() {
		Path f = file();
		if (Files.exists(f)) {
			try {
				SpawnTimerConfig c = GSON.fromJson(Files.readString(f), SpawnTimerConfig.class);
				if (c != null) {
					INSTANCE = c;
				}
			} catch (Exception e) {
				SpawnTimerMod.LOGGER.warn("Could not read {}, using defaults: {}", f, e.toString());
			}
		}
		INSTANCE.sanitize();
		save();
	}

	public void sanitize() {
		radius = Math.max(16, Math.min(128, radius));
		panelOpacity = Math.max(0.2f, Math.min(1f, panelOpacity));
		accentColor &= 0xFFFFFF;
		okColor &= 0xFFFFFF;
		warnColor &= 0xFFFFFF;
		sphereColor &= 0xFFFFFF;
	}

	public static void save() {
		INSTANCE.sanitize();
		try {
			Files.createDirectories(file().getParent());
			Files.writeString(file(), GSON.toJson(INSTANCE));
		} catch (Exception e) {
			SpawnTimerMod.LOGGER.warn("Could not save config: {}", e.toString());
		}
	}
}
