package dev.glchd.despawntimer;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.fabricmc.loader.api.FabricLoader;

/** Settings in config/item-despawn-timer.json. */
public final class DespawnConfig {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static DespawnConfig INSTANCE = new DespawnConfig();

	public boolean enabled = true;
	public int radius = 48;
	public boolean valuableOnly = false;
	public boolean showName = true;
	public int lifetimeTicks = 6000;
	public float panelOpacity = 0.85f;
	public int safeColor = 0x60F070;
	public int warnColor = 0xFFD84A;
	public int urgentColor = 0xFF4A40;
	public int accentColor = 0x4F8CFF;
	/** Extra item ids always treated as valuable, e.g. minecraft:diamond. */
	public List<String> filterIds = new ArrayList<>();
	/** When valuable-only is on, also include anything in this list even if it is common. */
	public String filterText = "";

	public static DespawnConfig get() {
		return INSTANCE;
	}

	private static Path file() {
		return FabricLoader.getInstance().getConfigDir().resolve("item-despawn-timer.json");
	}

	public static void load() {
		Path f = file();
		if (Files.exists(f)) {
			try {
				DespawnConfig c = GSON.fromJson(Files.readString(f), DespawnConfig.class);
				if (c != null) {
					INSTANCE = c;
				}
			} catch (Exception e) {
				DespawnMod.LOGGER.warn("Could not read {}, using defaults: {}", f, e.toString());
			}
		}
		INSTANCE.sanitize();
		save();
	}

	public void sanitize() {
		radius = Math.max(8, Math.min(128, radius));
		lifetimeTicks = Math.max(20, Math.min(24000, lifetimeTicks));
		panelOpacity = Math.max(0.2f, Math.min(1f, panelOpacity));
		safeColor &= 0xFFFFFF;
		warnColor &= 0xFFFFFF;
		urgentColor &= 0xFFFFFF;
		accentColor &= 0xFFFFFF;
		if (filterText == null) {
			filterText = "";
		}
		filterIds = parseIds(filterText);
	}

	public static List<String> parseIds(String text) {
		List<String> ids = new ArrayList<>();
		if (text == null || text.isBlank()) {
			return ids;
		}
		for (String part : text.split("[,\s]+")) {
			String id = part.trim().toLowerCase(Locale.ROOT);
			if (id.isEmpty()) {
				continue;
			}
			if (!id.contains(":")) {
				id = "minecraft:" + id;
			}
			ids.add(id);
		}
		return ids;
	}

	public static void save() {
		INSTANCE.sanitize();
		try {
			Files.createDirectories(file().getParent());
			Files.writeString(file(), GSON.toJson(INSTANCE));
		} catch (Exception e) {
			DespawnMod.LOGGER.warn("Could not save config: {}", e.toString());
		}
	}
}
