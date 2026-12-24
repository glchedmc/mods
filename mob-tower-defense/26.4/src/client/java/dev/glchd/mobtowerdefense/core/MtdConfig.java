package dev.glchd.mobtowerdefense.core;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Settings and persistent stats / high scores per map in config/mobtowerdefense.json. */
public final class MtdConfig {
	public boolean enabled = true;
	public boolean soundEffects = true;
	public boolean showRangeAlways = false;
	public boolean allowChallenges = true;
	public boolean autoWaveDefault = false;
	/** 0 = /msg, 1 = /tell, 2 = /w */
	public int whisperCmd = 0;
	public int lastMap = 0;
	public boolean lastEndless = false;
	/** Players known to have the mod. */
	public List<String> knownPlayers = new ArrayList<>();

	public int gamesPlayed = 0;
	public int victories = 0;
	public int totalKills = 0;
	public int versusPlayed = 0;
	public int versusWins = 0;
	public int bestWaveEndless = 0;
	/** Per map (enum name) -> best score / best wave / wins. */
	public Map<String, Integer> bestScore = new LinkedHashMap<>();
	public Map<String, Integer> bestWave = new LinkedHashMap<>();
	public Map<String, Integer> mapWins = new LinkedHashMap<>();

	private static final String[] WHISPER_CMDS = {"msg", "tell", "w"};
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	public String whisper() {
		return WHISPER_CMDS[Math.floorMod(whisperCmd, WHISPER_CMDS.length)];
	}

	public boolean knows(String name) {
		for (String s : knownPlayers) {
			if (s.equalsIgnoreCase(name)) {
				return true;
			}
		}
		return false;
	}

	public void markKnown(String name) {
		if (!knows(name) && knownPlayers.size() < 500) {
			knownPlayers.add(name);
		}
	}

	public void recordSolo(TdMap map, boolean won, int wave, int score, int kills, boolean endless) {
		gamesPlayed++;
		if (won) {
			victories++;
			mapWins.merge(map.name(), 1, Integer::sum);
		}
		totalKills += Math.max(0, kills);
		bestScore.merge(map.name(), Math.max(0, score), Math::max);
		bestWave.merge(map.name(), Math.max(0, wave), Math::max);
		if (endless) {
			bestWaveEndless = Math.max(bestWaveEndless, wave);
		}
	}

	public void recordVersus(boolean won, int kills) {
		versusPlayed++;
		if (won) {
			versusWins++;
		}
		totalKills += Math.max(0, kills);
	}

	public int get(Map<String, Integer> m, TdMap map) {
		Integer v = m.get(map.name());
		return v == null ? 0 : v;
	}

	public void resetStats() {
		gamesPlayed = 0;
		victories = 0;
		totalKills = 0;
		versusPlayed = 0;
		versusWins = 0;
		bestWaveEndless = 0;
		bestScore.clear();
		bestWave.clear();
		mapWins.clear();
	}

	public void sanitize() {
		whisperCmd = Math.floorMod(whisperCmd, WHISPER_CMDS.length);
		lastMap = Math.max(0, Math.min(TdMap.values().length - 1, lastMap));
		if (knownPlayers == null) {
			knownPlayers = new ArrayList<>();
		}
		knownPlayers.removeIf(s -> s == null || !MtdProtocol.NAME.matcher(s).matches());
		if (bestScore == null) {
			bestScore = new LinkedHashMap<>();
		}
		if (bestWave == null) {
			bestWave = new LinkedHashMap<>();
		}
		if (mapWins == null) {
			mapWins = new LinkedHashMap<>();
		}
		gamesPlayed = Math.max(0, gamesPlayed);
		victories = Math.max(0, victories);
		totalKills = Math.max(0, totalKills);
		versusPlayed = Math.max(0, versusPlayed);
		versusWins = Math.max(0, Math.min(versusPlayed, versusWins));
		bestWaveEndless = Math.max(0, bestWaveEndless);
	}

	public static MtdConfig load(Path file) {
		MtdConfig c = null;
		try {
			if (Files.exists(file)) {
				c = GSON.fromJson(Files.readString(file, StandardCharsets.UTF_8), MtdConfig.class);
			}
		} catch (Exception e) {
			c = null;
		}
		if (c == null) {
			c = new MtdConfig();
		}
		c.sanitize();
		return c;
	}

	public void save(Path file) throws Exception {
		sanitize();
		if (file.getParent() != null) {
			Files.createDirectories(file.getParent());
		}
		Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
		Files.writeString(tmp, GSON.toJson(this), StandardCharsets.UTF_8);
		Files.move(tmp, file, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
	}

	static String lower(String s) {
		return s.toLowerCase(Locale.ROOT);
	}
}
