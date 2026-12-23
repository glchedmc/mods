package dev.glchd.winteraurora.core;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/** Winter Sky and Aurora settings, saved to config/winter_sky_and_aurora.json. Pure Java (Gson) so the self-test can round-trip it. */
public final class AuroraConfig {
	public static final String[] PALETTES = {"Emerald Frost", "Holiday Red & Green", "Arctic Violet", "Custom"};
	public static final String[] PALETTE_IDS = {"emerald", "holiday", "arctic", "custom"};

	public boolean enabled = true;
	public boolean aurora = true;
	/** Show the aurora during the day too (otherwise night only, fading in at dusk and out at dawn). */
	public boolean alwaysOn = false;
	public int palette = 0;
	public int customPrimary = 0x2BFF9A;
	public int customSecondary = 0x35D6FF;
	public int customAccent = 0xB26BFF;
	/** Ribbon brightness multiplier. */
	public double intensity = 1.0;
	/** Animation speed multiplier. */
	public double speed = 1.0;
	/** Number of ribbons across the sky. */
	public int ribbons = 4;
	/** Fade the aurora while it rains or snows. */
	public boolean hideInRain = true;
	/** Only show in dimensions with an Overworld sky (the Overworld). */
	public boolean overworldOnly = true;

	public boolean breath = true;
	public double breathAmount = 1.0;
	/** Only puff breath in cold (snowy) biomes. */
	public boolean breathColdOnly = false;

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	private static double clamp(double v, double lo, double hi, double def) {
		if (Double.isNaN(v) || Double.isInfinite(v)) {
			return def;
		}
		return Math.max(lo, Math.min(hi, v));
	}

	public void sanitize() {
		palette = Math.floorMod(palette, PALETTES.length);
		customPrimary &= 0xFFFFFF;
		customSecondary &= 0xFFFFFF;
		customAccent &= 0xFFFFFF;
		intensity = clamp(intensity, 0.1, 2.0, 1.0);
		speed = clamp(speed, 0.1, 3.0, 1.0);
		ribbons = Math.max(1, Math.min(6, ribbons));
		breathAmount = clamp(breathAmount, 0.25, 3.0, 1.0);
	}

	/** Palette index for a command name ("emerald", "Holiday Red & Green", "red", "violet", ...), or -1. */
	public static int paletteIndex(String name) {
		if (name == null) {
			return -1;
		}
		String n = name.trim().toLowerCase(java.util.Locale.ROOT).replace("_", " ").replace("-", " ");
		for (int i = 0; i < PALETTES.length; i++) {
			if (n.equals(PALETTE_IDS[i]) || n.equals(PALETTES[i].toLowerCase(java.util.Locale.ROOT))) {
				return i;
			}
		}
		return switch (n) {
			case "emerald frost", "frost", "green" -> 0;
			case "holiday red & green", "holiday red and green", "red", "christmas" -> 1;
			case "arctic violet", "violet", "purple" -> 2;
			default -> -1;
		};
	}

	public static AuroraConfig load(Path file) {
		try {
			if (Files.isRegularFile(file)) {
				AuroraConfig c = GSON.fromJson(Files.readString(file, StandardCharsets.UTF_8), AuroraConfig.class);
				if (c != null) {
					c.sanitize();
					return c;
				}
			}
		} catch (Exception ignored) {
			// fall through to defaults
		}
		return new AuroraConfig();
	}

	public void save(Path file) throws java.io.IOException {
		sanitize();
		if (file.getParent() != null) {
			Files.createDirectories(file.getParent());
		}
		Files.writeString(file, GSON.toJson(this), StandardCharsets.UTF_8);
	}
}
