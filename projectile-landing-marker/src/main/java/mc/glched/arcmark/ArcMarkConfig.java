package mc.glched.arcmark;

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

public final class ArcMarkConfig {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final Path PATH = FabricLoader.getInstance().getConfigDir().resolve("arc-mark.json");

	public static boolean enabled = true;
	public static boolean showArc = true;
	/** Predict the shot you are aiming / holding. */
	public static boolean showAimed = true;
	/** Predict projectiles already flying (yours and everyone else's). */
	public static boolean showInFlight = true;
	/** Mark entity hits in their own colour. */
	public static boolean highlightEntityHits = true;
	public static int aimColor = 0xFFC14D;
	public static int flightColor = 0x44DDFF;
	public static int entityColor = 0xFF6B6B;
	/** 0.1..1 opacity of the arc line. */
	public static float arcOpacity = 0.4f;
	public static float arcWidth = 1.5f;
	/** Landing marker size multiplier. */
	public static float markerScale = 1.0f;

	private ArcMarkConfig() {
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
			enabled = bool(json, "enabled", enabled);
			showArc = bool(json, "showArc", showArc);
			showAimed = bool(json, "showAimed", showAimed);
			showInFlight = bool(json, "showInFlight", showInFlight);
			highlightEntityHits = bool(json, "highlightEntityHits", highlightEntityHits);
			aimColor = integer(json, "aimColor", aimColor) & 0xFFFFFF;
			flightColor = integer(json, "flightColor", flightColor) & 0xFFFFFF;
			entityColor = integer(json, "entityColor", entityColor) & 0xFFFFFF;
			arcOpacity = Math.max(0.1f, Math.min(1f, flt(json, "arcOpacity", arcOpacity)));
			arcWidth = Math.max(0.5f, Math.min(5f, flt(json, "arcWidth", arcWidth)));
			markerScale = Math.max(0.5f, Math.min(3f, flt(json, "markerScale", markerScale)));
		} catch (Exception e) {
			ArcMarkClient.LOGGER.warn("Could not read {}; using defaults.", PATH, e);
		}
	}

	private static boolean bool(JsonObject j, String k, boolean d) {
		return j.has(k) ? j.get(k).getAsBoolean() : d;
	}

	private static int integer(JsonObject j, String k, int d) {
		return j.has(k) ? j.get(k).getAsInt() : d;
	}

	private static float flt(JsonObject j, String k, float d) {
		return j.has(k) ? j.get(k).getAsFloat() : d;
	}

	public static void save() {
		JsonObject json = new JsonObject();
		json.addProperty("enabled", enabled);
		json.addProperty("showArc", showArc);
		json.addProperty("showAimed", showAimed);
		json.addProperty("showInFlight", showInFlight);
		json.addProperty("highlightEntityHits", highlightEntityHits);
		json.addProperty("aimColor", aimColor);
		json.addProperty("flightColor", flightColor);
		json.addProperty("entityColor", entityColor);
		json.addProperty("arcOpacity", arcOpacity);
		json.addProperty("arcWidth", arcWidth);
		json.addProperty("markerScale", markerScale);
		try {
			Files.createDirectories(PATH.getParent());
			try (Writer writer = Files.newBufferedWriter(PATH, StandardCharsets.UTF_8)) {
				GSON.toJson(json, writer);
			}
		} catch (IOException e) {
			ArcMarkClient.LOGGER.warn("Could not write {}.", PATH, e);
		}
	}
}
