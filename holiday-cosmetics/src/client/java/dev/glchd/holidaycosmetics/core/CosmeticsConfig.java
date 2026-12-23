package dev.glchd.holidaycosmetics.core;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/** Holiday Cosmetics settings, saved to config/holiday_cosmetics.json. Pure Java (Gson) so the self-test can round-trip it. */
public final class CosmeticsConfig {
	public boolean enabled = true;

	// Cosmetics
	public boolean christmasSweater = true;
	public boolean santaHat = true;
	public boolean antlers = false;
	public boolean rudolphNose = true;
	public boolean frostHalo = false;
	public boolean candyWings = false;
	public boolean scarf = false;
	public boolean snowTrail = false;

	// Who sees them (only on your own screen)
	public boolean showOnSelf = true;
	public boolean showOnOthers = false;

	// Fit
	public double scale = 1.0;
	public double heightOffset = 0.0;
	public double trailDensity = 1.0;
	public double animationSpeed = 1.0;

	// Colors (0xRRGGBB)
	public int sweaterPrimary = 0xC81E2B;
	public int sweaterAccent = 0x1E8A3E;
	public int sweaterTrim = 0xF5F2E8;
	public int hatPrimary = 0xD92632;
	public int hatTrim = 0xF6F6FA;
	public int antlerColor = 0x8B5A2B;
	public int noseColor = 0xFF2A2A;
	public int haloPrimary = 0x8FD8FF;
	public int haloAccent = 0xFFD76A;
	public int wingPrimary = 0xE0263A;
	public int wingAccent = 0xFFFFFF;
	public int scarfPrimary = 0xD92632;
	public int scarfAccent = 0x2FBF5A;
	public int trailColor = 0xDFF4FF;

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	public int mask() {
		int m = 0;
		if (santaHat) m |= CosmeticMath.SANTA_HAT;
		if (antlers) m |= CosmeticMath.ANTLERS;
		if (frostHalo) m |= CosmeticMath.FROST_HALO;
		if (candyWings) m |= CosmeticMath.CANDY_WINGS;
		if (scarf) m |= CosmeticMath.SCARF;
		if (snowTrail) m |= CosmeticMath.SNOW_TRAIL;
		if (christmasSweater) m |= CosmeticMath.CHRISTMAS_SWEATER;
		return m;
	}

	public void setMask(int m) {
		santaHat = (m & CosmeticMath.SANTA_HAT) != 0;
		antlers = (m & CosmeticMath.ANTLERS) != 0;
		frostHalo = (m & CosmeticMath.FROST_HALO) != 0;
		candyWings = (m & CosmeticMath.CANDY_WINGS) != 0;
		scarf = (m & CosmeticMath.SCARF) != 0;
		snowTrail = (m & CosmeticMath.SNOW_TRAIL) != 0;
		christmasSweater = (m & CosmeticMath.CHRISTMAS_SWEATER) != 0;
	}

	/** Applies a preset by name. Returns false if the name is unknown. */
	public boolean applyPreset(String preset) {
		int m = CosmeticMath.presetMask(preset);
		if (m < 0) {
			return false;
		}
		setMask(m);
		if (m != 0) {
			enabled = true;
		}
		if ("reindeer".equalsIgnoreCase(preset == null ? "" : preset.trim())) {
			rudolphNose = true;
		}
		return true;
	}

	/** Number of cosmetics currently shown (0 when the master switch is off). */
	public int activeCount() {
		return enabled ? CosmeticMath.count(mask()) : 0;
	}

	/** Index of the preset matching the current selection, or -1. */
	public int matchingPreset() {
		int m = mask();
		for (int i = 0; i < CosmeticMath.PRESETS.length; i++) {
			if (CosmeticMath.presetMask(CosmeticMath.PRESETS[i]) == m) {
				return i;
			}
		}
		return -1;
	}

	public void sanitize() {
		scale = CosmeticMath.clamp(scale, 0.5, 2.0, 1.0);
		heightOffset = CosmeticMath.clamp(heightOffset, -0.5, 0.5, 0.0);
		trailDensity = CosmeticMath.clamp(trailDensity, 0.25, 3.0, 1.0);
		animationSpeed = CosmeticMath.clamp(animationSpeed, 0.25, 3.0, 1.0);
		for (java.lang.reflect.Field f : CosmeticsConfig.class.getFields()) {
			if (f.getType() == int.class) {
				try {
					f.setInt(this, f.getInt(this) & 0xFFFFFF);
				} catch (IllegalAccessException ignored) {
				}
			}
		}
	}

	public static CosmeticsConfig load(Path file) {
		try {
			if (Files.isRegularFile(file)) {
				CosmeticsConfig c = GSON.fromJson(Files.readString(file, StandardCharsets.UTF_8), CosmeticsConfig.class);
				if (c != null) {
					c.sanitize();
					return c;
				}
			}
		} catch (Exception ignored) {
			// fall through to defaults
		}
		return new CosmeticsConfig();
	}

	public void save(Path file) throws java.io.IOException {
		sanitize();
		if (file.getParent() != null) {
			Files.createDirectories(file.getParent());
		}
		Files.writeString(file, GSON.toJson(this), StandardCharsets.UTF_8);
	}
}
