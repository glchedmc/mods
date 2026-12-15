package dev.glchd.skinchanger;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.client.Minecraft;

/**
 * Talks to Mojang: fetch any player's skin, and change your own skin / cape through the official Minecraft Services API
 * (the same endpoints the launcher and SkinShuffle use), with the game's own session token.
 * The token is only ever put in the Authorization header: it is never logged, stored, or put in an error message.
 */
public final class MojangApi {
	public static final String SKIN_URL = "https://api.minecraftservices.com/minecraft/profile/skins";
	public static final String PROFILE_URL = "https://api.minecraftservices.com/minecraft/profile";
	public static final String CAPE_URL = "https://api.minecraftservices.com/minecraft/profile/capes/active";

	public record Response(int status, byte[] body) {
		public String text() {
			return new String(body, StandardCharsets.UTF_8);
		}
	}

	/** The HTTP layer, swappable so the game test can check requests without a real account. */
	public interface Transport {
		Response send(String method, String url, Map<String, String> headers, byte[] body) throws IOException;
	}

	public static final Transport REAL = (method, url, headers, body) -> {
		HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).followRedirects(HttpClient.Redirect.NORMAL).build();
		HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(25));
		headers.forEach(b::header);
		b.method(method, body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofByteArray(body));
		try {
			HttpResponse<byte[]> r = client.send(b.build(), HttpResponse.BodyHandlers.ofByteArray());
			return new Response(r.statusCode(), r.body());
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new IOException("interrupted");
		}
	};

	public static volatile Transport transport = REAL;

	private MojangApi() {
	}

	public static final class ApiException extends Exception {
		public final int status;

		public ApiException(int status, String friendly) {
			super(friendly);
			this.status = status;
		}
	}

	private static String token() {
		return Minecraft.getInstance().getUser().getAccessToken();
	}

	private static Map<String, String> auth() {
		Map<String, String> h = new LinkedHashMap<>();
		h.put("Authorization", "Bearer " + token());
		h.put("User-Agent", "SkinChanger/1.0 (Minecraft mod)");
		return h;
	}

	/** Friendly message for an HTTP error (never contains the token). */
	public static String explain(int status, String what) {
		return switch (status) {
			case 401, 403 -> "Mojang said your login isn't valid for this (" + status + "). Restart the Minecraft launcher, sign in again, and retry. Offline/cracked accounts can't change skins.";
			case 429 -> "Mojang limits how often you can change your skin. Wait about a minute, then press " + what + " again.";
			case 400 -> "Mojang rejected the image (" + status + "). Skins must be 64x64 or 64x32 PNGs.";
			case 404 -> "Mojang couldn't find that (" + status + ").";
			default -> status >= 500 ? "Mojang's servers had a problem (" + status + "). Try again in a bit." : "Mojang answered with error " + status + ".";
		};
	}

	/** Builds the multipart body: field "variant" (classic|slim) and field "file" (the PNG). */
	public static byte[] multipart(String boundary, String variant, byte[] png) {
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		String head = "--" + boundary + "\r\n"
			+ "Content-Disposition: form-data; name=\"variant\"\r\n\r\n"
			+ variant + "\r\n"
			+ "--" + boundary + "\r\n"
			+ "Content-Disposition: form-data; name=\"file\"; filename=\"skin.png\"\r\n"
			+ "Content-Type: image/png\r\n\r\n";
		out.writeBytes(head.getBytes(StandardCharsets.UTF_8));
		out.writeBytes(png);
		out.writeBytes(("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));
		return out.toByteArray();
	}

	/** Changes your real skin. Blocking: call off the render thread. */
	public static void uploadSkin(int[] px, boolean slim) throws ApiException {
		byte[] png;
		try {
			png = SkinImage.png(px);
		} catch (IOException e) {
			throw new ApiException(0, "Couldn't make the PNG: " + e.getMessage());
		}
		String boundary = "----SkinChanger" + UUID.randomUUID().toString().replace("-", "");
		Map<String, String> h = auth();
		h.put("Content-Type", "multipart/form-data; boundary=" + boundary);
		Response r;
		try {
			r = transport.send("POST", SKIN_URL, h, multipart(boundary, slim ? "slim" : "classic", png));
		} catch (IOException e) {
			throw new ApiException(0, "Couldn't reach Mojang. Check your internet connection.");
		}
		if (r.status() / 100 != 2) {
			throw new ApiException(r.status(), explain(r.status(), "Apply"));
		}
	}

	public record Cape(String id, String alias, boolean active) {
	}

	public static List<Cape> capes() throws ApiException {
		Response r;
		try {
			r = transport.send("GET", PROFILE_URL, auth(), null);
		} catch (IOException e) {
			throw new ApiException(0, "Couldn't reach Mojang. Check your internet connection.");
		}
		if (r.status() / 100 != 2) {
			throw new ApiException(r.status(), explain(r.status(), "Load my capes"));
		}
		List<Cape> out = new ArrayList<>();
		try {
			JsonObject o = JsonParser.parseString(r.text()).getAsJsonObject();
			JsonArray arr = o.has("capes") ? o.getAsJsonArray("capes") : new JsonArray();
			for (JsonElement e : arr) {
				JsonObject c = e.getAsJsonObject();
				out.add(new Cape(c.get("id").getAsString(), c.has("alias") ? c.get("alias").getAsString() : "Cape", c.has("state") && "ACTIVE".equals(c.get("state").getAsString())));
			}
		} catch (Exception e) {
			throw new ApiException(0, "Mojang's answer didn't make sense.");
		}
		return out;
	}

	/** Shows one of your own capes (id) or hides your cape (null). */
	public static void setCape(String capeId) throws ApiException {
		Response r;
		try {
			Map<String, String> h = auth();
			if (capeId == null) {
				r = transport.send("DELETE", CAPE_URL, h, null);
			} else {
				h.put("Content-Type", "application/json");
				r = transport.send("PUT", CAPE_URL, h, ("{\"capeId\":\"" + capeId.replaceAll("[^0-9a-fA-F-]", "") + "\"}").getBytes(StandardCharsets.UTF_8));
			}
		} catch (IOException e) {
			throw new ApiException(0, "Couldn't reach Mojang. Check your internet connection.");
		}
		if (r.status() / 100 != 2) {
			throw new ApiException(r.status(), explain(r.status(), "the cape button"));
		}
	}

	public record Fetched(String name, int[] pixels, boolean slim) {
	}

	/** Any player's current skin, by name (or your own by UUID). Public endpoints, no token. */
	public static Fetched fetchByName(String name) throws ApiException {
		name = name.trim();
		if (!name.matches("[A-Za-z0-9_]{1,16}")) {
			throw new ApiException(0, "That isn't a valid Minecraft name.");
		}
		Response r = get("https://api.mojang.com/users/profiles/minecraft/" + name);
		if (r.status() == 404 || r.status() == 204) {
			throw new ApiException(404, "No Minecraft account is called " + name + ".");
		}
		if (r.status() / 100 != 2) {
			throw new ApiException(r.status(), explain(r.status(), "Fetch"));
		}
		JsonObject o = JsonParser.parseString(r.text()).getAsJsonObject();
		return fetchById(o.get("id").getAsString(), o.get("name").getAsString());
	}

	public static Fetched fetchById(String undashedId, String name) throws ApiException {
		Response r = get("https://sessionserver.mojang.com/session/minecraft/profile/" + undashedId.replace("-", ""));
		if (r.status() / 100 != 2) {
			throw new ApiException(r.status(), explain(r.status(), "Fetch"));
		}
		JsonObject prof = JsonParser.parseString(r.text()).getAsJsonObject();
		String realName = prof.has("name") ? prof.get("name").getAsString() : name;
		for (JsonElement e : prof.getAsJsonArray("properties")) {
			JsonObject p = e.getAsJsonObject();
			if (!"textures".equals(p.get("name").getAsString())) {
				continue;
			}
			JsonObject tex = JsonParser.parseString(new String(Base64.getDecoder().decode(p.get("value").getAsString()), StandardCharsets.UTF_8)).getAsJsonObject().getAsJsonObject("textures");
			if (tex == null || !tex.has("SKIN")) {
				break;
			}
			JsonObject skin = tex.getAsJsonObject("SKIN");
			String url = skin.get("url").getAsString().replace("http://", "https://");
			boolean slim = skin.has("metadata") && skin.getAsJsonObject("metadata").has("model") && "slim".equals(skin.getAsJsonObject("metadata").get("model").getAsString());
			Response img = get(url);
			if (img.status() / 100 != 2) {
				throw new ApiException(img.status(), "Couldn't download the skin image (" + img.status() + ").");
			}
			try {
				return new Fetched(realName, SkinImage.read(img.body()), slim);
			} catch (IOException ex) {
				throw new ApiException(0, "The skin image was broken: " + ex.getMessage());
			}
		}
		throw new ApiException(0, realName + " uses a default skin (Steve/Alex), so there's no skin file to fetch.");
	}

	private static Response get(String url) throws ApiException {
		try {
			Map<String, String> h = new LinkedHashMap<>();
			h.put("User-Agent", "SkinChanger/1.0 (Minecraft mod)");
			return transport.send("GET", url, h, null);
		} catch (IOException e) {
			throw new ApiException(0, "Couldn't reach Mojang. Check your internet connection.");
		}
	}
}
