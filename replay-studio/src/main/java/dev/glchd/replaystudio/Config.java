package dev.glchd.replaystudio;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import net.fabricmc.loader.api.FabricLoader;

/** config/replaystudio.json */
public final class Config {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static Config instance = new Config();

	public static final String[] QUALITY = {"Low 480p", "Medium 720p", "High 1080p", "Native"};
	public static final int[] QUALITY_H = {480, 720, 1080, 0};
	public static final float[] QUALITY_JPEG = {0.72f, 0.8f, 0.86f, 0.9f};

	public boolean enabled = true;

	// clipping
	public boolean clipBuffer = true;
	public int clipSeconds = 30;
	public int clipFps = 30;
	public int clipQuality = 1;
	public int maxBufferMb = 600;
	public boolean clipIncludeHud = true;
	public boolean clipVertical = false;

	// auto clips
	public boolean autoClips = true;
	public boolean autoKill = true;
	public boolean autoDeath = true;
	public boolean autoAdvancement = true;
	public boolean autoOre = true;
	public int autoCooldown = 15;
	public int autoDelay = 3;

	// replays
	public boolean autoRecord = false;
	public int recordRadius = 96;

	// HUD & menus
	public boolean showHud = true;
	public boolean pauseMenuButtons = true;
	public boolean titleMenuButton = true;

	// tools
	public String ffmpegPath = "";
	public double flySpeed = 8.0;

	public static Config get() {
		return instance;
	}

	private void normalize() {
		clipSeconds = Math.max(15, Math.min(120, clipSeconds));
		clipFps = clipFps == 20 || clipFps == 60 ? clipFps : 30;
		clipQuality = Math.max(0, Math.min(3, clipQuality));
		maxBufferMb = Math.max(100, Math.min(4000, maxBufferMb));
		autoCooldown = Math.max(0, Math.min(120, autoCooldown));
		autoDelay = Math.max(0, Math.min(10, autoDelay));
		recordRadius = Math.max(16, Math.min(256, recordRadius));
		flySpeed = Math.max(0.5, Math.min(100, flySpeed));
		if (ffmpegPath == null) ffmpegPath = "";
	}

	private static Path file() {
		return FabricLoader.getInstance().getConfigDir().resolve("replaystudio.json");
	}

	public static void load() {
		try {
			Path f = file();
			if (Files.exists(f)) {
				Config c = GSON.fromJson(Files.readString(f), Config.class);
				if (c != null) {
					instance = c;
				}
			}
		} catch (Exception e) {
			ReplayStudio.LOG.warn("Could not read replaystudio.json, using defaults", e);
		}
		instance.normalize();
		save();
	}

	public static void save() {
		instance.normalize();
		try {
			Path f = file();
			Path tmp = f.resolveSibling("replaystudio.json.tmp");
			Files.writeString(tmp, GSON.toJson(instance));
			Files.move(tmp, f, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
		} catch (Exception ignored) {
		}
	}
}
