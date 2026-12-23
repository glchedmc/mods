package dev.glchd.holiday.core;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/** Holiday Snow and Lights settings, saved to config/holiday_snow_and_lights.json. Pure Java (Gson) so the self-test can round-trip it. */
public final class HolidayConfig {
	public static final String[] CORNERS = {"Top-Left", "Top-Right", "Bottom-Left", "Bottom-Right"};
	public static final String[] PRESETS = {"Classic Christmas", "Winter Frost", "Warm Gold", "Custom"};

	public boolean enabled = true;

	// Snowfall
	public boolean snow = true;
	public double snowDensity = 1.0;
	public boolean snowOnlyOutdoors = false;
	public boolean snowOnlyOverworld = true;
	public boolean snowSkipWhenSnowing = true;

	// Lights
	public boolean lights = true;
	public int lightsRadius = 24;
	public double lightsDensity = 1.0;
	public double twinkleSpeed = 1.0;
	public int lightPreset = 0;
	public boolean lightsOnLeaves = true;
	public boolean lightsOnLanterns = true;
	public boolean lightsOnFences = true;
	public boolean lightsOnLogs = true;
	public int customColor1 = 0xFF2D3C;
	public int customColor2 = 0x2FBF5A;
	public int customColor3 = 0xFFD24A;
	public int customColor4 = 0x7FD4FF;

	// Santa hats
	public boolean hats = true;
	public boolean hatsOnPlayers = true;
	public boolean hatsOnMobs = false;
	public boolean hatOnSelf = true;
	public double hatSize = 1.0;

	// Countdown HUD
	public boolean hud = true;
	public int corner = 0;
	public int offsetX = 4;
	public int offsetY = 4;
	public double hudScale = 1.0;
	public int hudAccent = 0xE23B3B;

	// Chime
	public double chimeVolume = 1.0;

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	private static double clamp(double v, double lo, double hi, double def) {
		if (Double.isNaN(v) || Double.isInfinite(v)) {
			return def;
		}
		return Math.max(lo, Math.min(hi, v));
	}

	public void sanitize() {
		snowDensity = clamp(snowDensity, 0.1, 3.0, 1.0);
		lightsRadius = Math.max(8, Math.min(48, lightsRadius));
		lightsDensity = clamp(lightsDensity, 0.25, 2.0, 1.0);
		twinkleSpeed = clamp(twinkleSpeed, 0.25, 3.0, 1.0);
		lightPreset = Math.floorMod(lightPreset, PRESETS.length);
		hatSize = clamp(hatSize, 0.5, 2.0, 1.0);
		corner = Math.floorMod(corner, CORNERS.length);
		offsetX = Math.max(0, Math.min(400, offsetX));
		offsetY = Math.max(0, Math.min(400, offsetY));
		hudScale = clamp(hudScale, 0.5, 2.0, 1.0);
		chimeVolume = clamp(chimeVolume, 0.0, 1.0, 1.0);
		hudAccent &= 0xFFFFFF;
		customColor1 &= 0xFFFFFF;
		customColor2 &= 0xFFFFFF;
		customColor3 &= 0xFFFFFF;
		customColor4 &= 0xFFFFFF;
	}

	public static HolidayConfig load(Path file) {
		try {
			if (Files.isRegularFile(file)) {
				HolidayConfig c = GSON.fromJson(Files.readString(file, StandardCharsets.UTF_8), HolidayConfig.class);
				if (c != null) {
					c.sanitize();
					return c;
				}
			}
		} catch (Exception ignored) {
			// fall through to defaults
		}
		return new HolidayConfig();
	}

	public void save(Path file) throws java.io.IOException {
		sanitize();
		if (file.getParent() != null) {
			Files.createDirectories(file.getParent());
		}
		Files.writeString(file, GSON.toJson(this), StandardCharsets.UTF_8);
	}
}
