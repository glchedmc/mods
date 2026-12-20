package dev.glchd.seedmap.seed;

import dev.glchd.seedmap.config.SeedMapConfig;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.PriorityBlockingQueue;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import net.minecraft.client.Minecraft;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;

/**
 * Owns the seed-predicted map of one world: the seed, the worker threads running vanilla world generation, and the
 * tile cache (memory + disk).
 */
public final class SeedManager {
	private static final Executor LOADER = r -> {
		Thread t = new Thread(r, "seedmap-loader");
		t.setDaemon(true);
		t.start();
	};

	private final Path cacheRoot;
	private volatile Long seed;
	private volatile String preset = "normal";
	private volatile boolean standalone;
	private volatile int generation; // bumps whenever the configuration changes; stale jobs are dropped
	private final Map<String, DimState> dims = new ConcurrentHashMap<>();
	private final PriorityBlockingQueue<Job> queue = new PriorityBlockingQueue<>(256);
	private final List<Thread> workers = new ArrayList<>();
	private volatile boolean closed;
	public final AtomicInteger generated = new AtomicInteger();
	public final AtomicInteger loadedFromDisk = new AtomicInteger();
	public final AtomicLong genNanos = new AtomicLong();
	private volatile String error;

	public SeedManager(Path cacheRoot) {
		this.cacheRoot = cacheRoot;
		int n = Math.max(1, SeedMapConfig.get().seedThreads);
		for (int i = 0; i < n; i++) {
			Thread t = new Thread(this::workerLoop, "seedmap-worker-" + i);
			t.setDaemon(true);
			t.setPriority(Thread.NORM_PRIORITY - 1);
			t.start();
			workers.add(t);
		}
	}

	public void close() {
		closed = true;
		queue.clear();
		for (DimState d : dims.values()) {
			if (d.structures != null) {
				d.structures.close();
			}
		}
		for (Thread t : workers) {
			t.interrupt();
		}
	}

	public boolean hasSeed() {
		return seed != null;
	}

	public Long seed() {
		return seed;
	}

	public String preset() {
		return preset;
	}

	public boolean standalone() {
		return standalone;
	}

	public String error() {
		return error;
	}

	public int pending() {
		return queue.size();
	}

	private final AtomicInteger inFlight = new AtomicInteger();

	/** Queued + currently generating tiles. */
	public int busy() {
		return queue.size() + inFlight.get();
	}

	/** Sets the seed (null disables). Clears all cached predictions that were made with another seed/preset. */
	public synchronized void configure(Long newSeed, String newPreset, boolean forceStandalone) {
		boolean changed = !java.util.Objects.equals(newSeed, seed) || !newPreset.equals(preset) || forceStandalone != standalone;
		this.seed = newSeed;
		this.preset = newPreset;
		this.standalone = forceStandalone;
		if (changed) {
			generation++;
			queue.clear();
			for (DimState d : dims.values()) {
				if (d.structures != null) {
					d.structures.close();
				}
			}
			dims.clear();
			error = null;
		}
	}

	/** Forget colored tiles (colour mode changed) but keep raw data on disk. */
	public void invalidateColors() {
		generation++;
		queue.clear();
		for (DimState d : dims.values()) {
			d.tiles.clear();
			d.pending.clear();
		}
	}

	// ------------------------------------------------------------------ dimension setup

	private final class DimState {
		final String id;
		volatile SeedDimension dim;
		volatile StructureEngine structures;
		volatile Map<String, Biome> biomes = Map.of();
		volatile boolean unavailable;
		volatile String unavailableReason;
		volatile boolean loading;
		final ConcurrentHashMap<Long, SeedTile> tiles = new ConcurrentHashMap<>();
		final ConcurrentHashMap<Long, Job> pending = new ConcurrentHashMap<>();
		String cacheName;
		boolean fromServer;

		DimState(String id) {
			this.id = id;
		}
	}

	public boolean isDimensionReady(String dimId) {
		DimState d = dims.get(dimId);
		return d != null && d.dim != null;
	}

	public String dimensionNote(String dimId) {
		DimState d = dims.get(dimId);
		if (d == null) {
			return "";
		}
		if (d.unavailable) {
			return d.unavailableReason;
		}
		return d.dim == null ? "loading world generator..." : "";
	}

	/** Must be called on the client thread. */
	private DimState ensureDim(String dimId) {
		DimState d = dims.get(dimId);
		if (d != null) {
			return d;
		}
		d = new DimState(dimId);
		DimState prev = dims.putIfAbsent(dimId, d);
		if (prev != null) {
			return prev;
		}
		final DimState ds = d;
		final long theSeed = seed == null ? 0 : seed;
		final String thePreset = preset;
		final int gen = generation;
		Minecraft mc = Minecraft.getInstance();
		Identifier id = Identifier.parse(dimId);
		ResourceKey<Level> levelKey = ResourceKey.create(Registries.DIMENSION, id);
		ResourceKey<LevelStem> stemKey = ResourceKey.create(Registries.LEVEL_STEM, id);
		MinecraftServer server = mc.getSingleplayerServer();
		ServerLevel serverLevel = (!standalone && server != null) ? server.getLevel(levelKey) : null;
		if (serverLevel != null) {
			// exact generator of the integrated server (includes the world's data packs / world type)
			ChunkGenerator generator = serverLevel.getChunkSource().getGenerator();
			RegistryAccess access = server.registryAccess();
			DimensionType type = serverLevel.dimensionType();
			ds.fromServer = true;
			ds.cacheName = "srv";
			ds.loading = true;
			LOADER.execute(() -> {
				try {
					if (!(generator instanceof NoiseBasedChunkGenerator)) {
						ds.unavailable = true;
						ds.unavailableReason = "this dimension doesn't use noise terrain (flat/custom world)";
						return;
					}
					ds.biomes = biomeMap(access);
					ds.dim = new SeedDimension(generator, access, theSeed, type.minY(), type.height(), type.hasCeiling(), SeedMapConfig.get().netherSeedLayerY);
					try {
						ds.structures = new StructureEngine(ds.dim, access, access, levelKey, server.getStructureTemplateManager());
					} catch (Throwable t) {
						System.err.println("[SeedMap] structure prediction unavailable: " + t);
					}
				} catch (Throwable t) {
					fail(ds, t);
				}
			});
		} else {
			ds.cacheName = thePreset;
			ds.loading = true;
			VanillaWorldgen.get(LOADER).whenComplete((vw, err) -> {
				try {
					if (err != null) {
						throw err;
					}
					var stem = vw.stem(VanillaWorldgen.presetKey(thePreset), stemKey);
					if (stem.isEmpty()) {
						ds.unavailable = true;
						ds.unavailableReason = "no vanilla generator for dimension " + dimId;
						return;
					}
					DimensionType type = stem.get().type().value();
					ds.biomes = biomeMap(vw.lookup);
					ds.dim = new SeedDimension(stem.get().generator(), vw.lookup, theSeed, type.minY(), type.height(), type.hasCeiling(), SeedMapConfig.get().netherSeedLayerY);
					try {
						ds.structures = new StructureEngine(ds.dim, vw.full, vw.lookup, levelKey, vw.templates(cacheRoot.resolve("_templates")));
					} catch (Throwable t) {
						System.err.println("[SeedMap] structure prediction unavailable: " + t);
					}
				} catch (Throwable t) {
					fail(ds, t);
				}
			});
		}
		return ds;
	}

	private void fail(DimState ds, Throwable t) {
		ds.unavailable = true;
		ds.unavailableReason = "world generator failed: " + t;
		error = ds.unavailableReason;
		System.err.println("[SeedMap] " + ds.unavailableReason);
		t.printStackTrace();
	}

	private static Map<String, Biome> biomeMap(HolderLookup.Provider provider) {
		Map<String, Biome> m = new HashMap<>();
		provider.lookupOrThrow(Registries.BIOME).listElements().forEach(h -> m.put(TileGenerator.biomeName(h), h.value()));
		return m;
	}

	// ------------------------------------------------------------------ tiles

	private static long key(int lod, int tx, int tz) {
		return ((long) lod << 56) ^ ((long) (tx & 0xFFFFFFF) << 28) ^ (tz & 0xFFFFFFFL);
	}

	/** The tile if it is ready, else null. Cheap; call from the render thread. */
	public SeedTile peek(String dimId, int lod, int tx, int tz) {
		DimState d = dims.get(dimId);
		if (d == null) {
			return null;
		}
		SeedTile t = d.tiles.get(key(lod, tx, tz));
		if (t != null) {
			t.lastUsed = System.nanoTime();
		}
		return t;
	}

	/** Ask for a tile to be generated (client thread). priority = distance from the view centre in blocks. */
	public void request(String dimId, int lod, int tx, int tz, double priority) {
		if (seed == null || closed) {
			return;
		}
		DimState d = ensureDim(dimId);
		if (d.unavailable || d.dim == null) {
			return;
		}
		long k = key(lod, tx, tz);
		if (d.tiles.containsKey(k)) {
			return;
		}
		long now = System.nanoTime();
		Job existing = d.pending.get(k);
		if (existing != null) {
			existing.lastWanted = now;
			return;
		}
		Job j = new Job(d, lod, tx, tz, priority, generation);
		j.lastWanted = now;
		if (d.pending.putIfAbsent(k, j) == null) {
			queue.add(j);
		}
	}

	private static final class Job implements Comparable<Job> {
		final DimState d;
		final int lod, tx, tz, gen;
		final double priority;
		volatile long lastWanted;

		Job(DimState d, int lod, int tx, int tz, double priority, int gen) {
			this.d = d;
			this.lod = lod;
			this.tx = tx;
			this.tz = tz;
			this.priority = priority;
			this.gen = gen;
		}

		@Override
		public int compareTo(Job o) {
			return Double.compare(priority, o.priority);
		}
	}

	private Path tilePath(DimState d, int lod, int tx, int tz) {
		String dimDir = d.id.replace(':', '_');
		String layer = d.dim.ceiling ? "_y" + d.dim.scanFromY : "";
		return cacheRoot.resolve(seed + "_" + d.cacheName).resolve(dimDir).resolve("L" + lod).resolve(tx + "_" + tz + layer + ".stl");
	}

	private void workerLoop() {
		SeedDimension.Sampler sampler = null;
		SeedDimension samplerFor = null;
		while (!closed) {
			Job j;
			try {
				j = queue.take();
			} catch (InterruptedException e) {
				return;
			}
			long k = key(j.lod, j.tx, j.tz);
			inFlight.incrementAndGet();
			try {
				if (j.gen != generation) {
					j.d.pending.remove(k, j);
					continue;
				}
				if (System.nanoTime() - j.lastWanted > 4_000_000_000L) {
					j.d.pending.remove(k, j); // nobody is looking at it any more
					continue;
				}
				SeedDimension dim = j.d.dim;
				if (dim == null) {
					j.d.pending.remove(k, j);
					continue;
				}
				SeedTile tile = null;
				Path file = SeedMapConfig.get().seedDiskCache ? tilePath(j.d, j.lod, j.tx, j.tz) : null;
				if (file != null && Files.exists(file)) {
					try (InputStream in = Files.newInputStream(file)) {
						tile = SeedTile.read(in);
						loadedFromDisk.incrementAndGet();
					} catch (Exception e) {
						tile = null;
					}
				}
				if (tile == null) {
					if (samplerFor != dim) {
						sampler = dim.newSampler();
						samplerFor = dim;
					}
					long t0 = System.nanoTime();
					tile = TileGenerator.sample(dim, sampler, j.lod, j.tx, j.tz);
					genNanos.addAndGet(System.nanoTime() - t0);
					generated.incrementAndGet();
					if (file != null) {
						try {
							Files.createDirectories(file.getParent());
							try (OutputStream out = Files.newOutputStream(file)) {
								tile.write(out);
							}
						} catch (IOException ignored) {
						}
					}
				}
				TileGenerator.colorize(tile, dim, j.d.biomes::get);
				tile.lastUsed = System.nanoTime();
				if (j.gen == generation) {
					j.d.tiles.put(k, tile);
					evictIfNeeded(j.d);
				}
			} catch (Throwable t) {
				error = "seed worker error: " + t;
				t.printStackTrace();
			} finally {
				j.d.pending.remove(k, j);
				inFlight.decrementAndGet();
			}
		}
	}

	private void evictIfNeeded(DimState d) {
		int max = SeedMapConfig.get().seedTileCacheSize;
		if (d.tiles.size() <= max) {
			return;
		}
		List<Map.Entry<Long, SeedTile>> all = new ArrayList<>(d.tiles.entrySet());
		all.sort((a, b) -> Long.compare(a.getValue().lastUsed, b.getValue().lastUsed));
		int remove = d.tiles.size() - (int) (max * 0.85);
		for (int i = 0; i < remove && i < all.size(); i++) {
			d.tiles.remove(all.get(i).getKey());
		}
	}

	public int cachedTiles(String dimId) {
		DimState d = dims.get(dimId);
		return d == null ? 0 : d.tiles.size();
	}

	/** Direct (blocking) column query used by tests and the hover read-out. Returns null if not ready. */
	public SeedDimension dimensionIfReady(String dimId) {
		DimState d = dims.get(dimId);
		return d == null ? null : d.dim;
	}

	/** Makes sure the dimension is being set up (client thread). */
	public void prepare(String dimId) {
		if (seed != null) {
			ensureDim(dimId);
		}
	}

	public StructureEngine structures(String dimId) {
		DimState d = dims.get(dimId);
		return d == null ? null : d.structures;
	}

	/**
	 * Collects the predicted structures inside a block rectangle; cells that are not computed yet are requested
	 * (nearest to the centre first, at most maxCells of them per call). Returns the number of cells still missing.
	 */
	public int structuresIn(String dimId, double minX, double minZ, double maxX, double maxZ, List<StructureEngine.Mark> out, int maxCells) {
		StructureEngine eng = structures(dimId);
		if (eng == null) {
			return 0;
		}
		int c0x = Math.floorDiv((int) Math.floor(minX), StructureEngine.CELL_BLOCKS);
		int c1x = Math.floorDiv((int) Math.floor(maxX), StructureEngine.CELL_BLOCKS);
		int c0z = Math.floorDiv((int) Math.floor(minZ), StructureEngine.CELL_BLOCKS);
		int c1z = Math.floorDiv((int) Math.floor(maxZ), StructureEngine.CELL_BLOCKS);
		if ((long) (c1x - c0x + 1) * (c1z - c0z + 1) > maxCells) {
			return 0;
		}
		int missing = 0;
		double mx = (minX + maxX) / 2;
		double mz = (minZ + maxZ) / 2;
		List<int[]> need = new ArrayList<>();
		for (int cz = c0z; cz <= c1z; cz++) {
			for (int cx = c0x; cx <= c1x; cx++) {
				List<StructureEngine.Mark> m = eng.peek(cx, cz);
				if (m != null) {
					out.addAll(m);
				} else {
					need.add(new int[]{cx, cz});
					missing++;
				}
			}
		}
		need.sort(java.util.Comparator.comparingDouble(c -> Math.hypot((c[0] + 0.5) * StructureEngine.CELL_BLOCKS - mx, (c[1] + 0.5) * StructureEngine.CELL_BLOCKS - mz)));
		for (int i = 0; i < Math.min(need.size(), 6); i++) {
			eng.request(need.get(i)[0], need.get(i)[1]);
		}
		return missing;
	}
}
