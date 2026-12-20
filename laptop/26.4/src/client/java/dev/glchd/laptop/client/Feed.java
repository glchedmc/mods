package dev.glchd.laptop.client;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import dev.glchd.laptop.LaptopMod;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageOutputStream;
import net.fabricmc.loader.api.FabricLoader;
import org.jspecify.annotations.Nullable;

/**
 * Social: a friends-only photo feed shared with the Phone mod. Everything rides the phone's hidden whisper channel
 * ("/msg Friend ~ph1~<type>:<you>:<body>"):
 * <ul>
 * <li>{@code sp} header: {@code postId|time|caption} (time = Unix milliseconds, caption up to 120 chars).</li>
 * <li>{@code sp} photo piece: {@code postId.index.total.data}, exactly like Phone's PhotoShare: JPEG (long side at most
 * 240 px, at most 48 KB), base64url without padding, 170 characters per piece, at most 90 pieces.</li>
 * <li>{@code sl} like: {@code postId|1} or {@code postId|0}.</li>
 * <li>{@code sc} comment: {@code postId|commentId|text} (text up to 120 chars).</li>
 * </ul>
 * Posts go to every friend who is online; likes and comments go to the post's author and every online friend (so friends
 * who have the post see them too). Packets from people who are not your friends are ignored. Outgoing packets go through
 * the same throttled queue as messages (Phone's queue when Phone is installed).
 */
public final class Feed {
	public static final String POST = "sp", LIKE = "sl", COMMENT = "sc", SYNC = "sr";
	static final int CHUNK = 170, MAX_BYTES = 48 * 1024, MAX_PIECES = 90, MAX_POSTS = 80, MAX_CAPTION = 120, MAX_COMMENT = 120;
	private static final Pattern ID = Pattern.compile("[a-z0-9]{1,12}");
	private static final Pattern PIECE = Pattern.compile("([a-z0-9]{1,12})\\.(\\d{1,3})\\.(\\d{1,3})\\.([A-Za-z0-9_-]*)");
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	public static final class Post {
		public String id = "", author = "", caption = "", img = "";
		public long time;
		public boolean mine;
		public Map<String, String> likes = new LinkedHashMap<>();
		public List<Comment> comments = new ArrayList<>();
		/** photo pieces received so far / expected (0 when the photo is complete or not started) */
		public transient int got, total;

		public boolean liked() {
			return likes.containsKey(LaptopData.key(LaptopNet.me()));
		}
	}

	public static final class Comment {
		public String id = "", author = "", text = "";
		public long time;
	}

	private static final class Store {
		List<Post> posts = new ArrayList<>();
		int unseen;
	}

	private static final class Incoming {
		String[] parts;
		int got;
		long at;
	}

	private static @Nullable Store store;
	private static boolean dirty;
	private static long lastSave;
	private static long lastMtime = -1L;
	private static long lastPollMs;
	private static long lastSyncMs;
	private static int seq;
	private static final Map<String, Incoming> IN = new HashMap<>();
	/** Packets waiting for the transport queue: {to, type, body}. Fed a few at a time so messages are never starved. */
	private static final ArrayDeque<String[]> PENDING = new ArrayDeque<>();
	public static String status = "";

	private Feed() {
	}

	// ============================================================================================ data
	static Path dir() {
		return DeviceSync.socialImgDir();
	}

	public static synchronized void reloadNow() {
		DeviceSync.migrateLegacySocialIfNeeded();
		Store s = null;
		try {
			Path f = DeviceSync.socialFile();
			if (Files.isRegularFile(f)) {
				s = GSON.fromJson(Files.readString(f, StandardCharsets.UTF_8), Store.class);
				lastMtime = DeviceSync.mtime(f);
			}
		} catch (Exception e) {
			LaptopMod.LOGGER.warn("Laptop: could not read the social feed", e);
		}
		if (s == null || s.posts == null) {
			s = new Store();
		}
		for (Post p : s.posts) {
			if (p.likes == null) p.likes = new LinkedHashMap<>();
			if (p.comments == null) p.comments = new ArrayList<>();
		}
		s.posts.sort((a, b) -> Long.compare(b.time, a.time));
		store = s;
	}

	private static synchronized Store data() {
		if (store == null) {
			reloadNow();
		}
		return store;
	}

	public static void requestSync(boolean force) {
		long now = System.currentTimeMillis();
		if (!force && now - lastSyncMs < 20_000) return;
		lastSyncMs = now;
		List<String> on = onlineFriends();
		for (String to : on) {
			PENDING.add(new String[] {to, SYNC, ""});
		}
		if (force) {
			status = on.isEmpty() ? "No friends online" : "Syncing with " + on.size() + "...";
		}
	}

	private static void pollReload() {
		long now = System.currentTimeMillis();
		if (now - lastPollMs < 250 || dirty) return;
		lastPollMs = now;
		Path f = DeviceSync.socialFile();
		long mt = DeviceSync.mtime(f);
		if (mt > 0 && mt != lastMtime) {
			reloadNow();
		}
	}

	public static List<Post> posts() {
		pollReload();
		return data().posts;
	}

	public static int unseen() {
		return data().unseen;
	}

	public static void seen() {
		if (data().unseen != 0) {
			data().unseen = 0;
			dirty = true;
		}
	}

	public static @Nullable Post find(String id) {
		for (Post p : posts()) {
			if (p.id.equals(id)) {
				return p;
			}
		}
		return null;
	}

	private static @Nullable Post find(String author, String id) {
		for (Post p : posts()) {
			if (p.id.equals(id) && p.author.equalsIgnoreCase(author)) {
				return p;
			}
		}
		return null;
	}

	public static @Nullable Path image(Post p) {
		if (p.img.isEmpty()) {
			return null;
		}
		Path f = dir().resolve(p.img);
		return Files.isRegularFile(f) ? f : null;
	}

	private static void add(Post p) {
		List<Post> l = posts();
		l.add(0, p);
		l.sort((a, b) -> Long.compare(b.time, a.time));
		while (l.size() > MAX_POSTS) {
			Post old = l.remove(l.size() - 1);
			if (!old.img.isEmpty()) {
				try {
					Files.deleteIfExists(dir().resolve(old.img));
				} catch (Exception ignored) {
				}
			}
		}
		dirty = true;
	}

	static synchronized void save() {
		if (store == null) {
			return;
		}
		try {
			Path f = DeviceSync.socialFile();
			DeviceSync.atomicWrite(f, GSON.toJson(store));
			lastMtime = DeviceSync.mtime(f);
			dirty = false;
			lastSave = System.currentTimeMillis();
		} catch (Exception e) {
			LaptopMod.LOGGER.warn("Laptop: could not save the social feed", e);
		}
	}

	/** For tests. */
	static void clear() {
		store = new Store();
		IN.clear();
		PENDING.clear();
		dirty = true;
	}

	// ============================================================================================ friends and transport
	static boolean isFriend(String name) {
		for (String f : Messenger.get().friends()) {
			if (f.equalsIgnoreCase(name)) {
				return true;
			}
		}
		return false;
	}

	public static List<String> onlineFriends() {
		List<String> l = new ArrayList<>();
		for (String f : Messenger.get().friends()) {
			if (LaptopNet.online(f) && !f.equalsIgnoreCase(LaptopNet.me())) {
				l.add(f);
			}
		}
		return l;
	}

	private static @Nullable Method phoneEnqueue, phoneQueued;
	private static boolean phoneTried;

	private static boolean phone() {
		if (!Messenger.phoneLinked()) {
			return false;
		}
		if (!phoneTried) {
			phoneTried = true;
			try {
				Class<?> net = Class.forName("dev.glchd.phone.client.PhoneNet");
				Method e = net.getDeclaredMethod("enqueue", String.class, String.class, String.class);
				e.setAccessible(true);
				phoneEnqueue = e;
				phoneQueued = net.getMethod("queued");
			} catch (Throwable t) {
				LaptopMod.LOGGER.warn("Laptop: could not use the Phone's send queue for Social, using the laptop's own", t);
			}
		}
		return phoneEnqueue != null && phoneQueued != null;
	}

	private static int transportQueued() {
		if (phone()) {
			try {
				return (int) phoneQueued.invoke(null);
			} catch (Throwable ignored) {
			}
		}
		return LaptopNet.queued();
	}

	private static boolean transportSend(String to, String type, String body) {
		if (phone()) {
			try {
				return (boolean) phoneEnqueue.invoke(null, to, type, body);
			} catch (Throwable ignored) {
			}
		}
		return LaptopNet.sendRaw(to, type, body);
	}

	static void queue(String to, String type, String body) {
		if (PENDING.size() < 2000) {
			PENDING.add(new String[] {to, type, body});
		}
	}

	public static int pending() {
		return PENDING.size();
	}

	/** Every client tick: hand packets to the throttled queue a few at a time, drop stale half photos, save. */
	public static void tick() {
		int guard = 0;
		while (!PENDING.isEmpty() && transportQueued() < 3 && guard++ < 3) {
			String[] p = PENDING.peek();
			if (!LaptopNet.online(p[0])) {
				PENDING.poll();
				continue;
			}
			if (!transportSend(p[0], p[1], p[2])) {
				break;
			}
			PENDING.poll();
		}
		status = PENDING.isEmpty() ? "" : "Sharing... " + PENDING.size() + " left";
		long now = System.currentTimeMillis();
		for (Iterator<Map.Entry<String, Incoming>> it = IN.entrySet().iterator(); it.hasNext();) {
			if (now - it.next().getValue().at > 300_000) {
				it.remove();
			}
		}
		if (dirty && now - lastSave > 3000) {
			lastSave = now;
			save();
		}
	}

	// ============================================================================================ outgoing
	static String newId() {
		return Long.toString(System.currentTimeMillis() / 1000 % 2_000_000_000L, 36) + Integer.toString(++seq % 1296, 36);
	}

	/** Header and photo pieces of a post, in send order: {type, body}. */
	static List<String[]> packets(String id, long time, String caption, byte[] jpg) {
		List<String[]> out = new ArrayList<>();
		out.add(new String[] {POST, id + "|" + time + "|" + caption});
		String b64 = Base64.getUrlEncoder().withoutPadding().encodeToString(jpg);
		int n = (b64.length() + CHUNK - 1) / CHUNK;
		for (int i = 0; i < n; i++) {
			out.add(new String[] {POST, id + "." + i + "." + n + "." + b64.substring(i * CHUNK, Math.min(b64.length(), (i + 1) * CHUNK))});
		}
		return out;
	}

	/** Share a photo with a caption. Returns an error, or null when it is posted (and queued for friends online). */
	public static @Nullable String post(Path file, String caption) {
		caption = LaptopNet.clean(caption);
		if (caption.length() > MAX_CAPTION) {
			caption = caption.substring(0, MAX_CAPTION);
		}
		try {
			BufferedImage src = read(file);
			if (src == null) {
				return "Could not read that picture";
			}
			byte[] jpg = encode(src, 240);
			if (jpg == null) {
				return "That picture is too big to share";
			}
			String id = newId();
			long time = System.currentTimeMillis();
			Post p = new Post();
			p.id = id;
			p.author = LaptopNet.me();
			p.time = time;
			p.caption = caption;
			p.mine = true;
			p.img = storeImage(ImageIO.read(new ByteArrayInputStream(jpg)), "me_" + id);
			add(p);
			for (String to : onlineFriends()) {
				for (String[] pk : packets(id, time, caption, jpg)) {
					queue(to, pk[0], pk[1]);
				}
			}
			save();
			return null;
		} catch (Exception e) {
			LaptopMod.LOGGER.warn("Laptop: could not share a photo", e);
			return "Could not share that picture";
		}
	}

	private static Set<String> audience(Post p) {
		Set<String> to = new LinkedHashSet<>();
		if (!p.mine && isFriend(p.author)) {
			to.add(p.author);
		}
		to.addAll(onlineFriends());
		to.removeIf(n -> n.equalsIgnoreCase(LaptopNet.me()));
		return to;
	}

	public static void toggleLike(Post p) {
		String me = LaptopNet.me();
		boolean on = !p.liked();
		if (on) {
			p.likes.put(LaptopData.key(me), me);
		} else {
			p.likes.remove(LaptopData.key(me));
		}
		dirty = true;
		for (String to : audience(p)) {
			queue(to, LIKE, p.id + "|" + (on ? 1 : 0));
		}
	}

	public static boolean comment(Post p, String text) {
		text = LaptopNet.clean(text);
		if (text.isEmpty()) {
			return false;
		}
		if (text.length() > MAX_COMMENT) {
			text = text.substring(0, MAX_COMMENT);
		}
		Comment c = new Comment();
		c.id = newId();
		c.author = LaptopNet.me();
		c.text = text;
		c.time = System.currentTimeMillis();
		p.comments.add(c);
		while (p.comments.size() > 60) {
			p.comments.remove(0);
		}
		dirty = true;
		for (String to : audience(p)) {
			queue(to, COMMENT, p.id + "|" + c.id + "|" + text);
		}
		return true;
	}

	// ============================================================================================ incoming
	/** One social packet that passed the transport's sender, block and flood checks. Friends only. */
	static void receive(String from, String type, String text) {
		if (!isFriend(from)) {
			return;
		}
		switch (type) {
			case POST -> {
				int bar = text.indexOf('|');
				var m = PIECE.matcher(text);
				if (bar < 0 && m.matches()) {
					piece(from, m.group(1), Integer.parseInt(m.group(2)), Integer.parseInt(m.group(3)), m.group(4));
				} else if (bar > 0) {
					String[] p = text.split("\\|", 3);
					if (p.length < 2 || !ID.matcher(p[0]).matches()) {
						return;
					}
					long time;
					try {
						time = Long.parseLong(p[1]);
					} catch (NumberFormatException e) {
						return;
					}
					long now = System.currentTimeMillis();
					if (time <= 0 || time > now + 86_400_000L) {
						time = now;
					}
					Post post = find(from, p[0]);
					boolean fresh = post == null;
					if (fresh) {
						post = new Post();
						post.id = p[0];
						post.author = from;
					}
					post.time = time;
					post.caption = p.length > 2 ? cut(p[2], MAX_CAPTION) : "";
					if (fresh) {
						add(post);
						data().unseen++;
						LaptopClient.notify("Social", from + " shared a photo", 1.3f);
					}
					dirty = true;
				}
			}
			case LIKE -> {
				String[] p = text.split("\\|", 2);
				Post post = p.length == 2 ? find(p[0]) : null;
				if (post == null) {
					return;
				}
				if (p[1].equals("1")) {
					post.likes.put(LaptopData.key(from), from);
				} else if (p[1].equals("0")) {
					post.likes.remove(LaptopData.key(from));
				}
				dirty = true;
			}
			case SYNC -> {
				int sent = 0;
				for (Post p : new ArrayList<>(data().posts)) {
					if (!p.mine && !p.author.equalsIgnoreCase(LaptopNet.me())) continue;
					PENDING.add(new String[] {from, POST, p.id + "|" + p.time + "|" + (p.caption == null ? "" : p.caption)});
					if (++sent >= 5) break;
				}
			}
			case COMMENT -> {
				String[] p = text.split("\\|", 3);
				Post post = p.length == 3 ? find(p[0]) : null;
				if (post == null || !ID.matcher(p[1]).matches() || p[2].isBlank()) {
					return;
				}
				for (Comment c : post.comments) {
					if (c.id.equals(p[1]) && c.author.equalsIgnoreCase(from)) {
						return;
					}
				}
				Comment c = new Comment();
				c.id = p[1];
				c.author = from;
				c.text = cut(p[2], MAX_COMMENT);
				c.time = System.currentTimeMillis();
				post.comments.add(c);
				while (post.comments.size() > 60) {
					post.comments.remove(0);
				}
				if (post.mine) {
					LaptopClient.notify("Social", from + ": " + c.text, 1.5f);
				}
				dirty = true;
			}
			default -> {
			}
		}
	}

	private static String cut(String s, int n) {
		return s.length() > n ? s.substring(0, n) : s;
	}

	private static void piece(String from, String id, int idx, int total, String data) {
		if (total < 1 || total > MAX_PIECES || idx < 0 || idx >= total || data.length() > CHUNK) {
			return;
		}
		String key = LaptopData.key(from) + "/" + id;
		Incoming in = IN.get(key);
		if (in == null || in.parts.length != total) {
			if (IN.size() > 8) {
				IN.clear();
			}
			in = new Incoming();
			in.parts = new String[total];
			IN.put(key, in);
		}
		in.at = System.currentTimeMillis();
		if (in.parts[idx] == null) {
			in.parts[idx] = data;
			in.got++;
		}
		Post post = find(from, id);
		if (post == null) {
			// pieces before the header (should not happen): keep a placeholder so the photo has somewhere to go
			post = new Post();
			post.id = id;
			post.author = from;
			post.time = System.currentTimeMillis();
			add(post);
		}
		post.got = in.got;
		post.total = total;
		if (in.got < total) {
			return;
		}
		IN.remove(key);
		StringBuilder b = new StringBuilder();
		for (String s : in.parts) {
			b.append(s);
		}
		try {
			byte[] bytes = Base64.getUrlDecoder().decode(b.toString());
			if (bytes.length > MAX_BYTES * 2) {
				return;
			}
			BufferedImage bi = ImageIO.read(new ByteArrayInputStream(bytes));
			if (bi == null || bi.getWidth() > 1024 || bi.getHeight() > 1024) {
				return;
			}
			post.img = storeImage(bi, LaptopData.key(from).replaceAll("[^a-z0-9_]", "") + "_" + id);
			post.got = 0;
			post.total = 0;
			dirty = true;
		} catch (Exception e) {
			LaptopMod.LOGGER.warn("Laptop: could not read a shared photo", e);
		}
	}

	// ============================================================================================ images
	private static String storeImage(BufferedImage bi, String name) throws Exception {
		Files.createDirectories(dir());
		String file = name + ".png";
		ImageIO.write(bi, "png", dir().resolve(file).toFile());
		return file;
	}

	static @Nullable BufferedImage read(Path file) throws Exception {
		try (InputStream is = Files.newInputStream(file)) {
			return ImageIO.read(is);
		}
	}

	/** Same as Phone's PhotoShare: shrink to maxSide on the long side, JPEG, lower quality until it fits. */
	static byte @Nullable [] encode(BufferedImage src, int maxSide) throws Exception {
		for (float q = 0.7f; maxSide >= 48; q -= 0.15f) {
			double k = Math.min(1.0, maxSide / (double) Math.max(src.getWidth(), src.getHeight()));
			int w = Math.max(1, (int) Math.round(src.getWidth() * k)), h = Math.max(1, (int) Math.round(src.getHeight() * k));
			BufferedImage dst = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
			java.awt.Graphics2D g2 = dst.createGraphics();
			g2.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_BILINEAR);
			g2.drawImage(src, 0, 0, w, h, null);
			g2.dispose();
			byte[] jpg = jpeg(dst, Math.max(0.3f, q));
			if (jpg.length <= MAX_BYTES && (jpg.length * 4 / 3 / CHUNK) < MAX_PIECES) {
				return jpg;
			}
			if (q < 0.4f) {
				maxSide = maxSide * 3 / 4;
				q = 0.85f;
			}
		}
		return null;
	}

	private static byte[] jpeg(BufferedImage img, float q) throws Exception {
		ImageWriter w = ImageIO.getImageWritersByFormatName("jpeg").next();
		ByteArrayOutputStream bos = new ByteArrayOutputStream();
		try (ImageOutputStream ios = ImageIO.createImageOutputStream(bos)) {
			w.setOutput(ios);
			ImageWriteParam prm = w.getDefaultWriteParam();
			prm.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
			prm.setCompressionQuality(q);
			w.write(null, new IIOImage(img, null, null), prm);
		} finally {
			w.dispose();
		}
		return bos.toByteArray();
	}

	static String ago(long t) {
		long s = Math.max(0, (System.currentTimeMillis() - t) / 1000);
		if (s < 60) {
			return "now";
		}
		if (s < 3600) {
			return s / 60 + "m";
		}
		if (s < 86400) {
			return s / 3600 + "h";
		}
		return s / 86400 + "d";
	}

	@SuppressWarnings("unused")
	private static final Locale KEEP = Locale.ROOT;
}
