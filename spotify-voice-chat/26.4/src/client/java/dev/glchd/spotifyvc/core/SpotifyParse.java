package dev.glchd.spotifyvc.core;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.net.URLDecoder;

/** Parsers for the macOS AppleScript reply and Spotify Web API JSON. Pure Java, no Minecraft. */
public final class SpotifyParse {
	private SpotifyParse() {
	}

	public static final class Track {
		public String title = "";
		public String artist = "";
		public String album = "";
		public String uri = "";
		public long durationMs;
		public long positionMs;
		public boolean playing;
		public boolean known;
		public int volume = -1;

		public String label() {
			if (!known || title.isEmpty()) {
				return "Nothing playing";
			}
			return artist.isEmpty() ? title : title + " - " + artist;
		}
	}

	/**
	 * AppleScript reply format (fields separated by the ASCII unit separator, 0x1F):
	 * state, name, artist, album, duration(ms), position(s), volume, id
	 * "not running" means the Spotify app is closed.
	 */
	public static Track parseAppleScript(String out) {
		Track t = new Track();
		if (out == null) {
			return t;
		}
		String s = out.trim();
		if (s.isEmpty() || s.equalsIgnoreCase("not running")) {
			return t;
		}
		String[] p = s.split("\u001F", -1);
		if (p.length < 6) {
			// tolerate tab or "|" separated replies
			p = s.contains("\t") ? s.split("\t", -1) : s.split("\\|", -1);
		}
		if (p.length < 6) {
			return t;
		}
		String state = p[0].trim().toLowerCase(Locale.ROOT);
		t.playing = state.equals("playing");
		t.title = p[1].trim();
		t.artist = p[2].trim();
		t.album = p[3].trim();
		t.durationMs = (long) num(p[4]);
		t.positionMs = (long) (num(p[5]) * 1000);
		if (p.length > 6) {
			t.volume = (int) num(p[6]);
		}
		if (p.length > 7) {
			t.uri = p[7].trim();
		}
		t.known = !state.equals("stopped") || !t.title.isEmpty();
		return t;
	}

	private static double num(String s) {
		try {
			return Double.parseDouble(s.trim().replace(',', '.'));
		} catch (Exception e) {
			return 0;
		}
	}

	private static String str(JsonObject o, String k) {
		JsonElement e = o.get(k);
		return e == null || e.isJsonNull() ? "" : e.getAsString();
	}

	private static long lng(JsonObject o, String k) {
		try {
			JsonElement e = o.get(k);
			return e == null || e.isJsonNull() ? 0 : e.getAsLong();
		} catch (Exception e) {
			return 0;
		}
	}

	private static Track fromItem(JsonObject item) {
		Track t = new Track();
		t.title = str(item, "name");
		t.uri = str(item, "uri");
		t.durationMs = lng(item, "duration_ms");
		JsonElement arts = item.get("artists");
		if (arts != null && arts.isJsonArray()) {
			List<String> names = new ArrayList<>();
			for (JsonElement a : arts.getAsJsonArray()) {
				if (a.isJsonObject()) {
					names.add(str(a.getAsJsonObject(), "name"));
				}
			}
			t.artist = String.join(", ", names);
		}
		JsonElement alb = item.get("album");
		if (alb != null && alb.isJsonObject()) {
			t.album = str(alb.getAsJsonObject(), "name");
		}
		t.known = !t.title.isEmpty();
		return t;
	}

	/** Parses GET /v1/me/player/currently-playing (empty body = nothing playing). */
	public static Track parseCurrentlyPlaying(String json) {
		Track t = new Track();
		if (json == null || json.isBlank()) {
			return t;
		}
		try {
			JsonElement root = JsonParser.parseString(json);
			if (!root.isJsonObject()) {
				return t;
			}
			JsonObject o = root.getAsJsonObject();
			JsonElement item = o.get("item");
			if (item != null && item.isJsonObject()) {
				t = fromItem(item.getAsJsonObject());
			}
			t.positionMs = lng(o, "progress_ms");
			JsonElement ip = o.get("is_playing");
			t.playing = ip != null && !ip.isJsonNull() && ip.getAsBoolean();
		} catch (Exception ignored) {
		}
		return t;
	}

	/** Parses GET /v1/search?type=track. */
	public static List<Track> parseSearch(String json) {
		List<Track> out = new ArrayList<>();
		try {
			JsonObject o = JsonParser.parseString(json).getAsJsonObject();
			JsonElement tracks = o.get("tracks");
			if (tracks != null && tracks.isJsonObject()) {
				JsonArray items = tracks.getAsJsonObject().getAsJsonArray("items");
				if (items != null) {
					for (JsonElement e : items) {
						if (e != null && e.isJsonObject()) {
							out.add(fromItem(e.getAsJsonObject()));
						}
					}
				}
			}
		} catch (Exception ignored) {
		}
		return out;
	}

	/** Normalizes user input to a spotify URI: accepts "spotify:track:ID", open.spotify.com links, or returns the text unchanged if not a URI. */
	public static String toUri(String in) {
		if (in == null) {
			return "";
		}
		String s = in.trim();
		if (s.startsWith("spotify:")) {
			return s;
		}
		int i = s.indexOf("open.spotify.com/");
		if (i >= 0) {
			String rest = s.substring(i + "open.spotify.com/".length());
			int q = rest.indexOf('?');
			if (q >= 0) {
				rest = rest.substring(0, q);
			}
			String[] parts = rest.split("/");
			// skip locale prefix like intl-de
			int k = 0;
			if (parts.length > 0 && parts[0].startsWith("intl-")) {
				k = 1;
			}
			if (parts.length >= k + 2) {
				return "spotify:" + parts[k] + ":" + parts[k + 1];
			}
		}
		return s;
	}

	public static boolean isUri(String s) {
		return s != null && s.startsWith("spotify:");
	}

	public static String searchUri(String query) {
		return "spotify:search:" + java.net.URLEncoder.encode(query == null ? "" : query, java.nio.charset.StandardCharsets.UTF_8).replace("+", "%20");
	}

	public static String fmtTime(long ms) {
		long sec = Math.max(0, ms / 1000);
		return (sec / 60) + ":" + String.format(Locale.ROOT, "%02d", sec % 60);
	}

	static String decode(String s) {
		return URLDecoder.decode(s, java.nio.charset.StandardCharsets.UTF_8);
	}
}
