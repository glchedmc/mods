package dev.glchd.santasleigh.core;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/** Santa Sleigh Sky settings, saved to config/santasleigh.json. Pure Java (Gson) so the self-test can round-trip it. */
public final class SleighConfig {
	public boolean enabled = true;
	/** Automatic flybys only happen at night when true (Fly Now! and /santasleigh fly always work). */
	public boolean nightOnly = true;
	public boolean jingleSound = true;

	/** Minutes between automatic flybys. */
	public double frequencyMinutes = 5.0;
	/** Extra blocks added to the default sky height above the player. */
	public double heightOffset = 0.0;
	/** Speed multiplier (1x = about 14 blocks/second). */
	public double speed = 1.0;
	/** Model size multiplier. */
	public double scale = 1.0;
	/** Trail sparkle density multiplier (0 = no trail). */
	public double trailDensity = 1.0;

	// Colors (0xRRGGBB)
	public int sleighColor = 0xC8102E;
	public int trimColor = 0xF2C230;
	public int trailColor = 0xFFD86B;

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	public static double clamp(double v, double lo, double hi, double def) {
		if (Double.isNaN(v) || Double.isInfinite(v)) {
			return def;
		}
		return Math.max(lo, Math.min(hi, v));
	}

	public void sanitize() {
		frequencyMinutes = clamp(frequencyMinutes, 0.5, 60.0, 5.0);
		heightOffset = clamp(heightOffset, -20.0, 60.0, 0.0);
		speed = clamp(speed, 0.25, 3.0, 1.0);
		scale = clamp(scale, 0.5, 3.0, 1.0);
		trailDensity = clamp(trailDensity, 0.0, 3.0, 1.0);
		for (java.lang.reflect.Field f : SleighConfig.class.getFields()) {
			if (f.getType() == int.class) {
				try {
					f.setInt(this, f.getInt(this) & 0xFFFFFF);
				} catch (IllegalAccessException ignored) {
				}
			}
		}
	}

	public SleighConfig copy() {
		return GSON.fromJson(GSON.toJson(this), SleighConfig.class);
	}

	public static SleighConfig load(Path file) {
		try {
			if (Files.isRegularFile(file)) {
				SleighConfig c = GSON.fromJson(Files.readString(file, StandardCharsets.UTF_8), SleighConfig.class);
				if (c != null) {
					c.sanitize();
					return c;
				}
			}
		} catch (Exception ignored) {
			// fall through to defaults
		}
		return new SleighConfig();
	}

	public void save(Path file) throws java.io.IOException {
		sanitize();
		if (file.getParent() != null) {
			Files.createDirectories(file.getParent());
		}
		Files.writeString(file, GSON.toJson(this), StandardCharsets.UTF_8);
	}
}
