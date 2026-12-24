package dev.glchd.iceboatracing.core;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Settings, personal bests and ghost recordings in config/iceboatracing.json. */
public final class RaceConfig {
	public static final String[] WOODS = {"Oak", "Spruce", "Birch", "Cherry", "Bamboo"};
	public static final int[] WOOD_COLORS = {0xB07A45, 0x6B4A2B, 0xD7C185, 0xE0A0A0, 0xC8B45A};
	public static final int[] WOOD_DARK = {0x7A5230, 0x46301B, 0xA08C55, 0xB06E72, 0x8E7C36};

	public boolean enabled = true;
	public String boatWood = "Oak";
	public boolean ghost = true;
	public boolean particles = true;
	public boolean sounds = true;
	public double steeringSensitivity = 1.0;
	public int lastTrack = 0;
	public int racesFinished = 0;
	public int onlineWins = 0;
	public int onlineLosses = 0;

	/** Best 3-lap race time per track (seconds, 0 = none). */
	public Map<String, Double> bestRace = new LinkedHashMap<>();
	/** Best single lap per track. */
	public Map<String, Double> bestLap = new LinkedHashMap<>();
	/** Encoded personal-best ghost per track. */
	public Map<String, String> ghosts = new LinkedHashMap<>();
	/** Recent finish times per track (for the mini leaderboard). */
	public Map<String, List<Double>> recent = new LinkedHashMap<>();

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	public int woodIndex() {
		for (int i = 0; i < WOODS.length; i++) {
			if (WOODS[i].equalsIgnoreCase(boatWood)) return i;
		}
		return 0;
	}

	private static String key(int track) {
		return Track.NAMES[Math.floorMod(track, Track.COUNT)].replace(' ', '_');
	}

	public double bestRace(int track) {
		Double d = bestRace.get(key(track));
		return d == null ? 0 : d;
	}

	public double bestLap(int track) {
		Double d = bestLap.get(key(track));
		return d == null ? 0 : d;
	}

	public Ghost ghost(int track) {
		return Ghost.decode(ghosts.get(key(track)));
	}

	public List<Double> recent(int track) {
		List<Double> l = recent.get(key(track));
		return l == null ? new ArrayList<>() : l;
	}

	/**
	 * Records a finished race. Returns true when it is a new personal best for the track.
	 * The ghost is replaced only by a faster finish.
	 */
	public boolean recordFinish(int track, double total, List<Double> lapTimes, Ghost run) {
		racesFinished++;
		String k = key(track);
		for (double lt : lapTimes) {
			double b = bestLap(track);
			if (lt > 0 && (b == 0 || lt < b)) {
				bestLap.put(k, lt);
			}
		}
		List<Double> r = recent.computeIfAbsent(k, q -> new ArrayList<>());
		r.add(total);
		while (r.size() > 8) {
			r.remove(0);
		}
		double best = bestRace(track);
		if (best == 0 || total < best) {
			bestRace.put(k, total);
			if (run != null && !run.isEmpty()) {
				ghosts.put(k, run.encode());
			}
			return true;
		}
		return false;
	}

	public void clearRecords() {
		bestRace.clear();
		bestLap.clear();
		ghosts.clear();
		recent.clear();
	}

	public void sanitize() {
		boatWood = WOODS[woodIndex()];
		if (Double.isNaN(steeringSensitivity)) steeringSensitivity = 1.0;
		steeringSensitivity = Math.max(0.5, Math.min(1.5, steeringSensitivity));
		lastTrack = Math.floorMod(lastTrack, Track.COUNT);
		racesFinished = Math.max(0, racesFinished);
		onlineWins = Math.max(0, onlineWins);
		onlineLosses = Math.max(0, onlineLosses);
		if (bestRace == null) bestRace = new LinkedHashMap<>();
		if (bestLap == null) bestLap = new LinkedHashMap<>();
		if (ghosts == null) ghosts = new LinkedHashMap<>();
		if (recent == null) recent = new LinkedHashMap<>();
	}

	public static RaceConfig load(Path file) {
		RaceConfig c = null;
		try {
			if (Files.exists(file)) {
				c = GSON.fromJson(Files.readString(file, StandardCharsets.UTF_8), RaceConfig.class);
			}
		} catch (Exception e) {
			c = null;
		}
		if (c == null) c = new RaceConfig();
		c.sanitize();
		return c;
	}

	public void save(Path file) throws Exception {
		sanitize();
		if (file.getParent() != null) Files.createDirectories(file.getParent());
		Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
		Files.writeString(tmp, GSON.toJson(this), StandardCharsets.UTF_8);
		Files.move(tmp, file, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
	}
}
