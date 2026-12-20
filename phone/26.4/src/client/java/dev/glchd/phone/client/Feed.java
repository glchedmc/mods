package dev.glchd.phone.client;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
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
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/**
 * Social app feed, shared with friends (and the Laptop mod's Social app) over the hidden whisper channel.
 * <ul>
 * <li>{@code sp} header {@code postId|time|caption}, time Unix ms, caption up to 120 chars.</li>
 * <li>{@code sp} photo piece {@code postId.index.total.data}: JPEG, long side at most 240 px, at most 48 KB, base64url
 * without padding, 170 chars per piece, at most 90 pieces.</li>
 * <li>{@code sl} {@code postId|1} or {@code postId|0}.</li>
 * <li>{@code sc} {@code postId|commentId|text}, text up to 120 chars.</li>
 * </ul>
 * IDs are 1-12 chars of a-z 0-9. Likes and comments go to the author and all online friends. Duplicate comments are ignored.
 */
public final class Feed {
	public static final String POST = "sp", LIKE = "sl", COMMENT = "sc", SYNC = "sr";
	static final int CHUNK = 170, MAX_BYTES = 48 * 1024, MAX_PIECES = 90, MAX_POSTS = 80, MAX_CAPTION = 120, MAX_COMMENT = 120;
	private static final Pattern ID = Pattern.compile("[a-z0-9]{1,12}");
	private static final Pattern PIECE = Pattern.compile("([a-z0-9]{1,12})\\.(\\d{1,3})\\.(\\d{1,3})\\.([A-Za-z0-9_-]*)");
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	public static final class Comment {
		public String id = "", author = "", text = "";
		public long time;
	}

	public static final class Post {
		public String id = "", author = "", caption = "", img = "";
		public long time;
		public boolean mine;
		public Map<String, String> likes = new LinkedHashMap<>();
		public List<Comment> comments = new ArrayList<>();

		public boolean liked() {
			return likes.containsKey(PhoneData.key(PhoneNet.me()));
		}
	}

	private static final class Store {
		List<Post> posts = new ArrayList<>();
	}

	private static final class Incoming {
		String[] parts = new String[0];
		int got;
		long at;
	}

	private static Store store;
	private static boolean dirty;
	private static long lastSave;
	private static long lastMtime = -1L;
	private static long lastPollMs;
	private static long lastSyncMs;
	private static int seq;
	private static final Map<String, Incoming> IN = new HashMap<>();
	private static final ArrayDeque<String[]> PENDING = new ArrayDeque<>();
	public static String status = "";

	private Feed() {
	}

	private static Path dir() {
		return DeviceSync.dir();
	}

	private static Path imgDir() {
		return DeviceSync.socialImgDir();
	}

	public static synchronized void reloadNow() {
		DeviceSync.migrateLegacySocialIfNeeded();
		Store s = new Store();
		try {
			Path f = DeviceSync.socialFile();
			if (Files.exists(f)) {
				Store loaded = GSON.fromJson(Files.readString(f), Store.class);
				if (loaded != null && loaded.posts != null) {
					s = loaded;
				}
				lastMtime = DeviceSync.mtime(f);
			}
		} catch (Exception e) {
			// start empty
		}
		for (Post p : s.posts) {
			if (p.likes == null) {
				p.likes = new LinkedHashMap<>();
			}
			if (p.comments == null) {
				p.comments = new ArrayList<>();
			}
		}
		store = s;
	}

	private static synchronized Store store() {
		if (store == null) {
			reloadNow();
		}
		return store;
	}

	/** Posts newest first: yours and your friends'. */
	public static List<Post> feed() {
		pollReload();
		List<Post> l = new ArrayList<>(store().posts);
		l.removeIf(p -> !p.mine && !PhoneData.get().isFriend(p.author));
		l.sort((a, b) -> Long.compare(b.time, a.time));
		return l;
	}

	public static @Nullable Path imageOf(Post p) {
		if (p.img == null || p.img.isEmpty()) {
			return null;
		}
		Path f = imgDir().resolve(p.img);
		return Files.exists(f) ? f : null;
	}

	private static void add(Post p) {
		Store s = store();
		s.posts.add(p);
		while (s.posts.size() > MAX_POSTS) {
			Post old = s.posts.remove(0);
			try {
				if (old.img != null && !old.img.isEmpty()) {
					Files.deleteIfExists(imgDir().resolve(old.img));
				}
			} catch (Exception e) {
				// ignore
			}
		}
	}

	static String newId() {
		return Long.toString(System.currentTimeMillis() / 1000 % 2_000_000_000L, 36) + Integer.toString(++seq % 1296, 36);
	}

	private static List<String> onlineFriends() {
		List<String> out = new ArrayList<>();
		PhoneData d = PhoneData.get();
		for (String n : d.friends.values()) {
			if (PhoneNet.online(n)) {
				out.add(n);
			}
		}
		return out;
	}

	private static Set<String> audience(Post p) {
		Set<String> to = new LinkedHashSet<>();
		if (!p.mine && PhoneData.get().isFriend(p.author)) {
			to.add(p.author);
		}
		to.addAll(onlineFriends());
		to.removeIf(n -> n.equalsIgnoreCase(PhoneNet.me()));
		return to;
	}

	private static void queue(String to, String type, String body) {
		PENDING.add(new String[] {to, type, body});
	}

	/** Share a photo with a caption. Returns an error, or null when posted (and queued for online friends). */
	public static @Nullable String post(Path file, String caption) {
		caption = PhoneNet.clean(caption == null ? "" : caption).replace('|', '/');
		if (caption.length() > MAX_CAPTION) {
			caption = caption.substring(0, MAX_CAPTION);
		}
		try {
			BufferedImage src;
			try (InputStream is = Files.newInputStream(file)) {
				src = ImageIO.read(is);
			}
			if (src == null) {
				return "Could not read that picture";
			}
			byte[] jpg = encode(src);
			if (jpg == null) {
				return "That picture is too big to share";
			}
			String id = newId();
			long time = System.currentTimeMillis();
			Post p = new Post();
			p.id = id;
			p.author = PhoneNet.me();
			p.mine = true;
			p.time = time;
			p.caption = caption;
			p.img = saveImage(PhoneData.key(p.author) + "_" + id, jpg);
			add(p);
			dirty = true;
			String b64 = Base64.getUrlEncoder().withoutPadding().encodeToString(jpg);
			int n = (b64.length() + CHUNK - 1) / CHUNK;
			for (String to : onlineFriends()) {
				queue(to, POST, id + "|" + time + "|" + caption);
				for (int i = 0; i < n; i++) {
					queue(to, POST, id + "." + i + "." + n + "." + b64.substring(i * CHUNK, Math.min(b64.length(), (i + 1) * CHUNK)));
				}
			}
			save();
			status = "Posted";
			return null;
		} catch (Exception e) {
			return "Could not post that picture";
		}
	}

	public static void toggleLike(Post p) {
		String me = PhoneNet.me();
		boolean on = !p.liked();
		if (on) {
			p.likes.put(PhoneData.key(me), me);
		} else {
			p.likes.remove(PhoneData.key(me));
		}
		save();
		for (String to : audience(p)) {
			queue(to, LIKE, p.id + "|" + (on ? 1 : 0));
		}
	}

	public static boolean comment(Post p, String text) {
		text = PhoneNet.clean(text == null ? "" : text);
		if (text.isEmpty()) {
			return false;
		}
		if (text.length() > MAX_COMMENT) {
			text = text.substring(0, MAX_COMMENT);
		}
		Comment c = new Comment();
		c.id = newId();
		c.author = PhoneNet.me();
		c.text = text;
		c.time = System.currentTimeMillis();
		p.comments.add(c);
		while (p.comments.size() > 60) {
			p.comments.remove(0);
		}
		save();
		for (String to : audience(p)) {
			queue(to, COMMENT, p.id + "|" + c.id + "|" + text);
		}
		return true;
	}

	private static @Nullable Post find(String id) {
		for (Post p : store().posts) {
			if (p.id.equals(id)) {
				return p;
			}
		}
		return null;
	}

	private static @Nullable Post find(String author, String id) {
		for (Post p : store().posts) {
			if (p.id.equals(id) && p.author.equalsIgnoreCase(author)) {
				return p;
			}
		}
		return null;
	}

	/** One social packet that passed sender, block and flood checks. Friends only. */
	static void receive(String from, String type, String text) {
		if (!PhoneData.get().isFriend(from)) {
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
						PhoneNet.notify(Component.literal("Social"), Component.literal(from + " shared a photo"), 1.3f);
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
					post.likes.put(PhoneData.key(from), from);
				} else if (p[1].equals("0")) {
					post.likes.remove(PhoneData.key(from));
				}
				dirty = true;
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
					PhoneNet.notify(Component.literal("Social"), Component.literal(from + ": " + c.text), 1.5f);
				}
				dirty = true;
			}
			case SYNC -> {
				int sent = 0;
				List<Post> mine = new ArrayList<>(store().posts);
				mine.sort((a, b) -> Long.compare(b.time, a.time));
				for (Post p : mine) {
					if (!p.mine && !p.author.equalsIgnoreCase(PhoneNet.me())) {
						continue;
					}
					queue(from, POST, p.id + "|" + p.time + "|" + cut(p.caption == null ? "" : p.caption, MAX_CAPTION));
					Path img = imageOf(p);
					if (img != null) {
						try {
							BufferedImage bi = ImageIO.read(img.toFile());
							byte[] jpg = bi != null ? encode(bi) : null;
							if (jpg != null) {
								String b64 = Base64.getUrlEncoder().withoutPadding().encodeToString(jpg);
								int n = (b64.length() + CHUNK - 1) / CHUNK;
								for (int i = 0; i < n; i++) {
									queue(from, POST, p.id + "." + i + "." + n + "." + b64.substring(i * CHUNK, Math.min(b64.length(), (i + 1) * CHUNK)));
								}
							}
						} catch (Exception ignored) {
						}
					}
					if (++sent >= 5) {
						break;
					}
				}
			}
			default -> {
			}
		}
		if (dirty) {
			save();
		}
	}

	public static void requestSync(boolean force) {
		long now = System.currentTimeMillis();
		if (!force && now - lastSyncMs < 20_000) {
			return;
		}
		lastSyncMs = now;
		List<String> on = onlineFriends();
		for (String to : on) {
			queue(to, SYNC, "");
		}
		if (force) {
			status = on.isEmpty() ? "No friends online" : "Syncing with " + on.size() + "...";
		}
	}

	private static void pollReload() {
		long now = System.currentTimeMillis();
		if (now - lastPollMs < 250 || dirty) {
			return;
		}
		lastPollMs = now;
		Path f = DeviceSync.socialFile();
		long mt = DeviceSync.mtime(f);
		if (mt > 0 && mt != lastMtime) {
			reloadNow();
		}
	}

	private static String cut(String s, int n) {
		return s.length() > n ? s.substring(0, n) : s;
	}

	private static void piece(String from, String id, int idx, int total, String data) {
		if (total < 1 || total > MAX_PIECES || idx < 0 || idx >= total || data.length() > CHUNK) {
			return;
		}
		String key = PhoneData.key(from) + "/" + id;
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
			post = new Post();
			post.id = id;
			post.author = from;
			post.time = System.currentTimeMillis();
			add(post);
		}
		if (in.got < total) {
			return;
		}
		IN.remove(key);
		StringBuilder b = new StringBuilder();
		for (String s : in.parts) {
			b.append(s);
		}
		try {
			byte[] jpg = Base64.getUrlDecoder().decode(b.toString());
			if (jpg.length > MAX_BYTES) {
				return;
			}
			post.img = saveImage(PhoneData.key(from) + "_" + id, jpg);
			dirty = true;
		} catch (Exception e) {
			// bad photo
		}
	}

	/** Stores the JPEG as a PNG (the photo loader reads PNG). */
	private static String saveImage(String name, byte[] jpg) throws Exception {
		BufferedImage bi = ImageIO.read(new ByteArrayInputStream(jpg));
		if (bi == null) {
			return "";
		}
		Files.createDirectories(imgDir());
		String fn = name.replaceAll("[^a-z0-9_]", "") + ".png";
		ImageIO.write(bi, "png", imgDir().resolve(fn).toFile());
		return fn;
	}

	private static byte @Nullable [] encode(BufferedImage src) throws Exception {
		int maxSide = 240;
		for (float q = 0.7f; maxSide >= 96; q -= 0.15f) {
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
				q = 0.75f;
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

	/** Every client tick: hand a few packets to the throttled queue, drop stale half photos, save. */
	public static void tick() {
		for (int i = 0; i < 2 && !PENDING.isEmpty(); i++) {
			if (PhoneNet.queued() >= 8) {
				break;
			}
			String[] p = PENDING.peekFirst();
			if (!PhoneNet.sendRaw(p[0], p[1], p[2])) {
				break;
			}
			PENDING.pollFirst();
		}
		long now = System.currentTimeMillis();
		IN.values().removeIf(in -> now - in.at > 300_000);
		if (dirty && now - lastSave > 500) {
			save();
		} else {
			pollReload();
		}
	}

	static synchronized void save() {
		dirty = false;
		lastSave = System.currentTimeMillis();
		try {
			Path f = DeviceSync.socialFile();
			DeviceSync.atomicWrite(f, GSON.toJson(store()));
			lastMtime = DeviceSync.mtime(f);
		} catch (Exception e) {
			// ignore
		}
	}

	static {
		Locale.getDefault();
	}
}