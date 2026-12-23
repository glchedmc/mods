package dev.glchd.chess.client;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import dev.glchd.chess.core.ChessAi;
import dev.glchd.chess.core.ChessStats;
import dev.glchd.chess.core.TimeControl;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.fabricmc.loader.api.FabricLoader;

/** Settings plus your rating, record and match history, saved to config/minecraft_chess.json. */
public final class ChessConfig {
	public static final String[] WHISPER_CMDS = {"msg", "w", "tell", "m"};

	public boolean enabled = true;
	public boolean titleButton = true;
	// music
	public String track = "pigstep";
	public int musicVolume = 60;
	// board
	public int boardTheme = 0;
	public boolean view3d = true;
	public boolean minecraftPieces = true;
	public String[] whiteMobs = defaultMobArray(true);
	public String[] blackMobs = defaultMobArray(false);
	public boolean rankBadges = true;
	public boolean coordinates = true;
	public boolean legalHints = true;
	public boolean highlightLastMove = true;
	public boolean autoFlip = true;
	public boolean moveSounds = true;
	// new game defaults
	public String aiLevel = "MEDIUM";
	public String timeControl = "u";
	/** w, b or r (random). */
	public String color = "w";
	// online
	public boolean allowChallenges = true;
	public boolean lookingForMatch = false;
	public int whisperCmd = 0;
	public List<String> knownPlayers = new ArrayList<>();
	public ChessStats stats = new ChessStats();

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static ChessConfig instance;

	public static ChessConfig get() {
		if (instance == null) {
			load();
		}
		return instance;
	}

	public static ChessStats stats() {
		return get().stats;
	}

	private static Path file() {
		return FabricLoader.getInstance().getConfigDir().resolve("minecraft_chess.json");
	}

	public static void load() {
		try {
			Path f = file();
			if (Files.isRegularFile(f)) {
				ChessConfig c = GSON.fromJson(Files.readString(f, StandardCharsets.UTF_8), ChessConfig.class);
				if (c != null) {
					c.sanitize();
					instance = c;
					return;
				}
			}
		} catch (Exception e) {
			ChessClient.LOGGER.warn("Could not read Minecraft Chess settings, using defaults", e);
		}
		instance = new ChessConfig();
	}

	private void sanitize() {
		if (track == null || ChessMusic.byId(track) == null) {
			track = "pigstep";
		}
		musicVolume = Math.max(0, Math.min(100, musicVolume));
		boardTheme = Math.floorMod(boardTheme, BoardTheme.values().length);
		if (TimeControl.byId(timeControl) == null) {
			timeControl = "u";
		}
		if (!"w".equals(color) && !"b".equals(color) && !"r".equals(color)) {
			color = "w";
		}
		try {
			ChessAi.Level.valueOf(aiLevel);
		} catch (Exception e) {
			aiLevel = "MEDIUM";
		}
		whisperCmd = Math.floorMod(whisperCmd, WHISPER_CMDS.length);
		if (knownPlayers == null) {
			knownPlayers = new ArrayList<>();
		}
		if (stats == null) {
			stats = new ChessStats();
		}
		whiteMobs = sanitizeMobs(whiteMobs, true);
		blackMobs = sanitizeMobs(blackMobs, false);
		stats.sanitize();
	}

	public static void save() {
		try {
			Path f = file();
			Files.createDirectories(f.getParent());
			Files.writeString(f, GSON.toJson(get()), StandardCharsets.UTF_8);
		} catch (Exception e) {
			ChessClient.LOGGER.warn("Could not save Minecraft Chess settings", e);
		}
	}


	private static String[] defaultMobArray(boolean white) {
		String[] out = new String[7];
		out[0] = "";
		for (int t = 1; t <= 6; t++) {
			out[t] = MobPiece.defaultFor(white, t).name();
		}
		return out;
	}

	private static String[] sanitizeMobs(String[] arr, boolean white) {
		String[] out = defaultMobArray(white);
		if (arr != null) {
			for (int t = 1; t <= 6 && t < arr.length; t++) {
				out[t] = MobPiece.byName(arr[t], MobPiece.defaultFor(white, t)).name();
			}
		}
		return out;
	}

	public MobPiece mobFor(int piece) {
		boolean white = piece > 0;
		int t = Math.abs(piece);
		if (t < 1 || t > 6) {
			return MobPiece.VILLAGER;
		}
		String[] arr = white ? whiteMobs : blackMobs;
		if (arr == null || t >= arr.length) {
			return MobPiece.defaultFor(white, t);
		}
		return MobPiece.byName(arr[t], MobPiece.defaultFor(white, t));
	}

	public void setMob(boolean white, int type, MobPiece mob) {
		if (type < 1 || type > 6 || mob == null) {
			return;
		}
		if (white) {
			whiteMobs = sanitizeMobs(whiteMobs, true);
			whiteMobs[type] = mob.name();
		} else {
			blackMobs = sanitizeMobs(blackMobs, false);
			blackMobs[type] = mob.name();
		}
	}

	public void resetMobs() {
		whiteMobs = defaultMobArray(true);
		blackMobs = defaultMobArray(false);
	}

	public BoardTheme theme() {
		return BoardTheme.values()[Math.floorMod(boardTheme, BoardTheme.values().length)];
	}

	public ChessAi.Level ai() {
		try {
			return ChessAi.Level.valueOf(aiLevel);
		} catch (Exception e) {
			return ChessAi.Level.MEDIUM;
		}
	}

	public TimeControl tc() {
		TimeControl t = TimeControl.byId(timeControl);
		return t == null ? TimeControl.UNTIMED : t;
	}

	public String whisper() {
		return WHISPER_CMDS[Math.floorMod(whisperCmd, WHISPER_CMDS.length)];
	}

	public boolean knows(String name) {
		for (String k : knownPlayers) {
			if (k.equalsIgnoreCase(name)) {
				return true;
			}
		}
		return false;
	}

	public void markKnown(String name) {
		if (!knows(name)) {
			knownPlayers.add(name);
			while (knownPlayers.size() > 300) {
				knownPlayers.remove(0);
			}
			save();
		}
	}

	public static String key(String name) {
		return name.toLowerCase(Locale.ROOT);
	}
}
