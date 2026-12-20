package dev.glchd.laptop.client;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

/**
 * Find My, in the Phone's format. Over the phone's hidden whisper channel, friends only, same throttled queue as messages:
 * <ul>
 * <li>{@code fq} request: body {@code reqId}.</li>
 * <li>{@code fa} answer: body {@code reqId|1} (accept) or {@code reqId|0} (decline).</li>
 * <li>{@code fl} location: body {@code x|y|z|dimension|time} (block coords, dimension id such as minecraft:overworld,
 * time = Unix milliseconds). Sent after you accept, then again while you share when you have moved (at most every 20 s).</li>
 * <li>{@code fs} stop sharing: empty body. The friend removes your location.</li>
 * </ul>
 * Your location only goes out after you accept a request, unless you turn on "Share my location automatically".
 */
public final class FindMy {
	public static final String REQUEST = "fq", ANSWER = "fa", LOCATION = "fl", STOP = "fs";

	public static final class Loc {
		public String name = "", dim = "";
		public int x, y, z;
		public long time, got;
	}

	/** friend key -> last shared location */
	public static final Map<String, Loc> LOCS = new LinkedHashMap<>();
	/** friend key -> name of friends asking for your location */
	public static final Map<String, String> ASKING = new LinkedHashMap<>();
	/** friend key -> time you asked them */
	public static final Map<String, Long> ASKED = new LinkedHashMap<>();
	/** friend key -> time they declined */
	public static final Map<String, Long> DECLINED = new LinkedHashMap<>();
	private static int seq;
	/** friend key -> name of friends you are sharing with (you accepted their request) */
	public static final Map<String, String> SHARING = new LinkedHashMap<>();
	/** friend whose location the HUD arrow points at, or null */
	public static @Nullable String tracking;
	private static long lastPush;
	private static int lastX = Integer.MIN_VALUE, lastY, lastZ;
	private static long lastFmMtime = -1L;
	private static long lastFmPoll;
	private static final com.google.gson.Gson FM_GSON = new com.google.gson.GsonBuilder().setPrettyPrinting().create();

	private static final class SharedLoc {
		String name = "", dim = "";
		double x, y, z;
		long time, received;
	}

	private static final class SharedFm {
		Map<String, SharedLoc> locs = new LinkedHashMap<>();
	}

	private static void pollShared() {
		long now = System.currentTimeMillis();
		if (now - lastFmPoll < 400) return;
		lastFmPoll = now;
		java.nio.file.Path f = DeviceSync.findMyFile();
		long mt = DeviceSync.mtime(f);
		if (mt <= 0 || mt == lastFmMtime) return;
		try {
			SharedFm s = FM_GSON.fromJson(java.nio.file.Files.readString(f, java.nio.charset.StandardCharsets.UTF_8), SharedFm.class);
			if (s != null && s.locs != null) {
				for (var e : s.locs.entrySet()) {
					SharedLoc sl = e.getValue();
					Loc cur = LOCS.get(e.getKey());
					if (cur == null || sl.time >= cur.time) {
						Loc l = new Loc();
						l.name = sl.name;
						l.dim = sl.dim;
						l.x = (int) Math.round(sl.x);
						l.y = (int) Math.round(sl.y);
						l.z = (int) Math.round(sl.z);
						l.time = sl.time;
						l.got = sl.received > 0 ? sl.received : System.currentTimeMillis();
						LOCS.put(e.getKey(), l);
					}
				}
				lastFmMtime = mt;
			}
		} catch (Exception ignored) {
		}
	}

	private FindMy() {
	}

	static void clear() {
		LOCS.clear();
		ASKING.clear();
		ASKED.clear();
		DECLINED.clear();
		SHARING.clear();
		REQ_IDS.clear();
		tracking = null;
	}

	public static void request(String friend) {
		if (!Feed.isFriend(friend)) {
			return;
		}
		String k = LaptopData.key(friend);
		Long at = ASKED.get(k);
		if (at != null && System.currentTimeMillis() - at < 10_000) {
			return; // no spamming the button
		}
		ASKED.put(k, System.currentTimeMillis());
		DECLINED.remove(k);
		Feed.queue(friend, REQUEST, Long.toString(System.currentTimeMillis() % 1_000_000L, 36) + Integer.toString(++seq % 36, 36));
	}

	/** Your location as an ls body, or null outside a world. */
	static @Nullable String shareBody() {
		Minecraft mc = Minecraft.getInstance();
		Player p = mc.player;
		if (p == null || mc.level == null) {
			return null;
		}
		return p.getBlockX() + "|" + p.getBlockY() + "|" + p.getBlockZ() + "|" + mc.level.dimension().identifier() + "|" + System.currentTimeMillis();
	}

	public static void accept(String friend) {
		String k = LaptopData.key(friend);
		ASKING.remove(k);
		Feed.queue(friend, ANSWER, REQ_IDS.getOrDefault(k, "") + "|1");
		SHARING.put(k, friend);
		send(friend);
	}

	public static void decline(String friend) {
		String k = LaptopData.key(friend);
		ASKING.remove(k);
		Feed.queue(friend, ANSWER, REQ_IDS.getOrDefault(k, "") + "|0");
	}

	private static void send(String friend) {
		String b = shareBody();
		if (b != null) {
			Feed.queue(friend, LOCATION, b);
		}
	}

	/** Stop sharing with everyone (fs to each friend you were sharing with). */
	public static void stopAll() {
		for (String f : SHARING.values()) {
			Feed.queue(f, STOP, "");
		}
		SHARING.clear();
	}

	public static void stop(String friend) {
		if (SHARING.remove(LaptopData.key(friend)) != null) {
			Feed.queue(friend, STOP, "");
		}
	}

	/** Every tick: while you share, send a fresh location when you have moved 8+ blocks, at most every 20 s. */
	public static void tick() {
		pollShared();
		Minecraft mc = Minecraft.getInstance();
		if (SHARING.isEmpty() || mc.player == null) {
			return;
		}
		long now = System.currentTimeMillis();
		if (now - lastPush < 20_000) {
			return;
		}
		int x = mc.player.getBlockX(), y = mc.player.getBlockY(), z = mc.player.getBlockZ();
		if (lastX != Integer.MIN_VALUE && Math.abs(x - lastX) + Math.abs(y - lastY) + Math.abs(z - lastZ) < 8) {
			return;
		}
		lastPush = now;
		lastX = x;
		lastY = y;
		lastZ = z;
		for (String f : new ArrayList<>(SHARING.values())) {
			if (!Feed.isFriend(f)) {
				SHARING.remove(LaptopData.key(f));
			} else if (LaptopNet.online(f)) {
				send(f);
			}
		}
	}

	static final Map<String, String> REQ_IDS = new LinkedHashMap<>();

	static void receive(String from, String type, String text) {
		if (!Feed.isFriend(from)) {
			return;
		}
		String k = LaptopData.key(from);
		switch (type) {
			case REQUEST -> {
				String id = text.length() > 12 ? text.substring(0, 12) : text;
				REQ_IDS.put(k, id);
				if (LaptopData.get().shareLocation) {
					Feed.queue(from, ANSWER, id + "|1");
					SHARING.put(k, from);
					send(from);
				} else if (ASKING.size() < 20) {
					boolean fresh = !ASKING.containsKey(k);
					ASKING.put(k, from);
					if (fresh) {
						LaptopClient.notify("Find My", from + " wants to see where you are", 1.0f);
					}
				}
			}
			case ANSWER -> {
				if (text.endsWith("|0") && ASKED.remove(k) != null) {
					DECLINED.put(k, System.currentTimeMillis());
					LaptopClient.notify("Find My", from + " did not share their location", 0.9f);
				}
				// "|1" is followed by an fl packet with the location
			}
			case LOCATION -> {
				String[] p = text.split("\\|", 5);
				if (p.length < 5) {
					return;
				}
				try {
					Loc l = new Loc();
					l.name = from;
					l.x = clamp(Integer.parseInt(p[0]));
					l.y = Math.max(-4096, Math.min(4096, Integer.parseInt(p[1])));
					l.z = clamp(Integer.parseInt(p[2]));
					l.dim = p[3].length() > 64 ? p[3].substring(0, 64) : p[3];
					long now = System.currentTimeMillis();
					long t = Long.parseLong(p[4]);
					l.time = t <= 0 || t > now + 60_000 ? now : t;
					l.got = now;
					boolean fresh = !LOCS.containsKey(k);
					LOCS.put(k, l);
					ASKED.remove(k);
					DECLINED.remove(k);
					if (fresh) {
						LaptopClient.notify("Find My", from + " shared their location", 1.4f);
					}
				} catch (NumberFormatException ignored) {
				}
			}
			case STOP -> {
				LOCS.remove(k);
				if (tracking != null && tracking.equalsIgnoreCase(from)) {
					tracking = null;
				}
			}
			default -> {
			}
		}
	}

	private static int clamp(int v) {
		return Math.max(-30_000_000, Math.min(30_000_000, v));
	}

	public static String dimName(String dim) {
		String p = dim.contains(":") ? dim.substring(dim.indexOf(':') + 1) : dim;
		return switch (p) {
			case "overworld" -> "Overworld";
			case "the_nether" -> "Nether";
			case "the_end" -> "The End";
			default -> p.replace('_', ' ');
		};
	}

	public static boolean sameDim(Loc l) {
		Minecraft mc = Minecraft.getInstance();
		return mc.level != null && mc.level.dimension().identifier().toString().equals(l.dim);
	}

	/** "120 m NE", or the other dimension's name. */
	public static String distance(Loc l) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || !sameDim(l)) {
			return "in the " + dimName(l.dim);
		}
		double dx = l.x + 0.5 - mc.player.getX(), dz = l.z + 0.5 - mc.player.getZ(), dy = l.y - mc.player.getY();
		double d = Math.sqrt(dx * dx + dy * dy + dz * dz);
		String[] dirs = {"N", "NE", "E", "SE", "S", "SW", "W", "NW"};
		int i = (int) Math.floorMod(Math.round(Math.toDegrees(Math.atan2(dx, -dz)) / 45.0), 8);
		String dist = d >= 10_000 ? String.format(Locale.ROOT, "%.1f km", d / 1000) : Math.round(d) + " m";
		return d < 4 ? "right here" : dist + " " + dirs[i];
	}

	/** Angle in degrees from where you look to the friend (0 = straight ahead, + = to your right), or NaN. */
	public static double relAngle(Loc l) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || !sameDim(l)) {
			return Double.NaN;
		}
		double dx = l.x + 0.5 - mc.player.getX(), dz = l.z + 0.5 - mc.player.getZ();
		double target = Math.toDegrees(Math.atan2(-dx, dz));
		return net.minecraft.util.Mth.wrapDegrees(target - mc.player.getYRot());
	}

	public static @Nullable Loc tracked() {
		return tracking == null ? null : LOCS.get(LaptopData.key(tracking));
	}

	public static List<String> friendsSorted() {
		List<String> l = new ArrayList<>(Messenger.get().friends());
		l.sort((a, b) -> {
			boolean ha = LOCS.containsKey(LaptopData.key(a)), hb = LOCS.containsKey(LaptopData.key(b));
			return ha != hb ? (ha ? -1 : 1) : a.compareToIgnoreCase(b);
		});
		return l;
	}
}
