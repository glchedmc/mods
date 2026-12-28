package dev.glchd.discordvc.core;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Builds and reads Discord RPC JSON payloads (pure, unit tested). */
public final class RpcMessages {
	private RpcMessages() {
	}

	public static String nonce() {
		return UUID.randomUUID().toString();
	}

	public static String handshake(String clientId) {
		JsonObject o = new JsonObject();
		o.addProperty("v", 1);
		o.addProperty("client_id", clientId);
		return o.toString();
	}

	public static String command(String cmd, JsonObject args, String nonce) {
		JsonObject o = new JsonObject();
		o.addProperty("cmd", cmd);
		o.add("args", args == null ? new JsonObject() : args);
		o.addProperty("nonce", nonce);
		return o.toString();
	}

	public static String authorize(String clientId, String nonce) {
		JsonObject a = new JsonObject();
		a.addProperty("client_id", clientId);
		JsonArray scopes = new JsonArray();
		scopes.add("rpc");
		scopes.add("rpc.voice.read");
		scopes.add("rpc.voice.write");
		a.add("scopes", scopes);
		return command("AUTHORIZE", a, nonce);
	}

	public static String authenticate(String token, String nonce) {
		JsonObject a = new JsonObject();
		a.addProperty("access_token", token);
		return command("AUTHENTICATE", a, nonce);
	}

	public static String subscribe(String evt, String channelId, String nonce) {
		JsonObject o = new JsonObject();
		o.addProperty("cmd", "SUBSCRIBE");
		o.addProperty("evt", evt);
		JsonObject a = new JsonObject();
		if (channelId != null) {
			a.addProperty("channel_id", channelId);
		}
		o.add("args", a);
		o.addProperty("nonce", nonce);
		return o.toString();
	}

	public static String unsubscribe(String evt, String channelId, String nonce) {
		JsonObject o = new JsonObject();
		o.addProperty("cmd", "UNSUBSCRIBE");
		o.addProperty("evt", evt);
		JsonObject a = new JsonObject();
		if (channelId != null) {
			a.addProperty("channel_id", channelId);
		}
		o.add("args", a);
		o.addProperty("nonce", nonce);
		return o.toString();
	}

	public static String setMute(boolean mute, String nonce) {
		JsonObject a = new JsonObject();
		a.addProperty("mute", mute);
		return command("SET_VOICE_SETTINGS", a, nonce);
	}

	public static String setDeaf(boolean deaf, String nonce) {
		JsonObject a = new JsonObject();
		a.addProperty("deaf", deaf);
		return command("SET_VOICE_SETTINGS", a, nonce);
	}

	public static String setInputVolume(double v, String nonce) {
		JsonObject a = new JsonObject();
		JsonObject in = new JsonObject();
		in.addProperty("volume", Math.max(0, Math.min(100, v)));
		a.add("input", in);
		return command("SET_VOICE_SETTINGS", a, nonce);
	}

	public static String setOutputVolume(double v, String nonce) {
		JsonObject a = new JsonObject();
		JsonObject out = new JsonObject();
		out.addProperty("volume", Math.max(0, Math.min(200, v)));
		a.add("output", out);
		return command("SET_VOICE_SETTINGS", a, nonce);
	}

	public static String setInputDevice(String id, String nonce) {
		JsonObject a = new JsonObject();
		JsonObject in = new JsonObject();
		in.addProperty("device_id", id);
		a.add("input", in);
		return command("SET_VOICE_SETTINGS", a, nonce);
	}

	public static String setOutputDevice(String id, String nonce) {
		JsonObject a = new JsonObject();
		JsonObject out = new JsonObject();
		out.addProperty("device_id", id);
		a.add("output", out);
		return command("SET_VOICE_SETTINGS", a, nonce);
	}

	public static JsonObject parse(String json) {
		try {
			JsonElement e = JsonParser.parseString(json);
			return e.isJsonObject() ? e.getAsJsonObject() : new JsonObject();
		} catch (Exception ex) {
			return new JsonObject();
		}
	}

	public static String str(JsonObject o, String key) {
		if (o == null || !o.has(key) || o.get(key).isJsonNull()) {
			return null;
		}
		try {
			return o.get(key).getAsString();
		} catch (Exception e) {
			return null;
		}
	}

	public static JsonObject obj(JsonObject o, String key) {
		if (o == null || !o.has(key) || !o.get(key).isJsonObject()) {
			return null;
		}
		return o.getAsJsonObject(key);
	}

	public static boolean bool(JsonObject o, String key, boolean def) {
		try {
			return o != null && o.has(key) && !o.get(key).isJsonNull() ? o.get(key).getAsBoolean() : def;
		} catch (Exception e) {
			return def;
		}
	}

	public static double num(JsonObject o, String key, double def) {
		try {
			return o != null && o.has(key) && !o.get(key).isJsonNull() ? o.get(key).getAsDouble() : def;
		} catch (Exception e) {
			return def;
		}
	}

	public record Device(String id, String name) {
	}

	/** Snapshot of Discord voice settings. */
	public static final class VoiceSettings {
		public boolean mute;
		public boolean deaf;
		public double inputVolume = 100;
		public double outputVolume = 100;
		public String inputDevice = "";
		public String outputDevice = "";
		public String mode = "";
		public final List<Device> inputDevices = new ArrayList<>();
		public final List<Device> outputDevices = new ArrayList<>();

		public static VoiceSettings from(JsonObject data) {
			VoiceSettings v = new VoiceSettings();
			if (data == null) {
				return v;
			}
			v.mute = bool(data, "mute", false);
			v.deaf = bool(data, "deaf", false);
			JsonObject in = obj(data, "input");
			JsonObject out = obj(data, "output");
			if (in != null) {
				v.inputVolume = num(in, "volume", 100);
				v.inputDevice = str(in, "device_id") == null ? "" : str(in, "device_id");
				devices(in, v.inputDevices);
			}
			if (out != null) {
				v.outputVolume = num(out, "volume", 100);
				v.outputDevice = str(out, "device_id") == null ? "" : str(out, "device_id");
				devices(out, v.outputDevices);
			}
			JsonObject mode = obj(data, "mode");
			if (mode != null && str(mode, "type") != null) {
				v.mode = str(mode, "type");
			}
			return v;
		}

		private static void devices(JsonObject o, List<Device> out) {
			if (o.has("available_devices") && o.get("available_devices").isJsonArray()) {
				for (JsonElement e : o.getAsJsonArray("available_devices")) {
					if (e.isJsonObject()) {
						JsonObject d = e.getAsJsonObject();
						String id = str(d, "id");
						String name = str(d, "name");
						if (id != null) {
							out.add(new Device(id, name == null ? id : name));
						}
					}
				}
			}
		}
	}

	/** application/x-www-form-urlencoded body for the OAuth2 token endpoint. */
	public static String form(String... kv) {
		StringBuilder sb = new StringBuilder();
		for (int i = 0; i + 1 < kv.length; i += 2) {
			if (sb.length() > 0) {
				sb.append('&');
			}
			sb.append(java.net.URLEncoder.encode(kv[i], StandardCharsetsHolder.UTF8)).append('=').append(java.net.URLEncoder.encode(kv[i + 1] == null ? "" : kv[i + 1], StandardCharsetsHolder.UTF8));
		}
		return sb.toString();
	}

	private static final class StandardCharsetsHolder {
		static final java.nio.charset.Charset UTF8 = java.nio.charset.StandardCharsets.UTF_8;
	}
}
