package dev.glchd.portallinker;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.loader.api.FabricLoader;

/** Settings and remembered portals in config/portal-linker.json. */
public final class PortalConfig {
	public static final class SeenPortal {
		public String dimension = "";
		public int x;
		public int y;
		public int z;

		public SeenPortal() {
		}

		public SeenPortal(String dimension, int x, int y, int z) {
			this.dimension = dimension;
			this.x = x;
			this.y = y;
			this.z = z;
		}
	}

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static PortalConfig INSTANCE = new PortalConfig();

	public boolean enabled = true;
	public boolean hudEnabled = true;
	public boolean waypointEnabled = true;
	public int hudX = 8;
	public int hudY = 48;
	public float hudOpacity = 0.85f;
	public int accentColor = 0xC05CFF;
	public int waypointColor = 0xC05CFF;
	public int recallRadius = 128;
	public List<SeenPortal> seen = new ArrayList<>();

	public static PortalConfig get() {
		return INSTANCE;
	}

	private static Path file() {
		return FabricLoader.getInstance().getConfigDir().resolve("portal-linker.json");
	}

	public static void load() {
		Path f = file();
		if (Files.exists(f)) {
			try {
				PortalConfig c = GSON.fromJson(Files.readString(f), PortalConfig.class);
				if (c != null) {
					INSTANCE = c;
				}
			} catch (Exception e) {
				PortalMod.LOGGER.warn("Could not read {}, using defaults: {}", f, e.toString());
			}
		}
		INSTANCE.sanitize();
		save();
	}

	public void sanitize() {
		hudOpacity = Math.max(0.2f, Math.min(1f, hudOpacity));
		hudX = Math.max(0, Math.min(2000, hudX));
		hudY = Math.max(0, Math.min(1200, hudY));
		recallRadius = Math.max(16, Math.min(512, recallRadius));
		accentColor &= 0xFFFFFF;
		waypointColor &= 0xFFFFFF;
		if (seen == null) {
			seen = new ArrayList<>();
		}
		seen.removeIf(p -> p == null || p.dimension == null || p.dimension.isBlank());
	}

	public void remember(String dimension, int x, int y, int z) {
		for (SeenPortal p : seen) {
			if (dimension.equals(p.dimension) && Math.abs(p.x - x) <= 2 && Math.abs(p.z - z) <= 2 && Math.abs(p.y - y) <= 8) {
				p.x = x;
				p.y = y;
				p.z = z;
				return;
			}
		}
		seen.add(new SeenPortal(dimension, x, y, z));
		if (seen.size() > 200) {
			seen.remove(0);
		}
	}

	public SeenPortal findNear(String dimension, int x, int z, int radius) {
		SeenPortal best = null;
		int bestD = radius * radius + 1;
		for (SeenPortal p : seen) {
			if (!dimension.equals(p.dimension)) {
				continue;
			}
			int dx = p.x - x;
			int dz = p.z - z;
			int d = dx * dx + dz * dz;
			if (d < bestD) {
				bestD = d;
				best = p;
			}
		}
		return best;
	}

	public void clearSeen() {
		seen.clear();
	}

	public static void save() {
		INSTANCE.sanitize();
		try {
			Files.createDirectories(file().getParent());
			Path tmp = file().resolveSibling("portal-linker.json.tmp");
			Files.writeString(tmp, GSON.toJson(INSTANCE));
			Files.move(tmp, file(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
		} catch (Exception e) {
			try {
				Files.writeString(file(), GSON.toJson(INSTANCE));
			} catch (Exception e2) {
				PortalMod.LOGGER.warn("Could not save config: {}", e2.toString());
			}
		}
	}
}
