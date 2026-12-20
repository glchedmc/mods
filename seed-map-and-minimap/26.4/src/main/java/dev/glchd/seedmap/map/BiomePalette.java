package dev.glchd.seedmap.map;

import dev.glchd.seedmap.color.BiomeColors;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Global biome-name <-> byte id table used by explored region data (names are saved with each region file). */
public final class BiomePalette {
	private static final List<String> NAMES = new ArrayList<>();
	private static final Map<String, Integer> IDS = new HashMap<>();
	private static int[] colors = new int[256];

	private BiomePalette() {
	}

	public static synchronized int idOf(String name) {
		Integer i = IDS.get(name);
		if (i != null) {
			return i;
		}
		if (NAMES.size() >= 255) {
			return 0;
		}
		int id = NAMES.size();
		NAMES.add(name);
		IDS.put(name, id);
		colors[id] = BiomeColors.of(name);
		return id;
	}

	public static synchronized String nameOf(int id) {
		return id >= 0 && id < NAMES.size() ? NAMES.get(id) : "plains";
	}

	public static synchronized int colorOf(int id) {
		return id >= 0 && id < NAMES.size() ? colors[id] : 0x808080;
	}

	public static synchronized List<String> names() {
		return new ArrayList<>(NAMES);
	}
}
