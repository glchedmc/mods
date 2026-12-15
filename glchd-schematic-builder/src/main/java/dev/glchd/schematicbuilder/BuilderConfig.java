package dev.glchd.schematicbuilder;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import net.fabricmc.loader.api.FabricLoader;

public final class BuilderConfig {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static BuilderConfig INSTANCE = new BuilderConfig();

	/** Master switch (Mod Hub and the menu). Off: no ghost, no HUD, the tool does nothing. */
	public boolean enabled = true;

	// ---- ghost
	public int opacity = 45;
	public boolean showMissing = true;
	/** true: missing blocks use the block's own map color, false: missingColor. */
	public boolean missingBlockColors = true;
	public int missingColor = 0x4FC3F7;
	public boolean showWrong = true;
	public int wrongColor = 0xFF4040;
	public boolean showWrongState = true;
	public int wrongStateColor = 0xFFA040;
	public boolean showCorrect = true;
	public int correctColor = 0x50E070;
	public boolean showExtra = false;
	public int extraColor = 0xE040FB;
	/** Ignore connection-only properties (fence sides, stair shape, leaf distance, waterlogged...) when checking. */
	public boolean lenientStates = true;
	public int renderDistance = 64;
	public int maxFaces = 120000;
	public boolean showBox = true;

	// ---- tool (wand)
	public boolean wandEnabled = true;
	/** Item id for the tool. Blank = automatic: stick, or golden hoe when Litematica is installed (it uses the stick). */
	public String wandItem = "";
	public int wandReach = 64;

	// ---- hud
	public boolean hud = true;
	public int hudX = 6;
	public int hudY = 40;

	// ---- editing
	/** Block used by Fill. */
	public String fillBlock = "minecraft:stone";
	/** Ticks between /fill commands. */
	public int commandGap = 2;

	// ---- materials
	public boolean hideDoneMaterials = false;
	public boolean countShulkers = true;
	public boolean materialsVisibleLayersOnly = false;

	// ---- block swaps
	/** Block the tool's Swap mode and the swap key (when your hand has no block) swap to. */
	public String swapTo = "";
	/** Swapping a block also swaps its stairs, slabs and walls (bricks -> stone bricks and so on). */
	public boolean swapFamily = true;
	/** Swaps per schematic file (relative path in the schematics folder). */
	public Map<String, SavedSwaps> swaps = new LinkedHashMap<>();

	public static final class SavedSwaps {
		/** Block id in the file -> block id you build with. */
		public Map<String, String> map = new LinkedHashMap<>();
		public boolean ignoreType;
	}

	/** Last placement per world / server. */
	public Map<String, SavedPlacement> placements = new LinkedHashMap<>();

	public static final class SavedPlacement {
		public String file = "";
		public int x, y, z;
		public int rotation;
		public int mirror;
		public boolean visible = true;
		public int layerMode;
		public int layer;
		public int hideBelow;
	}

	public static BuilderConfig get() {
		return INSTANCE;
	}

	public static void use(BuilderConfig c) {
		INSTANCE = c;
	}

	private static Path file() {
		return FabricLoader.getInstance().getConfigDir().resolve("glchd-schematic-builder.json");
	}

	public static void load() {
		Path f = file();
		if (Files.exists(f)) {
			try {
				BuilderConfig c = GSON.fromJson(Files.readString(f), BuilderConfig.class);
				if (c != null) {
					INSTANCE = c;
				}
			} catch (Exception e) {
				SchematicBuilderMod.LOGGER.warn("Could not read {}, using defaults: {}", f, e.toString());
			}
		}
		INSTANCE.sanitize();
		save();
	}

	public void sanitize() {
		opacity = Math.max(5, Math.min(100, opacity));
		renderDistance = Math.max(8, Math.min(256, renderDistance));
		maxFaces = Math.max(5000, Math.min(400000, maxFaces));
		wandReach = Math.max(4, Math.min(128, wandReach));
		commandGap = Math.max(1, Math.min(40, commandGap));
		if (wandItem == null) {
			wandItem = "";
		}
		if (fillBlock == null) {
			fillBlock = ""; // blank = stone (kept blank so Backspace can empty the box while typing)
		}
		if (swaps == null) {
			swaps = new LinkedHashMap<>();
		}
		if (swapTo == null) {
			swapTo = "";
		}
		if (placements == null) {
			placements = new LinkedHashMap<>();
		}
		missingColor &= 0xFFFFFF;
		wrongColor &= 0xFFFFFF;
		wrongStateColor &= 0xFFFFFF;
		correctColor &= 0xFFFFFF;
		extraColor &= 0xFFFFFF;
	}

	public static void save() {
		INSTANCE.sanitize();
		try {
			Files.createDirectories(file().getParent());
			Files.writeString(file(), GSON.toJson(INSTANCE));
		} catch (Exception e) {
			SchematicBuilderMod.LOGGER.warn("Could not save config: {}", e.toString());
		}
	}
}
