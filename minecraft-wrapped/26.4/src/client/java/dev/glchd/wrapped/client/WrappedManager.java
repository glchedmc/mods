package dev.glchd.wrapped.client;

import dev.glchd.wrapped.core.DataAggregator;
import dev.glchd.wrapped.core.Instance;
import dev.glchd.wrapped.core.MinecraftScanner;
import dev.glchd.wrapped.core.WrappedData;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.client.Minecraft;

/** Runs the whole-computer scan on a background thread and caches one Wrapped per timeframe. */
public final class WrappedManager {
	private static volatile MinecraftScanner.Progress progress = new MinecraftScanner.Progress();
	private static volatile DataAggregator.RawData raw;
	private static volatile List<Instance> instances = List.of();
	private static volatile boolean scanning;
	private static volatile int version;
	private static volatile long scanMs;
	private static final Map<Integer, WrappedData> CACHE = new ConcurrentHashMap<>();

	private WrappedManager() {
	}

	public static MinecraftScanner.Progress progress() {
		return progress;
	}

	public static boolean scanning() {
		return scanning;
	}

	public static DataAggregator.RawData raw() {
		return raw;
	}

	public static List<Instance> instances() {
		return instances;
	}

	/** Bumped every time a scan finishes, so screens know to refresh. */
	public static int version() {
		return version;
	}

	public static long scanMs() {
		return scanMs;
	}

	public static void ensureScanned() {
		if (raw == null && !scanning) {
			startScan();
		}
	}

	public static synchronized void startScan() {
		if (scanning) {
			return;
		}
		WrappedConfig cfg = WrappedConfig.get();
		MinecraftScanner.Options o = new MinecraftScanner.Options();
		o.deepScan = cfg.deepScan;
		o.deepDepth = cfg.deepDepth;
		try {
			o.currentGameDir = Minecraft.getInstance().gameDirectory.toPath().toAbsolutePath();
		} catch (Exception ignored) {
		}
		List<Path> extra = new ArrayList<>();
		for (String s : cfg.extraFolders) {
			Path p = expand(s);
			if (p != null) {
				extra.add(p);
			}
		}
		o.extraFolders = extra;
		MinecraftScanner.Progress p = new MinecraftScanner.Progress();
		progress = p;
		scanning = true;
		Thread t = new Thread(() -> {
			long t0 = System.currentTimeMillis();
			try {
				List<Instance> found = new MinecraftScanner().scan(o, p);
				instances = found;
				p.phase = "Reading your Minecraft data";
				DataAggregator.RawData r = new DataAggregator(ZoneId.systemDefault(), p).collect(found);
				CACHE.clear();
				raw = r;
				WrappedClient.LOGGER.info("Minecraft Wrapped: {} instances from {} launchers, {} sessions, {} worlds, {} screenshots in {} ms",
					found.size(), MinecraftScanner.byLauncher(found).size(), r.sessions.size(), r.worlds.size(), r.shots.size(),
					System.currentTimeMillis() - t0);
			} catch (Throwable e) {
				p.error = String.valueOf(e);
				WrappedClient.LOGGER.warn("Minecraft Wrapped scan failed", e);
				if (raw == null) {
					raw = new DataAggregator.RawData();
				}
			} finally {
				scanMs = System.currentTimeMillis() - t0;
				p.done = true;
				scanning = false;
				MacPermissions.probeAsync(null);
				version++;
			}
		}, "Minecraft Wrapped scan");
		t.setDaemon(true);
		t.setPriority(Thread.MIN_PRIORITY);
		t.start();
	}

	public static void cancel() {
		progress.cancelled = true;
	}

	static Path expand(String s) {
		if (s == null || s.isBlank()) {
			return null;
		}
		s = s.trim();
		if (s.startsWith("\"") && s.endsWith("\"") && s.length() > 1) {
			s = s.substring(1, s.length() - 1);
		}
		if (s.equals("~") || s.startsWith("~/") || s.startsWith("~\\")) {
			s = System.getProperty("user.home") + s.substring(1);
		}
		try {
			return Paths.get(s);
		} catch (Exception e) {
			return null;
		}
	}

	public static int currentYear() {
		return LocalDate.now().getYear();
	}

	/** The timeframe picked in settings: this year unless changed. */
	public static int selectedYear() {
		int y = WrappedConfig.get().year;
		return y < 0 ? currentYear() : y;
	}

	/** This year, the other years with data (newest first), then All Time. */
	public static List<Integer> timeframes() {
		List<Integer> out = new ArrayList<>();
		out.add(currentYear());
		DataAggregator.RawData r = raw;
		if (r != null) {
			for (Integer y : r.years.descendingSet()) {
				if (!out.contains(y)) {
					out.add(y);
				}
			}
		}
		out.add(0);
		return out;
	}

	public static WrappedData get(int year) {
		DataAggregator.RawData r = raw;
		if (r == null) {
			return null;
		}
		return CACHE.computeIfAbsent(year, y -> new DataAggregator(ZoneId.systemDefault(), null).summarize(r, y));
	}

	public static String label(int year) {
		return year == 0 ? "All Time" : Integer.toString(year);
	}
}
