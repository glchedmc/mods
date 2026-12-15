package dev.glchd.elytrahud;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.nio.file.Files;
import java.nio.file.Path;
import net.fabricmc.loader.api.FabricLoader;

public final class ElytraConfig {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static ElytraConfig INSTANCE = new ElytraConfig();

	public boolean enabled = true;
	public boolean onlyWhenGliding = true;
	public boolean showSpeed = true;
	public boolean showAltitude = true;
	public boolean showPitch = true;
	public boolean showDurability = true;
	public boolean showFireworks = true;
	public boolean showCrashWarning = true;
	public int predictTicks = 12;
	public int hudX = 8;
	public int hudY = 8;
	public float hudOpacity = 0.85f;
	public int accentColor = 0x4F8CFF;
	public int warnColor = 0xFF4A40;
	public int okColor = 0x60F070;

	public static ElytraConfig get() {
		return INSTANCE;
	}

	private static Path file() {
		return FabricLoader.getInstance().getConfigDir().resolve("elytra-flight-hud.json");
	}

	public static void load() {
		Path f = file();
		if (Files.exists(f)) {
			try {
				ElytraConfig c = GSON.fromJson(Files.readString(f), ElytraConfig.class);
				if (c != null) {
					INSTANCE = c;
				}
			} catch (Exception e) {
				ElytraMod.LOGGER.warn("Could not read {}, using defaults: {}", f, e.toString());
			}
		}
		INSTANCE.sanitize();
		save();
	}

	public void sanitize() {
		predictTicks = Math.max(4, Math.min(40, predictTicks));
		hudOpacity = Math.max(0.2f, Math.min(1f, hudOpacity));
		hudX = Math.max(0, Math.min(2000, hudX));
		hudY = Math.max(0, Math.min(1200, hudY));
		accentColor &= 0xFFFFFF;
		warnColor &= 0xFFFFFF;
		okColor &= 0xFFFFFF;
	}

	public static void save() {
		INSTANCE.sanitize();
		try {
			Files.createDirectories(file().getParent());
			Files.writeString(file(), GSON.toJson(INSTANCE));
		} catch (Exception e) {
			ElytraMod.LOGGER.warn("Could not save config: {}", e.toString());
		}
	}
}
