package dev.glchd.fullchunkrender;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.nio.file.Files;
import java.nio.file.Path;
import net.fabricmc.loader.api.FabricLoader;

public final class FcrConfig {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static FcrConfig INSTANCE = new FcrConfig();

	/** Master switch (Mod Hub). */
	public boolean enabled = true;

	/** Build sections the occlusion culler hides (caves, deepslate), so they are ready before you see them. */
	public boolean buildHidden = true;
	/** 0 = only sections below Y 0 (deepslate), 1 = every hidden section. */
	public int hiddenScope = 1;
	/** Max extra (hidden) section builds started per frame. */
	public int buildsPerFrame = 48;
	/** Re-queue sections that should be built but somehow are not. */
	public boolean repairMissing = true;
	/** Rebuild sections you change (dig, place) right away instead of next frames. */
	public boolean instantNearby = true;
	/** Sodium: drop the vertical render-distance limit, so the deepest sections are never skipped. */
	public boolean fullHeight = true;

	/** Singleplayer/LAN host only: keep every chunk in render distance (+ ring) loaded and generated on the integrated server. */
	public boolean preload = true;
	public int preloadMargin = 2;
	/** Singleplayer/LAN host only: let the integrated server send chunks at the max rate. */
	public boolean fastSend = true;

	// status overlay
	public boolean status = true;
	public int statusX = 4;
	public int statusY = 60;
	public int statusScale = 100;

	// what we changed, so it can be put back
	public String prevPrioritize = "";
	public String prevSodiumDefer = "";

	public static FcrConfig get() {
		return INSTANCE;
	}

	private static Path file() {
		return FabricLoader.getInstance().getConfigDir().resolve("full-chunk-render.json");
	}

	public static void load() {
		Path f = file();
		if (Files.exists(f)) {
			try {
				FcrConfig c = GSON.fromJson(Files.readString(f), FcrConfig.class);
				if (c != null) {
					INSTANCE = c;
				}
			} catch (Exception e) {
				FullChunkRender.LOGGER.warn("Could not read {}, using defaults: {}", f, e.toString());
			}
		}
		save();
	}

	public void sanitize() {
		hiddenScope = clamp(hiddenScope, 0, 1);
		buildsPerFrame = clamp(buildsPerFrame, 4, 256);
		preloadMargin = clamp(preloadMargin, 0, 8);
		statusX = clamp(statusX, 0, 4000);
		statusY = clamp(statusY, 0, 3000);
		statusScale = clamp(statusScale, 50, 300);
		if (prevPrioritize == null) {
			prevPrioritize = "";
		}
		if (prevSodiumDefer == null) {
			prevSodiumDefer = "";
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
			FullChunkRender.LOGGER.warn("Could not save config: {}", e.toString());
		}
	}
}
