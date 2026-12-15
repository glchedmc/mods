package dev.glchd.fpsboost;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import net.fabricmc.loader.api.FabricLoader;

public final class FpsConfig {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static FpsConfig INSTANCE = new FpsConfig();

	/** Master switch (Mod Hub). Off = no overlay, no culling, no auto distance, no unfocused cap. */
	public boolean enabled = true;

	// overlay
	public boolean overlay = true;
	public int overlayX = 4;
	public int overlayY = 4;
	public int overlayScale = 100; // percent
	public int overlayColor = 0x7DDC9A;
	public float overlayOpacity = 0.85f;
	public boolean overlayPanel = true;
	public boolean overlayFrameTime = true;
	public boolean overlayLows = true;
	public boolean overlayDistance = false;

	// smart options
	public boolean autoDistance = false;
	public int autoTarget = 90;
	public int autoMin = 6;
	public int autoMax = 12;

	public boolean unfocusedCap = true;
	public int unfocusedFps = 15;

	public boolean cullParticles = false;
	public int particleDistance = 32;
	public boolean cullEntities = false;
	public int entityDistance = 64;
	public boolean keepPlayers = true;
	public boolean cullBlockEntities = false;
	public int blockEntityDistance = 32;
	public boolean hideWeather = false;
	public boolean occlusion = false;

	// Max Power
	public boolean maxPower = false;
	public boolean mpThreadPriority = true;
	public boolean mpCaffeinate = true;
	public boolean mpChunkThreads = true;
	public int mpPrevSodiumThreads = -1;

	// last preset + what the options were before the first preset (for Undo)
	public String lastPreset = "";
	public Map<String, String> undo = new LinkedHashMap<>();

	public static FpsConfig get() {
		return INSTANCE;
	}

	private static Path file() {
		return FabricLoader.getInstance().getConfigDir().resolve("fps-boost.json");
	}

	public static void load() {
		Path f = file();
		if (Files.exists(f)) {
			try {
				FpsConfig c = GSON.fromJson(Files.readString(f), FpsConfig.class);
				if (c != null) {
					INSTANCE = c;
				}
			} catch (Exception e) {
				FpsBoost.LOGGER.warn("Could not read {}, using defaults: {}", f, e.toString());
			}
		}
		save();
	}

	public void sanitize() {
		overlayX = clamp(overlayX, 0, 4000);
		overlayY = clamp(overlayY, 0, 3000);
		overlayScale = clamp(overlayScale, 50, 300);
		overlayColor &= 0xFFFFFF;
		overlayOpacity = Math.max(0f, Math.min(1f, overlayOpacity));
		autoTarget = clamp(autoTarget, 20, 1000);
		autoMin = clamp(autoMin, 2, 32);
		autoMax = clamp(autoMax, autoMin, 32);
		unfocusedFps = clamp(unfocusedFps, 1, 120);
		particleDistance = clamp(particleDistance, 4, 256);
		entityDistance = clamp(entityDistance, 8, 512);
		blockEntityDistance = clamp(blockEntityDistance, 4, 256);
		if (undo == null) {
			undo = new LinkedHashMap<>();
		}
		if (lastPreset == null) {
			lastPreset = "";
		}
	}

	private static int clamp(int v, int lo, int hi) {
		return Math.max(lo, Math.min(hi, v));
	}

	public static void save() {
		INSTANCE.sanitize();
		try {
			Files.createDirectories(file().getParent());
			Files.writeString(file(), GSON.toJson(INSTANCE));
		} catch (Exception e) {
			FpsBoost.LOGGER.warn("Could not save config: {}", e.toString());
		}
	}
}
