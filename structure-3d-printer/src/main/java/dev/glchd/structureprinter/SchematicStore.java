package dev.glchd.structureprinter;

import dev.glchd.structureprinter.schem.Schematic;
import dev.glchd.structureprinter.schem.SchematicIO;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Stream;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.Util;
import net.minecraft.world.level.storage.LevelResource;

/**
 * Schematics a printer has loaded are copied into the world folder (structure_printer/&lt;id&gt;.&lt;ext&gt;, id = start of
 * the file's SHA-1), so a printer or SD card keeps working after restarts even if the original file is gone.
 * Parsing happens on a background thread; the server thread only picks up finished results.
 */
public final class SchematicStore {
	private SchematicStore() {}

	public record FileEntry(String name, long size) {}

	public record Imported(String id, Schematic schematic, String file) {}

	private static final String[] EXTS = {"litematic", "schem", "schematic", "nbt"};
	private static final Map<String, Schematic> CACHE = new LinkedHashMap<>(8, 0.75f, true) {
		@Override
		protected boolean removeEldestEntry(Map.Entry<String, Schematic> e) {
			return size() > 6;
		}
	};
	private static final Map<String, CompletableFuture<Schematic>> LOADING = new ConcurrentHashMap<>();
	private static final Map<String, String> FAILED = new ConcurrentHashMap<>();

	public static void clear() {
		synchronized (CACHE) {
			CACHE.clear();
		}
		LOADING.clear();
		FAILED.clear();
	}

	public static Path storeDir(MinecraftServer server) {
		return server.getWorldPath(LevelResource.ROOT).resolve("structure_printer");
	}

	public static Path schematicsDir(MinecraftServer server) {
		return server.getServerDirectory().resolve(PrinterConfig.get().schematicsFolder).toAbsolutePath().normalize();
	}

	/** Schematic files in the schematics folder (and up to two sub-folders), names relative with '/'. */
	public static List<FileEntry> listFiles(MinecraftServer server) {
		Path dir = schematicsDir(server);
		List<FileEntry> out = new ArrayList<>();
		try {
			Files.createDirectories(dir);
		} catch (IOException ignored) {
		}
		try (Stream<Path> s = Files.walk(dir, 3)) {
			s.filter(Files::isRegularFile).filter(SchematicIO::supported).forEach(p -> {
				long size;
				try {
					size = Files.size(p);
				} catch (IOException e) {
					size = 0;
				}
				out.add(new FileEntry(dir.relativize(p).toString().replace('\\', '/'), size));
			});
		} catch (IOException e) {
			StructurePrinterMod.LOGGER.warn("Could not list {}: {}", dir, e.toString());
		}
		out.sort((a, b) -> a.name.compareToIgnoreCase(b.name));
		return out.size() > 500 ? out.subList(0, 500) : out;
	}

	/** Resolves a name picked in the menu, refusing anything outside the schematics folder. */
	public static Path resolve(MinecraftServer server, String name) throws IOException {
		Path dir = schematicsDir(server);
		Path p = dir.resolve(name).toAbsolutePath().normalize();
		if (!p.startsWith(dir) || !SchematicIO.supported(p) || !Files.isRegularFile(p)) {
			throw new IOException("not a schematic in the schematics folder: " + name);
		}
		return p;
	}

	private static String ext(Path p) {
		String n = p.getFileName().toString();
		return n.substring(n.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
	}

	/** Reads, checks, copies and parses a file from the schematics folder off the server thread. */
	public static CompletableFuture<Imported> importFile(MinecraftServer server, String name) {
		Path store = storeDir(server);
		Path src;
		try {
			src = resolve(server, name);
		} catch (IOException e) {
			return CompletableFuture.failedFuture(e);
		}
		return CompletableFuture.supplyAsync(() -> {
			try {
				long size = Files.size(src);
				if (size > PrinterConfig.get().maxFileMegabytes * 1024L * 1024L) {
					throw new IOException("file is bigger than " + PrinterConfig.get().maxFileMegabytes + " MB (see config/structure-printer.json)");
				}
				byte[] bytes = Files.readAllBytes(src);
				String id = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-1").digest(bytes)).substring(0, 20);
				Files.createDirectories(store);
				Path dst = store.resolve(id + "." + ext(src));
				if (!Files.exists(dst)) {
					Path tmp = store.resolve(id + ".tmp");
					Files.write(tmp, bytes);
					Files.move(tmp, dst, StandardCopyOption.REPLACE_EXISTING);
				}
				Schematic s = parse(dst);
				synchronized (CACHE) {
					CACHE.put(id, s);
				}
				FAILED.remove(id);
				return new Imported(id, s, name);
			} catch (RuntimeException e) {
				throw e;
			} catch (Exception e) {
				throw new RuntimeException(e.getMessage() == null ? e.toString() : e.getMessage(), e);
			}
		}, Util.backgroundExecutor());
	}

	private static Schematic parse(Path file) throws IOException {
		Schematic s = SchematicIO.load(file);
		long vol = (long) s.sx * s.sy * s.sz;
		if (vol > PrinterConfig.get().maxVolume) {
			throw new IOException("schematic is " + s.sx + "×" + s.sy + "×" + s.sz + ", bigger than the limit of " + PrinterConfig.get().maxVolume + " blocks");
		}
		if (s.solid.length == 0) {
			throw new IOException("schematic has no blocks");
		}
		return s;
	}

	public static boolean exists(MinecraftServer server, String id) {
		return storedFile(server, id) != null;
	}

	private static Path storedFile(MinecraftServer server, String id) {
		if (id == null || !id.matches("[0-9a-f]{8,40}")) {
			return null;
		}
		Path store = storeDir(server);
		for (String e : EXTS) {
			Path p = store.resolve(id + "." + e);
			if (Files.isRegularFile(p)) {
				return p;
			}
		}
		return null;
	}

	/** The schematic if it is ready; otherwise starts loading it in the background and returns null. */
	public static Schematic poll(MinecraftServer server, String id) {
		synchronized (CACHE) {
			Schematic s = CACHE.get(id);
			if (s != null) {
				return s;
			}
		}
		if (FAILED.containsKey(id)) {
			return null;
		}
		CompletableFuture<Schematic> f = LOADING.get(id);
		if (f == null) {
			Path p = storedFile(server, id);
			if (p == null) {
				FAILED.put(id, "schematic data is missing from this world");
				return null;
			}
			f = CompletableFuture.supplyAsync(() -> {
				try {
					return parse(p);
				} catch (IOException e) {
					throw new RuntimeException(e.getMessage(), e);
				}
			}, Util.backgroundExecutor());
			LOADING.put(id, f);
			return null;
		}
		if (!f.isDone()) {
			return null;
		}
		LOADING.remove(id);
		try {
			Schematic s = f.join();
			synchronized (CACHE) {
				CACHE.put(id, s);
			}
			return s;
		} catch (Exception e) {
			FAILED.put(id, e.getCause() != null && e.getCause().getMessage() != null ? e.getCause().getMessage() : e.toString());
			return null;
		}
	}

	public static String failure(String id) {
		return FAILED.get(id);
	}
}
