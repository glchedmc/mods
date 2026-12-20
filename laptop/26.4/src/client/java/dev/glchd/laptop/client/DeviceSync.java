package dev.glchd.laptop.client;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.loader.api.FabricLoader;

/**
 * Shared local storage under {@code config/glchd_devices/} so Laptop and Phone stay in sync in real time
 * via atomic writes and file-mtime live reload. Automatically migrates legacy data once.
 */
public final class DeviceSync {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static Path overrideDir;
	private static long lastDevicesMtime = -1L;
	private static long lastPollMs;

	public static final class SharedDevices {
		public Map<String, String> friends = new LinkedHashMap<>();
		public Map<String, String> incoming = new LinkedHashMap<>();
		public Map<String, String> outgoing = new LinkedHashMap<>();
		public Map<String, String> blocked = new LinkedHashMap<>();
		public Map<String, LaptopData.Conv> convs = new LinkedHashMap<>();
	}

	private DeviceSync() {
	}

	public static void setDirForTest(Path dir) {
		overrideDir = dir;
		lastDevicesMtime = -1L;
		lastPollMs = 0L;
	}

	public static Path dir() {
		if (overrideDir != null) {
			return overrideDir;
		}
		return FabricLoader.getInstance().getConfigDir().resolve("glchd_devices");
	}

	public static Path devicesFile() { return dir().resolve("devices.json"); }
	public static Path socialFile() { return dir().resolve("social.json"); }
	public static Path socialImgDir() { return dir().resolve("social"); }
	public static Path findMyFile() { return dir().resolve("findmy.json"); }
	public static Path marketFile() { return dir().resolve("market.json"); }

	public static void atomicWrite(Path target, String content) throws Exception {
		Files.createDirectories(target.getParent());
		Path tmp = target.resolveSibling(target.getFileName().toString() + ".tmp." + System.nanoTime());
		Files.writeString(tmp, content, StandardCharsets.UTF_8);
		try {
			Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
		} catch (Exception e) {
			Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
		}
	}

	public static long mtime(Path p) {
		try {
			return Files.exists(p) ? Files.getLastModifiedTime(p).toMillis() : -1L;
		} catch (Exception e) {
			return -1L;
		}
	}

	public static void loadDevices(LaptopData d) {
		Path f = devicesFile();
		if (!Files.exists(f)) {
			saveDevices(d);
			return;
		}
		applyDevicesFromFile(d, f);
	}

	private static void applyDevicesFromFile(LaptopData d, Path f) {
		try {
			long mt = mtime(f);
			SharedDevices s = GSON.fromJson(Files.readString(f, StandardCharsets.UTF_8), SharedDevices.class);
			if (s != null) {
				d.friends = s.friends != null ? s.friends : new LinkedHashMap<>();
				d.incoming = s.incoming != null ? s.incoming : new LinkedHashMap<>();
				d.outgoing = s.outgoing != null ? s.outgoing : new LinkedHashMap<>();
				d.blocked = s.blocked != null ? s.blocked : new LinkedHashMap<>();
				d.convs = s.convs != null ? s.convs : new LinkedHashMap<>();
				for (LaptopData.Conv c : d.convs.values()) {
					if (c.msgs == null) {
						c.msgs = new ArrayList<>();
					}
				}
				lastDevicesMtime = mt;
			}
		} catch (Exception ignored) {
		}
	}

	public static void saveDevices(LaptopData d) {
		try {
			SharedDevices s = new SharedDevices();
			s.friends = d.friends != null ? d.friends : new LinkedHashMap<>();
			s.incoming = d.incoming != null ? d.incoming : new LinkedHashMap<>();
			s.outgoing = d.outgoing != null ? d.outgoing : new LinkedHashMap<>();
			s.blocked = d.blocked != null ? d.blocked : new LinkedHashMap<>();
			s.convs = d.convs != null ? d.convs : new LinkedHashMap<>();
			Path f = devicesFile();
			atomicWrite(f, GSON.toJson(s));
			lastDevicesMtime = mtime(f);
		} catch (Exception ignored) {
		}
	}

	public static void pollDevices(LaptopData d, boolean hasUnsavedLocal) {
		long now = System.currentTimeMillis();
		if (now - lastPollMs < 250 || hasUnsavedLocal) {
			return;
		}
		lastPollMs = now;
		Path f = devicesFile();
		long mt = mtime(f);
		if (mt > 0 && mt != lastDevicesMtime) {
			applyDevicesFromFile(d, f);
		}
	}

	public static void migrateLegacySocialIfNeeded() {
		if (overrideDir != null || Files.exists(socialFile())) {
			return;
		}
		try {
			Path cfg = FabricLoader.getInstance().getConfigDir();
			Path phoneSocial = cfg.resolve("phone").resolve("social.json");
			Path laptopSocial = cfg.resolve("laptop").resolve("feed").resolve("feed.json");
			Files.createDirectories(socialImgDir());
			copyImages(cfg.resolve("phone").resolve("social"), socialImgDir());
			copyImages(cfg.resolve("laptop").resolve("feed"), socialImgDir());
			if (Files.exists(phoneSocial)) {
				atomicWrite(socialFile(), Files.readString(phoneSocial, StandardCharsets.UTF_8));
			} else if (Files.exists(laptopSocial)) {
				atomicWrite(socialFile(), Files.readString(laptopSocial, StandardCharsets.UTF_8));
			}
		} catch (Exception ignored) {
		}
	}

	private static void copyImages(Path fromDir, Path toDir) {
		if (!Files.isDirectory(fromDir)) {
			return;
		}
		try (var stream = Files.list(fromDir)) {
			List<Path> list = stream.toList();
			for (Path p : list) {
				String n = p.getFileName().toString().toLowerCase();
				if (Files.isRegularFile(p) && (n.endsWith(".jpg") || n.endsWith(".jpeg") || n.endsWith(".png"))) {
					Path dst = toDir.resolve(p.getFileName());
					if (!Files.exists(dst)) {
						Files.copy(p, dst);
					}
				}
			}
		} catch (Exception ignored) {
		}
	}
}
