package dev.glchd.seedmap.color;

import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Predicts which block vanilla's surface rules put on top of the terrain in a biome (the seed map only runs the noise
 * stage, not the full surface-rule/feature pipeline), plus a "canopy" factor for tree-covered biomes.
 */
public final class SurfacePredictor {
	private SurfacePredictor() {
	}

	public record Surface(BlockState state, float canopy) {
	}

	private static final Surface GRASS = new Surface(Blocks.GRASS_BLOCK.defaultBlockState(), 0f);
	private static final Surface SAND = new Surface(Blocks.SAND.defaultBlockState(), 0f);
	private static final Surface RED_SAND = new Surface(Blocks.RED_SAND.defaultBlockState(), 0f);
	private static final Surface STONE = new Surface(Blocks.STONE.defaultBlockState(), 0f);
	private static final Surface GRAVEL = new Surface(Blocks.GRAVEL.defaultBlockState(), 0f);
	private static final Surface SNOW = new Surface(Blocks.SNOW_BLOCK.defaultBlockState(), 0f);
	private static final Surface PODZOL = new Surface(Blocks.PODZOL.defaultBlockState(), 0.25f);
	private static final Surface MYCELIUM = new Surface(Blocks.MYCELIUM.defaultBlockState(), 0f);
	private static final Surface TERRACOTTA = new Surface(Blocks.TERRACOTTA.defaultBlockState(), 0f);
	private static final Surface ORANGE_TERRACOTTA = new Surface(Blocks.RED_SANDSTONE.defaultBlockState(), 0f);
	private static final Surface MUD = new Surface(Blocks.MUD.defaultBlockState(), 0.2f);
	private static final Surface DIRT = new Surface(Blocks.DIRT.defaultBlockState(), 0f);
	private static final Surface CLAY = new Surface(Blocks.CLAY.defaultBlockState(), 0f);
	private static final Surface ICE = new Surface(Blocks.PACKED_ICE.defaultBlockState(), 0f);
	private static final Surface NETHERRACK = new Surface(Blocks.NETHERRACK.defaultBlockState(), 0f);
	private static final Surface SOUL_SAND = new Surface(Blocks.SOUL_SAND.defaultBlockState(), 0f);
	private static final Surface CRIMSON = new Surface(Blocks.CRIMSON_NYLIUM.defaultBlockState(), 0f);
	private static final Surface WARPED = new Surface(Blocks.WARPED_NYLIUM.defaultBlockState(), 0f);
	private static final Surface BASALT = new Surface(Blocks.BASALT.defaultBlockState(), 0f);
	private static final Surface END_STONE = new Surface(Blocks.END_STONE.defaultBlockState(), 0f);
	private static final Surface DEEPSLATE = new Surface(Blocks.DEEPSLATE.defaultBlockState(), 0f);

	private static Surface withCanopy(Surface s, float canopy) {
		return new Surface(s.state(), canopy);
	}

	/**
	 * @param biome biome path (e.g. "plains")
	 * @param y height of the surface
	 * @param underwater whether the column is under the sea
	 */
	public static Surface predict(String biome, int y, int seaLevel, boolean underwater) {
		if (underwater) {
			return switch (biome) {
				case "warm_ocean", "lukewarm_ocean", "deep_lukewarm_ocean", "mushroom_fields" -> SAND;
				case "frozen_ocean", "deep_frozen_ocean", "cold_ocean", "deep_cold_ocean", "deep_ocean", "ocean", "frozen_river" -> GRAVEL;
				case "river" -> y < seaLevel - 5 ? CLAY : SAND;
				case "swamp", "mangrove_swamp" -> MUD;
				case "beach", "desert", "badlands", "eroded_badlands", "wooded_badlands" -> SAND;
				default -> y < seaLevel - 8 ? GRAVEL : DIRT;
			};
		}
		switch (biome) {
			case "the_end", "small_end_islands", "end_midlands", "end_highlands", "end_barrens":
				return END_STONE;
			case "nether_wastes":
				return NETHERRACK;
			case "soul_sand_valley":
				return SOUL_SAND;
			case "crimson_forest":
				return CRIMSON;
			case "warped_forest":
				return WARPED;
			case "basalt_deltas":
				return BASALT;
			case "desert":
			case "beach":
				return SAND;
			case "snowy_beach":
				return SNOW;
			case "badlands":
			case "eroded_badlands":
			case "wooded_badlands":
				return y > 76 ? ORANGE_TERRACOTTA : (y % 7 < 2 ? TERRACOTTA : RED_SAND);
			case "stony_shore":
			case "stony_peaks":
				return STONE;
			case "jagged_peaks":
			case "frozen_peaks":
			case "snowy_slopes":
			case "grove":
				return y > 150 || biome.equals("grove") || biome.equals("snowy_slopes") ? SNOW : STONE;
			case "snowy_plains":
			case "ice_spikes":
			case "snowy_taiga":
				return biome.equals("ice_spikes") ? ICE : withCanopy(SNOW, 0f);
			case "frozen_river":
				return SNOW;
			case "mushroom_fields":
				return MYCELIUM;
			case "old_growth_pine_taiga":
			case "old_growth_spruce_taiga":
				return PODZOL;
			case "swamp":
			case "mangrove_swamp":
				return biome.equals("mangrove_swamp") ? MUD : withCanopy(GRASS, 0.2f);
			case "windswept_hills":
			case "windswept_gravelly_hills":
			case "windswept_forest":
			case "windswept_savanna":
				return y > 110 ? STONE : (biome.equals("windswept_gravelly_hills") ? GRAVEL : withCanopy(GRASS, biome.equals("windswept_forest") ? 0.45f : 0f));
			case "forest":
			case "flower_forest":
			case "birch_forest":
			case "old_growth_birch_forest":
			case "dark_forest":
			case "dappled_forest":
			case "pale_garden":
			case "taiga":
			case "jungle":
			case "bamboo_jungle":
			case "sparse_jungle":
			case "cherry_grove":
				float c = switch (biome) {
					case "dark_forest", "jungle", "bamboo_jungle", "old_growth_birch_forest" -> 0.6f;
					case "sparse_jungle", "flower_forest", "cherry_grove", "dappled_forest", "pale_garden" -> 0.35f;
					default -> 0.45f;
				};
				return withCanopy(GRASS, c);
			case "dripstone_caves":
			case "lush_caves":
				return GRASS;
			case "deep_dark":
				return DEEPSLATE;
			default:
				return GRASS;
		}
	}
}
