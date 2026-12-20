package dev.glchd.seedmap.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import net.fabricmc.loader.api.FabricLoader;

/** Global (per-install) settings, saved to config/seed-map.json. */
public final class SeedMapConfig {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static SeedMapConfig INSTANCE = new SeedMapConfig();

	public enum Corner { TOP_LEFT, TOP_RIGHT, BOTTOM_LEFT, BOTTOM_RIGHT }
	public enum Shape { SQUARE, CIRCLE }
	public enum CaveMode { OFF, AUTO, ON }
	public enum ColorMode { ACCURATE, VANILLA_MAP }
	public enum MapView { TERRAIN, BIOMES }

	// ---- minimap ----
	public boolean minimapEnabled = true;
	public Shape minimapShape = Shape.SQUARE;
	public boolean minimapRotate = true;
	public int minimapSize = 128;
	public Corner minimapCorner = Corner.TOP_RIGHT;
	public int minimapOffsetX = 4;
	public int minimapOffsetY = 4;
	/** Blocks per map pixel on the minimap. */
	public float minimapZoom = 1.0f;
	public boolean showCoords = true;
	public boolean showBiome = true;
	public boolean showDirections = true;
	public boolean showMinimapFrame = true;
	public boolean showEntities = true;
	public boolean showPlayers = true;
	public boolean showHostiles = true;
	public boolean showPassives = true;
	public boolean showItems = false;
	public boolean showNeutrals = true;
	public boolean showBosses = true;
	/** Per-type head icons for mobs (off = coloured dots). */
	public boolean mobIcons = true;
	public int mobIconSize = 8;
	public boolean mobFacing = true;
	public boolean mobHeightMarkers = true;
	public boolean minimapShowStructures = true;
	public int minimapStructureIconSize = 10;
	public CaveMode caveMode = CaveMode.AUTO;
	public boolean heightShading = true;
	public ColorMode colorMode = ColorMode.ACCURATE;
	public float minimapOpacity = 1.0f;
	public boolean minimapShowWaypoints = true;
	public boolean minimapUseSeedLayer = true;

	// ---- world map ----
	public MapView worldMapView = MapView.TERRAIN;
	public boolean worldMapSeedLayer = true;
	public boolean showStructures = true;
	public boolean worldMapShowMobs = true;
	public int structureIconSize = 14;
	/** StructureKind names the user switched off in the legend. */
	public java.util.Set<String> hiddenStructures = new java.util.HashSet<>(java.util.Set.of("MINESHAFT"));
	public boolean worldMapLegend = true;
	/** Feather the seam between explored and predicted terrain. */
	public boolean blendEdges = true;
	/** Interpolate seed samples instead of drawing them as blocks. */
	public boolean smoothSeed = true;
	public boolean worldMapShowWaypoints = true;
	public boolean worldMapShowPlayers = true;
	public boolean worldMapGrid = false;

	// ---- seed engine ----
	public int seedThreads = Math.max(2, Runtime.getRuntime().availableProcessors() - 2);
	public int seedTileCacheSize = 2500;
	public boolean seedDiskCache = true;
	/** Overworld world-type used when the seed is typed on a multiplayer server: normal, large_biomes, amplified. */
	public String defaultWorldPreset = "normal";
	/** Nether seed layer: the Y level the map is sliced at. */
	public int netherSeedLayerY = 70;

	// ---- waypoints ----
	public boolean waypointBeacons = true;
	public boolean waypointLabels = true;
	public int waypointMaxDistance = 0; // 0 = unlimited
	public boolean deathWaypoints = true;
	public int maxDeathWaypoints = 3;

	public static SeedMapConfig get() {
		return INSTANCE;
	}

	private static Path file() {
		return FabricLoader.getInstance().getConfigDir().resolve("seed-map.json");
	}

	public static void load() {
		Path f = file();
		if (Files.exists(f)) {
			try {
				SeedMapConfig c = GSON.fromJson(Files.readString(f), SeedMapConfig.class);
				if (c != null) {
					INSTANCE = c;
				}
			} catch (Exception e) {
				System.err.println("[SeedMap] could not read config: " + e);
			}
		}
		save();
	}

	public static void save() {
		try {
			Files.createDirectories(file().getParent());
			Files.writeString(file(), GSON.toJson(INSTANCE));
		} catch (IOException e) {
			System.err.println("[SeedMap] could not save config: " + e);
		}
	}
}
