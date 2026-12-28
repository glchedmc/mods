package dev.glchd.replaystudio.social;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

/** Tiny Gson helpers shared by the social publishers (Gson ships with Minecraft). */
public final class Json {
	public static final Gson PRETTY = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
	public static final Gson COMPACT = new GsonBuilder().disableHtmlEscaping().create();

	private Json() {
	}

	public static JsonObject parse(String s) {
		try {
			JsonElement e = new JsonParser().parse(s == null ? "" : s);
			return e.isJsonObject() ? e.getAsJsonObject() : new JsonObject();
		} catch (Exception e) {
			return new JsonObject();
		}
	}

	public static String str(JsonObject o, String key, String def) {
		if (o == null) return def;
		JsonElement e = o.get(key);
		if (e == null || e.isJsonNull()) return def;
		try {
			return e.isJsonPrimitive() ? e.getAsString() : e.toString();
		} catch (Exception ex) {
			return def;
		}
	}

	/** Nested lookup: path(o, "data", "upload_url"). */
	public static String path(JsonObject o, String... keys) {
		JsonElement e = o;
		for (String k : keys) {
			if (e == null || !e.isJsonObject()) return "";
			e = e.getAsJsonObject().get(k);
		}
		if (e == null || e.isJsonNull()) return "";
		return e.isJsonPrimitive() ? e.getAsString() : e.toString();
	}

	public static long num(JsonObject o, String key, long def) {
		try {
			JsonElement e = o.get(key);
			return e == null || e.isJsonNull() ? def : e.getAsLong();
		} catch (Exception e) {
			return def;
		}
	}

	public static boolean bool(JsonObject o, String key, boolean def) {
		try {
			JsonElement e = o.get(key);
			return e == null || e.isJsonNull() ? def : e.getAsBoolean();
		} catch (Exception e) {
			return def;
		}
	}

	public static JsonArray arr(JsonObject o, String key) {
		JsonElement e = o == null ? null : o.get(key);
		return e != null && e.isJsonArray() ? e.getAsJsonArray() : new JsonArray();
	}

	public static String enc(String s) {
		return URLEncoder.encode(s == null ? "" : s, StandardCharsets.UTF_8).replace("+", "%20");
	}

	/** Short human-readable error from an API response body. */
	public static String errorText(int status, String body) {
		JsonObject o = parse(body);
		String msg = "";
		for (String k : new String[] {"error_description", "message", "detail", "title"}) {
			String v = str(o, k, "");
			if (!v.isBlank() && !v.startsWith("{")) {
				msg = v;
				break;
			}
		}
		if (msg.isBlank()) msg = path(o, "error", "message");
		if (msg.isBlank()) {
			String e = str(o, "error", "");
			if (!e.startsWith("{")) msg = e;
		}
		if (msg.isBlank() && body != null) msg = body.strip();
		if (msg.length() > 160) msg = msg.substring(0, 160) + "...";
		return "HTTP " + status + (msg.isBlank() ? "" : ": " + msg);
	}
}
