package dev.glchd.falldamage;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.nio.file.Files;
import java.nio.file.Path;
import net.fabricmc.loader.api.FabricLoader;

/** Settings in config/fall-damage-predictor.json. */
public final class FallDamageConfig {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static FallDamageConfig INSTANCE = new FallDamageConfig();

	public boolean enabled = true;
	public boolean hudEnabled = true;
	public boolean crosshairEnabled = true;
	public boolean showLookTarget = true;
	public boolean showSafe = true;
	/** Panel offset from the crosshair, in GUI pixels. */
	public int panelOffsetX = 14;
	public int panelOffsetY = 18;
	public float panelOpacity = 0.85f;
	public int safeColor = 0x60F070;
	public int warnColor = 0xFFD84A;
	public int lethalColor = 0xFF4A40;
	public int accentColor = 0x4F8CFF;

	public static FallDamageConfig get() {
		return INSTANCE;
	}

	private static Path file() {
		return FabricLoader.getInstance().getConfigDir().resolve("fall-damage-predictor.json");
	}

	public static void load() {
		Path f = file();
		if (Files.exists(f)) {
			try {
				FallDamageConfig c = GSON.fromJson(Files.readString(f), FallDamageConfig.class);
				if (c != null) {
					INSTANCE = c;
				}
			} catch (Exception e) {
				FallDamageMod.LOGGER.warn("Could not read {}, using defaults: {}", f, e.toString());
			}
		}
		INSTANCE.sanitize();
		save();
	}

	public void sanitize() {
		panelOpacity = Math.max(0.2f, Math.min(1f, panelOpacity));
		panelOffsetX = Math.max(-200, Math.min(200, panelOffsetX));
		panelOffsetY = Math.max(-150, Math.min(150, panelOffsetY));
		safeColor &= 0xFFFFFF;
		warnColor &= 0xFFFFFF;
		lethalColor &= 0xFFFFFF;
		accentColor &= 0xFFFFFF;
	}

	public static void save() {
		INSTANCE.sanitize();
		try {
			Files.createDirectories(file().getParent());
			Files.writeString(file(), GSON.toJson(INSTANCE));
		} catch (Exception e) {
			FallDamageMod.LOGGER.warn("Could not save config: {}", e.toString());
		}
	}
}
