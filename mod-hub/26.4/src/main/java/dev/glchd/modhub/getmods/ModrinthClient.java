package dev.glchd.modhub.getmods;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;

/** Modrinth public API v2 (no key). Docs: docs.modrinth.com/api */
public final class ModrinthClient {
	private ModrinthClient() {
	}

	public record Version(String id, String projectId, String number, String type, String url, String fileName, @Nullable String sha512, @Nullable String sha1, long size,
		List<String[]> required) {
	}

	static String s(JsonObject o, String k) {
		JsonElement e = o.get(k);
		return e == null || e.isJsonNull() ? "" : e.getAsString();
	}

	public static List<ModResult> search(String query, String mc) throws IOException {
		String facets = "[[\"categories:fabric\"],[\"versions:" + mc + "\"],[\"project_type:mod\"]]";
		String url = GetModsConfig.MODRINTH + "/search?limit=20&index=" + (query.isBlank() ? "downloads" : "relevance") + "&query=" + Http.enc(query) + "&facets=" + Http.enc(facets);
		JsonObject o = JsonParser.parseString(Http.get(url)).getAsJsonObject();
		List<ModResult> out = new ArrayList<>();
		for (JsonElement e : o.getAsJsonArray("hits")) {
			JsonObject h = e.getAsJsonObject();
			String slug = s(h, "slug");
			out.add(new ModResult("Modrinth", s(h, "project_id"), slug, s(h, "title"), s(h, "author"),
				h.has("downloads") ? h.get("downloads").getAsLong() : 0, s(h, "description"),
				s(h, "icon_url").isEmpty() ? null : s(h, "icon_url"), "https://modrinth.com/mod/" + slug));
		}
		return out;
	}

	static Version parseVersion(JsonObject v) {
		JsonArray files = v.getAsJsonArray("files");
		JsonObject file = null;
		for (JsonElement fe : files) {
			if (fe.getAsJsonObject().has("primary") && fe.getAsJsonObject().get("primary").getAsBoolean()) {
				file = fe.getAsJsonObject();
			}
		}
		if (file == null && !files.isEmpty()) {
			file = files.get(0).getAsJsonObject();
		}
		List<String[]> req = new ArrayList<>();
		if (v.has("dependencies")) {
			for (JsonElement de : v.getAsJsonArray("dependencies")) {
				JsonObject d = de.getAsJsonObject();
				if ("required".equals(s(d, "dependency_type"))) {
					req.add(new String[] {s(d, "project_id"), s(d, "version_id")});
				}
			}
		}
		String sha512 = null, sha1 = null, url = "", name = "";
		long size = 0;
		if (file != null) {
			JsonObject hs = file.getAsJsonObject("hashes");
			sha512 = hs != null && hs.has("sha512") ? hs.get("sha512").getAsString() : null;
			sha1 = hs != null && hs.has("sha1") ? hs.get("sha1").getAsString() : null;
			url = s(file, "url");
			name = s(file, "filename");
			size = file.has("size") ? file.get("size").getAsLong() : 0;
		}
		return new Version(s(v, "id"), s(v, "project_id"), s(v, "version_number"), s(v, "version_type"), url, name, sha512, sha1, size, req);
	}

	/** Newest Fabric build for this Minecraft version (releases first), or null. */
	public static @Nullable Version latest(String project, String mc) throws IOException {
		String url = GetModsConfig.MODRINTH + "/project/" + Http.enc(project) + "/version?loaders=" + Http.enc("[\"fabric\"]") + "&game_versions=" + Http.enc("[\"" + mc + "\"]");
		JsonArray arr = JsonParser.parseString(Http.get(url)).getAsJsonArray();
		JsonObject pick = null;
		for (JsonElement e : arr) {
			if ("release".equals(s(e.getAsJsonObject(), "version_type"))) {
				pick = e.getAsJsonObject();
				break;
			}
		}
		if (pick == null && !arr.isEmpty()) {
			pick = arr.get(0).getAsJsonObject();
		}
		return pick == null ? null : parseVersion(pick);
	}

	public static Version version(String id) throws IOException {
		return parseVersion(JsonParser.parseString(Http.get(GetModsConfig.MODRINTH + "/version/" + Http.enc(id))).getAsJsonObject());
	}

	/** project id -> {slug, title} */
	public static Map<String, String[]> projects(Collection<String> ids) throws IOException {
		Map<String, String[]> out = new HashMap<>();
		if (ids.isEmpty()) {
			return out;
		}
		JsonArray q = new JsonArray();
		ids.forEach(q::add);
		JsonArray arr = JsonParser.parseString(Http.get(GetModsConfig.MODRINTH + "/projects?ids=" + Http.enc(q.toString()))).getAsJsonArray();
		for (JsonElement e : arr) {
			JsonObject p = e.getAsJsonObject();
			out.put(s(p, "id"), new String[] {s(p, "slug"), s(p, "title")});
		}
		return out;
	}

	/** sha512 -> the Modrinth version that file belongs to (files Modrinth doesn't know are left out). */
	public static Map<String, Version> identify(List<String> sha512s) throws IOException {
		Map<String, Version> out = new HashMap<>();
		if (sha512s.isEmpty()) {
			return out;
		}
		JsonObject body = new JsonObject();
		JsonArray hs = new JsonArray();
		sha512s.forEach(hs::add);
		body.add("hashes", hs);
		body.addProperty("algorithm", "sha512");
		JsonObject o = JsonParser.parseString(Http.postJson(GetModsConfig.MODRINTH + "/version_files", body.toString(), Map.of())).getAsJsonObject();
		for (Map.Entry<String, JsonElement> en : o.entrySet()) {
			out.put(en.getKey(), parseVersion(en.getValue().getAsJsonObject()));
		}
		return out;
	}

	/** sha512 -> newest Fabric version for this Minecraft version (Modrinth's version_files/update endpoint). */
	public static Map<String, Version> updates(List<String> sha512s, String mc) throws IOException {
		Map<String, Version> out = new HashMap<>();
		if (sha512s.isEmpty()) {
			return out;
		}
		JsonObject body = new JsonObject();
		JsonArray hs = new JsonArray();
		sha512s.forEach(hs::add);
		body.add("hashes", hs);
		body.addProperty("algorithm", "sha512");
		JsonArray loaders = new JsonArray();
		loaders.add("fabric");
		body.add("loaders", loaders);
		JsonArray gv = new JsonArray();
		gv.add(mc);
		body.add("game_versions", gv);
		JsonObject o = JsonParser.parseString(Http.postJson(GetModsConfig.MODRINTH + "/version_files/update", body.toString(), Map.of())).getAsJsonObject();
		for (Map.Entry<String, JsonElement> en : o.entrySet()) {
			out.put(en.getKey(), parseVersion(en.getValue().getAsJsonObject()));
		}
		return out;
	}
}
