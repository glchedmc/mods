package dev.glchd.autoominous;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.nio.file.Files;
import java.nio.file.Path;
import net.fabricmc.loader.api.FabricLoader;

public final class AutoOminousConfig {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static AutoOminousConfig INSTANCE = new AutoOminousConfig();

	public static final int MAX_DELAY_SECONDS = 300;

	/** Master switch (Mod Hub, the toggle key and the menu all flip this). */
	public boolean enabled = true;

	// ---- when to drink
	/** false: only a Victory counts as the raid ending. true: a defeat, or the bar just vanishing, counts too. */
	public boolean anyEnd = false;
	/** Seconds to wait after the raid ends before drinking, 0 to 300. */
	public int delaySeconds = 10;
	/** Drink right when you turn the mod on, if you have no omen and no raid is running. */
	public boolean drinkOnEnable = false;

	// ---- bottle handling
	/** Hotbar slot (1 to 9) a bottle from the inventory is swapped into. */
	public int hotbarSlot = 9;
	/** Put the swapped item and your selected slot back after drinking. */
	public boolean restoreItems = true;

	// ---- messages and sounds
	/** 0 = off, 1 = action bar, 2 = chat. */
	public int messageMode = 2;
	/** Sound every time a raid finishes (separate from the out-of-bottles warning). */
	public boolean finishSoundOn = true;
	public int finishSound = 0;
	public int finishVolume = 100;
	/** Warning sound when out of bottles (or when it gives up). */
	public boolean warnSoundOn = true;
	public int warnSound = 0;
	public int warnVolume = 100;

	// ---- hud
	/** 0 = off, 1 = on. */
	public int hudMode = 1;
	public int hudColor = 0xB48CFF;
	public float hudSize = 1.0f;
	public int hudX = 6;
	public int hudY = 110;

	public static AutoOminousConfig get() {
		return INSTANCE;
	}

	/** Replace the live settings (used by tests and resets). */
	public static void use(AutoOminousConfig c) {
		INSTANCE = c;
	}

	private static Path file() {
		return FabricLoader.getInstance().getConfigDir().resolve("auto-ominous-bottle.json");
	}

	public static void load() {
		Path f = file();
		if (Files.exists(f)) {
			try {
				AutoOminousConfig c = GSON.fromJson(Files.readString(f), AutoOminousConfig.class);
				if (c != null) {
					INSTANCE = c;
				}
			} catch (Exception e) {
				AutoOminousMod.LOGGER.warn("Could not read {}, using defaults: {}", f, e.toString());
			}
		}
		INSTANCE.sanitize();
		save();
	}

	public void sanitize() {
		delaySeconds = Math.max(0, Math.min(MAX_DELAY_SECONDS, delaySeconds));
		hotbarSlot = Math.max(1, Math.min(9, hotbarSlot));
		messageMode = Math.max(0, Math.min(2, messageMode));
		finishSound = Math.max(0, Math.min(Sounds.FINISH.length - 1, finishSound));
		warnSound = Math.max(0, Math.min(Sounds.WARN.length - 1, warnSound));
		finishVolume = Math.max(0, Math.min(100, finishVolume));
		warnVolume = Math.max(0, Math.min(100, warnVolume));
		hudMode = Math.max(0, Math.min(1, hudMode));
		hudSize = Math.max(0.5f, Math.min(3.0f, hudSize));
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
			AutoOminousMod.LOGGER.warn("Could not save config: {}", e.toString());
		}
	}

	/** "0s", "45s", "2m 30s", "5m". */
	public static String formatSeconds(int seconds) {
		if (seconds < 60) {
			return seconds + "s";
		}
		int m = seconds / 60;
		int s = seconds % 60;
		return s == 0 ? m + "m" : m + "m " + s + "s";
	}
}
