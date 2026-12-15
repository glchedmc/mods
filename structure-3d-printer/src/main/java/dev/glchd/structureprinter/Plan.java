package dev.glchd.structureprinter;

import dev.glchd.structureprinter.schem.Schematic;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;

/**
 * A schematic turned (0/90/180/270°) and placed with its minimum corner at {@code origin}.
 * The transform maths is the same as GLCHD Schematic Builder's placement (without mirroring).
 */
public final class Plan {
	public final Schematic s;
	public final BlockPos origin;
	public final Rotation rotation;
	private final BlockState[] tpal;

	public Plan(Schematic s, BlockPos origin, Rotation rotation) {
		this.s = s;
		this.origin = origin;
		this.rotation = rotation;
		tpal = new BlockState[s.palette.length];
		for (int i = 0; i < tpal.length; i++) {
			tpal[i] = s.palette[i].rotate(rotation);
		}
	}

	public static boolean swapped(Rotation r) {
		return r == Rotation.CLOCKWISE_90 || r == Rotation.COUNTERCLOCKWISE_90;
	}

	public int sizeX() {
		return swapped(rotation) ? s.sz : s.sx;
	}

	public int sizeY() {
		return s.sy;
	}

	public int sizeZ() {
		return swapped(rotation) ? s.sx : s.sz;
	}

	public int wx(int x, int z) {
		return switch (rotation) {
			case NONE -> x;
			case CLOCKWISE_90 -> s.sz - 1 - z;
			case CLOCKWISE_180 -> s.sx - 1 - x;
			case COUNTERCLOCKWISE_90 -> z;
		};
	}

	public int wz(int x, int z) {
		return switch (rotation) {
			case NONE -> z;
			case CLOCKWISE_90 -> x;
			case CLOCKWISE_180 -> s.sz - 1 - z;
			case COUNTERCLOCKWISE_90 -> s.sx - 1 - x;
		};
	}

	public BlockPos worldPos(int idx) {
		int x = s.xOf(idx), y = s.yOf(idx), z = s.zOf(idx);
		return new BlockPos(origin.getX() + wx(x, z), origin.getY() + y, origin.getZ() + wz(x, z));
	}

	/** Schematic index for a placed offset (ax, ay, az from the origin), or -1 when outside. */
	public int localIndexOffset(int ax, int ay, int az) {
		if (ay < 0 || ay >= s.sy || ax < 0 || az < 0 || ax >= sizeX() || az >= sizeZ()) {
			return -1;
		}
		int mx, mz;
		switch (rotation) {
			case CLOCKWISE_90 -> { mz = s.sz - 1 - ax; mx = az; }
			case CLOCKWISE_180 -> { mx = s.sx - 1 - ax; mz = s.sz - 1 - az; }
			case COUNTERCLOCKWISE_90 -> { mz = ax; mx = s.sx - 1 - az; }
			default -> { mx = ax; mz = az; }
		}
		return s.index(mx, ay, mz);
	}

	public int localIndex(BlockPos p) {
		return localIndexOffset(p.getX() - origin.getX(), p.getY() - origin.getY(), p.getZ() - origin.getZ());
	}

	public BlockState expected(int idx) {
		return tpal[s.data[idx]];
	}

	/** Expected state at a world position, or null outside the box. */
	public BlockState expectedAt(BlockPos p) {
		int i = localIndex(p);
		return i < 0 ? null : expected(i);
	}

	/**
	 * Print order: bottom layer first; inside a layer the head sweeps row by row (snake pattern, so it never jumps
	 * back across the build), and every other layer runs the rows the other way round. Only non-air blocks.
	 */
	public int[] buildOrder() {
		int[] out = new int[s.solid.length];
		int k = 0;
		int nx = sizeX(), nz = sizeZ();
		for (int y = 0; y < s.sy; y++) {
			boolean flipRows = (y & 1) == 1;
			for (int r = 0; r < nz; r++) {
				int az = flipRows ? nz - 1 - r : r;
				boolean back = (r & 1) == 1;
				for (int c = 0; c < nx; c++) {
					int ax = back ? nx - 1 - c : c;
					int idx = localIndexOffset(ax, y, az);
					if (idx >= 0 && !s.palette[s.data[idx]].isAir() && k < out.length) {
						out[k++] = idx;
					}
				}
			}
		}
		return k == out.length ? out : java.util.Arrays.copyOf(out, k);
	}
}
