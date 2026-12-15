package dev.glchd.autoeat;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.loader.api.FabricLoader;

public final class AutoEatConfig {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static AutoEatConfig INSTANCE = new AutoEatConfig();

	public boolean enabled = true;

	// ---- when to eat
	/** Eat when hunger is at or below this many drumsticks (1 to 10). */
	public int hungerDrumsticks = 6;
	/** Only eat if the food will not waste hunger points (food level + nutrition stays at or below 20). */
	public boolean onlyWhenItHeals = true;
	/** Ignore saturation unless it is at or below this value. 20 means ignore saturation. */
	public int maxSaturation = 20;
	/** Also eat when health is low (and you are not full). */
	public boolean eatWhenHealthLow = false;
	public int lowHealthHearts = 5;

	// ---- which food
	/** 0 = best food, 1 = worst food, 2 = best fit (largest food that does not waste hunger). */
	public int foodMode = 0;
	public boolean preferHotbar = true;
	public boolean useInventory = true;
	public boolean useOffhand = true;

	/** Eat golden apples when health is at or below this, even when not hungry. */
	public boolean goldenAppleEmergency = false;
	public int goldenAppleHearts = 4;
	public boolean enchantedGoldenAppleEmergency = false;

	/** Food ids the user turned ON even though they have side effects. */
	public List<String> forceAllow = new ArrayList<>();
	/** Food ids the user turned OFF even though they have no side effects. */
	public List<String> forceBlock = new ArrayList<>();

	// ---- pauses
	public boolean pauseUsingItem = true;
	public boolean pauseMining = true;
	public boolean pauseInGui = true;
	public boolean pauseRightClick = true;
	public boolean pauseGliding = true;
	public boolean pauseCombat = true;
	public int combatSeconds = 3;
	public boolean pauseSprinting = false;
	public boolean pauseSneaking = false;

	// ---- timing
	public int eatDelayTicks = 4;

	// ---- other
	public boolean disableInCreative = true;
	/** 0 = off, 1 = only while eating or when something needs attention, 2 = always. */
	public int hudMode = 1;
	public int hudColor = 0x7BD88F;
	public float hudSize = 1.0f;
	public int hudX = 6;
	public int hudY = 48;

	public static AutoEatConfig get() {
		return INSTANCE;
	}

	/** Replace the live settings (used by tests and resets). */
	public static void use(AutoEatConfig c) {
		INSTANCE = c;
	}

	private static Path file() {
		return FabricLoader.getInstance().getConfigDir().resolve("auto-eat.json");
	}

	public static void load() {
		Path f = file();
		if (Files.exists(f)) {
			try {
				AutoEatConfig c = GSON.fromJson(Files.readString(f), AutoEatConfig.class);
				if (c != null) {
					INSTANCE = c;
				}
			} catch (Exception e) {
				AutoEatMod.LOGGER.warn("Could not read {}, using defaults: {}", f, e.toString());
			}
		}
		INSTANCE.sanitize();
		save();
	}

	public void sanitize() {
		hungerDrumsticks = Math.max(1, Math.min(10, hungerDrumsticks));
		maxSaturation = Math.max(0, Math.min(20, maxSaturation));
		lowHealthHearts = Math.max(1, Math.min(10, lowHealthHearts));
		goldenAppleHearts = Math.max(1, Math.min(10, goldenAppleHearts));
		foodMode = Math.max(0, Math.min(2, foodMode));
		combatSeconds = Math.max(0, Math.min(30, combatSeconds));
		eatDelayTicks = Math.max(0, Math.min(40, eatDelayTicks));
		hudMode = Math.max(0, Math.min(2, hudMode));
		hudSize = Math.max(0.5f, Math.min(3.0f, hudSize));
		hudX = Math.max(0, Math.min(800, hudX));
		hudY = Math.max(0, Math.min(450, hudY));
		hudColor &= 0xFFFFFF;
		if (forceAllow == null) {
			forceAllow = new ArrayList<>();
		}
		if (forceBlock == null) {
			forceBlock = new ArrayList<>();
		}
	}

	public static void save() {
		INSTANCE.sanitize();
		try {
			Files.createDirectories(file().getParent());
			Files.writeString(file(), GSON.toJson(INSTANCE));
		} catch (Exception e) {
			AutoEatMod.LOGGER.warn("Could not save config: {}", e.toString());
		}
	}
}
