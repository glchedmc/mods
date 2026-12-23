package dev.glchd.replaystudio.core;

import com.google.gson.Gson;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;

/** Lightweight summary of a saved .rsr replay + its optional .rsr.json project for the Replay Library. */
public final class ReplayMeta {
	private static final Gson GSON = new Gson();

	public final String world;
	public final String dimension;
	public final String recorder;
	public final int ticks;
	public final int keyframeCount;
	public final int markerCount;
	public final boolean hasProject;
	public final boolean shortsEnabled;

	public ReplayMeta(String world, String dimension, String recorder, int ticks, int keyframeCount, int markerCount, boolean hasProject, boolean shortsEnabled) {
		this.world = world == null || world.isBlank() ? "Unknown World" : world;
		this.dimension = dimension == null ? "" : dimension;
		this.recorder = recorder == null ? "" : recorder;
		this.ticks = Math.max(0, ticks);
		this.keyframeCount = Math.max(0, keyframeCount);
		this.markerCount = Math.max(0, markerCount);
		this.hasProject = hasProject;
		this.shortsEnabled = shortsEnabled;
	}

	public double durationSeconds() {
		return ticks / 20.0;
	}

	public static ReplayMeta read(Path rsrFile) {
		String world = "Unknown World";
		String dim = "";
		String rec = "";
		int ticks = 0;
		int markers = 0;
		try (InputStream in = Files.newInputStream(rsrFile)) {
			ReplayData d = ReplayIO.read(in);
			world = d.meta.getOrDefault("world", world);
			dim = d.meta.getOrDefault("dimension", "");
			rec = d.meta.getOrDefault("recorder", "");
			ticks = d.ticks;
			markers = d.markers.size();
		} catch (Exception ignored) {
		}
		int keyframes = 0;
		boolean hasProj = false;
		boolean shortsOn = false;
		Path pf = rsrFile.resolveSibling(rsrFile.getFileName() + ".json");
		if (Files.exists(pf)) {
			try {
				Project p = GSON.fromJson(Files.readString(pf), Project.class);
				if (p != null) {
					hasProj = true;
					if (p.camera != null && p.camera.keys != null) keyframes += p.camera.keys.size();
					if (p.speed != null && p.speed.keys != null) keyframes += p.speed.keys.size();
					if (p.time != null && p.time.keys != null) keyframes += p.time.keys.size();
					if (p.weather != null && p.weather.keys != null) keyframes += p.weather.keys.size();
					if (p.markers != null) markers += p.markers.size();
					if (p.shorts != null) shortsOn = p.shorts.enabled;
				}
			} catch (Exception ignored) {
			}
		}
		return new ReplayMeta(world, dim, rec, ticks, keyframes, markers, hasProj, shortsOn);
	}
}
