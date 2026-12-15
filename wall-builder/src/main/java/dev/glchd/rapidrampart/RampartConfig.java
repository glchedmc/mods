package dev.glchd.rapidrampart;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.loader.api.FabricLoader;

public final class RampartConfig {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static RampartConfig INSTANCE = new RampartConfig();

	public int configVersion = 1;

	// Presets
	public List<Preset> presets = new ArrayList<>();
	public int activePreset = 0;

	// Axis: 0 auto, 1 X, 2 Y, 3 Z, 4 free/diagonal
	public int axisLock = 0;
	/** Diagonal walls/lines/bridges fill corners so every block touches the next by a face (mob-tight). */
	/** Master switch (Mod Hub F8). Off = no build mode, no preview, no placing. */
	public boolean enabled = true;
	public boolean connectDiagonals = true;

	// Placing
	public int placementsPerTick = 1;
	public int delayTicks = 1;
	/** 0 = off, 1 = silent (server only), 2 = visible (your camera turns too). */
	public int rotateMode = 1;
	/** Blocks kept under your max reach, so placements are never at the edge. */
	public double reachMargin = 0.5;
	public boolean continueWhileWalking = true;
	public boolean swingHand = true;
	public boolean refillFromInventory = true;
	public boolean refillAnyBlock = false;
	public boolean avoidClickingInteractables = true;
	/** Give up after this many seconds with nothing placed. */
	public int stallTimeout = 30;

	// Filters / limits
	public boolean replacePlants = true;
	public boolean replaceFluids = true;
	public int maxBlocks = 256;
	public int pointRange = 48;

	// Preview / feedback
	public boolean showPreview = true;
	public int previewColor = 0x55CCFF;
	public int previewOpacity = 25;
	public float outlineWidth = 2.0f;
	public boolean previewThroughWalls = false;
	public boolean showCursorBlock = true;
	public boolean actionBar = true;
	public boolean sounds = true;

	public static RampartConfig get() {
		return INSTANCE;
	}

	public Preset active() {
		if (presets.isEmpty()) {
			presets.addAll(defaults());
		}
		activePreset = Math.floorMod(activePreset, presets.size());
		return presets.get(activePreset);
	}

	public static List<Preset> defaults() {
		List<Preset> l = new ArrayList<>();
		l.add(new Preset("Quick Wall", Preset.WALL, 3, 1, false, false, false));
		l.add(new Preset("Wall to Point B", Preset.WALL, 0, 1, false, false, false));
		l.add(new Preset("Thick Wall", Preset.WALL, 4, 2, false, false, false));
		l.add(new Preset("Bridge", Preset.BRIDGE, 1, 1, false, false, false));
		l.add(new Preset("Wide Bridge", Preset.BRIDGE, 1, 3, false, false, false));
		l.add(new Preset("Line", Preset.LINE, 1, 1, false, false, false));
		l.add(new Preset("Floor", Preset.FLOOR, 1, 1, false, false, false));
		l.add(new Preset("Floor Outline", Preset.FLOOR, 1, 1, true, false, false));
		l.add(new Preset("Pillar to Point B", Preset.PILLAR, 0, 1, false, false, false));
		l.add(new Preset("Tower 5 High", Preset.PILLAR, 5, 1, false, false, false));
		l.add(new Preset("Room", Preset.BOX, 4, 1, true, false, true));
		l.add(new Preset("Stairs", Preset.STAIRS, 1, 1, false, false, false));
		l.add(new Preset("Box Around Me", Preset.PANIC, 1, 1, false, true, true));
		return l;
	}

	private static Path file() {
		return FabricLoader.getInstance().getConfigDir().resolve("rapid-rampart.json");
	}

	public static void load() {
		try {
			if (Files.exists(file())) {
				RampartConfig c = GSON.fromJson(Files.readString(file()), RampartConfig.class);
				if (c != null) {
					INSTANCE = c;
				}
			}
		} catch (Exception e) {
			RapidRampartMod.LOGGER.warn("Could not read config, using defaults: {}", e.toString());
			INSTANCE = new RampartConfig();
		}
		if (INSTANCE.presets == null) {
			INSTANCE.presets = new ArrayList<>();
		}
		INSTANCE.presets.removeIf(p -> p == null);
		save();
	}

	public void resetPresets() {
		presets.clear();
		presets.addAll(defaults());
		activePreset = 0;
	}

	public void sanitize() {
		if (presets == null) {
			presets = new ArrayList<>();
		}
		if (presets.isEmpty()) {
			presets.addAll(defaults());
		}
		for (Preset p : presets) {
			// 1.0.2: plainer names for two built-in presets (older configs still have the old names)
			if ("Panic Box".equals(p.name)) {
				p.name = "Box Around Me";
			} else if ("Tower 5".equals(p.name)) {
				p.name = "Tower 5 High";
			}
			p.sanitize();
		}
		activePreset = Math.floorMod(activePreset, presets.size());
		placementsPerTick = Math.max(1, Math.min(8, placementsPerTick));
		delayTicks = Math.max(0, Math.min(20, delayTicks));
		rotateMode = Math.max(0, Math.min(2, rotateMode));
		axisLock = Math.max(0, Math.min(4, axisLock));
		reachMargin = Math.max(0.0, Math.min(2.0, reachMargin));
		stallTimeout = Math.max(5, Math.min(300, stallTimeout));
		maxBlocks = Math.max(8, Math.min(4096, maxBlocks));
		pointRange = Math.max(6, Math.min(128, pointRange));
		previewColor &= 0xFFFFFF;
		previewOpacity = Math.max(0, Math.min(100, previewOpacity));
		outlineWidth = Math.max(1.0f, Math.min(6.0f, outlineWidth));
	}

	public static void save() {
		INSTANCE.sanitize();
		try {
			Files.createDirectories(file().getParent());
			Files.writeString(file(), GSON.toJson(INSTANCE));
		} catch (Exception e) {
			RapidRampartMod.LOGGER.warn("Could not save config: {}", e.toString());
		}
	}
}
