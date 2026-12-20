package dev.glchd.wrapped.core;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Finds every Minecraft game folder on the computer, whatever launcher made it. First the known launcher folders
 * (Official, CurseForge, Modrinth, Prism, MultiMC, PolyMC, ATLauncher, GDLauncher, Lunar, Badlion, Feather, Technic,
 * FTB, TLauncher, Saturn) on macOS, Windows and Linux, then the running game's folder and any extra folders, then
 * (optionally) a broad walk of the home folder that recognises any folder that looks like Minecraft. Paths are
 * canonicalised (symlinks followed with cycle protection) so the same folder is never counted twice.
 * Pure Java: no Minecraft classes, safe to run on a background thread.
 */
public final class MinecraftScanner {
	public static final String CURRENT = "Current Game";
	public static final String CUSTOM = "Custom Folder";

	public static final class Options {
		public Path home = Paths.get(System.getProperty("user.home", "."));
		public Map<String, String> env = System.getenv();
		public Path currentGameDir;
		public boolean deepScan = true;
		public int deepDepth = 6;
		public List<Path> extraFolders = new ArrayList<>();
		/** Also look in /Applications and other non-home system places. Off in the self-test. */
		public boolean systemDirs = true;
		public int maxDirs = 120_000;
		public long timeBudgetMs = 90_000;
	}

	/** Live progress, read by the UI thread. */
	public static final class Progress {
		public volatile String phase = "Waiting";
		public final AtomicInteger dirs = new AtomicInteger();
		public final AtomicInteger instances = new AtomicInteger();
		public final AtomicInteger launchers = new AtomicInteger();
		public final AtomicInteger files = new AtomicInteger();
		public volatile boolean done;
		public volatile boolean cancelled;
		public volatile String error;
		/** Folders macOS (or the OS) refused to list, e.g. protected Documents/Desktop/Downloads. */
		public final java.util.Set<String> denied = java.util.concurrent.ConcurrentHashMap.newKeySet();
	}

	private record Root(Path path, String launcher, int depth) {
	}

	private static final Set<String> SKIP_ALWAYS = Set.of(
		"node_modules", ".git", ".svn", ".hg", ".trash", ".trashes", "$recycle.bin", "caches", "cache", ".cache",
		"__pycache__", "site-packages", ".gradle", ".m2", ".npm", ".cargo", ".rustup", ".nvm", ".pyenv", "venv", ".venv",
		".docker", ".vscode", ".idea", "music", "movies", "system volume information", "proc", "dev", "sys",
		"photos library.photoslibrary", "windows", "program files", "program files (x86)", "programdata", "temp", "tmp",
		// macOS private/protected data (permission prompts, iPhone backups, mail) and other huge non-game folders
		"mobilesync", "addressbook", "callhistorydb", "callhistorytransactions", "knowledge", "facetime", "mail", "messages",
		"containers", "group containers", "cloudstorage", "mobile documents", "steamapps", "google", "code cache", "gpucache",
		"crashpad", "logs-archive", "deriveddata", "simulators", "coresimulator", ".android", "android", "sdk");
	/** Inside a game folder: data folders that never contain other instances (and some are huge). */
	private static final Set<String> GAME_DATA = Set.of(
		"saves", "logs", "screenshots", "mods", "resourcepacks", "shaderpacks", "config", "crash-reports", "versions",
		"libraries", "assets", "natives", "runtime", "jre", "java", "datapacks", "schematics", "journeymap", "xaero",
		"replay_recordings", "texturepacks", "defaultconfigs", "kubejs", "backups", "downloads", "cache", "webcache",
		"webcache2", "meta", "icons", "skins", "cosmetics", "backgrounds", "always-mods", "grok-ports", "tools", "runtimes",
		".fabric", ".mixin.out", "emotes", "debug", "global_packs", "local", "patchouli_books");
	private static final Pattern MC_HIDDEN = Pattern.compile(
		".*(minecraft|lunar|feather|badlion|tlauncher|saturn|technic|ftb|atlauncher|gdlauncher|polymc|multimc|prism|curseforge|modrinth|labymod|glass).*");
	static final Pattern LOG_NAME = Pattern.compile("(\\d{4})-(\\d{2})-(\\d{2})-\\d+\\.log(\\.gz)?");
	static final Pattern SHOT_NAME = Pattern.compile("(\\d{4})-(\\d{2})-(\\d{2})_(\\d{2})\\.(\\d{2})\\.(\\d{2}).*\\.(png|jpg|jpeg)", Pattern.CASE_INSENSITIVE);

	private Options opt;
	private Progress prog;
	private long deadline;
	private final Map<Path, Instance> found = new LinkedHashMap<>();
	private final Set<Path> walked = new HashSet<>();
	private final Set<String> launcherNames = new HashSet<>();

	public List<Instance> scan(Options o, Progress p) {
		this.opt = o;
		this.prog = p;
		this.deadline = System.currentTimeMillis() + o.timeBudgetMs;
		found.clear();
		walked.clear();
		launcherNames.clear();
		p.phase = "Checking launcher folders";
		for (Root r : knownRoots()) {
			if (stop()) {
				break;
			}
			if (Files.isDirectory(r.path)) {
				if (r.launcher.equals("Lunar")) {
					addLunar(r.path);
				}
				walk(r.path, r.launcher, r.depth, false);
			}
		}
		if (o.currentGameDir != null && Files.isDirectory(o.currentGameDir)) {
			p.phase = "Checking the running game";
			Path canon = canon(o.currentGameDir);
			if (canon != null && !found.containsKey(canon)) {
				String tag = tagFor(canon);
				add(canon, tag.equals(CUSTOM) ? CURRENT : tag);
			}
		}
		for (Path extra : o.extraFolders) {
			if (stop()) {
				break;
			}
			if (extra != null && Files.isDirectory(extra)) {
				p.phase = "Checking extra folders";
				walk(extra, null, Math.max(4, o.deepDepth), false);
			}
		}
		if (o.deepScan && !stop()) {
			p.phase = "Searching the whole computer";
			Path as = o.home.resolve("Library").resolve("Application Support");
			if (Files.isDirectory(as)) {
				walk(as, null, 4, true);
			}
			walk(o.home, null, o.deepDepth, true);
			if (o.systemDirs) {
				for (String s : new String[] {"/Applications", "/opt", "/Games", "C:\\Games", "D:\\Games"}) {
					Path sp = Paths.get(s);
					if (Files.isDirectory(sp)) {
						walk(sp, null, 3, true);
					}
				}
			}
		}
		p.phase = stop() && !p.cancelled ? "Search stopped at the time limit" : "Search done";
		return new ArrayList<>(found.values());
	}

	private boolean stop() {
		return prog.cancelled || System.currentTimeMillis() > deadline || prog.dirs.get() > opt.maxDirs;
	}

	// ------------------------------------------------------------------------------------------ known roots
	private List<Root> knownRoots() {
		Path h = opt.home;
		Path as = h.resolve("Library").resolve("Application Support");
		Path share = h.resolve(".local").resolve("share");
		Path cfg = h.resolve(".config");
		Path roaming = envPath("APPDATA");
		if (roaming == null) {
			roaming = h.resolve("AppData").resolve("Roaming");
		}
		Path local = envPath("LOCALAPPDATA");
		if (local == null) {
			local = h.resolve("AppData").resolve("Local");
		}
		List<Root> r = new ArrayList<>();
		// Saturn (GLCHD's own launcher, formerly Glass Launcher): data folder "Saturn Client" (Lite: "Saturn Lite")
		for (String n : new String[] {"Saturn Client", "Saturn Lite", "Glass Launcher", "Saturn", "saturn", "glass-launcher", "SaturnClient"}) {
			r.add(new Root(as.resolve(n), "Saturn", 5));
			r.add(new Root(roaming.resolve(n), "Saturn", 5));
			r.add(new Root(cfg.resolve(n), "Saturn", 5));
		}
		r.add(new Root(h.resolve(".saturn"), "Saturn", 5));
		// Official
		r.add(new Root(as.resolve("minecraft"), "Official", 3));
		r.add(new Root(roaming.resolve(".minecraft"), "Official", 3));
		r.add(new Root(h.resolve(".minecraft"), "Official", 3));
		// CurseForge
		r.add(new Root(h.resolve("Documents").resolve("curseforge").resolve("minecraft"), "CurseForge", 4));
		r.add(new Root(h.resolve("curseforge").resolve("minecraft"), "CurseForge", 4));
		r.add(new Root(share.resolve("CurseForge").resolve("minecraft"), "CurseForge", 4));
		r.add(new Root(cfg.resolve("CurseForge").resolve("minecraft"), "CurseForge", 4));
		// Modrinth App
		for (Path b : new Path[] {as, roaming, share, local}) {
			r.add(new Root(b.resolve("ModrinthApp"), "Modrinth", 4));
			r.add(new Root(b.resolve("com.modrinth.theseus"), "Modrinth", 4));
		}
		// Prism / PolyMC / MultiMC
		for (Path b : new Path[] {as, roaming, share, local}) {
			r.add(new Root(b.resolve("PrismLauncher"), "Prism", 4));
			r.add(new Root(b.resolve("PolyMC"), "PolyMC", 4));
			r.add(new Root(b.resolve("MultiMC"), "MultiMC", 4));
		}
		r.add(new Root(h.resolve(".var/app/org.prismlauncher.PrismLauncher/data/PrismLauncher"), "Prism", 4));
		r.add(new Root(h.resolve("MultiMC"), "MultiMC", 4));
		r.add(new Root(Paths.get("/Applications/MultiMC.app/Data"), "MultiMC", 4));
		// ATLauncher / GDLauncher
		for (Path b : new Path[] {as, roaming, share, h}) {
			r.add(new Root(b.resolve("ATLauncher"), "ATLauncher", 4));
		}
		for (Path b : new Path[] {as, roaming, cfg, share}) {
			r.add(new Root(b.resolve("gdlauncher_next"), "GDLauncher", 4));
			r.add(new Root(b.resolve("gdlauncher_carbon"), "GDLauncher", 4));
			r.add(new Root(b.resolve("gdlauncher"), "GDLauncher", 4));
		}
		// Lunar, Badlion, Feather
		r.add(new Root(h.resolve(".lunarclient"), "Lunar", 4));
		r.add(new Root(as.resolve("Badlion Client"), "Badlion", 3));
		r.add(new Root(roaming.resolve("Badlion Client"), "Badlion", 3));
		r.add(new Root(h.resolve(".feather"), "Feather", 4));
		r.add(new Root(roaming.resolve(".feather"), "Feather", 4));
		r.add(new Root(as.resolve("feather"), "Feather", 4));
		// Technic, FTB, TLauncher
		r.add(new Root(as.resolve("technic"), "Technic", 4));
		r.add(new Root(roaming.resolve(".technic"), "Technic", 4));
		r.add(new Root(h.resolve(".technic"), "Technic", 4));
		r.add(new Root(as.resolve(".ftba"), "FTB", 4));
		r.add(new Root(h.resolve(".ftba"), "FTB", 4));
		r.add(new Root(local.resolve(".ftba"), "FTB", 4));
		r.add(new Root(roaming.resolve(".ftba"), "FTB", 4));
		r.add(new Root(h.resolve(".tlauncher"), "TLauncher", 4));
		r.add(new Root(roaming.resolve(".tlauncher"), "TLauncher", 4));
		r.add(new Root(as.resolve("tlauncher"), "TLauncher", 4));
		return r;
	}

	private Path envPath(String key) {
		String v = opt.env == null ? null : opt.env.get(key);
		return v == null || v.isBlank() ? null : Paths.get(v);
	}

	private void addLunar(Path lunar) {
		Path game = lunar.resolve("logs").resolve("game");
		if (!Files.isDirectory(game)) {
			return;
		}
		Path canon = canon(lunar);
		if (canon == null || found.containsKey(canon)) {
			return;
		}
		Instance in = add(canon, "Lunar");
		in.extraLogDirs.add(game);
		in.logsOnly = true;
		in.name = "Lunar Client";
	}

	// ------------------------------------------------------------------------------------------ walking
	private record Node(Path path, int depth) {
	}

	/** Breadth-first walk from root, adding every folder that looks like a Minecraft game folder. */
	private void walk(Path root, String launcher, int maxDepth, boolean broad) {
		Deque<Node> queue = new ArrayDeque<>();
		queue.add(new Node(root, 0));
		while (!queue.isEmpty()) {
			if (stop()) {
				return;
			}
			Node n = queue.poll();
			Path real = canon(n.path);
			if (real == null || !walked.add(real)) {
				continue; // unreadable, or already seen (symlink cycle / reached by two routes)
			}
			prog.dirs.incrementAndGet();
			List<Path> kids = new ArrayList<>();
			Set<String> names = new HashSet<>();
			try (DirectoryStream<Path> ds = Files.newDirectoryStream(n.path)) {
				int count = 0;
				for (Path c : ds) {
					if (++count > 20_000) {
						break;
					}
					names.add(c.getFileName().toString().toLowerCase(Locale.ROOT));
					kids.add(c);
				}
			} catch (IOException | SecurityException e) {
				if (e instanceof java.nio.file.AccessDeniedException || e instanceof SecurityException) {
					prog.denied.add(n.path.toString());
				}
				continue; // permission denied, vanished, not a folder ...
			}
			boolean game = isGameDir(n.path, names);
			if (game && !found.containsKey(real)) {
				String tag = launcher != null ? launcher : tagFor(real);
				add(real, tag);
			}
			if (n.depth >= maxDepth) {
				continue;
			}
			for (Path c : kids) {
				String name = c.getFileName().toString();
				String lower = name.toLowerCase(Locale.ROOT);
				if (SKIP_ALWAYS.contains(lower) || lower.endsWith(".app") && broad || lower.endsWith(".photoslibrary")
					|| lower.endsWith(".bundle") || lower.endsWith(".framework") || lower.endsWith(".xcodeproj")
					|| lower.endsWith(".lproj") || lower.endsWith(".pkg") || lower.endsWith(".musiclibrary")) {
					continue;
				}
				if (game && GAME_DATA.contains(lower)) {
					continue;
				}
				if (broad && n.depth == 0 && n.path.equals(opt.home) && (lower.equals("library") || lower.equals("applications")
					|| lower.equals("appdata"))) {
					continue; // ~/Library/Application Support is walked on its own; the rest of Library is caches and system data
				}
				if (broad && (lower.startsWith("com.apple.") || lower.startsWith(".") && !MC_HIDDEN.matcher(lower).matches())) {
					continue;
				}
				if (!Files.isDirectory(c)) {
					continue; // follows symlinks; cycles are stopped by the walked set
				}
				queue.add(new Node(c, n.depth + 1));
			}
		}
	}

	/** Recognises a Minecraft game folder from what is inside it. */
	static boolean isGameDir(Path dir, Set<String> names) {
		int score = 0;
		if (names.contains("servers.dat")) {
			score += 2;
		}
		if (names.contains("launcher_profiles.json")) {
			score += 2;
		}
		if (names.contains("resourcepacks") || names.contains("shaderpacks")) {
			score += 2;
		}
		if (names.contains("options.txt")) {
			score += 1;
		}
		if (names.contains("mods") && hasFile(dir.resolve("mods"), ".jar", 400)) {
			score += 1;
		}
		if (names.contains("saves") && hasLevelDat(dir.resolve("saves"))) {
			score += 2;
		}
		if (names.contains("logs") && hasMcLog(dir.resolve("logs"))) {
			score += 2;
		}
		if (names.contains("screenshots") && hasShot(dir.resolve("screenshots"))) {
			score += 1;
		}
		return score >= 2;
	}

	private static boolean hasFile(Path dir, String suffix, int limit) {
		try (DirectoryStream<Path> ds = Files.newDirectoryStream(dir)) {
			int i = 0;
			for (Path p : ds) {
				if (p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(suffix)) {
					return true;
				}
				if (++i > limit) {
					break;
				}
			}
		} catch (IOException | SecurityException ignored) {
		}
		return false;
	}

	private static boolean hasLevelDat(Path saves) {
		try (DirectoryStream<Path> ds = Files.newDirectoryStream(saves)) {
			int i = 0;
			for (Path p : ds) {
				if (Files.isRegularFile(p.resolve("level.dat")) || Files.isRegularFile(p.resolve("level.dat_old"))) {
					return true;
				}
				if (++i > 300) {
					break;
				}
			}
		} catch (IOException | SecurityException ignored) {
		}
		return false;
	}

	private static boolean hasMcLog(Path logs) {
		try (DirectoryStream<Path> ds = Files.newDirectoryStream(logs)) {
			int i = 0;
			for (Path p : ds) {
				String n = p.getFileName().toString();
				if (n.equals("latest.log") || LOG_NAME.matcher(n).matches()) {
					return true;
				}
				if (++i > 2000) {
					break;
				}
			}
		} catch (IOException | SecurityException ignored) {
		}
		return false;
	}

	private static boolean hasShot(Path dir) {
		try (DirectoryStream<Path> ds = Files.newDirectoryStream(dir)) {
			int i = 0;
			for (Path p : ds) {
				if (SHOT_NAME.matcher(p.getFileName().toString()).matches()) {
					return true;
				}
				if (++i > 300) {
					break;
				}
			}
		} catch (IOException | SecurityException ignored) {
		}
		return false;
	}

	private Instance add(Path real, String launcher) {
		Instance in = new Instance(real, launcher, nameFor(real));
		found.put(real, in);
		prog.instances.set(found.size());
		if (launcherNames.add(launcher)) {
			prog.launchers.set(launcherNames.size());
		}
		return in;
	}

	static Path canon(Path p) {
		try {
			return p.toRealPath();
		} catch (IOException | SecurityException e) {
			try {
				return p.toAbsolutePath().normalize();
			} catch (Exception e2) {
				return null;
			}
		}
	}

	// ------------------------------------------------------------------------------------------ naming and tagging
	/** Which launcher a folder belongs to, from its path. */
	public static String tagFor(Path p) {
		String s = p.toString().replace('\\', '/').toLowerCase(Locale.ROOT);
		if (s.contains("/saturn client") || s.contains("/saturn lite") || s.contains("/glass launcher") || s.contains("/glass-launcher")
			|| s.contains("/.saturn") || s.contains("/saturn/") || s.endsWith("/saturn") || s.contains("/saturnclient")) {
			return "Saturn";
		}
		if (s.contains("curseforge")) {
			return "CurseForge";
		}
		if (s.contains("modrinthapp") || s.contains("com.modrinth.theseus")) {
			return "Modrinth";
		}
		if (s.contains("prismlauncher")) {
			return "Prism";
		}
		if (s.contains("polymc")) {
			return "PolyMC";
		}
		if (s.contains("multimc")) {
			return "MultiMC";
		}
		if (s.contains("atlauncher")) {
			return "ATLauncher";
		}
		if (s.contains("gdlauncher")) {
			return "GDLauncher";
		}
		if (s.contains(".lunarclient")) {
			return "Lunar";
		}
		if (s.contains("badlion")) {
			return "Badlion";
		}
		if (s.contains("/.feather") || s.contains("/feather/")) {
			return "Feather";
		}
		if (s.contains("technic")) {
			return "Technic";
		}
		if (s.contains("/.ftba") || s.contains("/ftb")) {
			return "FTB";
		}
		if (s.contains("tlauncher")) {
			return "TLauncher";
		}
		if (s.endsWith("/.minecraft") || s.endsWith("/application support/minecraft")) {
			return "Official";
		}
		return CUSTOM;
	}

	private static final Pattern CFG_NAME = Pattern.compile("(?m)^name=(.+)$");
	private static final Pattern JSON_NAME = Pattern.compile("\"name\"\\s*:\\s*\"([^\"]{1,80})\"");

	/** A readable name: from instance.cfg / minecraftinstance.json / profile.json, else the folder name. */
	static String nameFor(Path dir) {
		Path name = dir.getFileName();
		String n = name == null ? dir.toString() : name.toString();
		Path holder = dir;
		if (n.equalsIgnoreCase(".minecraft") || n.equalsIgnoreCase("minecraft") || n.equalsIgnoreCase("game")) {
			Path parent = dir.getParent();
			if (parent != null && parent.getFileName() != null) {
				String pn = parent.getFileName().toString();
				if (!pn.equalsIgnoreCase("Application Support") && !pn.equalsIgnoreCase("Roaming") && !pn.startsWith(".")
					&& !looksLikeHome(parent)) {
					n = pn;
					holder = parent;
				} else {
					n = "Minecraft";
				}
			}
		}
		String fromCfg = readName(holder.resolve("instance.cfg"), CFG_NAME);
		if (fromCfg == null) {
			fromCfg = readName(holder.resolve("minecraftinstance.json"), JSON_NAME);
		}
		if (fromCfg == null) {
			fromCfg = readName(holder.resolve("profile.json"), JSON_NAME);
		}
		return fromCfg != null ? fromCfg.trim() : n;
	}

	private static boolean looksLikeHome(Path p) {
		Path parent = p.getParent();
		if (parent == null) {
			return true;
		}
		String pn = parent.getFileName() == null ? "" : parent.getFileName().toString().toLowerCase(Locale.ROOT);
		return pn.equals("users") || pn.equals("home");
	}

	private static String readName(Path f, Pattern pat) {
		try {
			if (!Files.isRegularFile(f) || Files.size(f) > 2_000_000) {
				return null;
			}
			String s = new String(Files.readAllBytes(f), StandardCharsets.UTF_8);
			Matcher m = pat.matcher(s);
			return m.find() ? m.group(1) : null;
		} catch (IOException | SecurityException e) {
			return null;
		}
	}

	/** Counts discovered instances per launcher, in a stable order. */
	public static Map<String, Integer> byLauncher(List<Instance> list) {
		Map<String, Integer> m = new LinkedHashMap<>();
		for (Instance i : list) {
			m.merge(i.launcher, 1, Integer::sum);
		}
		return m;
	}

	@SuppressWarnings("unused")
	private static boolean isLink(Path p) {
		return Files.isSymbolicLink(p) || !Files.isDirectory(p, LinkOption.NOFOLLOW_LINKS);
	}

	@SuppressWarnings("unused")
	private static final Map<String, String> UNUSED = new HashMap<>();
}
