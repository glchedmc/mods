package dev.glchd.breedtimer;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.nio.file.Files;
import java.nio.file.Path;
import net.fabricmc.loader.api.FabricLoader;

/** Settings in config/breed-cooldown-timer.json. */
public final class BreedConfig {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static BreedConfig INSTANCE = new BreedConfig();

	/** Bumped to 1 in 1.1.0 so older JSON cannot leave the new larger text size at 0. */
	public static final int CURRENT_VERSION = 1;

	public enum Mode {
		NEARBY,
		LOOKING
	}

	public int configVersion = CURRENT_VERSION;
	public boolean enabled = true;
	public Mode mode = Mode.NEARBY;
	public int radius = 32;
	public boolean showUnknown = true;
	public boolean showReady = true;
	public boolean showInLove = true;
	public boolean showBackground = true;
	public boolean showOutline = true;
	public float labelOpacity = 0.85f;
	/** Default is 1.5× the original 1.0 label size so text is easier to read. */
	public float labelScale = 1.5f;
	public int readyColor = 0x60F070;
	public int cooldownColor = 0xFFD84A;
	public int babyColor = 0x5AC8FA;
	public int unknownColor = 0x8A8A8A;
	public int lockedColor = 0xC9A0FF;
	public int loveColor = 0xFF7AB8;
	public int accentColor = 0x5AC8FA;

	public static BreedConfig get() {
		return INSTANCE;
	}

	private static Path file() {
		return FabricLoader.getInstance().getConfigDir().resolve("breed-cooldown-timer.json");
	}

	public static void load() {
		Path f = file();
		if (Files.exists(f)) {
			try {
				BreedConfig c = GSON.fromJson(Files.readString(f), BreedConfig.class);
				if (c != null) {
					INSTANCE = c;
				}
			} catch (Exception e) {
				BreedMod.LOGGER.warn("Could not read {}, using defaults: {}", f, e.toString());
			}
		}
		INSTANCE.migrate();
		INSTANCE.sanitize();
		save();
	}

	/** Apply 1.1.0 defaults when an older file is missing the new fields (Gson may leave them at 0/false). */
	public void migrate() {
		if (configVersion < CURRENT_VERSION) {
			if (labelScale <= 0f) {
				labelScale = 1.5f;
			}
			// New toggles were not in 1.0.0; treat a pre-1 file as "use the new defaults".
			if (configVersion < 1) {
				showBackground = true;
				showOutline = true;
			}
			configVersion = CURRENT_VERSION;
		}
	}

	public void sanitize() {
		if (mode == null) {
			mode = Mode.NEARBY;
		}
		if (configVersion < 1) {
			configVersion = CURRENT_VERSION;
		}
		radius = Math.max(4, Math.min(64, radius));
		labelOpacity = Math.max(0.2f, Math.min(1f, labelOpacity));
		if (labelScale <= 0f) {
			labelScale = 1.5f;
		}
		labelScale = Math.max(0.5f, Math.min(4f, labelScale));
		readyColor &= 0xFFFFFF;
		cooldownColor &= 0xFFFFFF;
		babyColor &= 0xFFFFFF;
		unknownColor &= 0xFFFFFF;
		lockedColor &= 0xFFFFFF;
		loveColor &= 0xFFFFFF;
		accentColor &= 0xFFFFFF;
	}

	public static void save() {
		INSTANCE.sanitize();
		try {
			Files.createDirectories(file().getParent());
			Files.writeString(file(), GSON.toJson(INSTANCE));
		} catch (Exception e) {
			BreedMod.LOGGER.warn("Could not save config: {}", e.toString());
		}
	}
}
