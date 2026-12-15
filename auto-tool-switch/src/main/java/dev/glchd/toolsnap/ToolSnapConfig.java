package dev.glchd.toolsnap;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.nio.file.Files;
import java.nio.file.Path;
import net.fabricmc.loader.api.FabricLoader;

public final class ToolSnapConfig {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static ToolSnapConfig INSTANCE = new ToolSnapConfig();

	public boolean enabled = true;
	/** Bumped in 1.0.1 so older configs pick up the new defaults. */
	public int configVersion = 0;

	// Tool types it may switch to
	public boolean allowPickaxe = true;
	public boolean allowAxe = true;
	public boolean allowShovel = true;
	public boolean allowHoe = true;
	public boolean allowSword = true;
	public boolean allowShears = true;
	/** Switch to a sword when you attack a mob or player. Off by default. */
	public boolean swordOnAttack = false;

	// Enchantments: 0 = ignore, 1 = prefer Silk Touch, 2 = prefer Fortune
	public int enchantPrefer = 0;
	public boolean alwaysSilkGlass = true;
	public boolean alwaysSilkEnderChest = true;
	public boolean alwaysSilkOres = false;

	// Switching
	public boolean swapFromInventory = true;
	/** 0 = current slot, 1 = fixed hotbar slot, 2 = first empty hotbar slot. */
	public int targetMode = 0;
	/** Used when targetMode is 1. 1-9. */
	public int fixedSlot = 1;
	public boolean onlyPullIfEmpty = false;
	public boolean switchBack = false;
	public int switchBackDelay = 0;
	public int switchDelay = 0;
	public int minDurability = 5;
	public boolean neverUseLastDurability = true;
	public boolean sneakBypass = true;
	public boolean protectWeaponInCombat = true;
	public boolean disableInCreative = false;

	// Clutch (water bucket while falling)
	public boolean clutchEnabled = true;
	public int clutchFallDistance = 4;
	public boolean clutchSwitchBack = true;

	// HUD / feedback
	public boolean showHud = true;
	public int hudColor = 0xF4C14D;
	public float hudSize = 1.0f;
	public int hudX = 6;
	public int hudY = 6;
	public boolean playSound = true;

	public static ToolSnapConfig get() {
		return INSTANCE;
	}

	private static Path file() {
		return FabricLoader.getInstance().getConfigDir().resolve("tool-snap.json");
	}

	public static void load() {
		Path f = file();
		if (Files.exists(f)) {
			try {
				ToolSnapConfig c = GSON.fromJson(Files.readString(f), ToolSnapConfig.class);
				if (c != null) {
					INSTANCE = c;
				}
			} catch (Exception e) {
				ToolSnapMod.LOGGER.warn("Could not read {}, using defaults: {}", f, e.toString());
			}
		}
		INSTANCE.migrate();
		INSTANCE.sanitize();
		save();
	}

	public void migrate() {
		if (configVersion < 2) {
			// 1.0.0 defaulted this to on, which skipped a swap when a tool was already in hand.
			onlyPullIfEmpty = false;
			configVersion = 2;
		}
	}

	public void sanitize() {
		enchantPrefer = Math.max(0, Math.min(2, enchantPrefer));
		targetMode = Math.max(0, Math.min(2, targetMode));
		fixedSlot = Math.max(1, Math.min(9, fixedSlot));
		switchBackDelay = Math.max(0, Math.min(40, switchBackDelay));
		switchDelay = Math.max(0, Math.min(10, switchDelay));
		minDurability = Math.max(0, Math.min(100, minDurability));
		clutchFallDistance = Math.max(2, Math.min(20, clutchFallDistance));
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
			ToolSnapMod.LOGGER.warn("Could not save config: {}", e.toString());
		}
	}
}
