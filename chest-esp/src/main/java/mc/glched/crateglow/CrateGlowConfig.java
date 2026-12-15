package mc.glched.crateglow;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

public final class CrateGlowConfig {
	public static final int DEFAULT_RADIUS = 48;
	public static final float DEFAULT_STROKE_WIDTH = 2.5F;
	public static final int MIN_RADIUS = 1;
	public static final int MAX_RADIUS = 128;

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final Path PATH = FabricLoader.getInstance().getConfigDir().resolve("crate-glow.json");

	public static boolean enabled = true;
	public static int radius = DEFAULT_RADIUS;
	public static float strokeWidth = DEFAULT_STROKE_WIDTH;
	public static boolean chests = true;
	public static boolean trappedChests = true;
	public static boolean enderChests = true;
	public static boolean barrels = true;
	public static boolean shulkers = true;
	/** Shulker boxes use their dye colour; off = the single shulker colour below. */
	public static boolean shulkerDyeColors = true;
	public static int chestColor = 0xFFC14D;
	public static int trappedChestColor = 0xFF5555;
	public static int enderChestColor = 0xBB66FF;
	public static int barrelColor = 0xE0A040;
	public static int shulkerColor = 0x9A6BCC;

	private CrateGlowConfig() {
	}

	public static void load() {
		if (!Files.isRegularFile(PATH)) {
			save();
			return;
		}
		try (Reader reader = Files.newBufferedReader(PATH, StandardCharsets.UTF_8)) {
			JsonObject json = GSON.fromJson(reader, JsonObject.class);
			if (json == null) {
				return;
			}
			if (json.has("enabled")) {
				enabled = json.get("enabled").getAsBoolean();
			}
			if (json.has("radius")) {
				radius = clampRadius(json.get("radius").getAsInt());
			}
			if (json.has("strokeWidth")) {
				strokeWidth = Math.max(0.5F, Math.min(8.0F, json.get("strokeWidth").getAsFloat()));
			}
			chests = bool(json, "chests", chests);
			trappedChests = bool(json, "trappedChests", trappedChests);
			enderChests = bool(json, "enderChests", enderChests);
			barrels = bool(json, "barrels", barrels);
			shulkers = bool(json, "shulkers", shulkers);
			shulkerDyeColors = bool(json, "shulkerDyeColors", shulkerDyeColors);
			chestColor = color(json, "chestColor", chestColor);
			trappedChestColor = color(json, "trappedChestColor", trappedChestColor);
			enderChestColor = color(json, "enderChestColor", enderChestColor);
			barrelColor = color(json, "barrelColor", barrelColor);
			shulkerColor = color(json, "shulkerColor", shulkerColor);
		} catch (Exception e) {
			CrateGlowClient.LOGGER.warn("Could not read {}; using defaults.", PATH, e);
		}
	}

	public static void save() {
		radius = clampRadius(radius);
		JsonObject json = new JsonObject();
		json.addProperty("enabled", enabled);
		json.addProperty("radius", radius);
		json.addProperty("strokeWidth", strokeWidth);
		json.addProperty("chests", chests);
		json.addProperty("trappedChests", trappedChests);
		json.addProperty("enderChests", enderChests);
		json.addProperty("barrels", barrels);
		json.addProperty("shulkers", shulkers);
		json.addProperty("shulkerDyeColors", shulkerDyeColors);
		json.addProperty("chestColor", chestColor);
		json.addProperty("trappedChestColor", trappedChestColor);
		json.addProperty("enderChestColor", enderChestColor);
		json.addProperty("barrelColor", barrelColor);
		json.addProperty("shulkerColor", shulkerColor);
		try {
			Files.createDirectories(PATH.getParent());
			try (Writer writer = Files.newBufferedWriter(PATH, StandardCharsets.UTF_8)) {
				GSON.toJson(json, writer);
			}
		} catch (IOException e) {
			CrateGlowClient.LOGGER.warn("Could not write {}.", PATH, e);
		}
	}

	private static boolean bool(JsonObject j, String k, boolean d) {
		return j.has(k) ? j.get(k).getAsBoolean() : d;
	}

	private static int color(JsonObject j, String k, int d) {
		return j.has(k) ? j.get(k).getAsInt() & 0xFFFFFF : d;
	}

	public static int clampRadius(int value) {
		return Math.max(MIN_RADIUS, Math.min(MAX_RADIUS, value));
	}
}
