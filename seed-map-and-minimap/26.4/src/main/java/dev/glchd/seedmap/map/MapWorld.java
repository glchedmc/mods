package dev.glchd.seedmap.map;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import dev.glchd.seedmap.config.SeedMapConfig;
import dev.glchd.seedmap.seed.SeedManager;
import dev.glchd.seedmap.waypoint.WaypointStore;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.storage.LevelResource;

/** Everything the mod knows about the world/server the player is in. */
public final class MapWorld {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static MapWorld current;

	public final String id;
	public final boolean singleplayer;
	public final Path dir;
	public final WaypointStore waypoints;
	public final SeedManager seed;
	private final Map<String, RegionStore> stores = new ConcurrentHashMap<>();
	private final Path settingsFile;

	/** Persisted per-world settings. */
	public static final class Settings {
		/** What the player typed ("12345" or any text, vanilla style). Null = none (singleplayer auto-fills). */
		public String seedText;
		public String preset;
		public boolean forceStandalone;
	}

	public Settings settings = new Settings();

	private MapWorld(String id, boolean sp) {
		this.id = id;
		this.singleplayer = sp;
		this.dir = FabricLoader.getInstance().getGameDir().resolve("seedmap").resolve(id);
		this.waypoints = new WaypointStore(dir.resolve("waypoints.json"));
		this.settingsFile = dir.resolve("world.json");
		this.seed = new SeedManager(dir.resolve("seedcache"));
		if (Files.exists(settingsFile)) {
			try {
				Settings s = GSON.fromJson(Files.readString(settingsFile), Settings.class);
				if (s != null) {
					settings = s;
				}
			} catch (Exception ignored) {
			}
		}
		applySeedSettings();
	}

	public static MapWorld current() {
		return current;
	}

	/** Creates/refreshes the session when the player joins a world; returns null if not in a world. */
	public static MapWorld sync(Minecraft mc) {
		if (mc.level == null || mc.player == null) {
			if (current != null) {
				current.close();
				current = null;
			}
			return null;
		}
		String id = computeId(mc);
		if (current != null && current.id.equals(id)) {
			return current;
		}
		if (current != null) {
			current.close();
		}
		current = new MapWorld(id, mc.getSingleplayerServer() != null);
		return current;
	}

	private static String computeId(Minecraft mc) {
		MinecraftServer server = mc.getSingleplayerServer();
		if (server != null) {
			String n = server.getWorldPath(LevelResource.ROOT).normalize().getFileName().toString();
			return "sp_" + sanitize(n);
		}
		ServerData sd = mc.getCurrentServer();
		if (sd != null) {
			return "mp_" + sanitize(sd.ip);
		}
		return "mp_unknown";
	}

	private static String sanitize(String s) {
		return s.replaceAll("[^A-Za-z0-9._-]", "_");
	}

	public RegionStore regions(String dim) {
		return stores.computeIfAbsent(dim, d -> {
			RegionStore rs = new RegionStore(dir.resolve(d.replace(':', '_')));
			return rs;
		});
	}

	public void saveAll(boolean wait) {
		for (RegionStore rs : stores.values()) {
			rs.saveDirty(wait);
		}
	}

	public void saveSettings() {
		try {
			Files.createDirectories(dir);
			Files.writeString(settingsFile, GSON.toJson(settings));
		} catch (IOException ignored) {
		}
	}

	public void close() {
		saveAll(true);
		waypoints.save();
		seed.close();
	}

	/** The seed the integrated server is using (singleplayer), if any. */
	public static Long integratedSeed() {
		Minecraft mc = Minecraft.getInstance();
		MinecraftServer s = mc.getSingleplayerServer();
		if (s == null) {
			return null;
		}
		var level = s.overworld();
		return level == null ? null : level.getSeed();
	}

	/** Effective seed: typed one wins, otherwise the integrated server's. */
	public Long effectiveSeed() {
		if (settings.seedText != null && !settings.seedText.isBlank()) {
			var p = WorldOptions.parseSeed(settings.seedText.trim());
			if (p.isPresent()) {
				return p.getAsLong();
			}
		}
		return integratedSeed();
	}

	public void applySeedSettings() {
		String preset = settings.preset != null ? settings.preset : SeedMapConfig.get().defaultWorldPreset;
		seed.configure(effectiveSeed(), preset, settings.forceStandalone);
	}

	public void setSeed(String text, String preset, boolean standalone) {
		settings.seedText = text == null || text.isBlank() ? null : text.trim();
		settings.preset = preset;
		settings.forceStandalone = standalone;
		saveSettings();
		applySeedSettings();
	}
}
