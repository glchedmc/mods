package dev.glchd.holidaymusic.core;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/** Holiday Music Player settings, saved to config/holiday_music_player.json. Pure Java (Gson) so the self-test can round-trip it. */
public final class MusicConfig {
	public static final String[] CORNERS = {"Top-Left", "Top-Right", "Bottom-Left", "Bottom-Right"};
	public static final String[] STYLES = {"Bell & Chime", "Music Box Harp", "Full Cozy Ensemble"};
	public static final String[] MODES = {"Loop Playlist", "Loop Single", "Shuffle"};

	public boolean enabled = true;

	// Playback
	public int volume = 70; // 0-100
	public double tempo = 1.0; // 0.75-1.5
	public int style = 0;
	public int mode = 0;
	public int lastSong = 0; // 0-4
	public boolean suppressVanillaMusic = true;
	public boolean autoPlayOnJoin = false;
	public boolean bass = true;

	// Now Playing HUD
	public boolean hud = true;
	public int corner = 1;
	public int offsetX = 4;
	public int offsetY = 4;
	public double hudScale = 1.0;
	public int hudAccent = 0xE23B3B;

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	private static double clamp(double v, double lo, double hi, double def) {
		if (Double.isNaN(v) || Double.isInfinite(v)) {
			return def;
		}
		return Math.max(lo, Math.min(hi, v));
	}

	public void sanitize() {
		volume = Math.max(0, Math.min(100, volume));
		tempo = clamp(tempo, 0.75, 1.5, 1.0);
		style = Math.floorMod(style, STYLES.length);
		mode = Math.floorMod(mode, MODES.length);
		lastSong = Math.floorMod(lastSong, HolidaySongs.count());
		corner = Math.floorMod(corner, CORNERS.length);
		offsetX = Math.max(0, Math.min(400, offsetX));
		offsetY = Math.max(0, Math.min(400, offsetY));
		hudScale = clamp(hudScale, 0.5, 2.0, 1.0);
		hudAccent &= 0xFFFFFF;
	}

	public static MusicConfig load(Path file) {
		try {
			if (Files.isRegularFile(file)) {
				MusicConfig c = GSON.fromJson(Files.readString(file, StandardCharsets.UTF_8), MusicConfig.class);
				if (c != null) {
					c.sanitize();
					return c;
				}
			}
		} catch (Exception ignored) {
			// fall through to defaults
		}
		return new MusicConfig();
	}

	public void save(Path file) throws java.io.IOException {
		sanitize();
		if (file.getParent() != null) {
			Files.createDirectories(file.getParent());
		}
		Files.writeString(file, GSON.toJson(this), StandardCharsets.UTF_8);
	}
}
