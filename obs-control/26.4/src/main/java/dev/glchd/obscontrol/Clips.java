package dev.glchd.obscontrol;

import com.mojang.blaze3d.Blaze3D;
import dev.glchd.obscontrol.ui.Ui;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Deque;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.concurrent.CopyOnWriteArrayList;

/** Saves the replay buffer (manual key or auto event) and keeps the list of clips made this session. */
public final class Clips {
	public static final class Clip {
		public final long time;
		public final String label;
		public volatile String path = "";
		/** 0 saving, 1 saved, 2 failed */
		public volatile int state;

		Clip(long time, String label) {
			this.time = time;
			this.label = label;
		}

		public String fileName() {
			try {
				return path.isEmpty() ? "" : Path.of(path).getFileName().toString();
			} catch (Exception e) {
				return path;
			}
		}

		public String clock() {
			return DateTimeFormatter.ofPattern("HH:mm:ss").format(LocalTime.ofInstant(Instant.ofEpochMilli(time), ZoneId.systemDefault()));
		}
	}

	public static final List<Clip> LIST = new CopyOnWriteArrayList<>();
	public static volatile int version;
	public static volatile Clip last;
	private static final Deque<Clip> AWAITING = new ConcurrentLinkedDeque<>();
	private static final Set<String> PENDING = new LinkedHashSet<>();
	private static long pendingAt;
	private static long lastClipAt;
	private static long lastFailToast;

	private Clips() {
	}

	/** An auto-clip event happened (game thread). Waits the configured delay so the clip has the aftermath; merges events that land in the same window. */
	public static void event(ClipEvent e) {
		ObsConfig c = ObsConfig.get();
		if (!c.enabled || !c.autoClips || !c.eventOn(e) || !ObsClient.I.isConnected() || !ObsClient.I.replayActive) {
			return;
		}
		long now = System.currentTimeMillis();
		if (pendingAt > 0) {
			PENDING.add(e.label);
			return;
		}
		if (now - lastClipAt < c.clipCooldown * 1000L) {
			return;
		}
		PENDING.clear();
		PENDING.add(e.label);
		pendingAt = now + c.clipDelay * 1000L;
	}

	/** Game thread, every tick: fires a waiting auto clip once its delay is over. */
	public static void tick() {
		if (pendingAt > 0 && System.currentTimeMillis() >= pendingAt) {
			String label = String.join(" + ", PENDING);
			pendingAt = 0;
			PENDING.clear();
			save(label, true);
		}
	}

	/** The clip key. */
	public static void manual() {
		if (!ObsClient.I.isConnected()) {
			ObsHud.notConnected();
			return;
		}
		save("Manual", false);
	}

	public static void save(String label, boolean auto) {
		if (!ObsClient.I.isConnected()) {
			return;
		}
		Clip c = new Clip(System.currentTimeMillis(), label);
		lastClipAt = c.time;
		LIST.add(0, c);
		while (LIST.size() > 30) {
			LIST.remove(LIST.size() - 1);
		}
		last = c;
		version++;
		AWAITING.addLast(c);
		ObsClient.I.request("SaveReplayBuffer", null, r -> {
			if (r.ok()) {
				ObsHud.clipToast(label);
				// normally ReplayBufferSaved arrives first; this is the fallback
				ObsClient.I.later(5000, () -> {
					if (AWAITING.remove(c)) {
						fetchPath(c);
					}
				});
			} else {
				AWAITING.remove(c);
				c.state = 2;
				version++;
				long now = System.currentTimeMillis();
				if (!auto || now - lastFailToast > 30000) {
					lastFailToast = now;
					ObsHud.toast(r.code() == 501 ? "Clip failed: the replay buffer isn't running" : "Clip failed: " + (r.comment().isEmpty() ? "no answer from OBS" : r.comment()), Ui.C_BAD);
				}
			}
		});
	}

	/** ReplayBufferSaved event from OBS (also fires for clips saved with OBS's own hotkey). */
	static void onSaved(String eventPath) {
		Clip c = AWAITING.pollFirst();
		if (c == null) {
			c = new Clip(System.currentTimeMillis(), "OBS");
			LIST.add(0, c);
			last = c;
			ObsHud.clipToast("OBS");
		}
		if (eventPath != null && !eventPath.isEmpty()) {
			c.path = eventPath;
		}
		c.state = 1;
		version++;
		fetchPath(c);
	}

	private static void fetchPath(Clip c) {
		ObsClient.I.request("GetLastReplayBufferReplay", null, r -> {
			if (r.ok() && !r.str("savedReplayPath").isEmpty()) {
				c.path = r.str("savedReplayPath");
			}
			if (c.state == 0) {
				c.state = c.path.isEmpty() ? 2 : 1;
			}
			version++;
		});
	}

	/** Opens the folder of a clip (or OBS's recording folder). Game thread; the folder must be on this computer. */
	public static void openFolder(Clip c) {
		try {
			Path dir = null;
			if (c != null && !c.path.isEmpty()) {
				dir = Path.of(c.path).getParent();
			} else if (!ObsClient.I.recordDir.isEmpty()) {
				dir = Path.of(ObsClient.I.recordDir);
			}
			if (dir == null || !Files.isDirectory(dir)) {
				ObsHud.toast("Clips folder not found on this computer", Ui.C_WARN);
				return;
			}
			Blaze3D.openPath(dir);
		} catch (Exception e) {
			ObsHud.toast("Couldn't open the clips folder", Ui.C_WARN);
		}
	}
}
