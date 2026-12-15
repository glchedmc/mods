package dev.glchd.enemyinfo;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.nio.file.Files;
import java.nio.file.Path;
import net.fabricmc.loader.api.FabricLoader;

public final class EnemyConfig {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static EnemyConfig INSTANCE = new EnemyConfig();

	public boolean enabled = true;
	public boolean showHealth = true;
	public boolean showArmor = true;
	public boolean showHands = true;
	public boolean showDistance = true;
	public boolean showDurability = true;
	public boolean includeSelf = false;
	public int maxDistance = 64;
	public int panelOffsetX = 16;
	public int panelOffsetY = 14;
	public float panelOpacity = 0.88f;
	public int accentColor = 0xFF4A40;
	public int okColor = 0x60F070;
	public int warnColor = 0xFFD84A;

	public static EnemyConfig get() {
		return INSTANCE;
	}

	private static Path file() {
		return FabricLoader.getInstance().getConfigDir().resolve("enemy-info-card.json");
	}

	public static void load() {
		Path f = file();
		if (Files.exists(f)) {
			try {
				EnemyConfig c = GSON.fromJson(Files.readString(f), EnemyConfig.class);
				if (c != null) {
					INSTANCE = c;
				}
			} catch (Exception e) {
				EnemyMod.LOGGER.warn("Could not read {}, using defaults: {}", f, e.toString());
			}
		}
		INSTANCE.sanitize();
		save();
	}

	public void sanitize() {
		maxDistance = Math.max(8, Math.min(128, maxDistance));
		panelOpacity = Math.max(0.2f, Math.min(1f, panelOpacity));
		panelOffsetX = Math.max(-200, Math.min(200, panelOffsetX));
		panelOffsetY = Math.max(-150, Math.min(150, panelOffsetY));
		accentColor &= 0xFFFFFF;
		okColor &= 0xFFFFFF;
		warnColor &= 0xFFFFFF;
	}

	public static void save() {
		INSTANCE.sanitize();
		try {
			Files.createDirectories(file().getParent());
			Files.writeString(file(), GSON.toJson(INSTANCE));
		} catch (Exception e) {
			EnemyMod.LOGGER.warn("Could not save config: {}", e.toString());
		}
	}
}
