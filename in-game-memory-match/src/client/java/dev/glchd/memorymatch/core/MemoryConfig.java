package dev.glchd.memorymatch.core;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Settings and persistent stats (personal bests per board size) in config/memorymatch.json. */
public final class MemoryConfig {
	public boolean enabled = true;
	public boolean sounds = true;
	public boolean flipAnimation = true;
	public String defaultSize = "NORMAL";
	public String defaultTheme = "MOBS";
	public boolean allowChallenges = true;
	public String whisper = "msg";

	// Stats
	public int gamesPlayed = 0;
	public int gamesCompleted = 0;
	public int bestCombo = 0;
	/** Best (lowest) completion time in ms per board size (EASY, NORMAL, HARD); 0 = none yet. */
	public long[] bestTimeMs = new long[3];
	/** Best (fewest) moves per board size; 0 = none yet. */
	public int[] bestMoves = new int[3];
	public int onlinePlayed = 0;
	public int onlineWins = 0;
	public int onlineLosses = 0;
	public int onlineTies = 0;
	/** Players discovered (pi/po) to have In-Game Memory Match installed. */
	public List<String> knownPlayers = new ArrayList<>();

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	public MemoryDeck.BoardSize size() {
		return MemoryDeck.BoardSize.from(defaultSize, MemoryDeck.BoardSize.NORMAL);
	}

	public MemoryDeck.Theme theme() {
		return MemoryDeck.Theme.from(defaultTheme, MemoryDeck.Theme.MOBS);
	}

	/** Records a finished solo game. Returns flags: bit 0 = new best time, bit 1 = new best moves. */
	public int recordSolo(MemoryDeck.BoardSize size, long timeMs, int moves, int combo) {
		gamesPlayed++;
		gamesCompleted++;
		bestCombo = Math.max(bestCombo, combo);
		int flags = 0;
		int i = size.ordinal();
		if (timeMs > 0 && (bestTimeMs[i] == 0 || timeMs < bestTimeMs[i])) {
			bestTimeMs[i] = timeMs;
			flags |= 1;
		}
		if (moves > 0 && (bestMoves[i] == 0 || moves < bestMoves[i])) {
			bestMoves[i] = moves;
			flags |= 2;
		}
		return flags;
	}

	/** result: 1 win, -1 loss, 0 tie. */
	public void recordOnline(int result) {
		onlinePlayed++;
		if (result > 0) {
			onlineWins++;
		} else if (result < 0) {
			onlineLosses++;
		} else {
			onlineTies++;
		}
	}

	public void resetStats() {
		gamesPlayed = 0;
		gamesCompleted = 0;
		bestCombo = 0;
		bestTimeMs = new long[3];
		bestMoves = new int[3];
		onlinePlayed = 0;
		onlineWins = 0;
		onlineLosses = 0;
		onlineTies = 0;
	}

	private transient Set<String> knownCache;

	public boolean knows(String name) {
		if (knownCache == null) {
			knownCache = new LinkedHashSet<>();
			for (String k : knownPlayers) {
				knownCache.add(k.toLowerCase(Locale.ROOT));
			}
		}
		return knownCache.contains(name.toLowerCase(Locale.ROOT));
	}

	public void markKnown(String name) {
		if (!knows(name)) {
			knownPlayers.add(name);
			knownCache.add(name.toLowerCase(Locale.ROOT));
		}
	}

	public void sanitize() {
		defaultSize = size().name();
		defaultTheme = theme().name();
		if (whisper == null || !whisper.matches("[a-z]{1,12}")) {
			whisper = "msg";
		}
		if (knownPlayers == null) {
			knownPlayers = new ArrayList<>();
		}
		knownPlayers.removeIf(s -> s == null || !GameProtocol.NAME.matcher(s).matches());
		knownCache = null;
		if (bestTimeMs == null || bestTimeMs.length != 3) {
			bestTimeMs = fix(bestTimeMs);
		}
		if (bestMoves == null || bestMoves.length != 3) {
			int[] n = new int[3];
			if (bestMoves != null) {
				System.arraycopy(bestMoves, 0, n, 0, Math.min(3, bestMoves.length));
			}
			bestMoves = n;
		}
		for (int i = 0; i < 3; i++) {
			bestTimeMs[i] = Math.max(0, bestTimeMs[i]);
			bestMoves[i] = Math.max(0, bestMoves[i]);
		}
		gamesPlayed = Math.max(0, gamesPlayed);
		gamesCompleted = Math.max(0, gamesCompleted);
		bestCombo = Math.max(0, bestCombo);
		onlinePlayed = Math.max(0, onlinePlayed);
		onlineWins = Math.max(0, onlineWins);
		onlineLosses = Math.max(0, onlineLosses);
		onlineTies = Math.max(0, onlineTies);
	}

	private static long[] fix(long[] a) {
		long[] n = new long[3];
		if (a != null) {
			System.arraycopy(a, 0, n, 0, Math.min(3, a.length));
		}
		return n;
	}

	public static MemoryConfig load(Path file) {
		MemoryConfig c = null;
		try {
			if (Files.exists(file)) {
				c = GSON.fromJson(Files.readString(file, StandardCharsets.UTF_8), MemoryConfig.class);
			}
		} catch (Exception e) {
			c = null;
		}
		if (c == null) {
			c = new MemoryConfig();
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

	public static String formatTime(long ms) {
		if (ms <= 0) {
			return "-";
		}
		long s = ms / 1000;
		return (s / 60) + ":" + String.format("%02d", s % 60) + "." + (ms % 1000 / 100);
	}
}
