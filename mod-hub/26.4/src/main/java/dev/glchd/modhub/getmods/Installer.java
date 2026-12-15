package dev.glchd.modhub.getmods;

import dev.glchd.modhub.ModHubClient;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * Builds install plans, downloads into a temp file inside the mods folder, verifies the hash (or size and that it's a
 * real Fabric mod for Drive files), and only then moves the jar into place. Never overwrites a different version
 * without the player saying so; replacements are staged for the next restart.
 */
public final class Installer {
	private Installer() {
	}

	public static final class VerifyFailed extends IOException {
		public VerifyFailed(String m) {
			super(m);
		}
	}

	// ------------------------------------------------------------------ what's installed (Modrinth projects by file hash)
	private static @Nullable Map<String, String> installedProjects; // project id -> file name
	private static final Map<String, String> SHA512 = new HashMap<>(); // file|size|mtime -> sha512

	public static synchronized void invalidate() {
		installedProjects = null;
	}

	public static String sha512(ModsFolder.Jar j) {
		try {
			String key = j.file() + "|" + j.size() + "|" + Files.getLastModifiedTime(j.path()).toMillis();
			synchronized (SHA512) {
				String h = SHA512.get(key);
				if (h == null) {
					h = Http.hash(j.path(), "SHA-512");
					SHA512.put(key, h);
				}
				return h;
			}
		} catch (IOException e) {
			return "";
		}
	}

	/** Modrinth project ids of the jars in the mods folder (one version_files lookup, cached). */
	public static Map<String, String> installedProjects() {
		synchronized (Installer.class) {
			if (installedProjects != null) {
				return installedProjects;
			}
		}
		Map<String, String> out = new HashMap<>();
		List<ModsFolder.Jar> jars = ModsFolder.list();
		Map<String, String> byHash = new HashMap<>();
		for (ModsFolder.Jar j : jars) {
			if (!Pending.isStagedForRemoval(j.file())) {
				byHash.put(sha512(j), j.file());
			}
		}
		try {
			for (Map.Entry<String, ModrinthClient.Version> e : ModrinthClient.identify(new ArrayList<>(byHash.keySet())).entrySet()) {
				out.put(e.getValue().projectId(), byHash.get(e.getKey()));
			}
		} catch (IOException e) {
			ModHubClient.LOGGER.info("Get Mods: couldn't identify installed jars on Modrinth: {}", e.getMessage());
		}
		synchronized (Installer.class) {
			installedProjects = out;
		}
		return out;
	}

	static boolean presentBySlug(String slug) {
		if (slug == null || slug.isBlank()) {
			return false;
		}
		String a = slug.toLowerCase(Locale.ROOT);
		return ModsFolder.present(a) || ModsFolder.present(a.replace('-', '_')) || ModsFolder.present(a.replace("-", ""));
	}

	// ------------------------------------------------------------------ plans
	static Plan.Item item(String source, String title, ModrinthClient.Version v, boolean dep) {
		Plan.Item it = new Plan.Item();
		it.source = source;
		it.title = title;
		it.version = v.number();
		it.url = v.url();
		it.fileName = ModsFolder.safeName(v.fileName());
		it.sha512 = v.sha512();
		it.sha1 = v.sha1();
		it.size = v.size();
		it.dependency = dep;
		return it;
	}

	public static Plan modrinth(String projectId, String title) throws IOException {
		String mc = ModsFolder.mcVersion();
		ModrinthClient.Version v = ModrinthClient.latest(projectId, mc);
		if (v == null) {
			throw new IOException(title + " has no Fabric build for Minecraft " + mc + " on Modrinth");
		}
		return modrinthFromVersion(projectId, title, v);
	}

	public static Plan modrinthFromVersion(String projectId, String title, ModrinthClient.Version v) throws IOException {
		String mc = ModsFolder.mcVersion();
		Plan p = new Plan("Modrinth", title);
		Plan.Item main = item("Modrinth", title, v, false);
		Map<String, String> installed = installedProjects();
		if (v.sha512() != null && ModsFolder.list().stream().anyMatch(j -> v.sha512().equalsIgnoreCase(sha512(j)) && !Pending.isStagedForRemoval(j.file()))) {
			main.skip = "already installed (same file)";
		}
		p.items.add(main);
		// required dependencies, breadth first
		Set<String> seen = new HashSet<>();
		seen.add(projectId);
		ArrayDeque<String[]> queue = new ArrayDeque<>(v.required());
		int guard = 0;
		while (!queue.isEmpty() && guard++ < 25) {
			String[] d = queue.poll();
			String pid = d[0];
			ModrinthClient.Version pinned = null;
			if ((pid == null || pid.isEmpty()) && d[1] != null && !d[1].isEmpty()) {
				pinned = ModrinthClient.version(d[1]);
				pid = pinned.projectId();
			}
			if (pid == null || pid.isEmpty() || !seen.add(pid)) {
				continue;
			}
			String[] info = ModrinthClient.projects(List.of(pid)).getOrDefault(pid, new String[] {pid, pid});
			String slug = info[0];
			String dtitle = info[1];
			if (installed.containsKey(pid) || presentBySlug(slug) || p.items.stream().anyMatch(i -> i.title.equals(dtitle))) {
				Plan.Item it = new Plan.Item();
				it.source = "Modrinth";
				it.title = dtitle;
				it.dependency = true;
				it.skip = "already installed";
				p.items.add(it);
				continue;
			}
			ModrinthClient.Version dv = ModrinthClient.latest(pid, mc);
			if (dv == null) {
				dv = pinned;
			}
			if (dv == null) {
				p.notes.add("Needs " + dtitle + ", which has no Fabric " + mc + " build on Modrinth. The mod may not start without it.");
				continue;
			}
			p.items.add(item("Modrinth", dtitle, dv, true));
			queue.addAll(dv.required());
		}
		return p;
	}

	static Plan.Item cfItem(ModResult r, CurseForgeClient.CfFile f, boolean dep) {
		Plan.Item it = new Plan.Item();
		it.source = "CurseForge";
		it.title = r.title;
		it.version = f.displayName().equals(f.fileName()) ? "" : f.displayName();
		it.url = f.downloadUrl();
		it.fileName = ModsFolder.safeName(f.fileName());
		it.sha1 = f.sha1();
		it.size = f.size();
		it.dependency = dep;
		return it;
	}

	public static Plan curseforge(ModResult r) throws IOException {
		String mc = ModsFolder.mcVersion();
		if (!r.thirdPartyAllowed) {
			throw new IOException(r.title + "'s author turned off downloads in other apps. Use \"Open on CurseForge\".");
		}
		CurseForgeClient.CfFile f = CurseForgeClient.latestFile(r.id, mc);
		if (f == null) {
			throw new IOException(r.title + " has no Fabric file for Minecraft " + mc + " on CurseForge");
		}
		if (f.downloadUrl() == null) {
			throw new IOException(r.title + "'s author turned off downloads in other apps. Use \"Open on CurseForge\".");
		}
		Plan p = new Plan("CurseForge", r.title);
		p.items.add(cfItem(r, f, false));
		Set<String> seen = new HashSet<>();
		seen.add(r.id);
		ArrayDeque<String> queue = new ArrayDeque<>(f.requiredMods());
		int guard = 0;
		while (!queue.isEmpty() && guard++ < 25) {
			String id = queue.poll();
			if (!seen.add(id)) {
				continue;
			}
			ModResult dm = CurseForgeClient.mod(id);
			if (presentBySlug(dm.slug)) {
				Plan.Item it = new Plan.Item();
				it.source = "CurseForge";
				it.title = dm.title;
				it.dependency = true;
				it.skip = "already installed";
				p.items.add(it);
				continue;
			}
			CurseForgeClient.CfFile df = dm.thirdPartyAllowed ? CurseForgeClient.latestFile(id, mc) : null;
			if (df == null || df.downloadUrl() == null) {
				p.notes.add("Needs " + dm.title + ", which can't be downloaded here. Get it from " + dm.pageUrl);
				continue;
			}
			p.items.add(cfItem(dm, df, true));
			queue.addAll(df.requiredMods());
		}
		return p;
	}

	public static Plan drive(ModResult r) {
		Plan p = new Plan("Google Drive", r.title);
		Plan.Item it = new Plan.Item();
		it.source = "Google Drive";
		it.title = r.title;
		it.url = DriveClient.downloadUrl(r.id);
		it.fileName = ModsFolder.safeName(r.fileName == null ? r.title + ".jar" : r.fileName);
		it.drive = true;
		p.items.add(it);
		p.notes.add("Drive doesn't publish a hash, so this file is checked by being a valid Fabric mod jar.");
		return p;
	}

	// ------------------------------------------------------------------ download + verify (temp files only)
	private static boolean isZip(Path f) throws IOException {
		try (InputStream in = Files.newInputStream(f)) {
			byte[] b = in.readNBytes(4);
			return b.length == 4 && b[0] == 'P' && b[1] == 'K';
		}
	}

	private static void fetch(Plan.Item it) throws IOException {
		Path dir = ModsFolder.dir();
		Files.createDirectories(dir);
		Path tmp = ModsFolder.inside(".modhub-dl-" + UUID.randomUUID().toString().substring(0, 8) + ".tmp");
		it.tmp = tmp;
		Http.Download d = Http.download(it.url, tmp);
		if (it.drive && !isZip(tmp)) {
			String html = new String(Files.readAllBytes(tmp), StandardCharsets.UTF_8);
			String again = DriveClient.confirmUrl(html);
			if (again == null) {
				throw new VerifyFailed("Google Drive didn't send the file for " + it.fileName + " (the folder may not be shared \"Anyone with the link\").");
			}
			d = Http.download(again, tmp);
		}
		if (it.size > 0 && d.size() != it.size) {
			throw new VerifyFailed("Size check failed for " + it.fileName + ": expected " + it.size + " bytes, got " + d.size() + ". Nothing was installed.");
		}
		if (it.sha512 != null && !it.sha512.isEmpty()) {
			String got = Http.hash(tmp, "SHA-512");
			if (!got.equalsIgnoreCase(it.sha512)) {
				throw new VerifyFailed("Hash check failed for " + it.fileName + " (sha512 doesn't match " + it.source + "). Nothing was installed.");
			}
		} else if (it.sha1 != null && !it.sha1.isEmpty()) {
			String got = Http.hash(tmp, "SHA-1");
			if (!got.equalsIgnoreCase(it.sha1)) {
				throw new VerifyFailed("Hash check failed for " + it.fileName + " (sha1 doesn't match " + it.source + "). Nothing was installed.");
			}
		}
		it.meta = ModsFolder.readMeta(tmp);
		if (it.meta == null) {
			throw new VerifyFailed(it.fileName + " isn't a Fabric mod (no fabric.mod.json). Nothing was installed.");
		}
	}

	/** Downloads every item to temp files and verifies them. On any failure all temp files are deleted. */
	public static void download(Plan p) throws IOException {
		try {
			for (Plan.Item it : p.toInstall()) {
				fetch(it);
				String tmpHash = Http.hash(it.tmp, "SHA-512");
				ModsFolder.Meta m = it.meta;
				if (it.dependency && m != null && ModsFolder.present(m.id())) {
					it.skip = "already installed";
					deleteTmp(it);
					continue;
				}
				if (m != null && ModsFolder.pendingIds().contains(m.id())) {
					it.skip = "already waiting to install on restart";
					deleteTmp(it);
					continue;
				}
				Optional<ModsFolder.Jar> same = m == null ? Optional.empty() : ModsFolder.jarWithId(m.id());
				if (same.isEmpty()) {
					Path target = ModsFolder.inside(it.fileName);
					if (Files.exists(target)) {
						same = Optional.of(new ModsFolder.Jar(target, it.fileName, ModsFolder.readMeta(target), Files.size(target)));
					}
				}
				if (same.isPresent()) {
					if (sha512(same.get()).equalsIgnoreCase(tmpHash)) {
						it.skip = "already installed (same file)";
						deleteTmp(it);
					} else {
						it.conflict = same.get();
					}
				}
			}
			p.downloaded = true;
		} catch (IOException e) {
			cancel(p);
			throw e;
		}
	}

	private static void deleteTmp(Plan.Item it) {
		if (it.tmp != null) {
			try {
				Files.deleteIfExists(it.tmp);
			} catch (IOException ignored) {
			}
			it.tmp = null;
		}
	}

	public static void cancel(Plan p) {
		for (Plan.Item it : p.items) {
			deleteTmp(it);
		}
	}

	private static void move(Path from, Path to) throws IOException {
		try {
			Files.move(from, to, StandardCopyOption.ATOMIC_MOVE);
		} catch (AtomicMoveNotSupportedException e) {
			Files.move(from, to);
		}
	}

	/**
	 * Moves verified temp files into place. New mods go straight in as .jar (they load on the next start). When a
	 * different version of the same mod is already there, it is only replaced if replace is true: the new jar waits as
	 * "name.jar.pending" and the old one is staged for removal; both happen when the game exits.
	 * @return one line per change
	 */
	public static List<String> commit(Plan p, boolean replace) throws IOException {
		List<String> done = new ArrayList<>();
		for (Plan.Item it : p.items) {
			if (it.skip != null || it.tmp == null) {
				continue;
			}
			String label = (it.meta != null ? it.meta.name() + " " + it.meta.version() : it.label()) + " (" + it.fileName + ")";
			if (it.conflict != null) {
				if (!replace) {
					deleteTmp(it);
					done.add("kept " + it.conflict.file());
					continue;
				}
				String pendingName = it.fileName + ".pending";
				Path pending = ModsFolder.inside(pendingName);
				Files.deleteIfExists(pending);
				move(it.tmp, pending);
				it.tmp = null;
				String old = it.conflict.file();
				Pending.stageReplacement(pendingName, it.fileName, old.equals(it.fileName) ? it.fileName : old,
					label + " replaces " + old);
				done.add("replace " + old + " with " + it.fileName + " on restart");
			} else {
				Path target = ModsFolder.inside(it.fileName);
				if (Files.exists(target)) {
					throw new IOException(it.fileName + " appeared in the mods folder meanwhile; not overwriting it.");
				}
				move(it.tmp, target);
				it.tmp = null;
				Pending.noteInstalled(label + " from " + it.source);
				done.add("installed " + it.fileName);
			}
		}
		invalidate();
		return done;
	}
}
