package dev.glchd.combatclock;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.nio.file.Files;
import java.nio.file.Path;
import net.fabricmc.loader.api.FabricLoader;

public final class ClockConfig {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static ClockConfig INSTANCE = new ClockConfig();

	public enum Style {
		RING,
		BAR,
		NUMBER
	}

	public enum Position {
		BELOW,
		ABOVE,
		LEFT,
		RIGHT,
		CUSTOM
	}

	public boolean enabled = true;
	public Style style = Style.RING;
	public Position position = Position.BELOW;
	public int offsetX = 0;
	public int offsetY = 0;
	public int size = 16;
	public float opacity = 0.95f;
	public boolean showPercent = true;
	public boolean showSeconds = true;
	public boolean showWeaponStats = true;
	public boolean showReadyText = true;
	public boolean critHint = true;
	public boolean shieldHint = true;
	public boolean readySound = false;
	public boolean hideVanilla = true;
	public int chargeColor = 0xFFD84A;
	public int readyColor = 0x60F070;
	public int trackColor = 0x2C2C3B;
	public int textColor = 0xE8E8F0;
	public int critColor = 0xFF8A3A;
	public int shieldColor = 0x4F8CFF;

	public static ClockConfig get() {
		return INSTANCE;
	}

	private static Path file() {
		return FabricLoader.getInstance().getConfigDir().resolve("combat-clock.json");
	}

	public static void load() {
		Path f = file();
		if (Files.exists(f)) {
			try {
				ClockConfig c = GSON.fromJson(Files.readString(f), ClockConfig.class);
				if (c != null) {
					INSTANCE = c;
				}
			} catch (Exception e) {
				ClockMod.LOGGER.warn("Could not read {}, using defaults: {}", f, e.toString());
			}
		}
		INSTANCE.sanitize();
		save();
	}

	public void sanitize() {
		if (style == null) {
			style = Style.RING;
		}
		if (position == null) {
			position = Position.BELOW;
		}
		size = Math.max(8, Math.min(40, size));
		opacity = Math.max(0.2f, Math.min(1f, opacity));
		offsetX = Math.max(-400, Math.min(400, offsetX));
		offsetY = Math.max(-300, Math.min(300, offsetY));
		chargeColor &= 0xFFFFFF;
		readyColor &= 0xFFFFFF;
		trackColor &= 0xFFFFFF;
		textColor &= 0xFFFFFF;
		critColor &= 0xFFFFFF;
		shieldColor &= 0xFFFFFF;
	}

	public static void save() {
		INSTANCE.sanitize();
		try {
			Files.createDirectories(file().getParent());
			Files.writeString(file(), GSON.toJson(INSTANCE));
		} catch (Exception e) {
			ClockMod.LOGGER.warn("Could not save config: {}", e.toString());
		}
	}
}
