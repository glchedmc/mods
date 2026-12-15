package dev.glchd.sortstorm.search;

import com.google.gson.Gson;
import dev.glchd.sortstorm.SortStormConfig;
import dev.glchd.sortstorm.SortStormMod;
import java.nio.file.Files;
import java.nio.file.Path;
import net.fabricmc.loader.api.FabricLoader;

/**
 * Settings of the built-in search. They live inside the sorter's own config file (the "search" object);
 * this class only holds the values. The old standalone mod's file is imported once, see {@link #importLegacy}.
 */
public final class SearchConfig {
	/** The search's own on/off switch. The mod's main switch (Mod Hub) turns everything off, search included. */
	public boolean enabled = true;

	// How a search starts
	public boolean typeToSearch = true;
	public boolean ctrlF = true;
	public boolean keepSearch = false;

	// What counts as a match
	public boolean matchName = true;
	public boolean matchItemId = false;
	public boolean matchEnchants = true;
	public boolean matchPotions = true;
	public boolean matchLore = true;
	public boolean matchTooltip = false;
	public boolean matchContents = true;
	public boolean matchComponents = false;

	// Where to look
	public boolean searchContainer = true;
	public boolean searchPlayerInventory = true;

	// Look
	public boolean hideNonMatches = false;
	public int highlightColor = 0xFFD24A;
	public int dimColor = 0x000000;
	public int dimStrength = 65;
	public HighlightStyle highlightStyle = HighlightStyle.OUTLINE_AND_FILL;
	public boolean showBar = true;
	public boolean showMatchCount = true;
	public BarPosition barPosition = BarPosition.TOP;
	public boolean sounds = false;

	public enum HighlightStyle {
		OUTLINE_AND_FILL,
		OUTLINE,
		FILL
	}

	public enum BarPosition {
		TOP,
		BOTTOM
	}

	public static SearchConfig get() {
		return SortStormConfig.get().search;
	}

	public void sanitize() {
		if (highlightStyle == null) {
			highlightStyle = HighlightStyle.OUTLINE_AND_FILL;
		}
		if (barPosition == null) {
			barPosition = BarPosition.TOP;
		}
		dimStrength = Math.max(0, Math.min(100, dimStrength));
		highlightColor &= 0xFFFFFF;
		dimColor &= 0xFFFFFF;
	}

	public static void save() {
		SortStormConfig.save();
	}

	/** Reads the standalone Inventory and Chest Search config, if there is one. Returns null when there is nothing usable. */
	public static SearchConfig readLegacy(Path file) {
		try {
			if (!Files.exists(file)) {
				return null;
			}
			SearchConfig c = new Gson().fromJson(Files.readString(file), SearchConfig.class);
			if (c != null) {
				c.sanitize();
			}
			return c;
		} catch (Exception e) {
			SortStormMod.LOGGER.warn("Could not import the old search settings from {}: {}", file, e.toString());
			return null;
		}
	}

	/** Old standalone config names: inventory-and-chest-search.json, or any inventory-and-chest-search*.json. */
	public static Path legacyFile() {
		Path dir = FabricLoader.getInstance().getConfigDir();
		Path main = dir.resolve("inventory-and-chest-search.json");
		if (Files.exists(main)) {
			return main;
		}
		try (var st = Files.list(dir)) {
			return st.filter(p -> {
				String n = p.getFileName().toString();
				return n.startsWith("inventory-and-chest-search") && n.endsWith(".json");
			}).sorted().findFirst().orElse(null);
		} catch (Exception e) {
			return null;
		}
	}
}
