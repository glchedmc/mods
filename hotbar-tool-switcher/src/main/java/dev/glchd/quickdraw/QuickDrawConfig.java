package dev.glchd.quickdraw;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.nio.file.Files;
import java.nio.file.Path;
import net.fabricmc.loader.api.FabricLoader;

public final class QuickDrawConfig {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static QuickDrawConfig INSTANCE = new QuickDrawConfig();

	public boolean enabled = true;
	public boolean switchBack = true;
	public boolean switchForCombat = true;
	public boolean preferFortuneOnOres = true;
	public boolean preferSilkOnFragile = true;
	public int minDurabilityPercent = 10;
	public String toolBlacklist = "";
	public String blockBlacklist = "";
	public String extraFortuneBlocks = "";
	public String extraSilkBlocks = "";

	public static QuickDrawConfig get() {
		return INSTANCE;
	}

	private static Path file() {
		return FabricLoader.getInstance().getConfigDir().resolve("quick-draw.json");
	}

	public static void load() {
		Path f = file();
		if (Files.exists(f)) {
			try {
				QuickDrawConfig c = GSON.fromJson(Files.readString(f), QuickDrawConfig.class);
				if (c != null) {
					INSTANCE = c;
				}
			} catch (Exception e) {
				QuickDrawMod.LOGGER.warn("Could not read {}, using defaults: {}", f, e.toString());
			}
		}
		INSTANCE.sanitize();
		save();
	}

	public void sanitize() {
		minDurabilityPercent = Math.max(0, Math.min(90, minDurabilityPercent));
		if (toolBlacklist == null) {
			toolBlacklist = "";
		}
		if (blockBlacklist == null) {
			blockBlacklist = "";
		}
		if (extraFortuneBlocks == null) {
			extraFortuneBlocks = "";
		}
		if (extraSilkBlocks == null) {
			extraSilkBlocks = "";
		}
	}

	public static void save() {
		INSTANCE.sanitize();
		try {
			Files.createDirectories(file().getParent());
			Files.writeString(file(), GSON.toJson(INSTANCE));
		} catch (Exception e) {
			QuickDrawMod.LOGGER.warn("Could not save config: {}", e.toString());
		}
	}
}
