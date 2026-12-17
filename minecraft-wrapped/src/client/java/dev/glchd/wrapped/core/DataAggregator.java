package dev.glchd.wrapped.core;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.GZIPInputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Reads every kind of Minecraft data out of the discovered game folders once ({@link #collect}) and turns it into a
 * Wrapped for any timeframe ({@link #summarize}) without touching the disk again, so switching years is instant.
 * Every file is read defensively: broken, huge or old-format files are skipped or capped, never fatal.
 * Pure Java + Gson, no Minecraft classes.
 */
public final class DataAggregator {
	public static long LOG_CHAR_CAP = 24L << 20;
	private static final long JSON_CAP = 24L << 20;
	private static final int MAX_WORLDS = 600;
	private static final int MAX_LOGS = 4000;
	private static final int MAX_SHOTS = 40_000;
	private static final int MAX_MODS = 1500;

	public record StatsRec(String worldKey, Instance inst, int year, Map<String, Map<String, Long>> stats) {
	}

	public record WorldRec(String key, String name, Instance inst, long lastPlayed, int gameType, boolean hardcore, long days, String version, int year) {
	}

	public record Session(LocalDate date, int startMin, int durMin, Instance inst, List<String> servers, String version) {
	}

	public record AdvRec(String worldKey, String id, long time, int year) {
	}

	public record Shot(Path path, LocalDateTime time, Instance inst) {
	}

	public record ModRec(String id, String name, Instance inst, int year) {
	}

	public record ServerRec(String name, String ip, Instance inst, int year) {
	}

	/** Everything read from disk. */
	public static final class RawData {
		public List<Instance> instances = new ArrayList<>();
		public final List<StatsRec> stats = new ArrayList<>();
		public final List<WorldRec> worlds = new ArrayList<>();
		public final List<Session> sessions = new ArrayList<>();
		public final List<AdvRec> advancements = new ArrayList<>();
		public final List<Shot> shots = new ArrayList<>();
		public final List<ModRec> mods = new ArrayList<>();
		public final List<ServerRec> servers = new ArrayList<>();
		public final Map<Instance, Set<Integer>> activeYears = new HashMap<>();
		public final TreeSet<Integer> years = new TreeSet<>();
		public int skippedFiles;
		public long scannedAt = System.currentTimeMillis();
	}

	private final ZoneId zone;
	private final MinecraftScanner.Progress prog;
	private final Set<String> seenStats = new HashSet<>();
	private final Set<String> seenAdv = new HashSet<>();
	private final Set<String> seenLogs = new HashSet<>();
	private final Set<String> seenWorlds = new HashSet<>();
	private final Set<String> seenShots = new HashSet<>();
	private final Set<String> seenServers = new HashSet<>();
	private final Set<Path> seenFiles = new HashSet<>();

	public DataAggregator(ZoneId zone, MinecraftScanner.Progress prog) {
		this.zone = zone == null ? ZoneId.systemDefault() : zone;
		this.prog = prog == null ? new MinecraftScanner.Progress() : prog;
	}

	// ============================================================================================ collect
	public RawData collect(List<Instance> instances) {
		RawData raw = new RawData();
		raw.instances = new ArrayList<>(instances);
		int i = 0;
		for (Instance in : instances) {
			if (prog.cancelled) {
				break;
			}
			i++;
			prog.phase = "Reading " + in.launcher + ": " + in.name + " (" + i + "/" + instances.size() + ")";
			try {
				if (!in.logsOnly) {
					readSaves(in, raw);
					readScreenshots(in, raw);
					readMods(in, raw);
					readServers(in, raw);
				}
				List<Path> logDirs = new ArrayList<>();
				if (!in.logsOnly) {
					logDirs.add(in.dir.resolve("logs"));
				}
				logDirs.addAll(in.extraLogDirs);
				for (Path d : logDirs) {
					readLogs(in, d, raw);
				}
			} catch (Exception | StackOverflowError e) {
				raw.skippedFiles++;
			}
		}
		// which years each instance was active in (for mods and saved servers, which carry no date of their own)
		for (Session s : raw.sessions) {
			mark(raw, s.inst, s.date.getYear());
		}
		for (WorldRec w : raw.worlds) {
			mark(raw, w.inst, w.year);
		}
		for (StatsRec s : raw.stats) {
			mark(raw, s.inst, s.year);
		}
		for (Shot s : raw.shots) {
			mark(raw, s.inst, s.time.getYear());
		}
		for (AdvRec a : raw.advancements) {
			if (a.year > 0) {
				raw.years.add(a.year);
			}
		}
		int nowYear = LocalDate.now(zone).getYear();
		raw.years.removeIf(y -> y < 2009 || y > nowYear + 1);
		prog.phase = "Done";
		return raw;
	}

	private static void mark(RawData raw, Instance in, int year) {
		if (year <= 0) {
			return;
		}
		raw.activeYears.computeIfAbsent(in, k -> new HashSet<>()).add(year);
		raw.years.add(year);
	}

	private boolean firstTime(Path p) {
		Path c = MinecraftScanner.canon(p);
		return c == null || seenFiles.add(c);
	}

	private int yearOf(long epochMs) {
		return epochMs <= 0 ? 0 : Instant.ofEpochMilli(epochMs).atZone(zone).getYear();
	}

	private static long mtime(Path p) {
		try {
			return Files.getLastModifiedTime(p).toMillis();
		} catch (IOException | SecurityException e) {
			return 0;
		}
	}

	private static List<Path> list(Path dir, int cap) {
		List<Path> out = new ArrayList<>();
		if (!Files.isDirectory(dir)) {
			return out;
		}
		try (DirectoryStream<Path> ds = Files.newDirectoryStream(dir)) {
			for (Path p : ds) {
				out.add(p);
				if (out.size() >= cap) {
					break;
				}
			}
		} catch (IOException | SecurityException ignored) {
		}
		return out;
	}

	static String sha1(byte[] data, int len) {
		try {
			MessageDigest md = MessageDigest.getInstance("SHA-1");
			md.update(data, 0, Math.min(len, data.length));
			StringBuilder sb = new StringBuilder();
			for (byte b : md.digest()) {
				sb.append(String.format("%02x", b));
			}
			return sb.toString();
		} catch (Exception e) {
			return Integer.toHexString(java.util.Arrays.hashCode(data));
		}
	}

	// -------------------------------------------------------------------------------------------- worlds
	private void readSaves(Instance in, RawData raw) {
		List<Path> worlds = list(in.dir.resolve("saves"), MAX_WORLDS);
		for (Path w : worlds) {
			if (prog.cancelled || !Files.isDirectory(w) || !firstTime(w)) {
				continue;
			}
			String key = String.valueOf(MinecraftScanner.canon(w));
			WorldRec rec = readLevel(w, in, key);
			if (rec != null) {
				String dedupe = rec.name + "|" + rec.lastPlayed;
				if (!seenWorlds.add(dedupe)) {
					continue; // the same world copied into two instances: count it once
				}
				raw.worlds.add(rec);
				in.worlds++;
			}
			int statYear = rec != null && rec.year > 0 ? rec.year : 0;
			for (Path f : list(w.resolve("stats"), 200)) {
				if (f.toString().endsWith(".json")) {
					readStats(f, in, key, statYear, raw);
				}
			}
			for (Path f : list(w.resolve("advancements"), 200)) {
				if (f.toString().endsWith(".json")) {
					readAdvancements(f, key, raw);
				}
			}
		}
	}

	private WorldRec readLevel(Path world, Instance in, String key) {
		Path f = world.resolve("level.dat");
		if (!Files.isRegularFile(f)) {
			f = world.resolve("level.dat_old");
		}
		if (!Files.isRegularFile(f)) {
			return null;
		}
		prog.files.incrementAndGet();
		String folder = world.getFileName().toString();
		try {
			Map<String, Object> root = Nbt.read(f);
			Map<String, Object> data = Nbt.compound(root, "Data");
			if (data == null) {
				data = root;
			}
			String name = Nbt.str(data, "LevelName");
			if (name == null || name.isBlank()) {
				name = folder;
			}
			long last = Nbt.num(data, "LastPlayed", 0);
			if (last <= 0) {
				last = mtime(f);
			}
			int type = (int) Nbt.num(data, "GameType", 0);
			boolean hardcore = Nbt.num(data, "hardcore", 0) != 0;
			long time = Nbt.num(data, "Time", -1);
			if (time < 0) {
				time = Nbt.num(data, "DayTime", 0);
			}
			String version = null;
			Map<String, Object> v = Nbt.compound(data, "Version");
			if (v != null) {
				version = Nbt.str(v, "Name");
			}
			return new WorldRec(key, name, in, last, type, hardcore, Math.max(0, time / 24000L), version, yearOf(last));
		} catch (Exception | StackOverflowError e) {
			// unreadable/old/corrupted level.dat: still count the world by its folder and file date
			long last = mtime(f);
			return new WorldRec(key, folder, in, last, 0, false, 0, null, yearOf(last));
		}
	}

	// -------------------------------------------------------------------------------------------- stats
	private void readStats(Path f, Instance in, String worldKey, int worldYear, RawData raw) {
		try {
			if (!firstTime(f) || Files.size(f) > JSON_CAP) {
				return;
			}
			byte[] bytes = Files.readAllBytes(f);
			if (!seenStats.add(sha1(bytes, bytes.length))) {
				return; // identical stats file seen elsewhere
			}
			prog.files.incrementAndGet();
			JsonElement el = JsonParser.parseString(new String(bytes, StandardCharsets.UTF_8));
			if (!el.isJsonObject()) {
				return;
			}
			Map<String, Map<String, Long>> stats = parseStats(el.getAsJsonObject());
			if (stats.isEmpty()) {
				return;
			}
			int year = worldYear > 0 ? worldYear : yearOf(mtime(f));
			raw.stats.add(new StatsRec(worldKey, in, year, stats));
		} catch (Exception | StackOverflowError e) {
			raw.skippedFiles++;
		}
	}

	/** Parses modern ({"stats":{"minecraft:mined":{...}}}) and pre-1.13 ("stat.mineBlock.minecraft.stone": n) stats. */
	public static Map<String, Map<String, Long>> parseStats(JsonObject o) {
		Map<String, Map<String, Long>> out = new HashMap<>();
		if (o.has("stats") && o.get("stats").isJsonObject()) {
			for (Map.Entry<String, JsonElement> cat : o.getAsJsonObject("stats").entrySet()) {
				if (!cat.getValue().isJsonObject()) {
					continue;
				}
				String c = strip(cat.getKey());
				Map<String, Long> m = out.computeIfAbsent(c, k -> new HashMap<>());
				for (Map.Entry<String, JsonElement> e : cat.getValue().getAsJsonObject().entrySet()) {
					long v = num(e.getValue());
					if (v != 0) {
						m.merge(strip(e.getKey()), v, Long::sum);
					}
				}
			}
			return out;
		}
		for (Map.Entry<String, JsonElement> e : o.entrySet()) {
			String k = e.getKey();
			if (!k.startsWith("stat.")) {
				continue;
			}
			long v = num(e.getValue());
			if (v == 0) {
				continue;
			}
			String rest = k.substring(5);
			String cat;
			String id;
			if (rest.startsWith("mineBlock.")) {
				cat = "mined";
				id = oldId(rest.substring(10));
			} else if (rest.startsWith("craftItem.")) {
				cat = "crafted";
				id = oldId(rest.substring(10));
			} else if (rest.startsWith("useItem.")) {
				cat = "used";
				id = oldId(rest.substring(8));
			} else if (rest.startsWith("pickup.")) {
				cat = "picked_up";
				id = oldId(rest.substring(7));
			} else if (rest.startsWith("killEntity.")) {
				cat = "killed";
				id = snake(rest.substring(11));
			} else if (rest.startsWith("entityKilledBy.")) {
				cat = "killed_by";
				id = snake(rest.substring(15));
			} else if (rest.contains(".")) {
				continue;
			} else {
				cat = "custom";
				id = switch (rest) {
					case "playOneMinute" -> "play_time";
					case "chestOpened" -> "open_chest";
					default -> snake(rest);
				};
			}
			out.computeIfAbsent(cat, x -> new HashMap<>()).merge(id, v, Long::sum);
		}
		return out;
	}

	private static String oldId(String s) {
		return s.startsWith("minecraft.") ? s.substring(10) : s.replace('.', ':');
	}

	private static long num(JsonElement e) {
		try {
			return e != null && e.isJsonPrimitive() && e.getAsJsonPrimitive().isNumber() ? e.getAsLong() : 0;
		} catch (Exception ex) {
			return 0;
		}
	}

	static String strip(String id) {
		return id.startsWith("minecraft:") ? id.substring(10) : id;
	}

	static String snake(String camel) {
		return camel.replaceAll("([a-z0-9])([A-Z])", "$1_$2").toLowerCase(Locale.ROOT);
	}

	// -------------------------------------------------------------------------------------------- advancements
	private static final DateTimeFormatter ADV_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss Z", Locale.ROOT);

	private void readAdvancements(Path f, String worldKey, RawData raw) {
		try {
			if (!firstTime(f) || Files.size(f) > JSON_CAP) {
				return;
			}
			byte[] bytes = Files.readAllBytes(f);
			if (!seenAdv.add(sha1(bytes, bytes.length))) {
				return;
			}
			prog.files.incrementAndGet();
			JsonElement el = JsonParser.parseString(new String(bytes, StandardCharsets.UTF_8));
			if (!el.isJsonObject()) {
				return;
			}
			for (Map.Entry<String, JsonElement> e : el.getAsJsonObject().entrySet()) {
				String id = e.getKey();
				if (!e.getValue().isJsonObject() || id.contains("recipes/") || id.equals("DataVersion")) {
					continue;
				}
				JsonObject a = e.getValue().getAsJsonObject();
				if (!a.has("done") || !a.get("done").isJsonPrimitive() || !a.get("done").getAsBoolean()) {
					continue;
				}
				long latest = 0;
				if (a.has("criteria") && a.get("criteria").isJsonObject()) {
					for (Map.Entry<String, JsonElement> c : a.getAsJsonObject("criteria").entrySet()) {
						try {
							long t = ZonedDateTime.parse(c.getValue().getAsString(), ADV_TIME).toInstant().toEpochMilli();
							latest = Math.max(latest, t);
						} catch (Exception ignored) {
						}
					}
				}
				if (latest == 0) {
					latest = mtime(f);
				}
				raw.advancements.add(new AdvRec(worldKey, id, latest, yearOf(latest)));
			}
		} catch (Exception | StackOverflowError e) {
			raw.skippedFiles++;
		}
	}

	// -------------------------------------------------------------------------------------------- logs
	private static final Pattern TIME = Pattern.compile("^\\[(?:\\d{1,2}[A-Za-z]{3}\\d{4} )?(\\d{2}):(\\d{2}):(\\d{2})");
	private static final Pattern CONNECT = Pattern.compile("Connecting to ([A-Za-z0-9._\\-]+)\\.?,\\s*(\\d+)");
	private static final Pattern VERSION = Pattern.compile(
		"(?:Loading Minecraft (\\S+) with Fabric Loader|Minecraft Version: (\\S+)|Loading Minecraft (\\S+) with Quilt|--version, (\\S+?),|Launching .*? version (\\S+))");

	private void readLogs(Instance in, Path dir, RawData raw) {
		for (Path f : list(dir, MAX_LOGS)) {
			if (prog.cancelled) {
				return;
			}
			String n = f.getFileName().toString();
			String lower = n.toLowerCase(Locale.ROOT);
			if (!(lower.endsWith(".log") || lower.endsWith(".log.gz")) || lower.startsWith("debug") || lower.contains("launcher")
				|| !Files.isRegularFile(f) || !firstTime(f)) {
				continue;
			}
			try {
				Session s = parseLog(f, in);
				if (s != null) {
					raw.sessions.add(s);
					in.logs++;
				}
			} catch (Exception | StackOverflowError e) {
				raw.skippedFiles++;
			}
		}
	}

	Session parseLog(Path f, Instance in) throws IOException {
		long size = Files.size(f);
		if (size == 0) {
			return null;
		}
		String name = f.getFileName().toString();
		boolean gz = name.toLowerCase(Locale.ROOT).endsWith(".gz");
		// fingerprint: size + hash of the first 64 KB, so a log copied into two instances counts once
		byte[] head;
		try (InputStream is = Files.newInputStream(f)) {
			head = is.readNBytes(65536);
		}
		if (!seenLogs.add(size + ":" + sha1(head, head.length))) {
			return null;
		}
		prog.files.incrementAndGet();
		LocalDate date;
		Matcher nm = MinecraftScanner.LOG_NAME.matcher(name);
		if (nm.matches()) {
			date = LocalDate.of(Integer.parseInt(nm.group(1)), Integer.parseInt(nm.group(2)), Integer.parseInt(nm.group(3)));
		} else {
			date = Instant.ofEpochMilli(mtime(f)).atZone(zone).toLocalDate();
		}
		int first = -1;
		int last = -1;
		int offset = 0;
		int prev = -1;
		Set<String> servers = new LinkedHashSet<>();
		String version = null;
		long chars = 0;
		boolean any = false;
		try (InputStream is = gz ? new GZIPInputStream(Files.newInputStream(f), 16384) : Files.newInputStream(f);
			BufferedReader br = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8), 32768)) {
			String line;
			while ((line = br.readLine()) != null) {
				chars += line.length() + 1;
				if (chars > LOG_CHAR_CAP) {
					break; // giant/corrupted log: keep what was read
				}
				any = true;
				Matcher t = TIME.matcher(line);
				if (t.lookingAt()) {
					int min = Integer.parseInt(t.group(1)) * 60 + Integer.parseInt(t.group(2));
					if (min >= 0 && min < 1440) {
						if (prev >= 0 && min + 60 < prev) {
							offset += 1440; // passed midnight
						}
						prev = min;
						if (first < 0) {
							first = min;
						}
						last = min + offset;
					}
				}
				if (line.indexOf("Connecting to ") >= 0) {
					Matcher c = CONNECT.matcher(line);
					if (c.find()) {
						String host = c.group(1).toLowerCase(Locale.ROOT);
						if (!host.isEmpty()) {
							servers.add(host);
						}
					}
				}
				if (version == null && line.indexOf("ersion") + line.indexOf("Loading Minecraft") > -2) {
					Matcher v = VERSION.matcher(line);
					if (v.find()) {
						for (int g = 1; g <= v.groupCount(); g++) {
							if (v.group(g) != null) {
								version = v.group(g);
								break;
							}
						}
					}
				}
			}
		} catch (IOException e) {
			// truncated gzip etc.: keep what was read
			if (!any) {
				throw e;
			}
		}
		if (!any) {
			return null;
		}
		int dur = first >= 0 && last >= first ? Math.min(last - first, 1440 * 2) : 0;
		int start = first >= 0 ? first : Instant.ofEpochMilli(mtime(f)).atZone(zone).getHour() * 60;
		return new Session(date, start, dur, in, new ArrayList<>(servers), version);
	}

	// -------------------------------------------------------------------------------------------- screenshots
	private void readScreenshots(Instance in, RawData raw) {
		for (Path f : list(in.dir.resolve("screenshots"), MAX_SHOTS)) {
			String n = f.getFileName().toString();
			String lower = n.toLowerCase(Locale.ROOT);
			if (!(lower.endsWith(".png") || lower.endsWith(".jpg") || lower.endsWith(".jpeg")) || lower.startsWith("wrapped-")) {
				continue;
			}
			try {
				if (!firstTime(f) || !Files.isRegularFile(f)) {
					continue;
				}
				long size = Files.size(f);
				if (!seenShots.add(n + ":" + size)) {
					continue;
				}
				LocalDateTime t;
				Matcher m = MinecraftScanner.SHOT_NAME.matcher(n);
				if (m.matches()) {
					t = LocalDateTime.of(Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2)), Integer.parseInt(m.group(3)),
						Integer.parseInt(m.group(4)), Integer.parseInt(m.group(5)), Integer.parseInt(m.group(6)));
				} else {
					t = LocalDateTime.ofInstant(Instant.ofEpochMilli(mtime(f)), zone);
				}
				raw.shots.add(new Shot(f, t, in));
				in.screenshots++;
			} catch (Exception e) {
				raw.skippedFiles++;
			}
		}
	}

	// -------------------------------------------------------------------------------------------- mods
	private static final Pattern TOML_ID = Pattern.compile("(?m)^\\s*modId\\s*=\\s*\"([^\"]+)\"");
	private static final Pattern TOML_NAME = Pattern.compile("(?m)^\\s*displayName\\s*=\\s*\"([^\"]+)\"");
	private static final Pattern FILE_VER = Pattern.compile("[-_+ ](?:v?\\d|mc\\d|fabric|forge|neoforge|quilt).*$", Pattern.CASE_INSENSITIVE);

	private void readMods(Instance in, RawData raw) {
		Set<String> ids = new HashSet<>();
		for (Path f : list(in.dir.resolve("mods"), MAX_MODS)) {
			String n = f.getFileName().toString();
			if (!n.toLowerCase(Locale.ROOT).endsWith(".jar") || !Files.isRegularFile(f)) {
				continue;
			}
			String[] idName = readModJar(f);
			String id = idName[0].toLowerCase(Locale.ROOT);
			if (ids.add(id)) {
				raw.mods.add(new ModRec(id, idName[1], in, yearOf(mtime(f))));
				in.mods++;
			}
		}
	}

	/** {id, display name} from fabric.mod.json / quilt.mod.json / (neoforge.)mods.toml, else from the file name. */
	public static String[] readModJar(Path jar) {
		String file = jar.getFileName().toString();
		String fallback = file.substring(0, file.length() - 4);
		Matcher m = FILE_VER.matcher(fallback);
		if (m.find() && m.start() > 0) {
			fallback = fallback.substring(0, m.start());
		}
		try {
			if (Files.size(jar) < 512L << 20) {
				try (ZipFile z = new ZipFile(jar.toFile())) {
					ZipEntry e = z.getEntry("fabric.mod.json");
					if (e != null && e.getSize() < 1 << 20) {
						JsonObject o = JsonParser.parseString(read(z, e)).getAsJsonObject();
						String id = o.has("id") ? o.get("id").getAsString() : fallback;
						String nm = o.has("name") ? o.get("name").getAsString() : id;
						return new String[] {id, nm};
					}
					e = z.getEntry("quilt.mod.json");
					if (e != null && e.getSize() < 1 << 20) {
						JsonObject ql = JsonParser.parseString(read(z, e)).getAsJsonObject().getAsJsonObject("quilt_loader");
						String id = ql.get("id").getAsString();
						String nm = ql.has("metadata") && ql.getAsJsonObject("metadata").has("name")
							? ql.getAsJsonObject("metadata").get("name").getAsString() : id;
						return new String[] {id, nm};
					}
					for (String t : new String[] {"META-INF/neoforge.mods.toml", "META-INF/mods.toml"}) {
						e = z.getEntry(t);
						if (e != null && e.getSize() < 1 << 20) {
							String s = read(z, e);
							Matcher idm = TOML_ID.matcher(s);
							if (idm.find()) {
								Matcher nmm = TOML_NAME.matcher(s);
								return new String[] {idm.group(1), nmm.find() ? nmm.group(1) : idm.group(1)};
							}
						}
					}
				}
			}
		} catch (Exception | StackOverflowError ignored) {
		}
		return new String[] {fallback, fallback};
	}

	private static String read(ZipFile z, ZipEntry e) throws IOException {
		try (InputStream is = z.getInputStream(e)) {
			return new String(is.readNBytes(1 << 20), StandardCharsets.UTF_8);
		}
	}

	// -------------------------------------------------------------------------------------------- servers.dat
	private void readServers(Instance in, RawData raw) {
		Path f = in.dir.resolve("servers.dat");
		if (!Files.isRegularFile(f) || !firstTime(f)) {
			return;
		}
		try {
			prog.files.incrementAndGet();
			Map<String, Object> root = Nbt.read(f);
			List<Object> list = Nbt.list(root, "servers");
			if (list == null) {
				return;
			}
			int year = yearOf(mtime(f));
			for (Object o : list) {
				if (o instanceof Map<?, ?> m) {
					@SuppressWarnings("unchecked")
					Map<String, Object> s = (Map<String, Object>) m;
					String ip = Nbt.str(s, "ip");
					if (ip == null || ip.isBlank()) {
						continue;
					}
					String name = Nbt.str(s, "name");
					if (seenServers.add(ip.toLowerCase(Locale.ROOT).trim())) {
						raw.servers.add(new ServerRec(name == null || name.isBlank() ? ip : name, ip.trim(), in, year));
					}
				}
			}
		} catch (Exception | StackOverflowError e) {
			raw.skippedFiles++;
		}
	}

	// ============================================================================================ summarize
	private static final Map<String, String> DIST = new LinkedHashMap<>();

	static {
		DIST.put("walk_one_cm", "Walking");
		DIST.put("walk_on_water_one_cm", "Walking");
		DIST.put("walk_under_water_one_cm", "Walking");
		DIST.put("sprint_one_cm", "Sprinting");
		DIST.put("crouch_one_cm", "Sneaking");
		DIST.put("swim_one_cm", "Swimming");
		DIST.put("fly_one_cm", "Flying");
		DIST.put("aviate_one_cm", "Elytra");
		DIST.put("boat_one_cm", "Boating");
		DIST.put("climb_one_cm", "Climbing");
	}

	private static final Map<String, Integer> RARE = Map.ofEntries(
		Map.entry("adventure/adventuring_time", 10), Map.entry("husbandry/complete_catalogue", 9), Map.entry("husbandry/balanced_diet", 9),
		Map.entry("nether/all_effects", 10), Map.entry("nether/all_potions", 9), Map.entry("adventure/kill_all_mobs", 10),
		Map.entry("husbandry/bred_all_animals", 8), Map.entry("nether/create_full_beacon", 8), Map.entry("adventure/arbalistic", 8),
		Map.entry("husbandry/obtain_netherite_hoe", 7), Map.entry("nether/netherite_armor", 7), Map.entry("end/dragon_egg", 6),
		Map.entry("adventure/two_birds_one_arrow", 6), Map.entry("adventure/sniper_duel", 5), Map.entry("nether/uneasy_alliance", 6),
		Map.entry("adventure/hero_of_the_village", 5), Map.entry("end/respawn_dragon", 5), Map.entry("end/levitate", 6),
		Map.entry("adventure/bullseye", 5), Map.entry("nether/fast_travel", 4), Map.entry("husbandry/leash_all_frog_variants", 6),
		Map.entry("adventure/trim_with_all_exclusive_armor_patterns", 8), Map.entry("husbandry/whole_pack", 8),
		Map.entry("adventure/craft_decorated_pot_using_only_sherds", 5), Map.entry("nether/explore_nether", 5),
		Map.entry("end/elytra", 4), Map.entry("end/kill_dragon", 3), Map.entry("adventure/totem_of_undying", 3));

	/** Builds the Wrapped for one year (0 = All Time). Pure in-memory, fast. */
	public WrappedData summarize(RawData raw, int year) {
		WrappedData d = new WrappedData();
		d.year = year;
		d.timeframeLabel = year == 0 ? "All Time" : Integer.toString(year);
		boolean all = year == 0;

		// ---------------------------------------------------------------- discovery
		Map<String, Integer> byL = MinecraftScanner.byLauncher(raw.instances);
		d.launchers = byL.size();
		d.instances = raw.instances.size();
		d.worldsFound = raw.worlds.size();
		List<String> ln = new ArrayList<>(byL.keySet());
		ln.sort(Comparator.comparingInt((String k) -> -byL.get(k)).thenComparing(k -> k));
		d.launcherNames = ln;

		// ---------------------------------------------------------------- sessions / time
		List<Session> sessions = new ArrayList<>();
		for (Session s : raw.sessions) {
			if (all || s.date.getYear() == year) {
				sessions.add(s);
			}
		}
		d.sessions = sessions.size();
		Set<LocalDate> days = new TreeSet<>();
		double logMin = 0;
		double longest = 0;
		double[] dow = new double[7];
		Map<String, Integer> serverCount = new HashMap<>();
		Map<String, Integer> versionCount = new HashMap<>();
		Map<Instance, Double> instLogMin = new HashMap<>();
		Map<Instance, Integer> instSessions = new HashMap<>();
		for (Session s : sessions) {
			days.add(s.date);
			logMin += s.durMin;
			longest = Math.max(longest, s.durMin);
			double w = Math.max(1, s.durMin);
			d.monthMinutes[s.date.getMonthValue() - 1] += w;
			dow[s.date.getDayOfWeek().getValue() - 1] += w;
			int remaining = Math.max(1, s.durMin);
			int minute = s.startMin;
			while (remaining > 0) {
				int h = (minute / 60) % 24;
				int chunk = Math.min(remaining, 60 - minute % 60);
				d.hourMinutes[h] += chunk;
				remaining -= chunk;
				minute += chunk;
			}
			for (String host : s.servers) {
				serverCount.merge(host, 1, Integer::sum);
			}
			if (s.version != null) {
				versionCount.merge(s.version, 1, Integer::sum);
			}
			instLogMin.merge(s.inst, (double) s.durMin, Double::sum);
			instSessions.merge(s.inst, 1, Integer::sum);
		}
		d.activeDays = days.size();
		d.longestStreak = streak(days);
		d.hoursLogs = logMin / 60.0;
		d.avgSessionMin = sessions.isEmpty() ? 0 : logMin / sessions.size();
		d.longestSessionMin = longest;
		int peakH = -1;
		double best = 0;
		for (int h = 0; h < 24; h++) {
			if (d.hourMinutes[h] > best) {
				best = d.hourMinutes[h];
				peakH = h;
			}
		}
		d.peakHour = peakH;
		int peakD = -1;
		best = 0;
		for (int i = 0; i < 7; i++) {
			if (dow[i] > best) {
				best = dow[i];
				peakD = i;
			}
		}
		d.peakDay = peakD < 0 ? "" : DayOfWeek.of(peakD + 1).getDisplayName(TextStyle.FULL, Locale.ENGLISH);
		d.serversJoined = top(serverCount, 8, " sessions");
		List<Map.Entry<String, Integer>> vers = new ArrayList<>(versionCount.entrySet());
		vers.sort((a, b) -> b.getValue() - a.getValue());
		for (Map.Entry<String, Integer> e : vers) {
			d.versions.add(e.getKey());
		}

		// ---------------------------------------------------------------- stats
		Map<String, Map<String, Long>> st = new HashMap<>();
		Map<String, Long> worldTicks = new HashMap<>();
		Map<Instance, Long> instTicks = new HashMap<>();
		for (StatsRec r : raw.stats) {
			if (!all && r.year != year) {
				continue;
			}
			for (Map.Entry<String, Map<String, Long>> c : r.stats.entrySet()) {
				Map<String, Long> m = st.computeIfAbsent(c.getKey(), k -> new HashMap<>());
				c.getValue().forEach((k, v) -> m.merge(k, v, Long::sum));
			}
			Map<String, Long> custom = r.stats.getOrDefault("custom", Map.of());
			long ticks = custom.getOrDefault("play_time", 0L) + custom.getOrDefault("play_one_minute", 0L);
			worldTicks.merge(r.worldKey, ticks, Long::sum);
			instTicks.merge(r.inst, ticks, Long::sum);
		}
		Map<String, Long> custom = st.getOrDefault("custom", Map.of());
		long ticks = custom.getOrDefault("play_time", 0L) + custom.getOrDefault("play_one_minute", 0L);
		d.hoursStats = ticks / 72000.0;
		d.hours = Math.max(d.hoursStats, d.hoursLogs);
		d.deaths = custom.getOrDefault("deaths", 0L);
		d.mobKills = custom.getOrDefault("mob_kills", 0L);
		d.playerKills = custom.getOrDefault("player_kills", 0L);
		d.jumps = custom.getOrDefault("jump", 0L);
		d.chestsOpened = custom.getOrDefault("open_chest", 0L);
		d.trades = custom.getOrDefault("traded_with_villager", 0L);
		d.fishCaught = custom.getOrDefault("fish_caught", 0L);
		d.animalsBred = custom.getOrDefault("animals_bred", 0L);
		d.sleeps = custom.getOrDefault("sleep_in_bed", 0L);
		d.enchants = custom.getOrDefault("enchant_item", 0L);
		d.damageDealt = custom.getOrDefault("damage_dealt", 0L);
		d.damageTaken = custom.getOrDefault("damage_taken", 0L);
		Map<String, Long> killed = st.getOrDefault("killed", Map.of());
		if (d.mobKills == 0) {
			d.mobKills = sum(killed);
		}
		d.blocksMined = sum(st.getOrDefault("mined", Map.of()));
		d.itemsCrafted = sum(st.getOrDefault("crafted", Map.of()));
		d.itemsUsed = sum(st.getOrDefault("used", Map.of()));
		d.itemsPickedUp = sum(st.getOrDefault("picked_up", Map.of()));
		d.topMined = topL(st.getOrDefault("mined", Map.of()), 5);
		d.topKilled = topL(killed, 5);
		d.topCrafted = topL(st.getOrDefault("crafted", Map.of()), 5);
		d.topUsed = topL(st.getOrDefault("used", Map.of()), 5);
		d.topKilledBy = topL(st.getOrDefault("killed_by", Map.of()), 5);
		Map<String, Double> dist = new LinkedHashMap<>();
		for (Map.Entry<String, Long> e : custom.entrySet()) {
			String k = e.getKey();
			if (!k.endsWith("_one_cm") || k.equals("fall_one_cm")) {
				continue;
			}
			String group = DIST.getOrDefault(k, "Riding");
			dist.merge(group, e.getValue() / 100_000.0, Double::sum);
		}
		List<Map.Entry<String, Double>> dl = new ArrayList<>(dist.entrySet());
		dl.sort((a, b) -> Double.compare(b.getValue(), a.getValue()));
		for (Map.Entry<String, Double> e : dl) {
			if (e.getValue() > 0) {
				d.distanceKm.put(e.getKey(), e.getValue());
				d.totalKm += e.getValue();
			}
		}

		// ---------------------------------------------------------------- worlds
		List<WorldRec> worlds = new ArrayList<>();
		Map<Instance, Integer> instWorlds = new HashMap<>();
		for (WorldRec w : raw.worlds) {
			if (all || w.year == year) {
				worlds.add(w);
				instWorlds.merge(w.inst, 1, Integer::sum);
				if (w.hardcore) {
					d.hardcoreWorlds++;
				}
			}
		}
		d.worldsPlayed = worlds.size();
		worlds.sort(Comparator.comparingLong((WorldRec w) -> -worldTicks.getOrDefault(w.key, 0L)).thenComparingLong(w -> -w.lastPlayed));
		for (int i = 0; i < Math.min(5, worlds.size()); i++) {
			WorldRec w = worlds.get(i);
			String mode = w.hardcore ? "Hardcore" : switch (w.gameType) {
				case 1 -> "Creative";
				case 2 -> "Adventure";
				case 3 -> "Spectator";
				default -> "Survival";
			};
			d.topWorlds.add(new WrappedData.WorldInfo(w.name, w.inst.launcher, worldTicks.getOrDefault(w.key, 0L) / 72000.0, w.days, mode,
				w.hardcore, w.lastPlayed, w.version == null ? "" : w.version));
		}

		// ---------------------------------------------------------------- advancements
		Map<String, Integer> advWorlds = new HashMap<>();
		Set<String> uniq = new HashSet<>();
		AdvRec first = null;
		AdvRec latest = null;
		for (AdvRec a : raw.advancements) {
			if (!all && a.year != year) {
				continue;
			}
			if (!uniq.add(a.worldKey + "|" + a.id)) {
				continue;
			}
			advWorlds.merge(a.id, 1, Integer::sum);
			if (first == null || a.time < first.time) {
				first = a;
			}
			if (latest == null || a.time > latest.time) {
				latest = a;
			}
		}
		d.advancements = uniq.size();
		if (first != null) {
			d.firstAdvancement = prettyAdv(first.id);
			d.latestAdvancement = prettyAdv(latest.id);
			String rarest = null;
			double rs = Double.NEGATIVE_INFINITY;
			for (Map.Entry<String, Integer> e : advWorlds.entrySet()) {
				double score = RARE.getOrDefault(strip(e.getKey()), 0) * 100.0 - e.getValue();
				if (score > rs || score == rs && rarest != null && e.getKey().compareTo(rarest) < 0) {
					rs = score;
					rarest = e.getKey();
				}
			}
			d.rarestAdvancement = rarest == null ? "" : prettyAdv(rarest);
		}

		// ---------------------------------------------------------------- screenshots
		List<Shot> shots = new ArrayList<>();
		for (Shot s : raw.shots) {
			if (all || s.time.getYear() == year) {
				shots.add(s);
				d.monthShots[s.time.getMonthValue() - 1]++;
			}
		}
		d.screenshots = shots.size();
		shots.sort((a, b) -> b.time.compareTo(a.time));
		for (int i = 0; i < Math.min(6, shots.size()); i++) {
			d.recentShots.add(shots.get(i).path.toString());
		}

		// ---------------------------------------------------------------- mods and saved servers (dated by instance activity)
		Map<String, Integer> modUse = new HashMap<>();
		Map<String, String> modName = new HashMap<>();
		for (ModRec m : raw.mods) {
			if (!included(raw, m.inst, m.year, year)) {
				continue;
			}
			d.modJars++;
			modUse.merge(m.id, 1, Integer::sum);
			modName.putIfAbsent(m.id, m.name);
		}
		d.uniqueMods = modUse.size();
		List<Map.Entry<String, Integer>> mu = new ArrayList<>(modUse.entrySet());
		mu.removeIf(e -> e.getKey().equals("fabric-api") || e.getKey().equals("fabricloader") || e.getKey().equals("minecraft"));
		mu.sort((a, b) -> b.getValue() != a.getValue().intValue() ? b.getValue() - a.getValue()
			: modName.get(a.getKey()).compareToIgnoreCase(modName.get(b.getKey())));
		for (int i = 0; i < Math.min(8, mu.size()); i++) {
			Map.Entry<String, Integer> e = mu.get(i);
			d.topMods.add(new WrappedData.Entry(modName.get(e.getKey()), e.getValue(), e.getValue() == 1 ? "1 instance" : e.getValue() + " instances"));
		}
		for (ServerRec s : raw.servers) {
			if (included(raw, s.inst, s.year, year)) {
				d.savedServers.add(s.name.equals(s.ip) ? s.ip : s.name + " (" + s.ip + ")");
			}
		}

		// ---------------------------------------------------------------- per launcher
		Map<String, double[]> li = new LinkedHashMap<>(); // instances, worlds, sessions, hours
		for (Instance in : raw.instances) {
			double[] v = li.computeIfAbsent(in.launcher, k -> new double[4]);
			v[0]++;
			v[1] += instWorlds.getOrDefault(in, 0);
			v[2] += instSessions.getOrDefault(in, 0);
			v[3] += Math.max(instLogMin.getOrDefault(in, 0.0) / 60.0, instTicks.getOrDefault(in, 0L) / 72000.0);
		}
		for (Map.Entry<String, double[]> e : li.entrySet()) {
			double[] v = e.getValue();
			d.launcherInfo.add(new WrappedData.LauncherInfo(e.getKey(), (int) v[0], (int) v[1], (int) v[2], v[3]));
		}
		d.launcherInfo.sort(Comparator.comparingDouble((WrappedData.LauncherInfo l) -> -l.hours()).thenComparingInt(l -> -l.instances())
			.thenComparing(WrappedData.LauncherInfo::name));

		archetype(d);
		return d;
	}

	private static boolean included(RawData raw, Instance in, int itemYear, int year) {
		if (year == 0) {
			return true;
		}
		Set<Integer> ys = raw.activeYears.get(in);
		return ys != null && !ys.isEmpty() ? ys.contains(year) : itemYear == year;
	}

	static int streak(Set<LocalDate> days) {
		int best = 0;
		int run = 0;
		LocalDate prev = null;
		for (LocalDate d : days) { // TreeSet: sorted
			run = prev != null && prev.plusDays(1).equals(d) ? run + 1 : 1;
			best = Math.max(best, run);
			prev = d;
		}
		return best;
	}

	private static long sum(Map<String, Long> m) {
		long s = 0;
		for (long v : m.values()) {
			s += v;
		}
		return s;
	}

	private static List<WrappedData.Entry> topL(Map<String, Long> m, int n) {
		List<Map.Entry<String, Long>> l = new ArrayList<>(m.entrySet());
		l.sort((a, b) -> b.getValue().equals(a.getValue()) ? a.getKey().compareTo(b.getKey()) : Long.compare(b.getValue(), a.getValue()));
		List<WrappedData.Entry> out = new ArrayList<>();
		for (int i = 0; i < Math.min(n, l.size()); i++) {
			out.add(new WrappedData.Entry(pretty(l.get(i).getKey()), l.get(i).getValue()));
		}
		return out;
	}

	private static List<WrappedData.Entry> top(Map<String, Integer> m, int n, String unit) {
		List<Map.Entry<String, Integer>> l = new ArrayList<>(m.entrySet());
		l.sort((a, b) -> b.getValue().equals(a.getValue()) ? a.getKey().compareTo(b.getKey()) : b.getValue() - a.getValue());
		List<WrappedData.Entry> out = new ArrayList<>();
		for (int i = 0; i < Math.min(n, l.size()); i++) {
			int v = l.get(i).getValue();
			out.add(new WrappedData.Entry(l.get(i).getKey(), v, v + (v == 1 ? unit.replaceAll("s$", "") : unit)));
		}
		return out;
	}

	/** "minecraft:deepslate_iron_ore" -> "Deepslate Iron Ore" (modded ids keep their namespace in brackets). */
	public static String pretty(String id) {
		String ns = null;
		int c = id.indexOf(':');
		if (c >= 0) {
			ns = id.substring(0, c);
			id = id.substring(c + 1);
		}
		StringBuilder sb = new StringBuilder();
		for (String w : id.replace('/', ' ').replace('.', ' ').split("[_ ]+")) {
			if (w.isEmpty()) {
				continue;
			}
			if (!sb.isEmpty()) {
				sb.append(' ');
			}
			sb.append(Character.toUpperCase(w.charAt(0))).append(w.substring(1));
		}
		return ns != null && !ns.equals("minecraft") ? sb + " (" + ns + ")" : sb.toString();
	}

	static String prettyAdv(String id) {
		String s = strip(id);
		int slash = s.lastIndexOf('/');
		return pretty(slash >= 0 ? s.substring(slash + 1) : s);
	}

	// ============================================================================================ archetype
	static void archetype(WrappedData d) {
		double h = Math.max(1.0, d.hours);
		double night = 0;
		double total = 0;
		for (int i = 0; i < 24; i++) {
			total += d.hourMinutes[i];
			if (i >= 22 || i < 4) {
				night += d.hourMinutes[i];
			}
		}
		double nightShare = total > 0 ? night / total : 0;
		double used = 0;
		// blocks placed show up as "used" block items; approximate with all used items
		used = d.itemsUsed;
		record Cand(String name, double score, String reason, List<String> badges) {
		}
		List<Cand> c = new ArrayList<>();
		c.add(new Cand("The Deep Miner", d.blocksMined / h / 350.0,
			fmt(d.blocksMined) + " blocks mined, about " + fmt(Math.round(d.blocksMined / h)) + " every hour you played.",
			List.of(fmt(d.blocksMined) + " blocks", d.topBlock(), fmt(Math.round(d.hours)) + " h")));
		c.add(new Cand("The Mob Slayer", d.mobKills / h / 35.0,
			fmt(d.mobKills) + " mobs slain" + (d.topKilled.isEmpty() ? "" : ", mostly " + d.topMob()) + ".",
			List.of(fmt(d.mobKills) + " kills", d.topMob(), fmt(d.deaths) + " deaths")));
		c.add(new Cand("The World Hopper", (d.worldsPlayed + d.serversJoined.size() + d.savedServers.size() / 2.0) / 14.0,
			d.worldsPlayed + " worlds and " + Math.max(d.serversJoined.size(), d.savedServers.size()) + " servers visited.",
			List.of(d.worldsPlayed + " worlds", Math.max(d.serversJoined.size(), d.savedServers.size()) + " servers", d.instances + " instances")));
		c.add(new Cand("The Mod Architect", d.uniqueMods / 60.0,
			d.uniqueMods + " different mods across " + d.instances + " instances.",
			List.of(d.uniqueMods + " mods", d.instances + " instances", d.launchers + " launchers")));
		c.add(new Cand("The Night Owl", total > 0 ? nightShare / 0.35 : 0,
			Math.round(nightShare * 100) + "% of your play time was between 10 PM and 4 AM.",
			List.of(Math.round(nightShare * 100) + "% at night", "Peak " + hourLabel(d.peakHour), d.sessions + " sessions")));
		c.add(new Cand("The Marathon Runner", d.totalKm / h / 2.5,
			String.format(Locale.ROOT, "%.1f km traveled, %.1f km for every hour played.", d.totalKm, d.totalKm / h),
			List.of(String.format(Locale.ROOT, "%.1f km", d.totalKm), fmt(d.jumps) + " jumps", fmt(Math.round(d.hours)) + " h")));
		c.add(new Cand("The Master Builder", used / h / 500.0,
			fmt((long) used) + " items and blocks used or placed.",
			List.of(fmt((long) used) + " used", fmt(d.itemsCrafted) + " crafted", d.worldsPlayed + " worlds")));
		c.add(new Cand("The Memory Keeper", d.screenshots / 60.0,
			d.screenshots + " screenshots taken.",
			List.of(d.screenshots + " screenshots", d.activeDays + " active days", d.worldsPlayed + " worlds")));
		c.add(new Cand("The Achiever", d.advancements / 70.0,
			d.advancements + " advancements unlocked" + (d.rarestAdvancement.isEmpty() ? "." : ", including " + d.rarestAdvancement + "."),
			List.of(d.advancements + " advancements", d.rarestAdvancement.isEmpty() ? "-" : d.rarestAdvancement, d.worldsPlayed + " worlds")));
		c.add(new Cand("The Dedicated Grinder", d.longestStreak / 10.0 + d.activeDays / 120.0,
			d.activeDays + " days played, with a " + d.longestStreak + "-day streak.",
			List.of(d.activeDays + " days", d.longestStreak + "-day streak", fmt(Math.round(d.hours)) + " h")));
		Cand best = null;
		for (Cand x : c) {
			if (best == null || x.score > best.score) {
				best = x;
			}
		}
		if (best == null || best.score < 0.05) {
			d.archetype = "The Adventurer";
			d.archetypeReason = "A bit of everything: " + fmt(Math.round(d.hours)) + " hours across " + d.worldsPlayed + " worlds.";
			d.archetypeBadges = List.of(fmt(Math.round(d.hours)) + " h", d.worldsPlayed + " worlds", d.launchers + " launchers");
			return;
		}
		d.archetype = best.name;
		d.archetypeReason = best.reason;
		d.archetypeBadges = best.badges;
	}

	public static String hourLabel(int h) {
		if (h < 0) {
			return "-";
		}
		int hh = h % 12 == 0 ? 12 : h % 12;
		return hh + (h < 12 ? " AM" : " PM");
	}

	public static String fmt(long v) {
		return String.format(Locale.US, "%,d", v);
	}

	@SuppressWarnings("unused")
	private static void unused() {
		Collections.emptyList();
	}
}
