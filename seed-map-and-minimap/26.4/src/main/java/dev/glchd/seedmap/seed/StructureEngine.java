package dev.glchd.seedmap.seed;

import com.mojang.datafixers.DataFixer;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import net.minecraft.world.level.levelgen.WorldgenRandom;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.placement.ConcentricRingsStructurePlacement;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.minecraft.world.level.levelgen.structure.placement.StructurePlacement;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;

/**
 * Predicts where structures generate, by running vanilla's own structure placement and
 * {@link Structure#generate} (biome rules, terrain height, jigsaw layout...) for the candidate chunks - the same code the
 * game runs when it creates a chunk, but without any chunk. Work is done per 1024x1024 block cell and cached.
 */
public final class StructureEngine implements AutoCloseable {
	public static final int CELL_CHUNKS = 64;
	public static final int CELL_BLOCKS = CELL_CHUNKS * 16;

	/** One predicted structure. x/z is the centre of its bounding box. */
	public record Mark(String id, StructureKind kind, int x, int z, int y, int sizeX, int sizeZ, int chunkX, int chunkZ) {
	}

	private final SeedDimension dim;
	private final RegistryAccess access;
	private final ResourceKey<Level> levelKey;
	private final StructureTemplateManager templates;
	private final ChunkGeneratorStructureState state;
	private final Climate.Sampler climate;
	/** Private to this engine: its caches are not thread-safe, so all prediction runs under {@link #lock}. */
	private final net.minecraft.world.level.levelgen.RandomState randomState;
	private final Object lock = new Object();
	private final ConcurrentHashMap<Long, List<Mark>> cells = new ConcurrentHashMap<>();
	private final ConcurrentHashMap<Long, Boolean> pending = new ConcurrentHashMap<>();
	private final ExecutorService pool;
	public final AtomicInteger inFlight = new AtomicInteger();
	public volatile long computeNanos;
	public volatile int computedCells;
	public volatile int generateCalls;
	private volatile boolean closed;

	public StructureEngine(SeedDimension dim, RegistryAccess access, HolderLookup.Provider lookup, ResourceKey<Level> levelKey, StructureTemplateManager templates) {
		this.dim = dim;
		this.access = access;
		this.levelKey = levelKey;
		this.templates = templates;
		this.randomState = dim.newRandomState();
		this.state = dim.generator.createState(lookup.lookupOrThrow(Registries.STRUCTURE_SET), randomState, dim.seed);
		this.climate = randomState.createClimateSampler(SamplerContext.builder().enableCaches().build());
		this.pool = Executors.newFixedThreadPool(1, r -> {
			Thread t = new Thread(r, "SeedMap-structures");
			t.setDaemon(true);
			t.setPriority(Thread.MIN_PRIORITY + 1);
			return t;
		});
	}

	public static long key(int cx, int cz) {
		return ((long) cx << 32) ^ (cz & 0xFFFFFFFFL);
	}

	/** Cached marks of a cell, or null if not computed yet. */
	public List<Mark> peek(int cx, int cz) {
		return cells.get(key(cx, cz));
	}

	public void request(int cx, int cz) {
		long k = key(cx, cz);
		if (closed || cells.containsKey(k) || pending.putIfAbsent(k, Boolean.TRUE) != null) {
			return;
		}
		inFlight.incrementAndGet();
		pool.execute(() -> {
			try {
				long t0 = System.nanoTime();
				cells.put(k, compute(cx, cz));
				computeNanos += System.nanoTime() - t0;
				computedCells++;
			} catch (Throwable t) {
				System.err.println("[SeedMap] structure prediction failed for cell " + cx + "," + cz + ": " + t);
				cells.put(k, List.of());
			} finally {
				pending.remove(k);
				inFlight.decrementAndGet();
			}
		});
	}

	public int pendingCells() {
		return inFlight.get();
	}

	/** Blocking compute for tests and tools. */
	public List<Mark> computeNow(int cx, int cz) {
		long k = key(cx, cz);
		List<Mark> r = cells.get(k);
		if (r == null) {
			r = compute(cx, cz);
			cells.put(k, r);
		}
		return r;
	}

	private List<Mark> compute(int cellX, int cellZ) {
		synchronized (lock) {
			return computeLocked(cellX, cellZ);
		}
	}

	private List<Mark> computeLocked(int cellX, int cellZ) {
		int x0 = cellX * CELL_CHUNKS;
		int z0 = cellZ * CELL_CHUNKS;
		int x1 = x0 + CELL_CHUNKS - 1;
		int z1 = z0 + CELL_CHUNKS - 1;
		List<Mark> out = new ArrayList<>();
		for (Holder<StructureSet> set : state.possibleStructureSets()) {
			StructurePlacement pl = set.value().placement();
			List<ChunkPos> candidates = new ArrayList<>();
			if (pl instanceof RandomSpreadStructurePlacement rs) {
				int sp = rs.spacing();
				for (int gz = Math.floorDiv(z0, sp); gz <= Math.floorDiv(z1, sp); gz++) {
					for (int gx = Math.floorDiv(x0, sp); gx <= Math.floorDiv(x1, sp); gx++) {
						ChunkPos c = rs.getPotentialStructureChunk(dim.seed, gx * sp, gz * sp);
						if (c.x() >= x0 && c.x() <= x1 && c.z() >= z0 && c.z() <= z1) {
							candidates.add(c);
						}
					}
				}
			} else if (pl instanceof ConcentricRingsStructurePlacement ring) {
				List<ChunkPos> pos = state.getRingPositionsFor(ring);
				if (pos != null) {
					for (ChunkPos c : pos) {
						if (c.x() >= x0 && c.x() <= x1 && c.z() >= z0 && c.z() <= z1) {
							candidates.add(c);
						}
					}
				}
			}
			for (ChunkPos c : candidates) {
				if (!pl.isStructureChunk(state, c.x(), c.z())) {
					continue;
				}
				Mark m = generate(set.value(), c);
				if (m != null) {
					out.add(m);
				}
			}
		}
		return List.copyOf(out);
	}

	/** Diagnostic: why a structure is (not) predicted at a chunk. */
	public String explain(int chunkX, int chunkZ) {
		synchronized (lock) {
			return explainLocked(chunkX, chunkZ);
		}
	}

	private String explainLocked(int chunkX, int chunkZ) {
		StringBuilder sb = new StringBuilder();
		for (Holder<StructureSet> set : state.possibleStructureSets()) {
			StructurePlacement pl = set.value().placement();
			boolean cand = false;
			if (pl instanceof RandomSpreadStructurePlacement rs) {
				int sp = rs.spacing();
				ChunkPos c = rs.getPotentialStructureChunk(dim.seed, Math.floorDiv(chunkX, sp) * sp, Math.floorDiv(chunkZ, sp) * sp);
				cand = c.x() == chunkX && c.z() == chunkZ;
			}
			if (!cand) {
				continue;
			}
			boolean is = pl.isStructureChunk(state, chunkX, chunkZ);
			sb.append(set.unwrapKey().map(k -> k.identifier().getPath()).orElse("?")).append("[isStructureChunk=").append(is);
			if (is) {
				for (StructureSet.StructureSelectionEntry e : set.value().structures()) {
					Structure st = e.structure().value();
					StructureStart start = st.generate(e.structure(), levelKey, access, dim.generator, dim.generator.getBiomeSource(), climate, randomState, templates,
						dim.seed, new ChunkPos(chunkX, chunkZ), dim.heightAccessor(), st.biomes()::contains);
					sb.append(" ").append(e.structure().unwrapKey().map(k -> k.identifier().getPath()).orElse("?")).append("=").append(!start.getPieces().isEmpty());
				}
			}
			sb.append("] ");
		}
		return sb.toString();
	}

	private Mark generate(StructureSet set, ChunkPos chunk) {
		List<StructureSet.StructureSelectionEntry> structures = set.structures();
		if (structures.size() == 1) {
			return tryGenerate(structures.get(0), chunk);
		}
		List<StructureSet.StructureSelectionEntry> options = new ArrayList<>(structures);
		WorldgenRandom random = new WorldgenRandom(new LegacyRandomSource(0L));
		random.setLargeFeatureSeed(dim.seed, chunk.x(), chunk.z());
		int total = 0;
		for (StructureSet.StructureSelectionEntry o : options) {
			total += o.weight();
		}
		while (!options.isEmpty()) {
			int choice = random.nextInt(total);
			int index = 0;
			for (StructureSet.StructureSelectionEntry o : options) {
				choice -= o.weight();
				if (choice < 0) {
					break;
				}
				index++;
			}
			StructureSet.StructureSelectionEntry selected = options.get(index);
			Mark m = tryGenerate(selected, chunk);
			if (m != null) {
				return m;
			}
			options.remove(index);
			total -= selected.weight();
		}
		return null;
	}

	private Mark tryGenerate(StructureSet.StructureSelectionEntry selected, ChunkPos chunk) {
		Structure structure = selected.structure().value();
		generateCalls++;
		StructureStart start = structure.generate(selected.structure(), levelKey, access, dim.generator, dim.generator.getBiomeSource(), climate, randomState,
			templates, dim.seed, chunk, dim.heightAccessor(), structure.biomes()::contains);
		if (start.getPieces().isEmpty()) {
			return null;
		}
		var bb = start.getBoundingBox();
		String id = selected.structure().unwrapKey().map(k -> k.identifier().getPath()).orElse("unknown");
		int cx = (bb.minX() + bb.maxX()) / 2;
		int cz = (bb.minZ() + bb.maxZ()) / 2;
		return new Mark(id, StructureKind.of(id), cx, cz, bb.minY(), bb.maxX() - bb.minX() + 1, bb.maxZ() - bb.minZ() + 1, chunk.x(), chunk.z());
	}

	@Override
	public void close() {
		closed = true;
		pool.shutdownNow();
	}
}
