package dev.glchd.laptop.client;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.fabricmc.loader.api.FabricLoader;

/** Everything the laptop remembers, saved in config/laptop/laptop.json: settings, laptop spots, notes, and (without the Phone mod) friends and chats. */
public final class LaptopData {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static LaptopData instance = new LaptopData();
	private static boolean dirty;
	private static long lastSave;

	public static final String[] WHISPER_CMDS = {"msg", "w", "tell", "m"};
	public static final int MAX_MSGS = 200;

	// ---- settings
	public boolean enabled = true;
	/** 0 light, 1 dark, 2 auto (dark at night in game). */
	public int appearance = 1;
	public int accent = 0;
	public int wallpaper = 0;
	/** 0 Silver, 1 Space Black, 2 Midnight, 3 Starlight. */
	public int body = 0;
	public boolean use24h = false;
	public boolean sounds = true;
	public boolean banners = true;
	/** Sit on cushions (carpet, stairs, bottom slabs) when you open the laptop on one. */
	public boolean sit = true;
	/** Camera glides down to the laptop when you open it. */
	public boolean glide = true;
	public boolean widgets = true;
	/** Find My: answer location requests automatically. Off: you accept or decline each one. */
	public boolean shareLocation = false;
	/** Find My map: world seed typed per server (Seed Map's id style, e.g. mp_play.example.com). */
	public Map<String, String> seeds = new LinkedHashMap<>();
	public int whisperCmd = 0;
	public boolean strictSender = true;
	public int best2048;

	// ---- laptop spots, key = world/server id
	public Map<String, Spot> spots = new LinkedHashMap<>();

	// ---- notes
	public List<Note> notes = new ArrayList<>();

	// ---- people and chats (only used when the Phone mod is not installed; with Phone the laptop shares Phone's own data)
	public Map<String, String> friends = new LinkedHashMap<>();
	public Map<String, String> incoming = new LinkedHashMap<>();
	public Map<String, String> outgoing = new LinkedHashMap<>();
	public Map<String, String> blocked = new LinkedHashMap<>();
	public Map<String, Conv> convs = new LinkedHashMap<>();
	public boolean importedPhoneFriends;

	public static final class Spot {
		public String dim = "";
		public int x, y, z;
		/** Counter surface height inside the block (0..1). */
		public float top = 1f;
		/** Yaw the laptop faces (degrees, the side the keyboard points to). */
		public float yaw;
	}

	public static final class Note {
		public String title = "New Note";
		public String text = "";
		public long edited = System.currentTimeMillis();
	}

	public static final class Conv {
		public List<Msg> msgs = new ArrayList<>();
		public int unread;
	}

	public static final class Msg {
		public String t = "";
		public boolean mine;
		public boolean ok = true;
		public long ts;
	}

	public static LaptopData get() {
		return instance;
	}

	public static String key(String name) {
		return name.toLowerCase(Locale.ROOT);
	}

	public boolean isFriend(String name) {
		return friends.containsKey(key(name));
	}

	public Conv conv(String name) {
		return convs.computeIfAbsent(key(name), k -> new Conv());
	}

	public void addMessage(String name, String text, boolean mine, boolean ok) {
		Conv c = conv(name);
		Msg m = new Msg();
		m.t = text;
		m.mine = mine;
		m.ok = ok;
		m.ts = System.currentTimeMillis();
		c.msgs.add(m);
		while (c.msgs.size() > MAX_MSGS) {
			c.msgs.remove(0);
		}
		if (!mine) {
			c.unread++;
		}
		touch();
	}

	public static void touch() {
		dirty = true;
	}

	private static Path dir() {
		return FabricLoader.getInstance().getConfigDir().resolve("laptop");
	}

	public static void load() {
		try {
			Path f = dir().resolve("laptop.json");
			if (Files.exists(f)) {
				LaptopData d = GSON.fromJson(Files.readString(f), LaptopData.class);
				if (d != null) {
					instance = d;
				}
			}
		} catch (Exception e) {
			dev.glchd.laptop.LaptopMod.LOGGER.warn("Laptop could not read its settings, using defaults", e);
		}
		LaptopData d = instance;
		if (d.spots == null) d.spots = new LinkedHashMap<>();
		if (d.notes == null) d.notes = new ArrayList<>();
		if (d.friends == null) d.friends = new LinkedHashMap<>();
		if (d.incoming == null) d.incoming = new LinkedHashMap<>();
		if (d.outgoing == null) d.outgoing = new LinkedHashMap<>();
		if (d.blocked == null) d.blocked = new LinkedHashMap<>();
		if (d.convs == null) d.convs = new LinkedHashMap<>();
		if (d.notes.isEmpty()) {
			Note n = new Note();
			n.title = "Welcome";
			n.text = "Welcome to your Laptop!\n\nB opens it on a counter. Sneak + B packs it up.\nSit on carpet, stairs or a bottom slab for the seated view.\nCtrl+Space searches apps.";
			d.notes.add(n);
		}
		if (!d.importedPhoneFriends) {
			d.importedPhoneFriends = true;
			importPhoneFriends(d);
			touch();
		}
		DeviceSync.loadDevices(d);
	}

	/** First start: copy the Phone mod's friends list (read only, config/phone/phone.json), so both start with the same people. */
	private static void importPhoneFriends(LaptopData d) {
		try {
			Path f = FabricLoader.getInstance().getConfigDir().resolve("phone").resolve("phone.json");
			if (!Files.exists(f)) {
				return;
			}
			JsonObject o = JsonParser.parseString(Files.readString(f)).getAsJsonObject();
			if (o.has("friends") && o.get("friends").isJsonObject()) {
				for (var e : o.getAsJsonObject("friends").entrySet()) {
					d.friends.putIfAbsent(e.getKey(), e.getValue().getAsString());
				}
			}
			if (o.has("blocked") && o.get("blocked").isJsonObject()) {
				for (var e : o.getAsJsonObject("blocked").entrySet()) {
					d.blocked.putIfAbsent(e.getKey(), e.getValue().getAsString());
				}
			}
		} catch (Exception ignored) {
		}
	}

	public static void save() {
		try {
			Path f = dir().resolve("laptop.json");
			Files.createDirectories(f.getParent());
			Path tmp = f.resolveSibling("laptop.json.tmp");
			Files.writeString(tmp, GSON.toJson(instance));
			Files.move(tmp, f, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
			DeviceSync.saveDevices(instance);
			dirty = false;
			lastSave = System.currentTimeMillis();
		} catch (Exception ignored) {
		}
	}

	public static void tickSave() {
		if (dirty && System.currentTimeMillis() - lastSave > 500) {
			save();
		} else {
			DeviceSync.pollDevices(instance, dirty);
		}
	}
}
