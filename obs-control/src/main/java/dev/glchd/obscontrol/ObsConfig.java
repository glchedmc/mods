package dev.glchd.obscontrol;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import net.fabricmc.loader.api.FabricLoader;

/**
 * config/obs-control.json. The OBS password lives in this file only (plain text, same as OBS's own config).
 * Saving is debounced and runs off the game thread; the file is re-read when it changes on disk (the Saturn launcher can edit it).
 */
public final class ObsConfig {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static volatile ObsConfig instance = new ObsConfig();
	private static volatile long seenMtime = -1;
	private static volatile boolean dirty;
	private static ScheduledFuture<?> saveTask;

	// ---- connection (also read by the Saturn launcher)
	public String host = "localhost";
	public int port = 4455;
	public String password = "";
	public boolean autoRecordOnLaunch = false;
	/** situation id (world, menu, paused, inventory, dead, nether, end) -> OBS scene name; empty = do nothing */
	public Map<String, String> sceneRules = new LinkedHashMap<>();

	// ---- general
	public boolean enabled = true;
	public boolean autoConnect = true;
	public String micInput = "";

	// ---- clipping
	public boolean replayAutoStart = true;
	public boolean replaySetLength = true;
	public int replaySeconds = 120;
	public boolean autoClips = true;
	public int clipDelay = 5;
	public int clipCooldown = 20;
	public int lowHealthHearts = 2;
	public Map<String, Boolean> clipEvents = new LinkedHashMap<>();

	// ---- automation
	public boolean autoScenes = true;
	public boolean scenesOnlyWhileRecording = false;
	public boolean autoRecordOnJoin = false;
	public boolean hideMinecraftHudWhileRecording = false;

	// ---- HUD (positions are fractions of the screen; the toast x is its centre)
	public boolean showRec = true;
	public boolean showTimer = true;
	public boolean showStream = true;
	public boolean showClipToast = true;
	public double recX = 0.012, recY = 0.025;
	public double streamX = 0.012, streamY = 0.085;
	public double toastX = 0.5, toastY = 0.1;

	// ---- Shorts helper
	public boolean shortsFrame = false;
	public boolean shortsHideWhileRecording = true;
	public boolean shortsThirds = false;
	public boolean shortsUiZones = false;
	public int shortsDim = 45;

	public static ObsConfig get() {
		return instance;
	}

	public boolean eventOn(ClipEvent e) {
		return clipEvents.getOrDefault(e.id, true);
	}

	public String sceneFor(Situation s) {
		String v = sceneRules.get(s.id);
		return v == null ? "" : v;
	}

	private void normalize() {
		if (host == null) host = "localhost";
		if (password == null) password = "";
		if (micInput == null) micInput = "";
		if (port <= 0 || port > 65535) port = 4455;
		replaySeconds = Math.max(15, Math.min(300, replaySeconds));
		clipDelay = Math.max(0, Math.min(30, clipDelay));
		clipCooldown = Math.max(0, Math.min(300, clipCooldown));
		lowHealthHearts = Math.max(1, Math.min(9, lowHealthHearts));
		shortsDim = Math.max(0, Math.min(90, shortsDim));
		if (sceneRules == null) sceneRules = new LinkedHashMap<>();
		for (Situation s : Situation.values()) {
			sceneRules.putIfAbsent(s.id, "");
			if (sceneRules.get(s.id) == null) sceneRules.put(s.id, "");
		}
		if (clipEvents == null) clipEvents = new LinkedHashMap<>();
		for (ClipEvent e : ClipEvent.values()) {
			clipEvents.putIfAbsent(e.id, Boolean.TRUE);
		}
	}

	private static Path file() {
		return FabricLoader.getInstance().getConfigDir().resolve("obs-control.json");
	}

	public static synchronized void load() {
		try {
			Path f = file();
			if (Files.exists(f)) {
				ObsConfig c = GSON.fromJson(Files.readString(f), ObsConfig.class);
				if (c != null) {
					c.normalize();
					instance = c;
				}
				seenMtime = Files.getLastModifiedTime(f).toMillis();
			} else {
				instance.normalize();
				saveNow();
			}
		} catch (Exception ignored) {
			// half-written or invalid file: keep what we have and try again on the next change
		}
	}

	/** Cheap: one stat call. Re-reads the file when something else (the launcher) changed it. */
	public static void reloadIfChanged() {
		try {
			Path f = file();
			if (!dirty && Files.exists(f) && Files.getLastModifiedTime(f).toMillis() != seenMtime) {
				load();
			}
		} catch (Exception ignored) {
		}
	}

	/** Debounced, off-thread save. Safe to call from sliders and every UI change. */
	public static synchronized void save() {
		dirty = true;
		if (saveTask == null || saveTask.isDone()) {
			saveTask = ObsClient.I.scheduler().schedule(ObsConfig::saveNow, 300, TimeUnit.MILLISECONDS);
		}
	}

	static synchronized void saveNow() {
		try {
			dirty = false;
			Path f = file();
			Path tmp = f.resolveSibling("obs-control.json.tmp");
			Files.writeString(tmp, GSON.toJson(instance));
			Files.move(tmp, f, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
			seenMtime = Files.getLastModifiedTime(f).toMillis();
		} catch (Exception ignored) {
		}
	}
}
