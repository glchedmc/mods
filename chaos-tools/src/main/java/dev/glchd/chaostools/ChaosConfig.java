package dev.glchd.chaostools;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import net.fabricmc.loader.api.FabricLoader;

/**
 * Settings (config/chaos-tools.json). Lives in the common code because the enchantments run on the server:
 * a dedicated server edits this file by hand, singleplayer and LAN hosts can use the in-game menu.
 */
public final class ChaosConfig {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static ChaosConfig instance = new ChaosConfig();

	/** Master switch (Mod Hub): off = every Chaos Tools enchantment does nothing. */
	public boolean enabled = true;
	/** One switch per enchantment id. Missing = on. */
	public Map<String, Boolean> enchantments = new LinkedHashMap<>();

	public static ChaosConfig get() {
		return instance;
	}

	public static boolean isOn(String id) {
		ChaosConfig c = instance;
		return c.enabled && c.enchantments.getOrDefault(id, true);
	}

	public boolean isEnabled(Ench e) {
		return enchantments.getOrDefault(e.id, true);
	}

	public void setEnabled(Ench e, boolean on) {
		enchantments.put(e.id, on);
	}

	private static Path file() {
		return FabricLoader.getInstance().getConfigDir().resolve("chaos-tools.json");
	}

	public static void load() {
		try {
			Path f = file();
			if (Files.exists(f)) {
				ChaosConfig c = GSON.fromJson(Files.readString(f), ChaosConfig.class);
				if (c != null) {
					if (c.enchantments == null) {
						c.enchantments = new LinkedHashMap<>();
					}
					instance = c;
				}
			}
		} catch (Exception ignored) {
		}
		for (Ench e : Ench.values()) {
			instance.enchantments.putIfAbsent(e.id, true);
		}
		save();
	}

	public static void save() {
		try {
			Files.createDirectories(file().getParent());
			Files.writeString(file(), GSON.toJson(instance));
		} catch (Exception ignored) {
		}
	}
}
