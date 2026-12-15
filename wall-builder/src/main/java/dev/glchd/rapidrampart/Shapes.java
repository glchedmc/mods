package dev.glchd.rapidrampart;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;

/**
 * Turns a preset plus point A / point B into the block positions to fill.
 * Works in every direction: +X/-X, +Z/-Z, up/down, diagonals, negative coordinates and any A/B order.
 */
public final class Shapes {
	private Shapes() {
	}

	public static final int AXIS_AUTO = 0, AXIS_X = 1, AXIS_Y = 2, AXIS_Z = 3, AXIS_FREE = 4;
	public static final String[] AXIS_NAMES = {"Auto", "X", "Y", "Z", "Free"};

	/** Hard ceiling so a silly preview never freezes the game. */
	private static final int HARD_CAP = 20000;

	/** Point B after the axis lock, plus a label for the action bar. */
	public record Resolved(BlockPos b, String axis) {
	}

	public static Resolved resolve(Preset p, BlockPos a, BlockPos b, int lock) {
		if (b == null) {
			b = a;
		}
		int dx = b.getX() - a.getX(), dy = b.getY() - a.getY(), dz = b.getZ() - a.getZ();
		switch (lock) {
			case AXIS_X:
				return new Resolved(new BlockPos(b.getX(), b.getY(), a.getZ()), "X");
			case AXIS_Z:
				return new Resolved(new BlockPos(a.getX(), b.getY(), b.getZ()), "Z");
			case AXIS_Y:
				return new Resolved(new BlockPos(a.getX(), b.getY(), a.getZ()), "Y");
			case AXIS_FREE:
				return new Resolved(b, freeLabel(p, dx, dy, dz));
			default:
				break;
		}
		int ax = Math.abs(dx), ay = Math.abs(dy), az = Math.abs(dz);
		switch (p.shape) {
			case Preset.WALL, Preset.BRIDGE, Preset.STAIRS -> {
				if (ax == 0 && az == 0) {
					return new Resolved(b, p.shape == Preset.WALL ? "Y" : "X");
				}
				if (ax >= az && az * 3 <= ax) {
					return new Resolved(new BlockPos(b.getX(), b.getY(), a.getZ()), "X");
				}
				if (az > ax && ax * 3 <= az) {
					return new Resolved(new BlockPos(a.getX(), b.getY(), b.getZ()), "Z");
				}
				return new Resolved(b, "diagonal");
			}
			case Preset.LINE -> {
				if (ax == 0 && ay == 0 && az == 0) {
					return new Resolved(b, "-");
				}
				if (ax >= ay && ax >= az && ay * 3 <= ax && az * 3 <= ax) {
					return new Resolved(new BlockPos(b.getX(), a.getY(), a.getZ()), "X");
				}
				if (ay >= ax && ay >= az && ax * 3 <= ay && az * 3 <= ay) {
					return new Resolved(new BlockPos(a.getX(), b.getY(), a.getZ()), "Y");
				}
				if (az >= ax && az >= ay && ax * 3 <= az && ay * 3 <= az) {
					return new Resolved(new BlockPos(a.getX(), a.getY(), b.getZ()), "Z");
				}
				return new Resolved(b, ay == 0 ? "diagonal" : "3D");
			}
			case Preset.PILLAR -> {
				return new Resolved(new BlockPos(a.getX(), b.getY(), a.getZ()), "Y");
			}
			case Preset.FLOOR, Preset.BOX -> {
				return new Resolved(b, "XZ");
			}
			default -> {
				return new Resolved(b, "-");
			}
		}
	}

	private static String freeLabel(Preset p, int dx, int dy, int dz) {
		if (p.shape == Preset.FLOOR || p.shape == Preset.BOX) {
			return "XZ";
		}
		int n = (dx != 0 ? 1 : 0) + (dz != 0 ? 1 : 0) + (p.shape == Preset.LINE && dy != 0 ? 1 : 0);
		if (n >= 2) {
			return p.shape == Preset.LINE && dy != 0 ? "3D" : "diagonal";
		}
		if (dx != 0) {
			return "X";
		}
		if (dz != 0) {
			return "Z";
		}
		return "Y";
	}

	/** Shape with the global axis settings applied. */
	public static List<BlockPos> compute(Preset p, BlockPos a, BlockPos b, BlockPos feet) {
		RampartConfig cfg = RampartConfig.get();
		return compute(p, a, b, feet, cfg.axisLock, cfg.connectDiagonals);
	}

	public static List<BlockPos> compute(Preset p, BlockPos a, BlockPos b, BlockPos feet, int lock, boolean connected) {
		Set<BlockPos> out = new LinkedHashSet<>();
		if (b == null) {
			b = a;
		}
		if (p.shape != Preset.PANIC) {
			b = resolve(p, a, b, lock).b();
		}
		switch (p.shape) {
			case Preset.WALL -> wall(p, a, b, connected, out);
			case Preset.LINE -> line(p, a, b, connected, out);
			case Preset.BRIDGE -> bridge(p, a, b, connected, out);
			case Preset.FLOOR -> floor(p, a, b, out);
			case Preset.PILLAR -> pillar(p, a, b, out);
			case Preset.BOX -> box(p, a, b, out);
			case Preset.STAIRS -> stairs(p, a, b, connected, out);
			case Preset.PANIC -> panic(p, feet, out);
			default -> out.add(a);
		}
		return new ArrayList<>(out);
	}

	/** Size label like the one shown on the action bar, e.g. "6x3". */
	public static String dims(Preset p, BlockPos a, BlockPos b) {
		if (b == null) {
			b = a;
		}
		b = resolve(p, a, b, RampartConfig.get().axisLock).b();
		int dx = Math.abs(b.getX() - a.getX()) + 1;
		int dz = Math.abs(b.getZ() - a.getZ()) + 1;
		int w = Math.max(dx, dz);
		int h = p.height > 0 ? p.height : Math.abs(b.getY() - a.getY()) + 1;
		return switch (p.shape) {
			case Preset.WALL -> w + "x" + h;
			case Preset.FLOOR -> dx + "x" + dz + (p.height > 1 ? "x" + p.height : "");
			case Preset.BOX -> dx + "x" + dz + "x" + h;
			case Preset.PILLAR -> p.thickness + "x" + h;
			case Preset.PANIC -> "3x4x3";
			case Preset.LINE -> Math.max(w, Math.abs(b.getY() - a.getY()) + 1) + (p.thickness > 1 ? "x" + p.thickness : "");
			default -> w + (p.thickness > 1 ? "x" + p.thickness : "");
		};
	}

	private static boolean full(Set<BlockPos> out) {
		return out.size() >= HARD_CAP;
	}

	static int[] across(int t) {
		int[] o = new int[t];
		int start = -(t - 1) / 2;
		for (int i = 0; i < t; i++) {
			o[i] = start + i;
		}
		return o;
	}

	/** True when the A-to-B run goes mostly along X, so thickness extends along Z. */
	private static boolean alongX(BlockPos a, BlockPos b) {
		return Math.abs(b.getX() - a.getX()) >= Math.abs(b.getZ() - a.getZ());
	}

	/**
	 * 3D Bresenham from a to b, both ends included. connected = every block shares a face with
	 * the next one (corners filled, mob-tight); otherwise the thinnest line (diagonal steps).
	 */
	public static List<BlockPos> line3d(BlockPos a, BlockPos b, boolean connected) {
		List<BlockPos> pts = new ArrayList<>();
		int x = a.getX(), y = a.getY(), z = a.getZ();
		int dx = Math.abs(b.getX() - x), dy = Math.abs(b.getY() - y), dz = Math.abs(b.getZ() - z);
		int sx = Integer.signum(b.getX() - x), sy = Integer.signum(b.getY() - y), sz = Integer.signum(b.getZ() - z);
		int dm = Math.max(dx, Math.max(dy, dz));
		pts.add(new BlockPos(x, y, z));
		if (dm == 0) {
			return pts;
		}
		if (!connected) {
			int ex = dm / 2, ey = dm / 2, ez = dm / 2;
			for (int i = 0; i < dm && pts.size() < HARD_CAP; i++) {
				ex -= dx;
				if (ex < 0) {
					ex += dm;
					x += sx;
				}
				ey -= dy;
				if (ey < 0) {
					ey += dm;
					y += sy;
				}
				ez -= dz;
				if (ez < 0) {
					ez += dm;
					z += sz;
				}
				pts.add(new BlockPos(x, y, z));
			}
			return pts;
		}
		// face-connected voxel walk between block centres: step the axis whose next boundary comes first.
		// next boundary crossing for axis k after n steps is at t = (2n+1) / (2*d); compare by cross-multiplying.
		long nx = 0, ny = 0, nz = 0;
		int steps = dx + dy + dz;
		for (int i = 0; i < steps && pts.size() < HARD_CAP; i++) {
			// t values as fractions (2n+1)/(2d); an axis with d == 0 never steps
			int pick = -1;
			long bestNum = 0, bestDen = 1;
			long[][] cand = {{dx, nx}, {dy, ny}, {dz, nz}};
			for (int k = 0; k < 3; k++) {
				long d = cand[k][0], n = cand[k][1];
				if (d == 0 || n >= d) {
					continue;
				}
				long num = 2 * n + 1, den = 2 * d;
				if (pick < 0 || num * bestDen < bestNum * den) {
					pick = k;
					bestNum = num;
					bestDen = den;
				}
			}
			if (pick == 0) {
				x += sx;
				nx++;
			} else if (pick == 1) {
				y += sy;
				ny++;
			} else if (pick == 2) {
				z += sz;
				nz++;
			} else {
				break;
			}
			pts.add(new BlockPos(x, y, z));
		}
		return pts;
	}

	private static int[] yRange(Preset p, BlockPos a, BlockPos b) {
		if (p.height > 0) {
			return new int[]{a.getY(), a.getY() + p.height - 1};
		}
		return new int[]{Math.min(a.getY(), b.getY()), Math.max(a.getY(), b.getY())};
	}

	private static void wall(Preset p, BlockPos a, BlockPos b, boolean connected, Set<BlockPos> out) {
		int[] yr = yRange(p, a, b);
		boolean ax = alongX(a, b);
		List<BlockPos> pts = line3d(a, new BlockPos(b.getX(), a.getY(), b.getZ()), connected);
		for (int y = yr[0]; y <= yr[1]; y++) {
			for (BlockPos pt : pts) {
				for (int o : across(p.thickness)) {
					if (full(out)) {
						return;
					}
					out.add(ax ? new BlockPos(pt.getX(), y, pt.getZ() + o) : new BlockPos(pt.getX() + o, y, pt.getZ()));
				}
			}
		}
	}

	private static void line(Preset p, BlockPos a, BlockPos b, boolean connected, Set<BlockPos> out) {
		boolean vertical = a.getX() == b.getX() && a.getZ() == b.getZ();
		boolean ax = alongX(a, b);
		for (BlockPos pt : line3d(a, b, connected)) {
			for (int o : across(p.thickness)) {
				for (int o2 : vertical ? across(p.thickness) : new int[]{0}) {
					if (full(out)) {
						return;
					}
					out.add(vertical ? pt.offset(o, 0, o2) : (ax ? pt.offset(0, 0, o) : pt.offset(o, 0, 0)));
				}
			}
		}
	}

	private static void bridge(Preset p, BlockPos a, BlockPos b, boolean connected, Set<BlockPos> out) {
		boolean ax = alongX(a, b);
		for (BlockPos pt : line3d(a, new BlockPos(b.getX(), a.getY(), b.getZ()), connected)) {
			for (int o : across(p.thickness)) {
				if (full(out)) {
					return;
				}
				out.add(ax ? pt.offset(0, 0, o) : pt.offset(o, 0, 0));
			}
		}
	}

	private static void floor(Preset p, BlockPos a, BlockPos b, Set<BlockPos> out) {
		int x0 = Math.min(a.getX(), b.getX()), x1 = Math.max(a.getX(), b.getX());
		int z0 = Math.min(a.getZ(), b.getZ()), z1 = Math.max(a.getZ(), b.getZ());
		int layers = Math.max(1, p.height);
		for (int l = 0; l < layers; l++) {
			int y = a.getY() + l;
			for (int x = x0; x <= x1; x++) {
				for (int z = z0; z <= z1; z++) {
					if (full(out)) {
						return;
					}
					boolean edge = x == x0 || x == x1 || z == z0 || z == z1;
					if (!p.hollow || edge) {
						out.add(new BlockPos(x, y, z));
					}
				}
			}
		}
	}

	private static void pillar(Preset p, BlockPos a, BlockPos b, Set<BlockPos> out) {
		int[] yr = yRange(p, a, b);
		int[] o = across(p.thickness);
		// build outward from A so a downward pillar is supported block by block
		boolean down = p.height <= 0 && b.getY() < a.getY();
		for (int i = 0; i <= yr[1] - yr[0]; i++) {
			int y = down ? yr[1] - i : yr[0] + i;
			for (int ox : o) {
				for (int oz : o) {
					if (full(out)) {
						return;
					}
					out.add(new BlockPos(a.getX() + ox, y, a.getZ() + oz));
				}
			}
		}
	}

	private static void box(Preset p, BlockPos a, BlockPos b, Set<BlockPos> out) {
		int x0 = Math.min(a.getX(), b.getX()), x1 = Math.max(a.getX(), b.getX());
		int z0 = Math.min(a.getZ(), b.getZ()), z1 = Math.max(a.getZ(), b.getZ());
		int[] yr = yRange(p, a, b);
		for (int y = yr[0]; y <= yr[1]; y++) {
			for (int x = x0; x <= x1; x++) {
				for (int z = z0; z <= z1; z++) {
					if (full(out)) {
						return;
					}
					boolean wall = x == x0 || x == x1 || z == z0 || z == z1;
					if (!p.hollow || wall || (p.floor && y == yr[0]) || (p.roof && y == yr[1])) {
						out.add(new BlockPos(x, y, z));
					}
				}
			}
		}
	}

	/**
	 * One step up (or down, when B is lower than A) per block along the run toward B. With connected on,
	 * each step gets a support block so it can be placed in survival without air-placing.
	 */
	private static void stairs(Preset p, BlockPos a, BlockPos b, boolean connected, Set<BlockPos> out) {
		boolean ax = alongX(a, b);
		int up = b.getY() >= a.getY() ? 1 : -1;
		List<BlockPos> run = line3d(a, new BlockPos(b.getX(), a.getY(), b.getZ()), connected);
		for (int i = 0; i < run.size(); i++) {
			BlockPos pt = run.get(i);
			int y = a.getY() + up * i;
			for (int o : across(p.thickness)) {
				if (full(out)) {
					return;
				}
				out.add(ax ? new BlockPos(pt.getX(), y, pt.getZ() + o) : new BlockPos(pt.getX() + o, y, pt.getZ()));
				if (connected && i > 0) {
					// up: block under this step (touches the previous step); down: block under the previous step
					BlockPos h = up > 0 ? new BlockPos(pt.getX(), y - 1, pt.getZ()) : new BlockPos(run.get(i - 1).getX(), y, run.get(i - 1).getZ());
					out.add(ax ? h.offset(0, 0, o) : h.offset(o, 0, 0));
				}
			}
		}
	}

	/** A 1x2 pocket around the player: floor, four sides two high, and a roof. */
	private static void panic(Preset p, BlockPos feet, Set<BlockPos> out) {
		if (p.floor) {
			out.add(feet.below());
		}
		for (int y = 0; y <= 1; y++) {
			out.add(feet.offset(1, y, 0));
			out.add(feet.offset(-1, y, 0));
			out.add(feet.offset(0, y, 1));
			out.add(feet.offset(0, y, -1));
		}
		if (p.roof) {
			// helper block so the roof has something to be placed against
			out.add(feet.offset(1, 2, 0));
			out.add(feet.above(2));
		}
	}
}
