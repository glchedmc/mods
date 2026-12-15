package dev.glchd.modhub.getmods;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import net.fabricmc.loader.api.FabricLoader;
import org.jspecify.annotations.Nullable;

/** The game's mods folder: the only place Get Mods ever writes. */
public final class ModsFolder {
	private ModsFolder() {
	}

	/** Test override (a throwaway folder); never set in normal play. */
	public static volatile @Nullable Path override = System.getProperty("modhub.modsDir") == null ? null : Path.of(System.getProperty("modhub.modsDir"));

	public static Path dir() {
		Path p = override != null ? override : FabricLoader.getInstance().getGameDir().resolve("mods");
		return p.toAbsolutePath().normalize();
	}

	public static String mcVersion() {
		return FabricLoader.getInstance().getModContainer("minecraft").map(c -> c.getMetadata().getVersion().getFriendlyString()).orElse("26.3");
	}

	public record Meta(String id, String version, String name) {
	}

	public record Jar(Path path, String file, @Nullable Meta meta, long size) {
		public String id() {
			return meta == null ? "" : meta.id();
		}

		public String label() {
			return meta == null ? file : meta.name();
		}
	}

	/** Reads fabric.mod.json from a jar; null when it isn't a Fabric mod (or isn't a valid zip). */
	public static @Nullable Meta readMeta(Path jar) {
		try (ZipFile z = new ZipFile(jar.toFile())) {
			ZipEntry e = z.getEntry("fabric.mod.json");
			if (e == null) {
				return null;
			}
			try (InputStream in = z.getInputStream(e)) {
				JsonObject o = JsonParser.parseString(new String(in.readAllBytes(), StandardCharsets.UTF_8)).getAsJsonObject();
				String id = o.has("id") ? o.get("id").getAsString() : null;
				if (id == null || id.isBlank()) {
					return null;
				}
				String ver = o.has("version") ? o.get("version").getAsString() : "?";
				String name = o.has("name") ? o.get("name").getAsString() : id;
				return new Meta(id, ver, name);
			}
		} catch (Exception ex) {
			return null;
		}
	}

	/** Every .jar in the mods folder (not the .pending files Get Mods stages). */
	public static List<Jar> list() {
		List<Jar> out = new ArrayList<>();
		Path d = dir();
		if (!Files.isDirectory(d)) {
			return out;
		}
		try (Stream<Path> s = Files.list(d)) {
			s.filter(p -> p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".jar") && Files.isRegularFile(p))
				.sorted(Comparator.comparing(p -> p.getFileName().toString().toLowerCase(Locale.ROOT)))
				.forEach(p -> {
					long size = 0;
					try {
						size = Files.size(p);
					} catch (IOException ignored) {
					}
					out.add(new Jar(p, p.getFileName().toString(), readMeta(p), size));
				});
		} catch (IOException ignored) {
		}
		return out;
	}

	/** Mod ids of replacements waiting as "name.jar.pending" for the next restart. */
	public static java.util.Set<String> pendingIds() {
		java.util.Set<String> out = new java.util.HashSet<>();
		Path d = dir();
		if (!Files.isDirectory(d)) {
			return out;
		}
		try (Stream<Path> s = Files.list(d)) {
			s.filter(p -> p.getFileName().toString().endsWith(".jar.pending")).forEach(p -> {
				Meta m = readMeta(p);
				if (m != null) {
					out.add(m.id());
				}
			});
		} catch (IOException ignored) {
		}
		return out;
	}

	public static Optional<Jar> jarWithId(String id) {
		return list().stream().filter(j -> j.id().equals(id) && !Pending.isStagedForRemoval(j.file())).findFirst();
	}

	/** Loaded right now, or sitting in the mods folder (and not staged for removal). */
	public static boolean present(String id) {
		return FabricLoader.getInstance().isModLoaded(id) || jarWithId(id).isPresent();
	}

	/** A safe plain file name for the mods folder (no folders, no "..", must end in .jar). */
	public static String safeName(String name) {
		String n = name == null ? "" : name.replace('\\', '/');
		n = n.substring(n.lastIndexOf('/') + 1).replaceAll("[^A-Za-z0-9._+\\- ]", "_").trim();
		if (n.isEmpty() || n.startsWith(".")) {
			n = "mod" + n;
		}
		if (!n.toLowerCase(Locale.ROOT).endsWith(".jar")) {
			n = n + ".jar";
		}
		return n;
	}

	/** Resolves a file name inside the mods folder, refusing anything that would land outside it. */
	public static Path inside(String fileName) throws IOException {
		Path d = dir();
		Path p = d.resolve(fileName).toAbsolutePath().normalize();
		if (!p.getParent().equals(d)) {
			throw new IOException("refusing to write outside the mods folder: " + fileName);
		}
		return p;
	}

	public static String size(long b) {
		if (b <= 0) {
			return "";
		}
		if (b < 1024 * 1024) {
			return String.format(Locale.ROOT, "%.0f KB", b / 1024.0);
		}
		return String.format(Locale.ROOT, "%.1f MB", b / 1048576.0);
	}

	public static String downloads(long n) {
		if (n >= 1_000_000) {
			return String.format(Locale.ROOT, "%.1fM", n / 1e6);
		}
		if (n >= 1_000) {
			return String.format(Locale.ROOT, "%.1fK", n / 1e3);
		}
		return Long.toString(n);
	}
}
