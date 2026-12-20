package dev.glchd.seedmap.map;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.stream.Stream;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/** Explored regions of one dimension: memory cache + files in {@code <world>/<dim>/r.X.Z.smr}. */
public final class RegionStore {
	private static final int MAGIC = 0x53524731; // SRG1
	private static final ExecutorService IO = Executors.newFixedThreadPool(2, r -> {
		Thread t = new Thread(r, "seedmap-io");
		t.setDaemon(true);
		return t;
	});

	private final Path dir;
	private final Map<Long, RegionData> loaded = new ConcurrentHashMap<>();
	private final Map<Long, Boolean> loading = new ConcurrentHashMap<>();
	/** Overviews of every known region (also those not currently loaded). */
	private final Map<Long, int[]> overviews = new ConcurrentHashMap<>();
	private final Map<Long, int[]> biomeOverviews = new ConcurrentHashMap<>();
	private final Map<Long, Boolean> onDisk = new ConcurrentHashMap<>();
	public int maxLoaded = 48;

	public RegionStore(Path dir) {
		this.dir = dir;
		IO.execute(this::scanDirectory);
	}

	private Path file(int rx, int rz) {
		return dir.resolve("r." + rx + "." + rz + ".smr");
	}

	private void scanDirectory() {
		if (!Files.isDirectory(dir)) {
			return;
		}
		try (Stream<Path> s = Files.list(dir)) {
			List<Path> files = s.filter(p -> p.getFileName().toString().endsWith(".smr")).toList();
			for (Path p : files) {
				String[] parts = p.getFileName().toString().split("\\.");
				if (parts.length != 4) {
					continue;
				}
				try {
					int rx = Integer.parseInt(parts[1]);
					int rz = Integer.parseInt(parts[2]);
					long k = RegionData.key(rx, rz);
					onDisk.put(k, true);
					if (!overviews.containsKey(k)) {
						readOverview(p, k);
					}
				} catch (NumberFormatException ignored) {
				}
			}
		} catch (IOException ignored) {
		}
	}

	private void readOverview(Path p, long k) {
		try (DataInputStream in = new DataInputStream(new GZIPInputStream(Files.newInputStream(p), 1 << 16))) {
			if (in.readInt() != MAGIC) {
				return;
			}
			in.readInt();
			in.readInt();
			int pn = in.readShort();
			for (int i = 0; i < pn; i++) {
				in.readUTF();
			}
			int[] ov = new int[RegionData.OV * RegionData.OV];
			int[] bov = new int[RegionData.OV * RegionData.OV];
			byte[] raw = new byte[ov.length * 4];
			in.readFully(raw);
			ByteBuffer.wrap(raw).asIntBuffer().get(ov);
			in.readFully(raw);
			ByteBuffer.wrap(raw).asIntBuffer().get(bov);
			overviews.putIfAbsent(k, ov);
			biomeOverviews.putIfAbsent(k, bov);
		} catch (Exception ignored) {
		}
	}

	public int[] overview(int rx, int rz, boolean biome) {
		long k = RegionData.key(rx, rz);
		RegionData r = loaded.get(k);
		if (r != null) {
			if (r.overviewVersion != r.version || r.overview == null) {
				r.computeOverview(true);
			}
			return biome ? r.biomeOverview : r.overview;
		}
		return biome ? biomeOverviews.get(k) : overviews.get(k);
	}

	public boolean hasAnything(int rx, int rz) {
		long k = RegionData.key(rx, rz);
		return loaded.containsKey(k) || onDisk.containsKey(k) || overviews.containsKey(k);
	}

	/** Region if in memory; starts an async load if it exists on disk. Never blocks. */
	public RegionData peek(int rx, int rz) {
		long k = RegionData.key(rx, rz);
		RegionData r = loaded.get(k);
		if (r != null) {
			r.lastAccess = System.nanoTime();
			return r;
		}
		if (onDisk.containsKey(k) && loading.putIfAbsent(k, Boolean.TRUE) == null) {
			IO.execute(() -> {
				try {
					RegionData d = readRegion(rx, rz);
					if (d != null) {
						d.lastAccess = System.nanoTime();
						loaded.putIfAbsent(k, d);
					}
				} finally {
					loading.remove(k);
				}
			});
		}
		return null;
	}

	/** Region for writing: loads synchronously if it exists on disk, creates it otherwise. */
	public RegionData getForWrite(int rx, int rz) {
		long k = RegionData.key(rx, rz);
		RegionData r = loaded.get(k);
		if (r == null) {
			RegionData d = onDisk.containsKey(k) ? readRegion(rx, rz) : null;
			if (d == null) {
				d = new RegionData(rx, rz);
			}
			RegionData prev = loaded.putIfAbsent(k, d);
			r = prev != null ? prev : d;
			evictIfNeeded();
		}
		r.lastAccess = System.nanoTime();
		return r;
	}

	private void evictIfNeeded() {
		if (loaded.size() <= maxLoaded) {
			return;
		}
		List<RegionData> all = new ArrayList<>(loaded.values());
		all.sort((a, b) -> Long.compare(a.lastAccess, b.lastAccess));
		int toRemove = loaded.size() - maxLoaded + 4;
		for (int i = 0; i < toRemove && i < all.size(); i++) {
			RegionData r = all.get(i);
			if (r.overviewVersion != r.version || r.overview == null) {
				r.computeOverview(true);
			}
			overviews.put(RegionData.key(r.rx, r.rz), r.overview);
			biomeOverviews.put(RegionData.key(r.rx, r.rz), r.biomeOverview);
			if (r.dirty) {
				writeRegion(r);
			}
			loaded.remove(RegionData.key(r.rx, r.rz));
		}
	}

	public int loadedCount() {
		return loaded.size();
	}

	/** Saves dirty regions (async unless wait). */
	public void saveDirty(boolean wait) {
		List<RegionData> dirty = new ArrayList<>();
		for (RegionData r : loaded.values()) {
			if (r.dirty) {
				dirty.add(r);
			}
		}
		if (dirty.isEmpty()) {
			return;
		}
		Runnable job = () -> {
			for (RegionData r : dirty) {
				writeRegion(r);
			}
		};
		if (wait) {
			job.run();
		} else {
			IO.execute(job);
		}
	}

	private void writeRegion(RegionData r) {
		try {
			Files.createDirectories(dir);
			if (r.overview == null || r.overviewVersion != r.version) {
				r.computeOverview(true);
			}
			r.dirty = false;
			Path tmp = dir.resolve("r." + r.rx + "." + r.rz + ".tmp");
			try (DataOutputStream out = new DataOutputStream(new GZIPOutputStream(Files.newOutputStream(tmp), 1 << 16))) {
				out.writeInt(MAGIC);
				out.writeInt(r.rx);
				out.writeInt(r.rz);
				List<String> names = BiomePalette.names();
				out.writeShort(names.size());
				for (String n : names) {
					out.writeUTF(n);
				}
				writeInts(out, r.overview);
				writeInts(out, r.biomeOverview);
				writeInts(out, r.color);
				ByteBuffer bb = ByteBuffer.allocate(r.height.length * 2);
				bb.asShortBuffer().put(r.height);
				out.write(bb.array());
				out.write(r.water);
				out.write(r.biome);
			}
			Files.move(tmp, file(r.rx, r.rz), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
			long k = RegionData.key(r.rx, r.rz);
			onDisk.put(k, true);
			overviews.put(k, r.overview);
			biomeOverviews.put(k, r.biomeOverview);
		} catch (IOException e) {
			r.dirty = true;
			System.err.println("[SeedMap] failed to save region " + r.rx + "," + r.rz + ": " + e);
		}
	}

	private static void writeInts(DataOutputStream out, int[] a) throws IOException {
		ByteBuffer bb = ByteBuffer.allocate(a.length * 4);
		bb.asIntBuffer().put(a);
		out.write(bb.array());
	}

	private RegionData readRegion(int rx, int rz) {
		Path p = file(rx, rz);
		if (!Files.exists(p)) {
			return null;
		}
		try (DataInputStream in = new DataInputStream(new GZIPInputStream(Files.newInputStream(p), 1 << 16))) {
			if (in.readInt() != MAGIC) {
				return null;
			}
			in.readInt();
			in.readInt();
			int pn = in.readShort();
			int[] remap = new int[256];
			for (int i = 0; i < pn; i++) {
				remap[i] = BiomePalette.idOf(in.readUTF());
			}
			RegionData r = new RegionData(rx, rz);
			byte[] ovRaw = new byte[RegionData.OV * RegionData.OV * 4];
			in.readFully(ovRaw);
			int[] ov = new int[RegionData.OV * RegionData.OV];
			ByteBuffer.wrap(ovRaw).asIntBuffer().get(ov);
			in.readFully(ovRaw);
			int[] bov = new int[RegionData.OV * RegionData.OV];
			ByteBuffer.wrap(ovRaw).asIntBuffer().get(bov);
			byte[] raw = new byte[RegionData.SIZE * RegionData.SIZE * 4];
			in.readFully(raw);
			ByteBuffer.wrap(raw).asIntBuffer().get(r.color);
			byte[] hraw = new byte[RegionData.SIZE * RegionData.SIZE * 2];
			in.readFully(hraw);
			ByteBuffer.wrap(hraw).asShortBuffer().get(r.height);
			in.readFully(r.water);
			in.readFully(r.biome);
			for (int i = 0; i < r.biome.length; i++) {
				r.biome[i] = (byte) remap[r.biome[i] & 255];
			}
			r.overview = ov;
			r.biomeOverview = bov;
			r.overviewVersion = r.version;
			return r;
		} catch (Exception e) {
			System.err.println("[SeedMap] failed to read region " + rx + "," + rz + ": " + e);
			return null;
		}
	}

	public void clearMemory() {
		saveDirty(true);
		loaded.clear();
	}
}
