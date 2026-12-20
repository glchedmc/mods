package dev.glchd.seedmap.color;

import dev.glchd.seedmap.config.SeedMapConfig;
import com.mojang.blaze3d.platform.NativeImage;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.GrassBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.TallGrassBlock;
import net.minecraft.world.level.block.VineBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.MapColor;

/** Turns block states into map colors - original implementation (average of the block's top texture, or vanilla map colors). */
public final class ColorMapper {
	private static final Map<BlockState, Integer> CACHE = new ConcurrentHashMap<>();
	private static volatile SeedMapConfig.ColorMode cachedMode = SeedMapConfig.ColorMode.ACCURATE;
	private static final Map<Identifier, Integer> SPRITE_AVG = new ConcurrentHashMap<>();

	private ColorMapper() {
	}

	public static void invalidate() {
		CACHE.clear();
		SPRITE_AVG.clear();
	}

	/** Untinted base RGB of a block (0xRRGGBB), or -1 if the block should be skipped on the map. */
	public static int base(BlockState state) {
		SeedMapConfig.ColorMode mode = SeedMapConfig.get().colorMode;
		if (mode != cachedMode) {
			cachedMode = mode;
			invalidate();
		}
		Integer c = CACHE.get(state);
		if (c != null) {
			return c;
		}
		int v = compute(state, mode);
		CACHE.put(state, v);
		return v;
	}

	private static int compute(BlockState state, SeedMapConfig.ColorMode mode) {
		if (mode == SeedMapConfig.ColorMode.VANILLA_MAP) {
			return vanilla(state);
		}
		int avg = spriteAverage(state);
		return avg == -1 ? vanilla(state) : avg;
	}

	private static int vanilla(BlockState state) {
		MapColor mc = state.getMapColor(EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
		if (mc == MapColor.NONE) {
			return -1;
		}
		// vanilla maps draw flat terrain with the "normal" 220/255 brightness
		return scale(mc.col, 220f / 255f);
	}

	private static int spriteAverage(BlockState state) {
		try {
			Minecraft mc = Minecraft.getInstance();
			BlockStateModel model = mc.getModelManager().getBlockStateModelSet().get(state);
			List<BlockStateModelPart> parts = new ArrayList<>();
			model.collectParts(RandomSource.create(42L), parts);
			TextureAtlasSprite sprite = null;
			for (BlockStateModelPart part : parts) {
				List<BakedQuad> quads = part.getQuads(Direction.UP);
				if (!quads.isEmpty()) {
					sprite = quads.get(0).materialInfo().sprite();
					break;
				}
			}
			if (sprite == null) {
				for (BlockStateModelPart part : parts) {
					sprite = part.particleMaterial().sprite();
					if (sprite != null) {
						break;
					}
				}
			}
			if (sprite == null) {
				return -1;
			}
			return averageOf(sprite.contents().name());
		} catch (Throwable t) {
			return -1;
		}
	}

	private static int averageOf(Identifier spriteName) {
		Integer cached = SPRITE_AVG.get(spriteName);
		if (cached != null) {
			return cached;
		}
		int result = -1;
		Identifier file = spriteName.withPath(p -> "textures/" + p + ".png");
		try {
			Optional<Resource> res = Minecraft.getInstance().getResourceManager().getResource(file);
			if (res.isPresent()) {
				try (InputStream in = res.get().open(); NativeImage img = NativeImage.read(in)) {
					int w = img.getWidth();
					int h = Math.min(img.getHeight(), w); // first frame of animated strips
					long r = 0, g = 0, b = 0, n = 0;
					for (int y = 0; y < h; y++) {
						for (int x = 0; x < w; x++) {
							int p = img.getPixel(x, y);
							int a = p >>> 24;
							if (a < 128) {
								continue;
							}
							r += (p >> 16) & 255;
							g += (p >> 8) & 255;
							b += p & 255;
							n++;
						}
					}
					if (n > 0) {
						result = ((int) (r / n) << 16) | ((int) (g / n) << 8) | (int) (b / n);
					}
				}
			}
		} catch (Exception ignored) {
		}
		SPRITE_AVG.put(spriteName, result);
		return result;
	}

	public enum Tint { NONE, GRASS, FOLIAGE, WATER }

	public static Tint tintOf(BlockState state) {
		Block b = state.getBlock();
		if (b instanceof GrassBlock || b instanceof TallGrassBlock || b == Blocks.SHORT_GRASS || b == Blocks.FERN || b == Blocks.LARGE_FERN
			|| b == Blocks.TALL_GRASS || b == Blocks.SUGAR_CANE) {
			return Tint.GRASS;
		}
		if (b instanceof DoublePlantBlock && (b == Blocks.TALL_GRASS || b == Blocks.LARGE_FERN)) {
			return Tint.GRASS;
		}
		if (b instanceof LeavesBlock || b instanceof VineBlock) {
			if (b == Blocks.CHERRY_LEAVES || b == Blocks.PALE_OAK_LEAVES || b == Blocks.AZALEA_LEAVES || b == Blocks.FLOWERING_AZALEA_LEAVES) {
				return Tint.NONE;
			}
			return Tint.FOLIAGE;
		}
		if (b == Blocks.WATER || b == Blocks.BUBBLE_COLUMN) {
			return Tint.WATER;
		}
		return Tint.NONE;
	}

	/** Final RGB for a block at a column in a biome. {@code biome} may be null. Returns -1 if the block is skipped. */
	public static int color(BlockState state, Biome biome, int x, int z) {
		int base = base(state);
		if (base == -1) {
			return -1;
		}
		if (SeedMapConfig.get().colorMode == SeedMapConfig.ColorMode.VANILLA_MAP) {
			if (tintOf(state) == Tint.WATER && biome != null) {
				return biome.getWaterColor() & 0xFFFFFF;
			}
			return base;
		}
		Tint t = tintOf(state);
		if (t == Tint.NONE || biome == null) {
			return base;
		}
		Block b = state.getBlock();
		int tint;
		switch (t) {
			case GRASS -> tint = biome.getGrassColor(x, z);
			case FOLIAGE -> {
				if (b == Blocks.SPRUCE_LEAVES) {
					tint = 0x619961;
				} else if (b == Blocks.BIRCH_LEAVES) {
					tint = 0x80A755;
				} else {
					tint = biome.getFoliageColor();
				}
			}
			case WATER -> {
				return biome.getWaterColor() & 0xFFFFFF;
			}
			default -> tint = 0xFFFFFF;
		}
		return multiply(base, tint);
	}

	public static int waterColor(Biome biome) {
		return biome == null ? 0x3F76E4 : (biome.getWaterColor() & 0xFFFFFF);
	}

	/** Shaded water over a floor colour: deeper = more opaque, like the in-game water look. */
	public static int blendWater(int floorRgb, int waterRgb, int depth) {
		// Beer-Lambert style: shallow water shows the floor through a light tint, deep water goes dark and saturated.
		float d = Math.max(0, depth) + 1f;
		float k = (float) (1.0 - Math.exp(-d / 5.0));
		k = 0.28f + 0.72f * k;
		float deepen = (float) (1.0 - 0.52 * (1.0 - Math.exp(-d / 28.0))); // abyssal darkening
		int tint = scale(waterRgb, 1.0f);
		int shallow = lerp(floorRgb, tint, k);
		return scale(shallow, deepen);
	}

	public static int multiply(int a, int b) {
		int r = ((a >> 16) & 255) * ((b >> 16) & 255) / 255;
		int g = ((a >> 8) & 255) * ((b >> 8) & 255) / 255;
		int bl = (a & 255) * (b & 255) / 255;
		return (r << 16) | (g << 8) | bl;
	}

	public static int scale(int rgb, float f) {
		int r = clamp((int) (((rgb >> 16) & 255) * f));
		int g = clamp((int) (((rgb >> 8) & 255) * f));
		int b = clamp((int) ((rgb & 255) * f));
		return (r << 16) | (g << 8) | b;
	}

	public static int lerp(int a, int b, float t) {
		int r = (int) (((a >> 16) & 255) * (1 - t) + ((b >> 16) & 255) * t);
		int g = (int) (((a >> 8) & 255) * (1 - t) + ((b >> 8) & 255) * t);
		int bl = (int) ((a & 255) * (1 - t) + (b & 255) * t);
		return (clamp(r) << 16) | (clamp(g) << 8) | clamp(bl);
	}

	private static int clamp(int v) {
		return v < 0 ? 0 : Math.min(v, 255);
	}

	/** Hill-shading factor: lit from the north-west. slope = height difference to the NW neighbour per block of sampling. */
	public static float shadeFactor(float slope) {
		float s = Math.max(-1.2f, Math.min(1.2f, slope));
		return 1.0f + 0.18f * s;
	}

	private static final float LX = -0.553f, LY = 0.623f, LZ = -0.553f;

	/**
	 * Lambert hill-shading with the sun in the north-west. hx / hz are terrain slopes (blocks of height per block) along +x
	 * and +z. Flat ground returns exactly 1.0; faces turned towards the sun are brighter, faces turned away darker.
	 */
	public static float hillshade(float hx, float hz) {
		float inv = (float) (1.0 / Math.sqrt(hx * hx + 1f + hz * hz));
		float dot = (-hx * LX + LY - hz * LZ) * inv;
		float f = 1.0f + 1.15f * (dot - LY);
		return f < 0.58f ? 0.58f : Math.min(f, 1.38f);
	}

	/** Slope exaggeration for coarse seed levels so relief stays readable when zoomed out. */
	public static float reliefBoost(int blocksPerSample) {
		return (float) Math.max(1.0, Math.min(9.0, Math.sqrt(blocksPerSample) / 1.6));
	}

	public static int argb(int rgb) {
		return 0xFF000000 | rgb;
	}
}
