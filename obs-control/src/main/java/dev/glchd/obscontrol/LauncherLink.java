package dev.glchd.obscontrol;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import net.fabricmc.loader.api.FabricLoader;

/**
 * Hand-off to the Saturn launcher through files in the config folder. Runs on the I/O thread only.
 *  - config/obs-control.status.json   written about once a second, only when something changed (plus a 10 s heartbeat for updatedAt)
 *  - config/obs-control.command.json  polled, executed, then deleted
 */
public final class LauncherLink {
	private static String lastBody = "";
	private static long lastWrite;

	private LauncherLink() {
	}

	private static Path dir() {
		return FabricLoader.getInstance().getConfigDir();
	}

	public static String timecode(long ms) {
		long s = Math.max(0, ms / 1000);
		return String.format("%02d:%02d:%02d", s / 3600, s / 60 % 60, s % 60);
	}

	public static void writeStatus(boolean finalWrite) {
		try {
			ObsClient o = ObsClient.I;
			boolean conn = !finalWrite && o.isConnected();
			boolean rec = conn && o.recording;
			JsonObject j = new JsonObject();
			j.addProperty("connected", conn);
			j.addProperty("recording", rec);
			j.addProperty("recordingPaused", rec && o.recPaused);
			j.addProperty("recordTimecode", timecode(rec ? o.recordingMillis() : 0));
			j.addProperty("streaming", conn && o.streaming);
			j.addProperty("replayBuffer", conn && o.replayActive);
			j.addProperty("currentScene", conn ? o.currentScene : "");
			Clips.Clip c = Clips.last;
			if (c != null) {
				JsonObject lc = new JsonObject();
				lc.addProperty("time", Instant.ofEpochMilli(c.time).toString());
				lc.addProperty("event", c.label);
				lc.addProperty("path", c.path);
				j.add("lastClip", lc);
			} else {
				j.add("lastClip", com.google.gson.JsonNull.INSTANCE);
			}
			String body = j.toString();
			long now = System.currentTimeMillis();
			if (!finalWrite && body.equals(lastBody) && now - lastWrite < 10000) {
				return;
			}
			lastBody = body;
			lastWrite = now;
			j.addProperty("updatedAt", Instant.ofEpochMilli(now).toString());
			Path f = dir().resolve("obs-control.status.json");
			Path tmp = dir().resolve("obs-control.status.json.tmp");
			Files.writeString(tmp, j.toString());
			Files.move(tmp, f, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
		} catch (Exception ignored) {
		}
	}

	public static void pollCommand() {
		try {
			Path f = dir().resolve("obs-control.command.json");
			if (!Files.exists(f)) {
				return;
			}
			JsonObject j;
			try {
				j = JsonParser.parseString(Files.readString(f)).getAsJsonObject();
			} catch (Exception bad) {
				// maybe still being written: give it a few seconds, then drop it
				try {
					if (System.currentTimeMillis() - Files.getLastModifiedTime(f).toMillis() > 3000) {
						Files.deleteIfExists(f);
					}
				} catch (IOException ignored) {
				}
				return;
			}
			try {
				Files.delete(f);
			} catch (IOException e) {
				return;
			}
			String action = ObsClient.str(j, "action", "");
			ObsClient o = ObsClient.I;
			switch (action) {
				case "startRecord" -> o.startRecord();
				case "stopRecord" -> o.stopRecord();
				case "saveReplay" -> Clips.save("Launcher", false);
				case "setScene" -> {
					String s = ObsClient.str(j, "scene", "");
					if (!s.isEmpty()) {
						o.setScene(s);
					}
				}
				default -> {
				}
			}
		} catch (Exception ignored) {
		}
	}
}
