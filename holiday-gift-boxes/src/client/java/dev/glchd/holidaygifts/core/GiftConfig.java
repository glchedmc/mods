package dev.glchd.holidaygifts.core;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/** Holiday Gift Boxes settings, saved to config/holiday_gift_boxes.json. Pure Java (Gson) so the self-test can round-trip it. */
public final class GiftConfig {
	public static final String[] PRESETS = {"Classic Red/Gold", "Pine Green/Silver", "Icy Blue/White", "Rainbow"};
	public static final String[] PRESET_KEYS = {"classic", "pine", "icy", "rainbow"};

	public boolean enabled = true;

	// Which containers get wrapped
	public boolean chests = true;
	public boolean trappedChests = true;
	public boolean enderChests = true;
	public boolean barrels = true;
	public boolean shulkerBoxes = true;

	// Look
	public int preset = 0;
	public double ribbonWidth = 0.14;
	public double opacity = 1.0;
	public double glow = 0.5;
	public boolean bow = true;
	public int radius = 32;

	// Sparkles
	public boolean sparkles = true;
	public int sparkleAmount = 18;

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	private static double clamp(double v, double lo, double hi, double def) {
		if (Double.isNaN(v) || Double.isInfinite(v)) {
			return def;
		}
		return Math.max(lo, Math.min(hi, v));
	}

	public void sanitize() {
		preset = Math.floorMod(preset, PRESETS.length);
		ribbonWidth = clamp(ribbonWidth, 0.05, 0.30, 0.14);
		opacity = clamp(opacity, 0.15, 1.0, 1.0);
		glow = clamp(glow, 0.0, 1.0, 0.5);
		radius = Math.max(8, Math.min(64, radius));
		sparkleAmount = Math.max(4, Math.min(60, sparkleAmount));
	}

	/** Finds a preset by name or key (case-insensitive, spaces/dashes/underscores ignored). Returns -1 if unknown. */
	public static int findPreset(String name) {
		if (name == null) {
			return -1;
		}
		String n = norm(name);
		for (int i = 0; i < PRESETS.length; i++) {
			if (norm(PRESETS[i]).equals(n) || PRESET_KEYS[i].equals(n)) {
				return i;
			}
		}
		// loose matches
		if (n.startsWith("red") || n.startsWith("gold") || n.startsWith("classic")) {
			return 0;
		}
		if (n.startsWith("green") || n.startsWith("pine") || n.startsWith("silver")) {
			return 1;
		}
		if (n.startsWith("blue") || n.startsWith("icy") || n.startsWith("ice") || n.startsWith("white")) {
			return 2;
		}
		if (n.startsWith("rainbow")) {
			return 3;
		}
		return -1;
	}

	private static String norm(String s) {
		return s.toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z0-9]", "");
	}

	public static GiftConfig load(Path file) {
		try {
			if (Files.isRegularFile(file)) {
				GiftConfig c = GSON.fromJson(Files.readString(file, StandardCharsets.UTF_8), GiftConfig.class);
				if (c != null) {
					c.sanitize();
					return c;
				}
			}
		} catch (Exception ignored) {
			// fall through to defaults
		}
		return new GiftConfig();
	}

	public void save(Path file) throws java.io.IOException {
		sanitize();
		if (file.getParent() != null) {
			Files.createDirectories(file.getParent());
		}
		Files.writeString(file, GSON.toJson(this), StandardCharsets.UTF_8);
	}
}
