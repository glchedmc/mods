package dev.glchd.fpsboost;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import net.minecraft.client.Minecraft;

/**
 * "Max Power": asks the computer to put more of itself into Minecraft, using only things a normal user may do.
 * - more Sodium chunk-builder threads (sized from the core count), applied live by rebuilding chunks
 * - highest Java thread priority on the render thread and chunk/worker threads (restored when off)
 * - on macOS, runs /usr/bin/caffeinate -i -w <game pid> so the Mac doesn't idle-sleep or throttle while the game runs
 * Raising the whole process priority needs sudo on macOS, so this never tries it.
 */
public final class MaxPower {
	private MaxPower() {
	}

	private static final Map<Thread, Integer> ORIGINAL = new HashMap<>();
	private static Process caffeinate;
	private static int boosted;
	private static boolean hooked;

	public static boolean isMac() {
		return System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("mac");
	}

	public static int cores() {
		return Runtime.getRuntime().availableProcessors();
	}

	/** Chunk builder threads we ask Sodium for: all cores but the render thread, the main thread and one spare (10 cores -> 7). */
	public static int wantedChunkThreads() {
		return Math.max(1, cores() - 3);
	}

	private static boolean active() {
		FpsConfig c = FpsConfig.get();
		return c.enabled && c.maxPower;
	}

	/** Called every 5 seconds and whenever a toggle changes. Turns each part on or off to match the config. */
	public static void sync() {
		FpsConfig c = FpsConfig.get();
		if (!hooked) {
			hooked = true;
			Runtime.getRuntime().addShutdownHook(new Thread(MaxPower::stopCaffeinate, "FPS Boost caffeinate stop"));
		}
		if (active() && c.mpThreadPriority) {
			boostThreads();
		} else {
			restoreThreads();
		}
		if (active() && c.mpCaffeinate && isMac()) {
			startCaffeinate();
		} else {
			stopCaffeinate();
		}
		syncSodiumThreads(active() && c.mpChunkThreads);
	}

	public static void shutdown() {
		stopCaffeinate();
		restoreThreads();
	}

	// ---------------------------------------------------------------- thread priority
	private static boolean isGameThread(Thread t) {
		String n = t.getName();
		return n.equals("Render thread") || n.startsWith("Worker-Main") || n.startsWith("Chunk Render Task Executor")
			|| n.startsWith("Server thread") || n.startsWith("Sodium");
	}

	private static void boostThreads() {
		int n = 0;
		for (Thread t : Thread.getAllStackTraces().keySet()) {
			if (!t.isAlive() || !isGameThread(t)) {
				continue;
			}
			try {
				ORIGINAL.putIfAbsent(t, t.getPriority());
				if (t.getPriority() != Thread.MAX_PRIORITY) {
					t.setPriority(Thread.MAX_PRIORITY);
				}
				n++;
			} catch (SecurityException ignored) {
			}
		}
		ORIGINAL.keySet().removeIf(t -> !t.isAlive());
		boosted = n;
	}

	private static void restoreThreads() {
		if (ORIGINAL.isEmpty()) {
			boosted = 0;
			return;
		}
		ORIGINAL.forEach((t, p) -> {
			try {
				if (t.isAlive()) {
					t.setPriority(p);
				}
			} catch (SecurityException ignored) {
			}
		});
		ORIGINAL.clear();
		boosted = 0;
	}

	public static int boostedThreads() {
		return boosted;
	}

	// ---------------------------------------------------------------- caffeinate (macOS)
	private static synchronized void startCaffeinate() {
		if (caffeinate != null && caffeinate.isAlive()) {
			return;
		}
		Path bin = Path.of("/usr/bin/caffeinate");
		if (!Files.isExecutable(bin)) {
			return;
		}
		try {
			long pid = ProcessHandle.current().pid();
			caffeinate = new ProcessBuilder(bin.toString(), "-i", "-w", Long.toString(pid)).redirectErrorStream(true)
				.redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
			FpsBoost.LOGGER.info("Max Power: caffeinate -i -w {} started (pid {})", pid, caffeinate.pid());
		} catch (Exception e) {
			FpsBoost.LOGGER.warn("Max Power: could not start caffeinate: {}", e.toString());
			caffeinate = null;
		}
	}

	private static synchronized void stopCaffeinate() {
		if (caffeinate != null) {
			caffeinate.destroy();
			FpsBoost.LOGGER.info("Max Power: caffeinate stopped");
			caffeinate = null;
		}
	}

	public static boolean caffeinateRunning() {
		return caffeinate != null && caffeinate.isAlive();
	}

	// ---------------------------------------------------------------- Sodium chunk builder threads
	private static Object sodiumPerformance() throws Exception {
		Class<?> mod = Class.forName("net.caffeinemc.mods.sodium.client.SodiumClientMod");
		Object opts = mod.getMethod("options").invoke(null);
		return opts.getClass().getField("performance").get(opts);
	}

	/** Sodium's chunk builder thread setting (0 = Sodium picks), or -1 if Sodium is missing. */
	public static int sodiumChunkThreads() {
		if (!FpsBoost.sodiumLoaded()) {
			return -1;
		}
		try {
			Object perf = sodiumPerformance();
			return perf.getClass().getField("chunkBuilderThreads").getInt(perf);
		} catch (Throwable t) {
			return -1;
		}
	}

	private static void syncSodiumThreads(boolean on) {
		if (!FpsBoost.sodiumLoaded()) {
			return;
		}
		FpsConfig c = FpsConfig.get();
		try {
			Object perf = sodiumPerformance();
			Field f = perf.getClass().getField("chunkBuilderThreads");
			int cur = f.getInt(perf);
			int want;
			if (on) {
				if (c.mpPrevSodiumThreads < 0) {
					c.mpPrevSodiumThreads = cur;
					FpsConfig.save();
				}
				want = wantedChunkThreads();
			} else {
				if (c.mpPrevSodiumThreads < 0) {
					return;
				}
				want = c.mpPrevSodiumThreads;
				c.mpPrevSodiumThreads = -1;
				FpsConfig.save();
			}
			if (cur == want) {
				return;
			}
			f.setInt(perf, want);
			Class<?> so = Class.forName("net.caffeinemc.mods.sodium.client.gui.SodiumOptions");
			Object opts = Class.forName("net.caffeinemc.mods.sodium.client.SodiumClientMod").getMethod("options").invoke(null);
			Method w = so.getMethod("writeToDisk", so);
			w.invoke(null, opts);
			Minecraft mc = Minecraft.getInstance();
			if (mc.level != null && mc.levelExtractor != null) {
				mc.levelExtractor.allChanged(); // Sodium restarts its chunk builder with the new count
			}
			FpsBoost.LOGGER.info("Max Power: Sodium chunk builder threads {} -> {}", cur, want);
		} catch (Throwable t) {
			FpsBoost.LOGGER.warn("Max Power: could not change Sodium threads: {}", t.toString());
		}
	}

	public static String jvmArgs() {
		return "-Xms6G -Xmx8G -XX:+UseZGC -XX:+AlwaysPreTouch -XX:+DisableExplicitGC";
	}
}
