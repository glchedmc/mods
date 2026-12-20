package dev.glchd.seedmap.color;

import java.util.HashMap;
import java.util.Map;

/** Flat colours for the biome view (my own palette). */
public final class BiomeColors {
	private static final Map<String, Integer> TABLE = new HashMap<>();

	private static void put(int rgb, String... names) {
		for (String n : names) {
			TABLE.put(n, rgb);
		}
	}

	static {
		put(0x1C3FAA, "deep_ocean", "deep_lukewarm_ocean");
		put(0x2F5DD8, "ocean");
		put(0x2C8FD6, "lukewarm_ocean");
		put(0x2FC7C7, "warm_ocean");
		put(0x3A62A8, "cold_ocean");
		put(0x2B4585, "deep_cold_ocean");
		put(0x7FA3D8, "frozen_ocean");
		put(0x6E8BBE, "deep_frozen_ocean");
		put(0x4B7CE0, "river");
		put(0x9CC4F0, "frozen_river");
		put(0xF0E3A0, "beach");
		put(0xEEF2F5, "snowy_beach");
		put(0x8D8D8D, "stony_shore");
		put(0x8DB360, "plains");
		put(0xB5DB88, "sunflower_plains");
		put(0xFFFFFF, "snowy_plains");
		put(0xA5E0F2, "ice_spikes");
		put(0xFA9418, "desert");
		put(0x07F9B2, "swamp");
		put(0x4E8F6C, "mangrove_swamp");
		put(0x056621, "forest");
		put(0x2D8E49, "flower_forest");
		put(0x307444, "birch_forest");
		put(0x589C6C, "old_growth_birch_forest");
		put(0x40511A, "dark_forest");
		put(0x8E9E94, "pale_garden");
		put(0x0B6659, "taiga");
		put(0x31554A, "snowy_taiga");
		put(0x596651, "old_growth_pine_taiga");
		put(0x818E79, "old_growth_spruce_taiga");
		put(0xBDB25F, "savanna");
		put(0xA79D64, "savanna_plateau");
		put(0xE5DA87, "windswept_savanna");
		put(0x606060, "windswept_hills");
		put(0x789878, "windswept_gravelly_hills");
		put(0x507050, "windswept_forest");
		put(0x537B09, "jungle");
		put(0x628B17, "sparse_jungle");
		put(0x768E14, "bamboo_jungle");
		put(0xD94515, "badlands");
		put(0xFF6D3D, "eroded_badlands");
		put(0xCA8C65, "wooded_badlands");
		put(0x7DB99A, "meadow");
		put(0xE9A9C8, "cherry_grove");
		put(0xC8E6E0, "grove");
		put(0xD6E6EE, "snowy_slopes");
		put(0xA0C0DC, "frozen_peaks");
		put(0xB0B0C0, "jagged_peaks");
		put(0x858585, "stony_peaks");
		put(0xFF00FF, "mushroom_fields");
		put(0x7A5D3C, "dripstone_caves");
		put(0x6FA54A, "lush_caves");
		put(0x0A3040, "deep_dark");
		put(0xBF3B3B, "nether_wastes");
		put(0x5E3830, "soul_sand_valley");
		put(0xDD0808, "crimson_forest");
		put(0x49907B, "warped_forest");
		put(0x403636, "basalt_deltas");
		put(0xA79BBF, "the_end");
		put(0x3E3A55, "small_end_islands");
		put(0xC9C09A, "end_midlands");
		put(0xDDD6B0, "end_highlands");
		put(0x877B6A, "end_barrens");
	}

	private BiomeColors() {
	}

	public static int of(String biomePath) {
		Integer c = TABLE.get(biomePath);
		if (c != null) {
			return c;
		}
		int h = biomePath.hashCode();
		float hue = ((h & 0xFFFF) % 360) / 360f;
		return java.awt.Color.HSBtoRGB(hue, 0.55f, 0.75f) & 0xFFFFFF;
	}
}
