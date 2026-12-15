package dev.glchd.structureprinter;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;

/**
 * The size of the printer machine for a given build area. The frame (four towers, rails, bridge) is drawn around the
 * area and grows with it: a small schematic gets a small printer, a huge one a huge printer. This class is the one
 * place that says how big the machine is, how far it sits from the controller, and whether its space is clear, so the
 * server check and the client drawing always agree. Nothing here ever changes or removes a block.
 */
public final class PrinterFrame {
	private PrinterFrame() {}

	/** Looks of the machine grow with the area: 1.0 for small builds up to 3.0 for 90+ block builds. */
	public static double scale(int w, int d) {
		return Math.max(1.0, Math.min(3.0, Math.max(w, d) / 30.0));
	}

	/** Free cells reserved around the build area on each horizontal side for the towers (2 or 4). */
	public static int margin(int w, int d) {
		return 2 * (int) Math.ceil(0.65 * scale(w, d));
	}

	/** Free cells reserved above the build area for the top rails and the moving bridge. */
	public static int headroom(int w, int d) {
		return 3 + (int) Math.ceil(1.3 * scale(w, d));
	}

	/** Distance from the controller to the first cell of the build area (the machine starts 2 cells from the controller). */
	public static int gap(int w, int d) {
		return margin(w, d) + 2;
	}

	public static int frameW(int w, int d) {
		return w + 2 * margin(w, d);
	}

	public static int frameD(int w, int d) {
		return d + 2 * margin(w, d);
	}

	public static int frameH(int w, int h, int d) {
		return h + headroom(w, d);
	}

	/** Result of looking at the space the machine needs. */
	public record Space(boolean clear, boolean notLoaded, boolean outsideWorld, int blockers, BlockPos firstPos, String firstName) {
		public static final Space CLEAR = new Space(true, false, false, 0, null, "");
	}

	/**
	 * Looks (read only) at every cell of the machine: the build area, the margin ring for the towers and the headroom.
	 * Air and replaceable blocks (grass, flowers, snow, water) do not count. The controller's own cell does.
	 */
	public static Space check(ServerLevel level, BlockPos origin, int w, int h, int d) {
		int m = margin(w, d);
		int minX = origin.getX() - m, maxX = origin.getX() + w - 1 + m;
		int minZ = origin.getZ() - m, maxZ = origin.getZ() + d - 1 + m;
		int minY = origin.getY(), maxY = origin.getY() + h - 1 + headroom(w, d);
		if (minY < level.getMinY() || maxY > level.getMaxY()) {
			return new Space(false, false, true, 0, null, "");
		}
		int count = 0;
		BlockPos first = null;
		String firstName = "";
		BlockPos.MutableBlockPos mp = new BlockPos.MutableBlockPos();
		for (int cx = minX >> 4; cx <= maxX >> 4; cx++) {
			for (int cz = minZ >> 4; cz <= maxZ >> 4; cz++) {
				if (!level.hasChunk(cx, cz)) {
					return new Space(false, true, false, 0, new BlockPos(cx << 4, origin.getY(), cz << 4), "");
				}
				LevelChunk chunk = level.getChunk(cx, cz);
				ChunkPos cp = chunk.getPos();
				int x0 = Math.max(minX, cp.getMinBlockX()), x1 = Math.min(maxX, cp.getMaxBlockX());
				int z0 = Math.max(minZ, cp.getMinBlockZ()), z1 = Math.min(maxZ, cp.getMaxBlockZ());
				for (int sy = minY >> 4; sy <= maxY >> 4; sy++) {
					int si = chunk.getSectionIndex(sy << 4);
					if (si < 0 || si >= chunk.getSectionsCount()) {
						continue;
					}
					LevelChunkSection sec = chunk.getSection(si);
					if (sec.hasOnlyAir()) {
						continue;
					}
					int y0 = Math.max(minY, sy << 4), y1 = Math.min(maxY, (sy << 4) + 15);
					for (int y = y0; y <= y1; y++) {
						for (int z = z0; z <= z1; z++) {
							for (int x = x0; x <= x1; x++) {
								BlockState st = sec.getBlockState(x & 15, y & 15, z & 15);
								if (st.isAir() || st.canBeReplaced()) {
									continue;
								}
								count++;
								if (first == null || y < first.getY() || (y == first.getY() && (z < first.getZ() || (z == first.getZ() && x < first.getX())))) {
									first = mp.set(x, y, z).immutable();
									firstName = st.getBlock().getName().getString();
								}
							}
						}
					}
				}
			}
		}
		return count == 0 ? Space.CLEAR : new Space(false, false, false, count, first, firstName);
	}
}
