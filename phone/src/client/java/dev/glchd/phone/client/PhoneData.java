package dev.glchd.phone.client;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.fabricmc.loader.api.FabricLoader;

/** Everything the phone remembers, saved in config/phone/phone.json: settings, friends, requests, conversations. */
public final class PhoneData {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static PhoneData instance = new PhoneData();
	private static boolean dirty;
	private static long lastSave;

	public static final String[] WHISPER_CMDS = {"msg", "w", "tell", "m"};
	public static final int MAX_MSGS = 200;
	public static final int MAX_REQUESTS = 20;

	// ---- settings
	/** Master switch (Mod Hub): off = key does nothing and phone messages are left alone in chat. */
	public boolean enabled = true;
	public boolean toasts = true;
	public boolean sounds = true;
	public boolean use24h = false;
	public boolean skipLock = false;
	/** false = held in the offhand corner (default), true = the old full-screen phone. */
	public boolean fullscreen = false;
	public boolean heldBob = false;
	/** 0 Black, 1 Silver, 2 Glacier, 3 Burgundy (the iPhone 18 Pro colours). */
	public int phoneColor = 2;
	public int wallpaper = 0;
	public int whisperCmd = 0;
	/** Drop phone messages unless the chat line is a private message that names only the sender. */
	public boolean strictSender = true;

	// ---- people (key = lower-case Minecraft name, value = name as typed)
	public Map<String, String> friends = new LinkedHashMap<>();
	public Map<String, String> incoming = new LinkedHashMap<>();
	public Map<String, String> outgoing = new LinkedHashMap<>();
	public Map<String, String> blocked = new LinkedHashMap<>();
	public Map<String, Conv> convs = new LinkedHashMap<>();
	/** Group chats: id -> group. Conversations of groups are stored in convs under "#" + id. */
	public Map<String, Group> groups = new LinkedHashMap<>();
	/** Messages app in light mode (like the Short). */
	public boolean msgLight = true;
	/** Selfie / FaceTime views: arms stretched toward the camera and close framing. */
	public boolean selfiePose = true;
	/** Find My: show the tracker arrow on screen while the phone is down (off by default). */
	public boolean findArrowHud = false;
	/** Whole-phone light mode (appearance). */
	public boolean lightMode = false;
	/** Accent colour index (buttons, links, outgoing bubbles). */
	public int accent = 0;
	/** Text size: 0 small, 1 normal, 2 large. */
	public int textSize = 1;
	/** Wallpaper photo file name in phone_photos ("" = use the built-in wallpaper). */
	public String wallPhoto = "";
	/** Selfie pose (radians), defaults are the approved pose. */
	public float poseX = -1.35f, poseY = 0.0f, poseZ = -0.25f;
	/** Selfie camera framing (blocks), defaults are the approved camera. */
	public float camFwd = 1.05f, camLeft = 0.32f, camUp = 0.08f, camDrop = 0.15f;
	/** Held phone position and size. */
	public float heldX = 21f, heldUp = 8f, heldSize = 0.68f;

	/** Camera app settings (Camera > Set). */
	public static final class Cam {
		public boolean front = true;
		/** 0 low, 1 medium, 2 high: size of the saved photo compared with what is on screen. */
		public int quality = 1;
		public int fps = 3;
		public float dist = 1.6f;
		public float height = 0f;
		public int fov = 70;
		public boolean mirror = true;
		public boolean grid = false;
		public boolean sound = true;
		/** 0 off, 1 = 3 s, 2 = 10 s. */
		public int timer = 0;
		public boolean flash = true;
		/** 0 none, 1 black and white, 2 warm, 3 cool. */
		public int filter = 0;
		public boolean hideHud = true;
		/** Friend live view: how many chunks away a friend can be. */
		public int liveDist = 8;
	}

	public static final int[] FPS = {5, 10, 15, 20, 30, 60};
	public Cam cam = new Cam();

	public static final class Msg {
		public String t = "";
		public boolean mine;
		public long ts;
		/** false = could not be sent (friend offline). */
		public boolean ok = true;
		/** Photo message: file name inside phone_photos (or phone_photos/received), empty for text. */
		public String img = "";
		/** Sent messages: 0 sent, 1 delivered, 2 read. */
		public int state;
			public long stateTs;
		/** Tapback reaction on this message ("heart", "like", "dislike", "laugh", "!!", "?"), empty = none. */
		public String react = "";
		/** Text of the message this one replies to, empty = not a reply. */
		public String reply = "";
		/** Group chats: who wrote it. */
		public String from = "";
		/** Stable id used for reactions and replies across both phones. */
		public String id = "";
	}

	public static final class Conv {
		public List<Msg> msgs = new ArrayList<>();
		public int unread;
	}

	public static final class Group {
		public String name = "";
		public String owner = "";
		public List<String> members = new ArrayList<>();
	}

	public static PhoneData get() {
		return instance;
	}

	public static String key(String name) {
		return name.toLowerCase(Locale.ROOT);
	}

	public boolean isFriend(String name) {
		return friends.containsKey(key(name));
	}

	public String friendName(String key) {
		String n = friends.get(key);
		return n == null ? key : n;
	}

	public Conv conv(String name) {
		return convs.computeIfAbsent(key(name), k -> new Conv());
	}

	public void receipt(String name, int state) {
		Conv c = convs.get(key(name));
		if (c == null) {
			return;
		}
		boolean ch = false;
		for (Msg m : c.msgs) {
			if (m.mine && m.ok && m.state < state) {
				m.state = state;
				m.stateTs = System.currentTimeMillis();
				ch = true;
			}
		}
		if (ch) {
			touch();
		}
	}

	public Msg addPhoto(String name, String file, boolean mine, boolean ok) {
		addMessage(name, "", mine, ok);
		Conv c = conv(name);
		Msg m = c.msgs.get(c.msgs.size() - 1);
		m.img = file;
		return m;
	}

	public void addMessage(String name, String text, boolean mine, boolean ok) {
		Conv c = conv(name);
		Msg m = new Msg();
		m.t = text;
		m.mine = mine;
		m.ok = ok;
		m.ts = System.currentTimeMillis();
		m.id = newId();
		c.msgs.add(m);
		while (c.msgs.size() > MAX_MSGS) {
			c.msgs.remove(0);
		}
		if (!mine) {
			c.unread++;
		}
		touch();
	}

	public int totalUnread() {
		int n = 0;
		for (Conv c : convs.values()) {
			n += c.unread;
		}
		return n;
	}

	public static String newId() {
		return Long.toString(System.currentTimeMillis() % 1_000_000_000L, 36) + Integer.toString((int) (Math.random() * 1296), 36);
	}

	/** Finds a message by id in a conversation. */
	public @org.jspecify.annotations.Nullable Msg byId(String convKey, String id) {
		Conv c = convs.get(key(convKey));
		if (c == null || id == null || id.isEmpty()) {
			return null;
		}
		for (Msg m : c.msgs) {
			if (id.equals(m.id)) {
				return m;
			}
		}
		return null;
	}

	public void touch() {
		dirty = true;
	}

	private static Path file() {
		return FabricLoader.getInstance().getConfigDir().resolve("phone").resolve("phone.json");
	}

	public static final float DEFAULT_HELD_X = 21f, DEFAULT_HELD_UP = 8f, DEFAULT_HELD_SIZE = 0.68f;
	public static final float MIN_HELD_X = 0f, MAX_HELD_X = 50f;
	public static final float MIN_HELD_UP = -6f, MAX_HELD_UP = 40f;
	public static final float MIN_HELD_SIZE = 0.40f, MAX_HELD_SIZE = 0.85f;

	/** Clamps held phone position/size so corrupt or extreme values can never move the phone to screen center. */
	public void clampHeld() {
		if (!Float.isFinite(heldX)) {
			heldX = DEFAULT_HELD_X;
		}
		if (!Float.isFinite(heldUp)) {
			heldUp = DEFAULT_HELD_UP;
		}
		if (!Float.isFinite(heldSize)) {
			heldSize = DEFAULT_HELD_SIZE;
		}
		heldX = Math.max(MIN_HELD_X, Math.min(MAX_HELD_X, heldX));
		heldUp = Math.max(MIN_HELD_UP, Math.min(MAX_HELD_UP, heldUp));
		heldSize = Math.max(MIN_HELD_SIZE, Math.min(MAX_HELD_SIZE, heldSize));
	}

	public void resetHeldPosition() {
		heldX = DEFAULT_HELD_X;
		heldUp = DEFAULT_HELD_UP;
		heldSize = DEFAULT_HELD_SIZE;
		touch();
	}

	public static void load() {
		try {
			Path f = file();
			if (Files.exists(f)) {
				PhoneData d = GSON.fromJson(Files.readString(f), PhoneData.class);
				if (d != null) {
					instance = d;
				}
			}
		} catch (Exception ignored) {
		}
		instance.clampHeld();
		DeviceSync.loadDevices(instance);
	}

	public static void save() {
		try {
			instance.clampHeld();
			Path f = file();
			Files.createDirectories(f.getParent());
			Files.writeString(f, GSON.toJson(instance));
			DeviceSync.saveDevices(instance);
			dirty = false;
			lastSave = System.currentTimeMillis();
		} catch (Exception ignored) {
		}
	}

	/** Called every client tick: writes changes quickly and live-reloads shared data updated by Laptop. */
	public static void tickSave() {
		if (dirty && System.currentTimeMillis() - lastSave > 500) {
			save();
		} else {
			DeviceSync.pollDevices(instance, dirty);
		}
	}
}
