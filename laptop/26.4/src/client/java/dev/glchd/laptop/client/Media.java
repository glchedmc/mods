package dev.glchd.laptop.client;

import com.mojang.blaze3d.Blaze3D;
import com.mojang.blaze3d.platform.NativeImage;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;

/**
 * Folders the laptop shows: screenshots, the Phone mod's phone_photos, and video clips. Clips come from the OBS Studio Control
 * mod's recording folder (it asks OBS for it) and the clips it saved this session, plus ~/Movies, ~/Videos and
 * .minecraft/recordings. Minecraft has no video decoder, so a clip opens in your system video player.
 */
public final class Media {
	public record Item(Path path, String name, long size, long time, boolean video) {
	}

	private static final Set<String> VIDEO = Set.of("mp4", "mkv", "mov", "flv", "webm", "m4v", "avi", "ts");
	private static final Map<String, List<Item>> CACHE = new HashMap<>();
	private static final Map<String, Long> CACHE_AT = new HashMap<>();
	private static final Map<Path, Ver.Img> THUMBS = new HashMap<>();
	private static int loadsThisFrame;
	private static long frameStamp;

	private Media() {
	}

	public static Path game() {
		return Minecraft.getInstance().gameDirectory.toPath();
	}

	public static Path screenshots() {
		return game().resolve("screenshots");
	}

	public static Path phonePhotos() {
		return game().resolve("phone_photos");
	}

	public static boolean obsInstalled() {
		return FabricLoader.getInstance().isModLoaded("obs_control");
	}

	/** OBS recording folder as reported by the OBS Studio Control mod (empty if unknown). */
	public static String obsRecordDir() {
		try {
			Class<?> c = Class.forName("dev.glchd.obscontrol.ObsClient");
			Object inst = c.getField("I").get(null);
			Object dir = c.getField("recordDir").get(inst);
			return dir == null ? "" : dir.toString();
		} catch (Throwable t) {
			return "";
		}
	}

	public static boolean obsConnected() {
		try {
			Class<?> c = Class.forName("dev.glchd.obscontrol.ObsClient");
			Object inst = c.getField("I").get(null);
			return (boolean) c.getMethod("isConnected").invoke(inst);
		} catch (Throwable t) {
			return false;
		}
	}

	/** Clip files the OBS mod saved this session. */
	private static List<Path> obsSessionClips() {
		List<Path> out = new ArrayList<>();
		try {
			Class<?> c = Class.forName("dev.glchd.obscontrol.Clips");
			for (Object clip : (List<?>) c.getField("LIST").get(null)) {
				Field f = clip.getClass().getField("path");
				String p = (String) f.get(clip);
				if (p != null && !p.isEmpty()) {
					out.add(Path.of(p));
				}
			}
		} catch (Throwable ignored) {
		}
		return out;
	}

	public static List<Path> videoDirs() {
		Set<Path> dirs = new LinkedHashSet<>();
		String obs = obsRecordDir();
		if (!obs.isEmpty()) {
			dirs.add(Path.of(obs));
		}
		String home = System.getProperty("user.home", "");
		if (!home.isEmpty()) {
			dirs.add(Path.of(home, "Movies"));
			dirs.add(Path.of(home, "Videos"));
		}
		dirs.add(game().resolve("recordings"));
		List<Path> l = new ArrayList<>();
		for (Path p : dirs) {
			if (Files.isDirectory(p)) {
				l.add(p);
			}
		}
		return l;
	}

	public static String ext(String name) {
		int i = name.lastIndexOf('.');
		return i < 0 ? "" : name.substring(i + 1).toLowerCase(Locale.ROOT);
	}

	public static boolean isImage(String name) {
		String e = ext(name);
		return e.equals("png") || e.equals("jpg") || e.equals("jpeg");
	}

	public static boolean isVideo(String name) {
		return VIDEO.contains(ext(name));
	}

	private static Item item(Path p) {
		try {
			return new Item(p, p.getFileName().toString(), Files.size(p), Files.getLastModifiedTime(p).toMillis(), isVideo(p.getFileName().toString()));
		} catch (Exception e) {
			return new Item(p, p.getFileName().toString(), 0, 0, false);
		}
	}

	/** Files in a folder, newest first (cached for 3 s). filter: "img", "video" or "all". */
	public static List<Item> list(Path dir, String filter) {
		String key = dir + "|" + filter;
		Long at = CACHE_AT.get(key);
		if (at != null && System.currentTimeMillis() - at < 3000) {
			return CACHE.get(key);
		}
		List<Item> out = new ArrayList<>();
		if (Files.isDirectory(dir)) {
			try (Stream<Path> s = Files.list(dir)) {
				s.filter(Files::isRegularFile).limit(2000).forEach(p -> {
					String n = p.getFileName().toString();
					if (n.startsWith(".")) {
						return;
					}
					if (filter.equals("img") && !isImage(n) || filter.equals("video") && !isVideo(n)) {
						return;
					}
					out.add(item(p));
				});
			} catch (Exception ignored) {
			}
		}
		out.sort((a, b) -> Long.compare(b.time(), a.time()));
		CACHE.put(key, out);
		CACHE_AT.put(key, System.currentTimeMillis());
		return out;
	}

	/** All clips: OBS session clips first, then every video in the clip folders. */
	public static List<Item> clips() {
		Map<Path, Item> m = new java.util.LinkedHashMap<>();
		for (Path p : obsSessionClips()) {
			if (Files.isRegularFile(p)) {
				m.put(p.toAbsolutePath().normalize(), item(p));
			}
		}
		List<Item> rest = new ArrayList<>();
		for (Path d : videoDirs()) {
			for (Item i : list(d, "video")) {
				if (!m.containsKey(i.path().toAbsolutePath().normalize())) {
					rest.add(i);
				}
			}
		}
		rest.sort((a, b) -> Long.compare(b.time(), a.time()));
		List<Item> out = new ArrayList<>(m.values());
		out.addAll(rest);
		return out;
	}

	public static void invalidate() {
		CACHE.clear();
		CACHE_AT.clear();
	}

	public static void open(Path p) {
		try {
			if (!Files.exists(p) && p.getParent() != null) {
				Files.createDirectories(p);
			}
			Blaze3D.openPath(p);
		} catch (Exception ignored) {
		}
	}

	public static String size(long b) {
		if (b < 1024) {
			return b + " B";
		}
		if (b < 1024 * 1024) {
			return String.format(Locale.ROOT, "%.0f KB", b / 1024.0);
		}
		if (b < 1024L * 1024 * 1024) {
			return String.format(Locale.ROOT, "%.1f MB", b / 1048576.0);
		}
		return String.format(Locale.ROOT, "%.2f GB", b / 1073741824.0);
	}

	// ============================================================================================ thumbnails
	/** Thumbnail for an image file: loads at most 2 new ones per frame. Returns null while not loaded yet. */
	public static Ver.Img thumb(Path p, int maxW) {
		Ver.Img t = THUMBS.get(p);
		if (t != null) {
			return t;
		}
		long now = System.nanoTime() / 16_000_000L;
		if (now != frameStamp) {
			frameStamp = now;
			loadsThisFrame = 0;
		}
		if (loadsThisFrame >= 2) {
			return null;
		}
		loadsThisFrame++;
		Ver.Img img = load(p, maxW);
		THUMBS.put(p, img);
		return img;
	}

	public static void releaseThumbs() {
		for (Ver.Img i : THUMBS.values()) {
			Ver.release(i);
		}
		THUMBS.clear();
	}

	static Ver.Img load(Path p, int maxW) {
		try (InputStream in = Files.newInputStream(p)) {
			NativeImage full = NativeImage.read(in);
			NativeImage small = scaleDown(full, maxW);
			full.close();
			return Ver.upload(small);
		} catch (Exception e) {
			return Ver.NONE;
		}
	}

	private static NativeImage scaleDown(NativeImage src, int maxW) {
		int w = src.getWidth(), h = src.getHeight();
		int dw = Math.min(w, maxW), dh = Math.max(1, h * dw / w);
		NativeImage out = new NativeImage(dw, dh, false);
		int n = Math.max(1, Math.min(3, w / dw));
		for (int y = 0; y < dh; y++) {
			for (int x = 0; x < dw; x++) {
				int r = 0, g = 0, b = 0;
				for (int j = 0; j < n; j++) {
					for (int i = 0; i < n; i++) {
						int sx = Math.min(w - 1, (int) ((x + (i + 0.5f) / n) * w / dw));
						int sy = Math.min(h - 1, (int) ((y + (j + 0.5f) / n) * h / dh));
						int px = src.getPixel(sx, sy);
						r += px >> 16 & 255;
						g += px >> 8 & 255;
						b += px & 255;
					}
				}
				int nn = n * n;
				out.setPixel(x, y, 0xFF000000 | (r / nn) << 16 | (g / nn) << 8 | (b / nn));
			}
		}
		return out;
	}
}
