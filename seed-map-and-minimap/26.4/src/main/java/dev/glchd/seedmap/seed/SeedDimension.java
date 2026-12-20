package dev.glchd.seedmap.seed;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.levelgen.NoiseColumn;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeResolver;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.synth.NormalNoise;
import net.minecraft.core.HolderLookup;

/** Runs a dimension's real noise generator + biome source for a given seed and answers per-column questions. */
public final class SeedDimension {
	public static final int NO_WATER = Integer.MIN_VALUE;

	public final ChunkGenerator generator;
	public final RandomState randomState;
	private final HolderGetter<NormalNoise> noisesGetter;
	private final NoiseGeneratorSettings settingsRef;

	/** A private RandomState (own noise caches) for code that must not share state with the tile threads. */
	public RandomState newRandomState() {
		return RandomState.createForGenerator(noisesGetter, seed, generator, heightAccessor);
	}
	public final long seed;
	public final int minY;
	public final int height;
	public final int seaLevel;
	/** Dimensions with a bedrock ceiling (the Nether): the map shows the floor under {@link #scanFromY}. */
	public final boolean ceiling;
	public final int scanFromY;
	private final LevelHeightAccessor heightAccessor;
	private final NoiseBasedChunkGenerator noiseGen;

	public static final class Column {
		/** Y of the topmost solid block (the surface you'd stand on). */
		public int floorY;
		/** Y of the water surface block, or NO_WATER. */
		public int waterY = NO_WATER;
		public boolean lava;
		public Holder<Biome> biome;
		/** True if the whole scanned range was solid (no air found, e.g. inside the Nether's rock). */
		public boolean buried;
		/** True if no solid block was found at all (the End's void). */
		public boolean empty;
	}

	public SeedDimension(ChunkGenerator generator, HolderLookup.Provider lookup, long seed, int dimMinY, int dimHeight, boolean ceiling, int nethReferenceY) {
		this.generator = generator;
		this.seed = seed;
		this.noiseGen = generator instanceof NoiseBasedChunkGenerator n ? n : null;
		if (noiseGen == null) {
			throw new IllegalArgumentException("Not a noise-based generator: " + generator);
		}
		NoiseGeneratorSettings settings = noiseGen.generatorSettings().value();
		HolderGetter<NormalNoise> noises = lookup.lookupOrThrow(Registries.NOISE);
		this.noisesGetter = noises;
		this.settingsRef = settings;
		this.randomState = RandomState.createForGenerator(noises, seed, generator, LevelHeightAccessor.create(dimMinY, dimHeight));
		this.seaLevel = settings.seaLevel();
		this.minY = Math.max(dimMinY, settings.noiseSettings().minY());
		int top = Math.min(dimMinY + dimHeight, settings.noiseSettings().minY() + settings.noiseSettings().height());
		this.height = top - this.minY;
		this.heightAccessor = LevelHeightAccessor.create(this.minY, this.height);
		this.ceiling = ceiling;
		this.scanFromY = ceiling ? Math.min(nethReferenceY, top - 1) : top - 1;
	}

	/** Not thread safe: one sampler per worker thread. */
	public Sampler newSampler() {
		return new Sampler();
	}

	public final class Sampler {
		private final net.minecraft.world.level.biome.NoiseBiomeResolver resolver = noiseGen.getBiomeSource().createUncachedResolver(randomState);

		public Column sample(int x, int z, Column out) {
			NoiseColumn col = noiseGen.getBaseColumn(x, z, heightAccessor, randomState);
			int y = scanFromY;
			out.waterY = NO_WATER;
			out.lava = false;
			out.buried = false;
			out.empty = false;
			// skip down through air / (above ground) fluid
			boolean sawFluid = false;
			for (; y >= minY; y--) {
				BlockState s = col.getBlock(y);
				if (s.isAir()) {
					continue;
				}
				if (!s.getFluidState().isEmpty()) {
					if (!sawFluid) {
						sawFluid = true;
						out.waterY = y;
						out.lava = s.getFluidState().is(net.minecraft.tags.FluidTags.LAVA);
					}
					continue;
				}
				break;
			}
			if (y < minY) {
				y = minY;
				out.empty = true;
			}
			if (ceiling && y == scanFromY && !col.getBlock(y).isAir() && col.getBlock(y).getFluidState().isEmpty()) {
				out.buried = true;
			}
			out.floorY = y;
			int by = out.waterY != NO_WATER ? out.waterY : y;
			out.biome = resolver.getNoiseBiome(x >> 2, by >> 2, z >> 2);
			return out;
		}

		public Holder<Biome> biomeAt(int x, int y, int z) {
			return resolver.getNoiseBiome(x >> 2, y >> 2, z >> 2);
		}
	}

	public LevelHeightAccessor heightAccessor() {
		return heightAccessor;
	}

	public static BlockPos pos(int x, int y, int z) {
		return new BlockPos(x, y, z);
	}
}
