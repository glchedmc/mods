package dev.glchd.xppulse;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.nio.file.Files;
import java.nio.file.Path;
import net.fabricmc.loader.api.FabricLoader;

public final class XpPulseConfig {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static XpPulseConfig INSTANCE = new XpPulseConfig();

	public boolean enabled = true;
	public boolean showOnlyWhileGaining = false;
	public boolean showRate = true;
	public boolean showSession = true;
	public boolean showProgress = true;
	public boolean showEta = true;
	public int windowSeconds = 60;
	public int targetLevel = 30;
	public int hideAfterSeconds = 8;
	public int hudX = 8;
	public int hudY = 48;
	public float hudOpacity = 0.85f;
	public int accentColor = 0x7DDC9A;
	public int goodColor = 0x60F070;
	public int warnColor = 0xFFD24A;

	public static XpPulseConfig get() {
		return INSTANCE;
	}

	private static Path file() {
		return FabricLoader.getInstance().getConfigDir().resolve("xp-pulse.json");
	}

	public static void load() {
		Path f = file();
		if (Files.exists(f)) {
			try {
				XpPulseConfig c = GSON.fromJson(Files.readString(f), XpPulseConfig.class);
				if (c != null) {
					INSTANCE = c;
				}
			} catch (Exception e) {
				XpPulseMod.LOGGER.warn("Could not read {}, using defaults: {}", f, e.toString());
			}
		}
		INSTANCE.sanitize();
		save();
	}

	public void sanitize() {
		windowSeconds = Math.max(15, Math.min(600, windowSeconds));
		targetLevel = Math.max(1, Math.min(10000, targetLevel));
		hideAfterSeconds = Math.max(2, Math.min(60, hideAfterSeconds));
		hudOpacity = Math.max(0.2f, Math.min(1f, hudOpacity));
		hudX = Math.max(0, Math.min(2000, hudX));
		hudY = Math.max(0, Math.min(1200, hudY));
		accentColor &= 0xFFFFFF;
		goodColor &= 0xFFFFFF;
		warnColor &= 0xFFFFFF;
	}

	public static void save() {
		INSTANCE.sanitize();
		try {
			Files.createDirectories(file().getParent());
			Files.writeString(file(), GSON.toJson(INSTANCE));
		} catch (Exception e) {
			XpPulseMod.LOGGER.warn("Could not save config: {}", e.toString());
		}
	}
}
