package dev.glchd.modhub.getmods;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;

/**
 * CurseForge Core API (api.curseforge.com/v1). It needs an API key; CurseForge gives them out free to each developer
 * through console.curseforge.com, and their terms don't allow sharing one key, so Get Mods uses the key you paste in Settings.
 */
public final class CurseForgeClient {
	public static final int MINECRAFT = 432;
	public static final int CLASS_MODS = 6;
	public static final int FABRIC = 4;

	private CurseForgeClient() {
	}

	public static boolean hasKey() {
		return !GetModsConfig.get().curseforgeKey.isBlank();
	}

	private static String get(String path) throws IOException {
		if (!hasKey()) {
			throw new IOException("Add your CurseForge API key in Get Mods > Settings first");
		}
		try {
			return Http.get(GetModsConfig.CURSEFORGE + path, Map.of("Accept", "application/json", "x-api-key", GetModsConfig.get().curseforgeKey.trim()));
		} catch (Http.HttpError e) {
			if (e.status == 401 || e.status == 403) {
				throw new IOException("CurseForge rejected the API key (HTTP " + e.status + "). Check it in Settings.");
			}
			throw e;
		}
	}

	private static String s(JsonObject o, String k) {
		JsonElement e = o.get(k);
		return e == null || e.isJsonNull() ? "" : e.getAsString();
	}

	static ModResult parseMod(JsonObject m) {
		String author = "";
		JsonArray authors = m.getAsJsonArray("authors");
		if (authors != null && !authors.isEmpty()) {
			author = s(authors.get(0).getAsJsonObject(), "name");
		}
		String icon = null;
		if (m.has("logo") && m.get("logo").isJsonObject()) {
			icon = s(m.getAsJsonObject("logo"), "thumbnailUrl");
		}
		String page = m.has("links") && m.get("links").isJsonObject() ? s(m.getAsJsonObject("links"), "websiteUrl") : "";
		if (page.isEmpty()) {
			page = "https://www.curseforge.com/minecraft/mc-mods/" + s(m, "slug");
		}
		ModResult r = new ModResult("CurseForge", s(m, "id"), s(m, "slug"), s(m, "name"), author,
			m.has("downloadCount") ? m.get("downloadCount").getAsLong() : 0, s(m, "summary"), icon == null || icon.isEmpty() ? null : icon, page);
		JsonElement allow = m.get("allowModDistribution");
		r.thirdPartyAllowed = allow == null || allow.isJsonNull() || allow.getAsBoolean();
		return r;
	}

	public static List<ModResult> search(String query, String mc) throws IOException {
		String path = "/mods/search?gameId=" + MINECRAFT + "&classId=" + CLASS_MODS + "&modLoaderType=" + FABRIC + "&gameVersion=" + Http.enc(mc)
			+ "&sortField=2&sortOrder=desc&pageSize=20&searchFilter=" + Http.enc(query);
		JsonObject o = JsonParser.parseString(get(path)).getAsJsonObject();
		List<ModResult> out = new ArrayList<>();
		for (JsonElement e : o.getAsJsonArray("data")) {
			out.add(parseMod(e.getAsJsonObject()));
		}
		return out;
	}

	public static ModResult mod(String id) throws IOException {
		return parseMod(JsonParser.parseString(get("/mods/" + Http.enc(id))).getAsJsonObject().getAsJsonObject("data"));
	}

	public record CfFile(String id, String fileName, String displayName, @Nullable String downloadUrl, long size, @Nullable String sha1, List<String> requiredMods) {
	}

	/** Newest available Fabric file for this Minecraft version (releases first), or null. */
	public static @Nullable CfFile latestFile(String modId, String mc) throws IOException {
		JsonObject o = JsonParser.parseString(get("/mods/" + Http.enc(modId) + "/files?gameVersion=" + Http.enc(mc) + "&modLoaderType=" + FABRIC + "&pageSize=50")).getAsJsonObject();
		JsonObject best = null;
		int bestType = 9;
		String bestDate = "";
		for (JsonElement e : o.getAsJsonArray("data")) {
			JsonObject f = e.getAsJsonObject();
			if (f.has("isAvailable") && !f.get("isAvailable").getAsBoolean()) {
				continue;
			}
			int type = f.has("releaseType") ? f.get("releaseType").getAsInt() : 1; // 1 release, 2 beta, 3 alpha
			String date = s(f, "fileDate");
			if (best == null || type < bestType || (type == bestType && date.compareTo(bestDate) > 0)) {
				best = f;
				bestType = type;
				bestDate = date;
			}
		}
		if (best == null) {
			return null;
		}
		String sha1 = null;
		if (best.has("hashes")) {
			for (JsonElement he : best.getAsJsonArray("hashes")) {
				JsonObject h = he.getAsJsonObject();
				if (h.get("algo").getAsInt() == 1) {
					sha1 = s(h, "value");
				}
			}
		}
		List<String> req = new ArrayList<>();
		if (best.has("dependencies")) {
			for (JsonElement de : best.getAsJsonArray("dependencies")) {
				JsonObject d = de.getAsJsonObject();
				if (d.get("relationType").getAsInt() == 3) { // RequiredDependency
					req.add(s(d, "modId"));
				}
			}
		}
		String dl = s(best, "downloadUrl");
		return new CfFile(s(best, "id"), s(best, "fileName"), s(best, "displayName"), dl.isEmpty() ? null : dl,
			best.has("fileLength") ? best.get("fileLength").getAsLong() : 0, sha1, req);
	}
}
