package dev.glchd.items3d.core;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

/** Settings for 3D Items, stored in config/items3d.json. Pure Java (no Minecraft classes) so the self-test can use it. */
public final class Items3dConfig {
	public static final float MIN_THICKNESS = 1.0f;
	public static final float MAX_THICKNESS = 3.5f;
	public static final float DEFAULT_THICKNESS = 1.8f;

	public boolean enabled = true;
	public boolean customModels = true;
	public boolean buckets = true;
	public boolean boats = true;
	public boolean mace = true;
	public boolean minecarts = true;
	public boolean potions = true;
	public boolean hero = true;
	public boolean thickness = true;
	public float thicknessMultiplier = DEFAULT_THICKNESS;
	public boolean applyGui = true;
	public boolean applyWorld = true;
	public Boolean fallingReactions = Boolean.TRUE;
	public Boolean chestScreamSound = Boolean.TRUE;

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	public static float clampThickness(float v) {
		if (Float.isNaN(v) || Float.isInfinite(v)) return DEFAULT_THICKNESS;
		return Math.max(MIN_THICKNESS, Math.min(MAX_THICKNESS, v));
	}

	/** Half-thickness in model units (1/16 block) of a generated item sprite for a multiplier (vanilla = 0.5). */
	public static float halfThickness(float multiplier) {
		return 0.5f * clampThickness(multiplier);
	}

	/** Whether the custom 3D model category is enabled. */
	public boolean categoryEnabled(String category) {
		if (category == null) return false;
		switch (category) {
			case "buckets": return buckets;
			case "boats": return boats;
			case "mace": return mace;
			case "minecarts": return minecarts;
			case "potions": return potions;
			case "hero": return hero;
			default: return false;
		}
	}

	/** Context groups: GUI/inventory vs hand, ground, item frames and everything else in the world. */
	public boolean contextEnabled(String displayContextName) {
		if ("gui".equals(displayContextName)) return applyGui;
		return applyWorld;
	}

	public void resetDefaults() {
		enabled = true;
		customModels = true;
		buckets = boats = mace = minecarts = potions = hero = true;
		thickness = true;
		thicknessMultiplier = DEFAULT_THICKNESS;
		applyGui = true;
		applyWorld = true;
		fallingReactions = Boolean.TRUE;
		chestScreamSound = Boolean.TRUE;
	}

	public boolean fallingReactions() {
		return fallingReactions == null || fallingReactions;
	}

	public boolean chestScreamSound() {
		return chestScreamSound == null || chestScreamSound;
	}

	public void sanitize() {
		thicknessMultiplier = clampThickness(thicknessMultiplier);
		if (fallingReactions == null) fallingReactions = Boolean.TRUE;
		if (chestScreamSound == null) chestScreamSound = Boolean.TRUE;
	}

	public static Items3dConfig load(Path file) {
		Items3dConfig c = null;
		try {
			if (Files.exists(file)) c = GSON.fromJson(Files.readString(file, StandardCharsets.UTF_8), Items3dConfig.class);
		} catch (Exception e) {
			c = null;
		}
		if (c == null) c = new Items3dConfig();
		c.sanitize();
		return c;
	}

	public void save(Path file) throws Exception {
		sanitize();
		if (file.getParent() != null) Files.createDirectories(file.getParent());
		Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
		Files.writeString(tmp, GSON.toJson(this), StandardCharsets.UTF_8);
		Files.move(tmp, file, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
	}

	/** Item id (path only, e.g. "axolotl_bucket") -> category, for items without a custom model that still belong to a group. */
	public static String categoryOf(String itemPath, Map<String, String> customCategories) {
		String c = customCategories.get(itemPath);
		if (c != null) return c;
		if (itemPath.endsWith("bucket")) return "buckets";
		if (itemPath.endsWith("_boat") || itemPath.endsWith("_raft")) return "boats";
		if (itemPath.equals("mace") || isTool(itemPath)) return "mace";
		if (itemPath.endsWith("minecart")) return "minecarts";
		if (itemPath.endsWith("potion") || itemPath.endsWith("_bottle") || itemPath.equals("dragon_breath")) return "potions";
		return "other";
	}

	private static boolean isTool(String p) {
		return p.endsWith("_sword") || p.endsWith("_pickaxe") || p.endsWith("_axe") || p.endsWith("_shovel") || p.endsWith("_hoe")
			|| p.endsWith("_spear") || p.equals("trident") || p.equals("bow") || p.equals("crossbow");
	}

	public Map<String, Object> snapshot() {
		Map<String, Object> m = new LinkedHashMap<>();
		m.put("enabled", enabled);
		return m;
	}
}
