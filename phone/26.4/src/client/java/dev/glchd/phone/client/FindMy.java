package dev.glchd.phone.client;

import dev.glchd.phone.client.ui.Ui;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/**
 * Find My: ask a friend for their coordinates; they share only if they accept.
 * Hidden whisper envelope {@code /msg <friend> ~ph1~<type>:<you>:<body>}, friends only:
 * <ul>
 * <li>{@code fq} location request, body {@code reqId}</li>
 * <li>{@code fa} answer, body {@code reqId|1} (accepted) or {@code reqId|0} (declined)</li>
 * <li>{@code fl} shared location, body {@code x|y|z|dimension|time}, time Unix ms</li>
 * <li>{@code fs} stop sharing, body empty</li>
 * </ul>
 * After accepting, the sharer keeps sending {@code fl} to that friend every 5 s until they stop sharing.
 */
public final class FindMy {
	public static final String REQUEST = "fq", ANSWER = "fa", LOCATION = "fl", STOP = "fs";

	public static final class Loc {
		public String name;
		public double x, y, z;
		public String dim = "";
		public long time;
		public long received;
	}

	public static final class Req {
		public String from, id;
		public long at;
	}

	/** Friends' shared locations, key = lower-case name. */
	public static final Map<String, Loc> LOCS = new LinkedHashMap<>();
	/** Requests we sent and are waiting on: key -> reqId. */
	public static final Map<String, String> PENDING = new LinkedHashMap<>();
	/** Requests we sent that were declined: key -> time. */
	public static final Map<String, Long> DECLINED = new LinkedHashMap<>();
	/** Incoming requests waiting for our answer. */
	public static final List<Req> INCOMING = new ArrayList<>();
	/** Friends we accepted and keep sharing our location with. */
	public static final Set<String> SHARING_WITH = new LinkedHashSet<>();
	/** Friend whose tracker arrow is shown (lower-case key), or null. */
	public static @Nullable String selected;

	private static int seq;
	private static long lastShare;
	private static long lastFmMtime = -1L;
	private static long lastFmPoll;
	private static final com.google.gson.Gson FM_GSON = new com.google.gson.GsonBuilder().setPrettyPrinting().create();

	private static final class SharedFm {
		Map<String, Loc> locs = new LinkedHashMap<>();
		List<Req> incoming = new ArrayList<>();
		Set<String> sharing = new LinkedHashSet<>();
	}

	private static void saveShared() {
		try {
			SharedFm s = new SharedFm();
			s.locs.putAll(LOCS);
			s.incoming.addAll(INCOMING);
			s.sharing.addAll(SHARING_WITH);
			java.nio.file.Path f = DeviceSync.findMyFile();
			DeviceSync.atomicWrite(f, FM_GSON.toJson(s));
			lastFmMtime = DeviceSync.mtime(f);
		} catch (Exception ignored) {
		}
	}

	private static void pollShared() {
		long now = System.currentTimeMillis();
		if (now - lastFmPoll < 400) {
			return;
		}
		lastFmPoll = now;
		java.nio.file.Path f = DeviceSync.findMyFile();
		long mt = DeviceSync.mtime(f);
		if (mt <= 0 || mt == lastFmMtime) {
			return;
		}
		try {
			SharedFm s = FM_GSON.fromJson(java.nio.file.Files.readString(f, java.nio.charset.StandardCharsets.UTF_8), SharedFm.class);
			if (s != null) {
				if (s.locs != null) {
					for (var e : s.locs.entrySet()) {
						Loc cur = LOCS.get(e.getKey());
						if (cur == null || e.getValue().time >= cur.time) {
							LOCS.put(e.getKey(), e.getValue());
						}
					}
				}
				if (s.sharing != null) {
					SHARING_WITH.addAll(s.sharing);
				}
				lastFmMtime = mt;
			}
		} catch (Exception ignored) {
		}
	}

	/** HUD: tracker arrow for the selected friend, and prompts for incoming location requests. */
	public static void drawHud(GuiGraphicsExtractor g) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || mc.level == null || !PhoneData.get().enabled) {
			return;
		}
		int gw = g.guiWidth();
		if (PhoneData.get().findArrowHud && !Held.isUp() && !(mc.gui.screen() instanceof PhoneScreen)) {
			Loc l = selectedLoc();
			if (l != null) {
				int cx = gw / 2, cy = 34;
				Ui.rr(g, cx - 44, cy - 16, 88, 32, 8, 0xB0000000);
				arrow(g, cx - 26, cy, relativeAngle(l), 18f, 0xFF30D158);
				g.text(mc.font, l.name, cx - 12, cy - 11, 0xFFFFFFFF, true);
				g.text(mc.font, (int) Math.round(distance(l)) + " m", cx - 12, cy + 1, 0xFF30D158, true);
			}
		}
		if (!INCOMING.isEmpty() && !(mc.gui.screen() instanceof PhoneScreen)) {
			Req r = INCOMING.get(0);
			int x = gw / 2 - 80, y = 70;
			Ui.rr(g, x, y, 160, 26, 8, 0xD01C1C1E);
			g.text(mc.font, r.from + " wants your location", x + 6, y + 4, 0xFFFFFFFF, true);
			g.text(mc.font, "Open Find My to answer", x + 6, y + 14, 0xFF8E8E93, true);
		}
	}

	private FindMy() {
	}

	public static void request(String friend) {
		if (!PhoneData.get().isFriend(friend)) {
			return;
		}
		String id = Long.toString(System.currentTimeMillis() % 1_000_000L, 36) + Integer.toString(++seq % 36, 36);
		if (PhoneNet.sendRaw(friend, REQUEST, id)) {
			PENDING.put(PhoneData.key(friend), id);
			DECLINED.remove(PhoneData.key(friend));
		}
	}

	public static void answer(Req r, boolean accept) {
		INCOMING.remove(r);
		if (!PhoneData.get().isFriend(r.from)) {
			return;
		}
		PhoneNet.sendRaw(r.from, ANSWER, r.id + "|" + (accept ? 1 : 0));
		if (accept) {
			SHARING_WITH.add(PhoneData.key(r.from));
			sendLocation(r.from);
		}
	}

	public static void stopSharing() {
		for (String k : SHARING_WITH) {
			String n = PhoneData.get().friends.get(k);
			PhoneNet.sendRaw(n == null ? k : n, STOP, "");
		}
		SHARING_WITH.clear();
	}

	private static void sendLocation(String to) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || mc.level == null) {
			return;
		}
		String dim = mc.level.dimension().identifier().toString();
		String body = String.format(Locale.ROOT, "%.1f|%.1f|%.1f|%s|%d", mc.player.getX(), mc.player.getY(), mc.player.getZ(), dim,
			System.currentTimeMillis());
		PhoneNet.sendRaw(to, LOCATION, body);
	}

	public static void tick() {
		pollShared();
		long now = System.currentTimeMillis();
		INCOMING.removeIf(r -> now - r.at > 120_000);
		if (!SHARING_WITH.isEmpty() && now - lastShare > 5000) {
			lastShare = now;
			for (String k : new ArrayList<>(SHARING_WITH)) {
				if (!PhoneData.get().friends.containsKey(k)) {
					SHARING_WITH.remove(k);
					continue;
				}
				String n = PhoneData.get().friends.get(k);
				if (PhoneNet.online(n)) {
					sendLocation(n);
				}
			}
		}
	}

	static void receive(String from, String type, String text) {
		PhoneData d = PhoneData.get();
		if (!d.isFriend(from)) {
			return;
		}
		String k = PhoneData.key(from);
		switch (type) {
			case REQUEST -> {
				String id = text.length() > 24 ? text.substring(0, 24) : text;
				if (SHARING_WITH.contains(k)) {
					// already sharing with them: accept again and send the location
					PhoneNet.sendRaw(from, ANSWER, id + "|1");
					sendLocation(from);
					return;
				}
				INCOMING.removeIf(r -> PhoneData.key(r.from).equals(k));
				if (INCOMING.size() < 10) {
					Req r = new Req();
					r.from = from;
					r.id = id;
					r.at = System.currentTimeMillis();
					INCOMING.add(r);
					PhoneNet.notify(Component.literal("Find My"), Component.literal(from + " wants your location"), 1.2f);
				}
			}
			case ANSWER -> {
				String[] p = text.split("\\|", 2);
				if (p.length < 2) {
					return;
				}
				String want = PENDING.get(k);
				if (want == null || !want.equals(p[0])) {
					return;
				}
				PENDING.remove(k);
				if (p[1].equals("0")) {
					DECLINED.put(k, System.currentTimeMillis());
					PhoneNet.notify(Component.literal("Find My"), Component.literal(from + " declined"), 0.8f);
				}
			}
			case LOCATION -> {
				String[] p = text.split("\\|", 5);
				if (p.length < 5) {
					return;
				}
				try {
					Loc l = new Loc();
					l.name = d.friends.getOrDefault(k, from);
					l.x = Double.parseDouble(p[0]);
					l.y = Double.parseDouble(p[1]);
					l.z = Double.parseDouble(p[2]);
					l.dim = p[3];
					l.time = Long.parseLong(p[4]);
					l.received = System.currentTimeMillis();
					if (!Double.isFinite(l.x) || !Double.isFinite(l.y) || !Double.isFinite(l.z)) {
						return;
					}
					LOCS.put(k, l);
					DECLINED.remove(k);
					saveShared();
				} catch (NumberFormatException e) {
					// bad packet
				}
			}
			case STOP -> {
				LOCS.remove(k);
				if (k.equals(selected)) {
					selected = null;
				}
				saveShared();
			}
			default -> {
			}
		}
	}

	public static @Nullable Loc selectedLoc() {
		if (selected == null) {
			return null;
		}
		Loc l = LOCS.get(selected);
		if (l == null || !PhoneData.get().friends.containsKey(selected)) {
			return null;
		}
		return l;
	}

	public static double distance(Loc l) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null) {
			return 0;
		}
		double dx = l.x - mc.player.getX(), dy = l.y - mc.player.getY(), dz = l.z - mc.player.getZ();
		return Math.sqrt(dx * dx + dy * dy + dz * dz);
	}

	/** Angle in radians from the direction the player is looking to the friend: 0 = straight ahead, positive = to the right. */
	public static double relativeAngle(Loc l) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null) {
			return 0;
		}
		double dx = l.x - mc.player.getX(), dz = l.z - mc.player.getZ();
		double bearing = Math.toDegrees(Math.atan2(-dx, dz));
		double rel = bearing - mc.player.getYRot();
		while (rel > 180) {
			rel -= 360;
		}
		while (rel < -180) {
			rel += 360;
		}
		return Math.toRadians(rel);
	}

	public static String compass(Loc l) {
		double dx = 0, dz = 0;
		Minecraft mc = Minecraft.getInstance();
		if (mc.player != null) {
			dx = l.x - mc.player.getX();
			dz = l.z - mc.player.getZ();
		}
		double b = Math.toDegrees(Math.atan2(-dx, dz));
		String[] dirs = {"S", "SW", "W", "NW", "N", "NE", "E", "SE"};
		int i = (int) Math.floor(((b % 360) + 360 + 22.5) % 360 / 45);
		return dirs[i % 8];
	}

	public static String dimName(String dim) {
		return switch (dim) {
			case "minecraft:overworld" -> "Overworld";
			case "minecraft:the_nether" -> "Nether";
			case "minecraft:the_end" -> "The End";
			default -> dim.contains(":") ? dim.substring(dim.indexOf(':') + 1) : dim;
		};
	}

	public static String ago(long received) {
		long s = Math.max(0, (System.currentTimeMillis() - received) / 1000);
		if (s < 5) {
			return "now";
		}
		if (s < 60) {
			return s + "s ago";
		}
		if (s < 3600) {
			return s / 60 + "m ago";
		}
		return s / 3600 + "h ago";
	}

	/** Draws an arrow centred at (cx, cy) pointing at angle rel (0 = up), as a triangle with a tail. */
	public static void arrow(GuiGraphicsExtractor g, float cx, float cy, double rel, float size, int color) {
		double a = rel;
		double fx = Math.sin(a), fy = -Math.cos(a);
		double rx = -fy, ry = fx;
		// scan lines along the arrow axis
		int steps = Math.max(8, Math.round(size));
		for (int i = 0; i <= steps; i++) {
			double t = i / (double) steps; // 0 tip .. 1 back
			double along = size * 0.55 - t * size;
			double half;
			if (t < 0.62) {
				half = t / 0.62 * size * 0.42;
			} else {
				half = size * 0.16;
			}
			double px = cx + fx * along, py = cy + fy * along;
			int n = Math.max(1, (int) Math.round(half * 2));
			for (int j = 0; j <= n; j++) {
				double o = -half + (2 * half) * j / n;
				int x = (int) Math.round(px + rx * o), y = (int) Math.round(py + ry * o);
				g.fill(x, y, x + 1, y + 1, color);
			}
		}
	}
}
