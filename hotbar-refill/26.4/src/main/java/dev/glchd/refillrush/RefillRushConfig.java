package dev.glchd.refillrush;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.nio.file.Files;
import java.nio.file.Path;
import net.fabricmc.loader.api.FabricLoader;

public final class RefillRushConfig {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static RefillRushConfig INSTANCE = new RefillRushConfig();

	public boolean enabled = true;
	public int configVersion = 0;

	public boolean refillBlocks = true;
	public boolean refillFood = true;
	public boolean refillThrowables = true;
	public boolean refillTools = true;
	public boolean refillPotions = true;
	public boolean refillOther = true;

	public boolean refillWaterBuckets = true;
	public boolean refillLavaBuckets = false;
	public boolean refillPowderSnowBuckets = false;
	public boolean refillFishBuckets = false;
	/** If the slot already holds an empty bucket, swap in a water bucket. Off by default. */
	public boolean refillEmptyBucketWithWater = false;

	/** 0 = only when the stack is empty. 1–16 = refill once the count drops to this or below. */
	public int refillEarly = 0;
	/** 0 = exact item, 1 = same category (any planks, any food, and so on). Tools always stay the same type. */
	public int matchMode = 0;
	public boolean refillOffhand = true;
	public int clickDelay = 0;
	public boolean sneakBypass = false;
	public boolean disableInCreative = true;

	/** Swap a tool out of the slot when this much durability or less remains. */
	public boolean swapBeforeBreak = true;
	public int swapBeforeDurability = 3;

	public boolean showHud = true;
	public int hudColor = 0xF4C14D;
	public float hudSize = 1.0f;
	public int hudX = 6;
	public int hudY = 28;
	public boolean playSound = true;

	public static RefillRushConfig get() {
		return INSTANCE;
	}

	private static Path file() {
		return FabricLoader.getInstance().getConfigDir().resolve("refill-rush.json");
	}

	public static void load() {
		Path f = file();
		if (Files.exists(f)) {
			try {
				RefillRushConfig c = GSON.fromJson(Files.readString(f), RefillRushConfig.class);
				if (c != null) {
					INSTANCE = c;
				}
			} catch (Exception e) {
				RefillRushMod.LOGGER.warn("Could not read {}, using defaults: {}", f, e.toString());
			}
		}
		INSTANCE.migrate();
		INSTANCE.sanitize();
		save();
	}

	public void migrate() {
		if (configVersion < 2) {
			refillWaterBuckets = true;
			configVersion = 2;
		}
	}

	public void sanitize() {
		refillEarly = Math.max(0, Math.min(16, refillEarly));
		matchMode = Math.max(0, Math.min(1, matchMode));
		clickDelay = Math.max(0, Math.min(10, clickDelay));
		swapBeforeDurability = Math.max(1, Math.min(20, swapBeforeDurability));
		hudSize = Math.max(0.5f, Math.min(3.0f, hudSize));
		hudX = Math.max(0, Math.min(800, hudX));
		hudY = Math.max(0, Math.min(450, hudY));
		hudColor &= 0xFFFFFF;
	}

	public static void save() {
		INSTANCE.sanitize();
		try {
			Files.createDirectories(file().getParent());
			Files.writeString(file(), GSON.toJson(INSTANCE));
		} catch (Exception e) {
			RefillRushMod.LOGGER.warn("Could not save config: {}", e.toString());
		}
	}
}
