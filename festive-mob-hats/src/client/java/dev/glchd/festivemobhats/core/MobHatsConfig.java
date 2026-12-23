package dev.glchd.festivemobhats.core;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/** Festive Mob Hats settings, saved to config/festivemobhats.json. Pure Java (Gson) so the self-test can round-trip it. */
public final class MobHatsConfig {
	public static final double MIN_RANGE = 8.0;
	public static final double MAX_RANGE = 64.0;
	public static final double MIN_SCALE = 0.5;
	public static final double MAX_SCALE = 2.0;

	public enum HatStyle {
		MIXED("Mixed"), SANTA("Santa Hat"), ELF("Elf Hat"), ANTLERS("Reindeer Antlers");

		public final String label;

		HatStyle(String label) {
			this.label = label;
		}

		public static HatStyle parse(String s) {
			if (s == null) {
				return MIXED;
			}
			String k = s.trim().toLowerCase(java.util.Locale.ROOT).replace('-', '_').replace(' ', '_');
			return switch (k) {
				case "santa", "santa_hat" -> SANTA;
				case "elf", "elf_hat" -> ELF;
				case "antlers", "reindeer", "reindeer_antlers" -> ANTLERS;
				default -> MIXED;
			};
		}
	}

	public enum Category {
		VILLAGERS, GOLEMS, PASSIVE, HOSTILE, PLAYERS, NONE
	}

	public boolean enabled = true;
	public HatStyle hatStyle = HatStyle.MIXED;

	public boolean villagers = true;
	public boolean golems = true;
	public boolean passiveMobs = true;
	public boolean hostileMobs = true;
	/** Off by default so players don't wear two hats together with Holiday Cosmetics. */
	public boolean otherPlayers = false;
	public boolean redNose = true;

	public double renderDistance = 48.0;
	public double hatScale = 1.0;

	// Colors (0xRRGGBB)
	public int santaColor = 0xD92632;
	public int elfColor = 0x2E9E4F;
	public int trimColor = 0xF6F6FA;
	public int elfTrimColor = 0xE8B93A;
	public int antlerColor = 0x8B5A2B;
	public int noseColor = 0xFF2A2A;

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	public boolean categoryEnabled(Category c) {
		return switch (c) {
			case VILLAGERS -> villagers;
			case GOLEMS -> golems;
			case PASSIVE -> passiveMobs;
			case HOSTILE -> hostileMobs;
			case PLAYERS -> otherPlayers;
			case NONE -> false;
		};
	}

	public void sanitize() {
		if (hatStyle == null) {
			hatStyle = HatStyle.MIXED;
		}
		renderDistance = MobHatsLogic.clamp(renderDistance, MIN_RANGE, MAX_RANGE, 48.0);
		hatScale = MobHatsLogic.clamp(hatScale, MIN_SCALE, MAX_SCALE, 1.0);
		for (java.lang.reflect.Field f : MobHatsConfig.class.getFields()) {
			if (f.getType() == int.class) {
				try {
					f.setInt(this, f.getInt(this) & 0xFFFFFF);
				} catch (IllegalAccessException ignored) {
				}
			}
		}
	}

	public static MobHatsConfig load(Path file) {
		try {
			if (Files.isRegularFile(file)) {
				MobHatsConfig c = GSON.fromJson(Files.readString(file, StandardCharsets.UTF_8), MobHatsConfig.class);
				if (c != null) {
					c.sanitize();
					return c;
				}
			}
		} catch (Exception ignored) {
			// fall through to defaults
		}
		return new MobHatsConfig();
	}

	public void save(Path file) throws java.io.IOException {
		sanitize();
		if (file.getParent() != null) {
			Files.createDirectories(file.getParent());
		}
		Files.writeString(file, GSON.toJson(this), StandardCharsets.UTF_8);
	}
}
