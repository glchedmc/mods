package dev.glchd.seedmap.seed;

import dev.glchd.seedmap.color.BiomeColors;
import dev.glchd.seedmap.color.ColorMapper;
import dev.glchd.seedmap.color.SurfacePredictor;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/** Samples vanilla worldgen into a {@link SeedTile} and paints it. */
public final class TileGenerator {
	private TileGenerator() {
	}

	public static String biomeName(Holder<Biome> h) {
		return h.unwrapKey().map(k -> {
			String ns = k.identifier().getNamespace();
			return ns.equals("minecraft") ? k.identifier().getPath() : k.identifier().toString();
		}).orElse("unknown");
	}

	/** Runs the noise generator for every sample of the tile. */
	public static SeedTile sample(SeedDimension dim, SeedDimension.Sampler sampler, int lod, int tx, int tz) {
		SeedTile t = new SeedTile(lod, tx, tz);
		SeedDimension.Column col = new SeedDimension.Column();
		Map<String, Integer> pal = new HashMap<>();
		List<String> palette = new ArrayList<>();
		int step = t.step;
		int baseX = tx * SeedTile.N * step;
		int baseZ = tz * SeedTile.N * step;
		for (int j = -SeedTile.B; j < SeedTile.N + SeedTile.B; j++) {
			for (int i = -SeedTile.B; i < SeedTile.N + SeedTile.B; i++) {
				int wx = baseX + i * step + step / 2;
				int wz = baseZ + j * step + step / 2;
				sampler.sample(wx, wz, col);
				int k = SeedTile.idx(i, j);
				t.floor[k] = (short) col.floorY;
				int f = 0;
				if (col.waterY != SeedDimension.NO_WATER) {
					f |= SeedTile.FLAG_WATER;
					t.depth[k] = (byte) Math.max(0, Math.min(127, col.waterY - col.floorY));
					if (col.lava) {
						f |= SeedTile.FLAG_LAVA;
					}
				}
				if (col.buried) {
					f |= SeedTile.FLAG_BURIED;
				}
				if (col.empty) {
					f |= SeedTile.FLAG_EMPTY;
				}
				t.flags[k] = (byte) f;
				String name = biomeName(col.biome);
				Integer id = pal.get(name);
				if (id == null) {
					id = palette.size();
					pal.put(name, id);
					palette.add(name);
				}
				t.biome[k] = (byte) (int) id;
			}
		}
		t.palette = palette.toArray(new String[0]);
		return t;
	}

	private static BlockState leavesFor(String biome) {
		if (biome.contains("taiga") || biome.equals("grove")) {
			return Blocks.SPRUCE_LEAVES.defaultBlockState();
		}
		if (biome.contains("birch")) {
			return Blocks.BIRCH_LEAVES.defaultBlockState();
		}
		if (biome.equals("cherry_grove")) {
			return Blocks.CHERRY_LEAVES.defaultBlockState();
		}
		if (biome.equals("dark_forest")) {
			return Blocks.DARK_OAK_LEAVES.defaultBlockState();
		}
		if (biome.equals("jungle") || biome.equals("sparse_jungle") || biome.equals("bamboo_jungle")) {
			return Blocks.JUNGLE_LEAVES.defaultBlockState();
		}
		return Blocks.OAK_LEAVES.defaultBlockState();
	}

	/** Paints terrain and biome colour arrays (interior N x N). */
	public static void colorize(SeedTile t, SeedDimension dim, Function<String, Biome> biomes) {
		int N = SeedTile.N;
		int[] terrain = new int[N * N];
		int[] bio = new int[N * N];
		int step = t.step;
		int baseX = t.minBlockX();
		int baseZ = t.minBlockZ();
		int[] biomeRgb = new int[t.palette.length];
		for (int p = 0; p < biomeRgb.length; p++) {
			biomeRgb[p] = BiomeColors.of(t.palette[p]);
		}
		Biome[] biomeObj = new Biome[t.palette.length];
		for (int p = 0; p < biomeObj.length; p++) {
			biomeObj[p] = biomes.apply(t.palette[p]);
		}
		Map<Long, Integer> unused = null;
		for (int j = 0; j < N; j++) {
			for (int i = 0; i < N; i++) {
				int k = SeedTile.idx(i, j);
				int fl = t.flags[k];
				if ((fl & SeedTile.FLAG_EMPTY) != 0) {
					continue;
				}
				int wx = baseX + i * step + step / 2;
				int wz = baseZ + j * step + step / 2;
				int pi = t.biome[k] & 255;
				String name = t.palette[pi];
				Biome biome = biomeObj[pi];
				int floorY = t.floor[k];
				boolean water = (fl & SeedTile.FLAG_WATER) != 0;
				int depth = t.depth[k];
				int rgb;
				if (water && (fl & SeedTile.FLAG_LAVA) != 0) {
					rgb = 0xCF5B10;
				} else {
					SurfacePredictor.Surface s = SurfacePredictor.predict(name, floorY, dim.seaLevel, water);
					rgb = ColorMapper.color(s.state(), biome, wx, wz);
					if (rgb == -1) {
						rgb = 0x808080;
					}
					if (s.canopy() > 0 && !water) {
						BlockState leaves = leavesFor(name);
						int lc = ColorMapper.color(leaves, biome, wx, wz);
						if (lc != -1) {
							rgb = ColorMapper.lerp(rgb, ColorMapper.scale(lc, 0.8f), s.canopy());
						}
					}
					if (water) {
						rgb = ColorMapper.blendWater(rgb, ColorMapper.waterColor(biome), depth);
					}
				}
				if ((fl & SeedTile.FLAG_BURIED) != 0) {
					rgb = ColorMapper.scale(rgb, 0.5f);
				}
				float f = 1f;
				if (!water) {
					float boost = ColorMapper.reliefBoost(step);
					float inv = 1f / (2f * step) * boost;
					int kw = SeedTile.idx(i - 1, j), ke = SeedTile.idx(i + 1, j), kn = SeedTile.idx(i, j - 1), ks = SeedTile.idx(i, j + 1);
					f = ColorMapper.hillshade((t.floor[ke] - t.floor[kw]) * inv, (t.floor[ks] - t.floor[kn]) * inv);
				}
				terrain[j * N + i] = ColorMapper.argb(ColorMapper.scale(rgb, f));
				bio[j * N + i] = ColorMapper.argb(ColorMapper.scale(biomeRgb[pi], (float) Math.sqrt(f)));
			}
		}
		t.terrainArgb = terrain;
		t.biomeArgb = bio;
	}
}
