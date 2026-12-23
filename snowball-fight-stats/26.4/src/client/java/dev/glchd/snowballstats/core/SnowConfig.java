package dev.glchd.snowballstats.core;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/** Settings + saved stats, stored together in config/snowball_fight_stats.json. Pure Java (Gson). */
public final class SnowConfig {
	public static final String[] CORNERS = {"Top-Left", "Top-Right", "Bottom-Left", "Bottom-Right"};
	public static final String[] ACCENT_NAMES = {"Ice Blue", "Frost White", "Mint", "Candy Red", "Gold", "Violet"};
	public static final int[] ACCENTS = {0x7FD4FF, 0xF2F7FF, 0x7DDC9A, 0xFF5C6C, 0xFFD24A, 0xC89BFF};

	public boolean enabled = true;
	public boolean hudEnabled = true;
	public int corner = 1;
	public int accent = 0;
	public boolean hitParticles = true;
	public boolean hitSound = true;
	public boolean countMobHits = true;
	public boolean hideWhenIdle = false;

	// saved stats
	public long thrown;
	public long hits;
	public long misses;
	public int streak;
	public int bestStreak;

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	public void sanitize() {
		corner = Math.floorMod(corner, CORNERS.length);
		accent = Math.floorMod(accent, ACCENTS.length);
		thrown = Math.max(0, thrown);
		hits = Math.max(0, hits);
		misses = Math.max(0, misses);
		streak = Math.max(0, streak);
		bestStreak = Math.max(bestStreak, streak);
	}

	public int accentRgb() {
		return ACCENTS[Math.floorMod(accent, ACCENTS.length)];
	}

	public void storeStats(SnowballStats s) {
		thrown = s.thrown;
		hits = s.hits;
		misses = s.misses;
		streak = s.streak;
		bestStreak = s.bestStreak;
	}

	public void applyStats(SnowballStats s) {
		s.thrown = thrown;
		s.hits = hits;
		s.misses = misses;
		s.streak = streak;
		s.bestStreak = bestStreak;
		s.sanitize();
	}

	public static SnowConfig load(Path file) {
		SnowConfig c = null;
		try {
			if (Files.exists(file)) {
				c = GSON.fromJson(Files.readString(file, StandardCharsets.UTF_8), SnowConfig.class);
			}
		} catch (Exception e) {
			c = null;
		}
		if (c == null) {
			c = new SnowConfig();
		}
		c.sanitize();
		return c;
	}

	public void save(Path file) throws Exception {
		sanitize();
		if (file.getParent() != null) {
			Files.createDirectories(file.getParent());
		}
		Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
		Files.writeString(tmp, GSON.toJson(this), StandardCharsets.UTF_8);
		Files.move(tmp, file, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
	}
}
