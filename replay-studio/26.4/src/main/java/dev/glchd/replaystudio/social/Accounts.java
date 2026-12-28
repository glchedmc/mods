package dev.glchd.replaystudio.social;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.PosixFilePermission;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Shared connected-accounts store: {@code ~/.saturn/social-accounts.json} (falls back to
 * {@code <game dir>/replaystudio/social-accounts.json} when the home folder isn't writable), so an account connected
 * once works in both Minecraft and Saturn.
 *
 * <p>The file uses Saturn's locked schema ({@code core/socials.js}): {@code {"schemaVersion": 1, "targets": [ ... ]}},
 * one entry per connected account/channel with {@code id}, {@code type}, {@code label}, {@code enabled}, {@code createdAt}
 * and the platform's credential fields ({@code webhookUrl}, {@code accessToken}, {@code refreshToken}, {@code clientId},
 * {@code clientSecret}, {@code privacy}, {@code igUserId}, {@code mediaHost}, {@code handle}, {@code appPassword},
 * {@code subreddit}, {@code url}, {@code authorization}, ...). The file is written with POSIX mode {@code 0600}.
 * Unknown keys and extra targets written by Saturn are preserved on save. Replay Studio's own extras (custom categories,
 * remembered category platforms, media-host settings, Discord bot channels) live in a sibling
 * {@code replaystudio-publish.json} so Saturn can rewrite the shared file without losing them.
 */
public final class Accounts {
	public static final String[] PLATFORMS = {"discord", "youtube", "x", "instagram", "tiktok", "twitch", "bluesky", "reddit", "webhook"};
	public static final String[] LABELS = {"Discord", "YouTube", "X", "Instagram", "TikTok", "Twitch", "Bluesky", "Reddit", "Webhook"};
	private static final SecureRandom RNG = new SecureRandom();

	private static volatile Path gameDir;
	private static volatile Path override;
	private static JsonObject root = new JsonObject();
	private static JsonObject extras = new JsonObject();
	private static long loadedAt = -1;
	private static long extrasLoadedAt = -1;
	private static Path loadedFrom;
	private static boolean dirtyMigration;

	private Accounts() {
	}

	public static void setGameDir(Path dir) {
		gameDir = dir;
	}

	/** Test hook: force a specific file. */
	public static void setOverride(Path file) {
		override = file;
		loadedAt = -1;
		extrasLoadedAt = -1;
	}

	public static Path homeFile() {
		String home = System.getProperty("user.home", "");
		return Path.of(home.isBlank() ? "." : home).resolve(".saturn").resolve("social-accounts.json");
	}

	public static Path fallbackFile() {
		Path g = gameDir;
		return (g == null ? Path.of(".") : g).resolve("replaystudio").resolve("social-accounts.json");
	}

	static boolean writableDir(Path dir) {
		try {
			Files.createDirectories(dir);
			Path probe = dir.resolve(".rs-write-test");
			Files.writeString(probe, "ok");
			Files.deleteIfExists(probe);
			return true;
		} catch (Exception e) {
			return false;
		}
	}

	public static synchronized Path file() {
		if (override != null) return override;
		Path home = homeFile();
		if (Files.exists(home)) return home;
		Path fb = fallbackFile();
		if (Files.exists(fb) && !writableDir(home.getParent())) return fb;
		if (writableDir(home.getParent())) return home;
		return fb;
	}

	static Path extrasFile() {
		Path f = file();
		return f.resolveSibling("replaystudio-publish.json");
	}

	private static JsonArray targets() {
		JsonObject r = root();
		return r.getAsJsonArray("targets");
	}

	public static synchronized JsonObject root() {
		Path f = file();
		try {
			long m = Files.exists(f) ? Files.getLastModifiedTime(f).toMillis() : 0;
			if (m != loadedAt || !f.equals(loadedFrom)) {
				root = Files.exists(f) ? Json.parse(Files.readString(f)) : new JsonObject();
				loadedAt = m;
				loadedFrom = f;
				dirtyMigration = migrateLegacy(root);
			}
		} catch (Exception e) {
			root = new JsonObject();
		}
		if (!root.has("targets") || !root.get("targets").isJsonArray()) root.add("targets", new JsonArray());
		loadExtras();
		return root;
	}

	private static void loadExtras() {
		Path f = extrasFile();
		try {
			long m = Files.exists(f) ? Files.getLastModifiedTime(f).toMillis() : 0;
			if (m != extrasLoadedAt) {
				extras = Files.exists(f) ? Json.parse(Files.readString(f)) : new JsonObject();
				extrasLoadedAt = m;
			}
		} catch (Exception e) {
			extras = new JsonObject();
		}
		// Legacy 1.4.0-dev files kept extras at the top level of the shared file.
		for (String k : new String[] {"customCategories", "categoryPlatforms", "mediahost", "discordSelected"}) {
			if (root.has(k) && !extras.has(k)) {
				extras.add(k, root.get(k));
				dirtyMigration = true;
			}
			root.remove(k);
		}
	}

	/** Converts the older {@code {"accounts": {"youtube": {...}}}} layout into Saturn's {@code targets[]} layout. */
	private static boolean migrateLegacy(JsonObject r) {
		if (!r.has("accounts") || !r.get("accounts").isJsonObject()) return false;
		JsonObject acc = r.getAsJsonObject("accounts");
		if (!r.has("targets") || !r.get("targets").isJsonArray()) r.add("targets", new JsonArray());
		JsonArray t = r.getAsJsonArray("targets");
		for (Map.Entry<String, JsonElement> e : acc.entrySet()) {
			if (!e.getValue().isJsonObject()) continue;
			JsonObject o = e.getValue().getAsJsonObject();
			String p = e.getKey();
			if (p.equals("mediahost")) {
				if (!r.has("mediahost")) r.add("mediahost", Json.parse(o.toString()));
				continue;
			}
			if (p.equals("discord")) {
				JsonArray ch = Json.arr(o, "channels");
				if (ch.size() > 0) {
					for (JsonElement c : ch) if (c.isJsonObject()) t.add(discordTarget(c.getAsJsonObject()));
				} else if (o.has("webhookUrl") || o.has("botToken")) {
					t.add(discordTarget(o));
				}
				if (o.has("selected")) r.add("discordSelected", o.get("selected"));
				continue;
			}
			JsonObject nt = newTarget(p);
			for (Map.Entry<String, JsonElement> k : o.entrySet()) nt.add(k.getKey(), k.getValue());
			t.add(nt);
		}
		r.remove("accounts");
		return true;
	}

	private static JsonObject discordTarget(JsonObject c) {
		JsonObject t = newTarget("discord");
		String name = Json.str(c, "name", "");
		if (!name.isBlank()) {
			t.addProperty("label", name);
			t.addProperty("channelName", name);
		}
		for (String k : new String[] {"webhookUrl", "botToken", "channelId"}) {
			String v = Json.str(c, k, "");
			if (!v.isBlank()) t.addProperty(k, v);
		}
		return t;
	}

	private static JsonObject newTarget(String type) {
		JsonObject t = new JsonObject();
		t.addProperty("id", type + "-" + hex(4));
		t.addProperty("type", type);
		t.addProperty("label", label(type));
		t.addProperty("enabled", true);
		t.addProperty("createdAt", Instant.now().truncatedTo(ChronoUnit.MILLIS).toString());
		return t;
	}

	private static String hex(int bytes) {
		byte[] b = new byte[bytes];
		RNG.nextBytes(b);
		StringBuilder s = new StringBuilder();
		for (byte x : b) s.append(String.format("%02x", x));
		return s.toString();
	}

	private static boolean isType(JsonElement e, String type) {
		return e.isJsonObject() && type.equals(Json.str(e.getAsJsonObject(), "type", ""));
	}

	private static boolean enabled(JsonObject t) {
		JsonElement e = t.get("enabled");
		return e == null || !e.isJsonPrimitive() || !e.getAsJsonPrimitive().isBoolean() || e.getAsBoolean();
	}

	/** First enabled target of this type, else the first target of this type (may be null). */
	private static JsonObject find(String type) {
		JsonObject first = null;
		for (JsonElement e : targets()) {
			if (!isType(e, type)) continue;
			JsonObject t = e.getAsJsonObject();
			if (enabled(t)) return t;
			if (first == null) first = t;
		}
		return first;
	}

	/** The platform's target, created in memory if missing (only written on save if it holds anything). */
	public static synchronized JsonObject get(String platform) {
		if (platform.equals("mediahost")) {
			root();
			if (!extras.has("mediahost") || !extras.get("mediahost").isJsonObject()) extras.add("mediahost", new JsonObject());
			return extras.getAsJsonObject("mediahost");
		}
		JsonObject t = find(platform);
		if (t == null) {
			t = newTarget(platform);
			targets().add(t);
		}
		return t;
	}

	public static synchronized String s(String platform, String key) {
		JsonObject o = get(platform);
		String v = Json.str(o, key, "");
		if (v.isBlank() && platform.equals("webhook") && key.equals("token")) {
			String a = Json.str(o, "authorization", "").trim();
			if (a.regionMatches(true, 0, "Bearer ", 0, 7)) v = a.substring(7).trim();
		}
		if (v.isBlank() && platform.equals("mediahost") && key.equals("url")) {
			// Saturn stores Instagram's public media host on the Instagram target.
			JsonObject ig = find("instagram");
			if (ig != null) v = Json.str(ig, "mediaHost", "");
		}
		if (v.isBlank() && platform.equals("mediahost") && key.equals("mode")) {
			JsonObject ig = find("instagram");
			JsonObject mh = extras.has("mediahost") && extras.get("mediahost").isJsonObject() ? extras.getAsJsonObject("mediahost") : null;
			if (ig != null && !Json.str(ig, "mediaHost", "").isBlank() && (mh == null || Json.str(mh, "url", "").isBlank())) v = "custom";
		}
		return v;
	}

	public static synchronized void set(String platform, String key, String value) {
		JsonObject o = get(platform);
		boolean blank = value == null || value.isBlank();
		if (blank) o.remove(key);
		else o.addProperty(key, value.trim());
		if (platform.equals("webhook") && key.equals("token")) {
			if (blank) o.remove("authorization");
			else o.addProperty("authorization", "Bearer " + value.trim());
		}
	}

	private static boolean meaningful(JsonObject t) {
		for (Map.Entry<String, JsonElement> e : t.entrySet()) {
			switch (e.getKey()) {
				case "id":
				case "type":
				case "label":
				case "enabled":
				case "createdAt":
					continue;
				default:
					if (!e.getValue().isJsonNull() && !(e.getValue().isJsonPrimitive() && e.getValue().getAsString().isBlank())) return true;
			}
		}
		return false;
	}

	private static void writePrivate(Path f, String text) throws Exception {
		Files.createDirectories(f.getParent());
		Path tmp = f.resolveSibling(f.getFileName() + ".part");
		Files.writeString(tmp, text);
		chmod600(tmp);
		Files.move(tmp, f, StandardCopyOption.REPLACE_EXISTING);
		chmod600(f);
	}

	private static void chmod600(Path p) {
		try {
			Files.setPosixFilePermissions(p, EnumSet.of(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE));
		} catch (Exception ignored) {
		}
	}

	public static synchronized void save() {
		Path f = file();
		try {
			JsonObject r = root();
			// Mirror the media-host upload URL onto Instagram's mediaHost so Saturn can use it too.
			if (extras.has("mediahost") && extras.get("mediahost").isJsonObject()) {
				JsonObject mh = extras.getAsJsonObject("mediahost");
				String mode = Json.str(mh, "mode", "").toLowerCase();
				String url = Json.str(mh, "url", "");
				JsonObject ig = find("instagram");
				if (ig != null && mode.equals("custom") && !url.isBlank()) ig.addProperty("mediaHost", url);
			}
			JsonArray keep = new JsonArray();
			for (JsonElement e : r.getAsJsonArray("targets")) {
				if (!e.isJsonObject()) continue;
				JsonObject t = e.getAsJsonObject();
				if (!t.has("id")) t.addProperty("id", Json.str(t, "type", "target") + "-" + hex(4));
				if (!t.has("enabled")) t.addProperty("enabled", true);
				if (!t.has("createdAt")) t.addProperty("createdAt", Instant.now().truncatedTo(ChronoUnit.MILLIS).toString());
				if (meaningful(t)) keep.add(t);
			}
			JsonObject out = new JsonObject();
			out.addProperty("schemaVersion", 1);
			out.add("targets", keep);
			for (Map.Entry<String, JsonElement> e : r.entrySet()) {
				if (!e.getKey().equals("schemaVersion") && !e.getKey().equals("targets") && !e.getKey().equals("accounts")) out.add(e.getKey(), e.getValue());
			}
			root = out;
			writePrivate(f, Json.PRETTY.toJson(out));
			loadedAt = Files.getLastModifiedTime(f).toMillis();
			loadedFrom = f;
			if (!extras.entrySet().isEmpty() || Files.exists(extrasFile())) {
				writePrivate(extrasFile(), Json.PRETTY.toJson(extras));
				extrasLoadedAt = Files.getLastModifiedTime(extrasFile()).toMillis();
			}
			dirtyMigration = false;
		} catch (Exception e) {
			System.err.println("[Replay Studio] could not save social accounts: " + e);
		}
	}

	public static synchronized void disconnect(String platform) {
		if (platform.equals("mediahost")) {
			root();
			extras.remove("mediahost");
			save();
			return;
		}
		JsonArray t = targets();
		JsonArray keep = new JsonArray();
		for (JsonElement e : t) if (!isType(e, platform)) keep.add(e);
		root.add("targets", keep);
		save();
	}

	// ------------------------------------------------------------------ discord channels

	public static final class DiscordChannel {
		public String name = "Discord";
		public String webhookUrl = "";
		public String botToken = "";
		public String channelId = "";

		public boolean usable() {
			return !webhookUrl.isBlank() || (!botToken.isBlank() && !channelId.isBlank());
		}
	}

	public static synchronized List<DiscordChannel> discordChannels() {
		List<DiscordChannel> out = new ArrayList<>();
		for (JsonElement e : targets()) {
			if (!isType(e, "discord")) continue;
			JsonObject o = e.getAsJsonObject();
			if (!enabled(o)) continue;
			DiscordChannel c = new DiscordChannel();
			String name = Json.str(o, "label", "");
			if (name.isBlank() || name.equals("Discord")) {
				String cn = Json.str(o, "channelName", "");
				if (!cn.isBlank()) name = cn;
			}
			c.name = name.isBlank() ? "Discord" : name;
			c.webhookUrl = Json.str(o, "webhookUrl", "");
			c.botToken = Json.str(o, "botToken", "");
			c.channelId = Json.str(o, "channelId", "");
			out.add(c);
		}
		return out;
	}

	public static synchronized void setDiscordChannels(List<DiscordChannel> list) {
		JsonArray old = new JsonArray();
		for (JsonElement e : targets()) if (isType(e, "discord")) old.add(e);
		JsonArray next = new JsonArray();
		boolean inserted = false;
		int i = 0;
		for (JsonElement e : targets()) {
			if (isType(e, "discord")) {
				if (!inserted) {
					for (DiscordChannel c : list) next.add(discordFrom(c, i < old.size() ? old.get(i).getAsJsonObject() : null, i++));
					inserted = true;
				}
				continue;
			}
			next.add(e);
		}
		if (!inserted) for (DiscordChannel c : list) next.add(discordFrom(c, null, i++));
		root.add("targets", next);
		save();
	}

	private static JsonObject discordFrom(DiscordChannel c, JsonObject prev, int idx) {
		JsonObject t = prev != null ? Json.parse(prev.toString()) : newTarget("discord");
		String name = c.name == null ? "" : c.name.trim();
		t.addProperty("label", name.isBlank() ? "Discord" : name);
		if (!name.isBlank() && !name.equals("Discord")) t.addProperty("channelName", name);
		if (c.webhookUrl != null && !c.webhookUrl.isBlank()) t.addProperty("webhookUrl", c.webhookUrl.trim());
		else t.remove("webhookUrl");
		if (c.botToken != null && !c.botToken.isBlank()) t.addProperty("botToken", c.botToken.trim());
		else t.remove("botToken");
		if (c.channelId != null && !c.channelId.isBlank()) t.addProperty("channelId", c.channelId.trim());
		else t.remove("channelId");
		return t;
	}

	public static synchronized int discordSelected() {
		root();
		return (int) Json.num(extras, "discordSelected", 0);
	}

	// ------------------------------------------------------------------ custom categories + defaults

	public static synchronized List<String> customCategories() {
		root();
		List<String> out = new ArrayList<>();
		for (JsonElement e : Json.arr(extras, "customCategories")) {
			if (e.isJsonPrimitive()) out.add(e.getAsString());
		}
		return out;
	}

	public static synchronized void addCustomCategory(String name) {
		String n = name == null ? "" : name.trim();
		if (n.isEmpty()) return;
		List<String> cur = customCategories();
		for (String c : cur) if (c.equalsIgnoreCase(n)) return;
		cur.add(n);
		JsonArray a = new JsonArray();
		cur.forEach(x -> a.add(new com.google.gson.JsonPrimitive(x)));
		extras.add("customCategories", a);
		save();
	}

	/** Remembers which platforms were selected last time for a category. */
	public static synchronized Map<String, Boolean> categoryPlatforms(String category) {
		root();
		Map<String, Boolean> out = new LinkedHashMap<>();
		JsonObject cp = extras.has("categoryPlatforms") && extras.get("categoryPlatforms").isJsonObject() ? extras.getAsJsonObject("categoryPlatforms") : null;
		if (cp == null || !cp.has(category) || !cp.get(category).isJsonArray()) return out;
		for (JsonElement e : cp.getAsJsonArray(category)) if (e.isJsonPrimitive()) out.put(e.getAsString(), true);
		return out;
	}

	public static synchronized void saveCategoryPlatforms(String category, List<String> platforms) {
		root();
		if (!extras.has("categoryPlatforms") || !extras.get("categoryPlatforms").isJsonObject()) extras.add("categoryPlatforms", new JsonObject());
		JsonArray a = new JsonArray();
		platforms.forEach(x -> a.add(new com.google.gson.JsonPrimitive(x)));
		extras.getAsJsonObject("categoryPlatforms").add(category, a);
		save();
	}

	/** True when the platform has enough saved credentials to attempt a post. */
	public static synchronized boolean connected(String p) {
		switch (p) {
			case "discord":
				for (DiscordChannel c : discordChannels()) if (c.usable()) return true;
				return false;
			case "youtube":
				return !s(p, "refreshToken").isBlank() || !s(p, "accessToken").isBlank();
			case "x":
				return !s(p, "accessToken").isBlank() || (!s(p, "apiKey").isBlank() && !s(p, "accessTokenSecret").isBlank());
			case "instagram":
				return !s(p, "accessToken").isBlank() && !s(p, "igUserId").isBlank();
			case "tiktok":
			case "twitch":
				return !s(p, "accessToken").isBlank() || !s(p, "refreshToken").isBlank();
			case "bluesky":
				return !s(p, "handle").isBlank() && !s(p, "appPassword").isBlank();
			case "reddit":
				return !s(p, "refreshToken").isBlank() || !s(p, "accessToken").isBlank();
			case "webhook":
				return !s(p, "url").isBlank();
			default:
				return false;
		}
	}

	public static String label(String p) {
		for (int i = 0; i < PLATFORMS.length; i++) if (PLATFORMS[i].equals(p)) return LABELS[i];
		return p;
	}
}
