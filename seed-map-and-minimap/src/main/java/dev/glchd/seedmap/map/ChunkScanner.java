package dev.glchd.seedmap.map;

import dev.glchd.seedmap.color.ColorMapper;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.VegetationBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.Heightmap;

/** Reads loaded client chunks into explored-region data. */
public final class ChunkScanner {
	public static final class Column {
		public int rgb;
		public int height;
		public int waterDepth; // 0 dry, 255 lava
		public String biome;
		public boolean valid;
	}

	private final Map<Long, Long> lastScan = new HashMap<>();
	private long tick;
	public int scannedChunks;

	public void reset() {
		lastScan.clear();
	}

	/** Called every client tick. */
	public void tick(Minecraft mc, MapWorld world) {
		tick++;
		ClientLevel level = mc.level;
		if (level == null || mc.player == null) {
			return;
		}
		String dim = level.dimension().identifier().toString();
		RegionStore store = world.regions(dim);
		int pcx = mc.player.blockPosition().getX() >> 4;
		int pcz = mc.player.blockPosition().getZ() >> 4;
		int radius = Math.min(Math.max(mc.options.getEffectiveRenderDistance(), 4), 14);
		int budget = 4;
		// closest chunks first: scan rings
		int playerY = mc.player.blockPosition().getY();
		for (int r = 0; r <= radius && budget > 0; r++) {
			for (int dz = -r; dz <= r && budget > 0; dz++) {
				for (int dx = -r; dx <= r && budget > 0; dx++) {
					if (Math.max(Math.abs(dx), Math.abs(dz)) != r) {
						continue;
					}
					int cx = pcx + dx;
					int cz = pcz + dz;
					long key = ((long) cx << 32) ^ (cz & 0xFFFFFFFFL) ^ ((long) dim.hashCode() << 17);
					Long last = lastScan.get(key);
					long age = last == null ? Long.MAX_VALUE : tick - last;
					long interval = r <= 3 ? 60 : (r <= 8 ? 200 : 600);
					if (age < interval) {
						continue;
					}
					LevelChunk chunk = level.getChunkSource().getChunk(cx, cz, ChunkStatus.FULL, false);
					if (chunk == null || chunk.isEmpty()) {
						continue;
					}
					scanChunk(level, chunk, store, playerY, dim);
					lastScan.put(key, tick);
					budget--;
				}
			}
		}
	}

	public void scanChunk(ClientLevel level, LevelChunk chunk, RegionStore store, int playerY, String dim) {
		int cx = chunk.getPos().x();
		int cz = chunk.getPos().z();
		RegionData region = store.getForWrite(cx >> 5, cz >> 5);
		boolean ceiling = level.dimensionType().hasCeiling();
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		Column col = new Column();
		for (int lz = 0; lz < 16; lz++) {
			for (int lx = 0; lx < 16; lx++) {
				int wx = (cx << 4) + lx;
				int wz = (cz << 4) + lz;
				sampleColumn(level, chunk, wx, wz, ceiling ? playerY + 1 : Integer.MIN_VALUE, pos, col);
				int rx = (cx << 4) - (region.rx << RegionData.SHIFT) + lx;
				int rz = (cz << 4) - (region.rz << RegionData.SHIFT) + lz;
				if (col.valid) {
					region.set(rx, rz, ColorMapper.argb(col.rgb), col.height, col.waterDepth, BiomePalette.idOf(col.biome));
				}
			}
		}
		scannedChunks++;
	}

	private static boolean skippable(BlockState s) {
		if (s.isAir()) {
			return true;
		}
		if (s.getBlock() instanceof VegetationBlock && !(s.getBlock() instanceof LeavesBlock)) {
			return s.getFluidState().isEmpty();
		}
		return false;
	}

	/**
	 * Finds what you'd see looking down on a column. {@code startY} = MIN_VALUE for normal surface mode (use the
	 * heightmap), otherwise scan down from that Y (cave / ceilinged dimensions).
	 */
	public static void sampleColumn(ClientLevel level, ChunkAccess chunk, int wx, int wz, int startY, BlockPos.MutableBlockPos pos, Column out) {
		out.valid = false;
		int minY = level.getMinY();
		int lx = wx & 15;
		int lz = wz & 15;
		int y;
		if (startY == Integer.MIN_VALUE) {
			y = chunk.getHeight(Heightmap.Types.WORLD_SURFACE, lx, lz) - 1;
		} else {
			y = Math.min(startY, level.getMaxY());
		}
		if (y < minY) {
			return;
		}
		BlockState s = null;
		for (; y >= minY; y--) {
			pos.set(wx, y, wz);
			s = chunk.getBlockState(pos);
			if (skippable(s)) {
				continue;
			}
			if (s.getFluidState().isEmpty() && ColorMapper.base(s) == -1) {
				continue;
			}
			break;
		}
		if (y < minY || s == null) {
			return;
		}
		int surfaceY = y;
		int waterDepth = 0;
		BlockState floor = s;
		boolean lava = false;
		if (!s.getFluidState().isEmpty()) {
			lava = s.getFluidState().is(FluidTags.LAVA);
			int top = y;
			for (; y >= minY; y--) {
				pos.set(wx, y, wz);
				floor = chunk.getBlockState(pos);
				if (floor.getFluidState().isEmpty() && !skippable(floor)) {
					break;
				}
			}
			waterDepth = Math.min(top - y, 250) + 1;
			if (y < minY) {
				floor = net.minecraft.world.level.block.Blocks.STONE.defaultBlockState();
				y = minY;
			}
			surfaceY = top;
			pos.set(wx, top, wz);
		}
		Holder<Biome> bh = chunk.getNoiseBiome(wx >> 2, surfaceY >> 2, wz >> 2);
		Biome biome = bh.value();
		int rgb;
		if (lava) {
			rgb = 0xCF5B10;
			waterDepth = 255;
		} else if (waterDepth > 0) {
			int fc = ColorMapper.color(floor, biome, wx, wz);
			if (fc == -1) {
				fc = 0x808080;
			}
			rgb = ColorMapper.blendWater(fc, ColorMapper.waterColor(biome), waterDepth - 1);
		} else {
			rgb = ColorMapper.color(s, biome, wx, wz);
			if (rgb == -1) {
				return;
			}
		}
		out.rgb = rgb;
		out.height = surfaceY;
		out.waterDepth = waterDepth;
		out.biome = bh.unwrapKey().map(k -> k.identifier().getNamespace().equals("minecraft") ? k.identifier().getPath() : k.identifier().toString()).orElse("plains");
		out.valid = true;
	}
}
