package dev.glchd.schematicbuilder;

import dev.glchd.schematicbuilder.schem.Schematic;
import java.util.ArrayDeque;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.phys.Vec3;

/**
 * A schematic placed in the world: origin = the minimum corner of the (rotated, mirrored) box. Also keeps the check result
 * of every schematic block against the client's world, refreshed a slice at a time every tick.
 */
public final class Placement {
	public static final byte UNKNOWN = 0, MISSING = 1, WRONG = 2, WRONG_STATE = 3, CORRECT = 4;
	public enum LayerMode { ALL, SINGLE, UP_TO }

	public final Schematic s;
	private BlockPos origin;
	private Rotation rotation = Rotation.NONE;
	private Mirror mirror = Mirror.NONE;
	public boolean visible = true;
	public LayerMode layerMode = LayerMode.ALL;
	/** Layer (0 = bottom of the placement) for SINGLE / UP_TO. */
	public int layer = 0;
	/** Bottom layers hidden (landscaping bases). */
	public int hideBelow = 0;

	private BlockState[] tpal;
	/** Palette with the block swaps applied but not rotated / mirrored. */
	private BlockState[] spal;
	/** Block swaps: block in the file -> block you build with. */
	public final Map<Block, Block> swaps = new LinkedHashMap<>();
	private final ArrayDeque<Map<Block, Block>> history = new ArrayDeque<>();
	/** Rough-build mode: any solid block at a schematic position counts as correct. */
	public boolean ignoreType;
	/** Status per entry of s.solid. */
	public final byte[] status;
	/** Volume indexes (schematic local) where the schematic is air but the world has a block. */
	public final java.util.BitSet extra;
	private int cursor, extraCursor;
	/** Bumped whenever something that changes the ghost happens. */
	public int version = 1;
	public int passes;

	public Placement(Schematic s, BlockPos origin) {
		this.s = s;
		this.origin = origin;
		this.status = new byte[s.solid.length];
		this.extra = new java.util.BitSet(s.volume());
		rebuildPalette();
	}

	// ============================================================================================ transform
	public BlockPos origin() {
		return origin;
	}

	public Rotation rotation() {
		return rotation;
	}

	public Mirror mirror() {
		return mirror;
	}

	public void setOrigin(BlockPos o) {
		origin = o.immutable();
		invalidate();
	}

	public void move(int dx, int dy, int dz) {
		setOrigin(origin.offset(dx, dy, dz));
	}

	public void rotateCW() {
		rotation = rotation.getRotated(Rotation.CLOCKWISE_90);
		rebuildPalette();
		invalidate();
	}

	public void setRotation(Rotation r) {
		rotation = r;
		rebuildPalette();
		invalidate();
	}

	public void cycleMirror() {
		mirror = switch (mirror) {
			case NONE -> Mirror.LEFT_RIGHT;
			case LEFT_RIGHT -> Mirror.FRONT_BACK;
			case FRONT_BACK -> Mirror.NONE;
		};
		rebuildPalette();
		invalidate();
	}

	/** Moves the placement without blanking the colours: every block shows as missing until it is checked again (smart snap). */
	public void snapTo(BlockPos o) {
		origin = o.immutable();
		markAllMissing();
	}

	public void markAllMissing() {
		java.util.Arrays.fill(status, MISSING);
		extra.clear();
		cursor = 0;
		extraCursor = 0;
		version++;
	}

	public void setMirror(Mirror m) {
		mirror = m;
		rebuildPalette();
		invalidate();
	}

	private void rebuildPalette() {
		tpal = new BlockState[s.palette.length];
		spal = new BlockState[s.palette.length];
		for (int i = 0; i < tpal.length; i++) {
			BlockState st = s.palette[i];
			Block t = swaps.get(st.getBlock());
			spal[i] = t == null ? st : BlockSwaps.mapState(st, t);
			tpal[i] = spal[i].mirror(mirror).rotate(rotation);
		}
	}

	// ============================================================================================ block swaps
	/** The block you are building with in place of the file's block (the block itself when it is not swapped). */
	public Block effective(Block original) {
		Block t = swaps.get(original);
		return t == null ? original : t;
	}

	/** The state at a volume index with swaps applied, not rotated (what Materials and Export use). */
	public BlockState swappedState(int idx) {
		return spal[s.data[idx]];
	}

	/** Result of a swap: positions of the picked block, positions of all blocks changed, block kinds changed. */
	public record SwapResult(int primary, int total, int kinds) {
	}

	/** Swaps every block whose current block is "from" to "to"; with family also its stairs, slabs, walls... */
	public SwapResult swap(Block from, Block to, boolean family) {
		if (from == to) {
			return new SwapResult(0, 0, 0);
		}
		Map<Block, Block> add = new LinkedHashMap<>();
		int primary = 0;
		for (Map.Entry<Block, Integer> e : s.blockCounts.entrySet()) {
			if (effective(e.getKey()) == from) {
				add.put(e.getKey(), to);
				primary += e.getValue();
			}
		}
		if (family && !add.isEmpty()) {
			BlockSwaps.Part pf = BlockSwaps.split(BlockSwaps.path(from));
			BlockSwaps.Part pt = BlockSwaps.split(BlockSwaps.path(to));
			for (Block o : s.blockCounts.keySet()) {
				if (add.containsKey(o)) {
					continue;
				}
				Block eff = effective(o);
				BlockSwaps.Part po = BlockSwaps.split(BlockSwaps.path(eff));
				if (po.base().equals(pf.base())) {
					Block t = BlockSwaps.resolve(pt.base(), po.suffix());
					if (t != null && t != eff) {
						add.put(o, t);
					}
				}
			}
		}
		if (add.isEmpty()) {
			return new SwapResult(0, 0, 0);
		}
		Map<Block, Block> before = new LinkedHashMap<>();
		int total = 0;
		for (Map.Entry<Block, Block> e : add.entrySet()) {
			before.put(e.getKey(), swaps.get(e.getKey()));
			if (e.getValue() == e.getKey()) {
				swaps.remove(e.getKey());
			} else {
				swaps.put(e.getKey(), e.getValue());
			}
			total += s.blockCounts.get(e.getKey());
		}
		history.push(before);
		rebuildPalette();
		invalidate();
		return new SwapResult(primary, total, add.size());
	}

	/** Takes back the last swap (a family swap goes back all at once). */
	public boolean undoSwap() {
		if (history.isEmpty()) {
			return false;
		}
		for (Map.Entry<Block, Block> e : history.pop().entrySet()) {
			if (e.getValue() == null) {
				swaps.remove(e.getKey());
			} else {
				swaps.put(e.getKey(), e.getValue());
			}
		}
		rebuildPalette();
		invalidate();
		return true;
	}

	/** Removes the swap of one block of the file. */
	public boolean removeSwap(Block original) {
		if (!swaps.containsKey(original)) {
			return false;
		}
		Map<Block, Block> before = new LinkedHashMap<>();
		before.put(original, swaps.remove(original));
		history.push(before);
		rebuildPalette();
		invalidate();
		return true;
	}

	public void resetSwaps() {
		swaps.clear();
		history.clear();
		rebuildPalette();
		invalidate();
	}

	public void restoreSwaps(Map<Block, Block> map, boolean ignore) {
		swaps.clear();
		swaps.putAll(map);
		ignoreType = ignore;
		rebuildPalette();
		invalidate();
	}

	public void setIgnoreType(boolean on) {
		ignoreType = on;
		invalidate();
	}

	/** First schematic block along a look ray (ghost or real), stopping at the first real block. Volume index or -1. */
	public int traceGhost(Vec3 eye, Vec3 dir, double reach, double stopDist) {
		double max = Math.min(reach, stopDist + 0.75);
		int lastX = Integer.MIN_VALUE, lastY = 0, lastZ = 0;
		for (double t = 0; t <= max; t += 0.05) {
			int x = (int) Math.floor(eye.x + dir.x * t), y = (int) Math.floor(eye.y + dir.y * t), z = (int) Math.floor(eye.z + dir.z * t);
			if (x == lastX && y == lastY && z == lastZ) {
				continue;
			}
			lastX = x;
			lastY = y;
			lastZ = z;
			int idx = localIndex(x, y, z);
			if (idx >= 0 && !s.palette[s.data[idx]].isAir() && layerVisible(s.yOf(idx))) {
				return idx;
			}
		}
		return -1;
	}

	public void invalidate() {
		java.util.Arrays.fill(status, UNKNOWN);
		extra.clear();
		cursor = 0;
		extraCursor = 0;
		version++;
	}

	private boolean swapped() {
		return rotation == Rotation.CLOCKWISE_90 || rotation == Rotation.COUNTERCLOCKWISE_90;
	}

	public int sizeX() {
		return swapped() ? s.sz : s.sx;
	}

	public int sizeY() {
		return s.sy;
	}

	public int sizeZ() {
		return swapped() ? s.sx : s.sz;
	}

	public BlockPos maxCorner() {
		return origin.offset(sizeX() - 1, sizeY() - 1, sizeZ() - 1);
	}

	/** Local (schematic) x,z to placed offset; mirror first, then rotate, box min stays at the origin. */
	public int wx(int x, int z) {
		int mx = mirror == Mirror.FRONT_BACK ? s.sx - 1 - x : x;
		int mz = mirror == Mirror.LEFT_RIGHT ? s.sz - 1 - z : z;
		return switch (rotation) {
			case NONE -> mx;
			case CLOCKWISE_90 -> s.sz - 1 - mz;
			case CLOCKWISE_180 -> s.sx - 1 - mx;
			case COUNTERCLOCKWISE_90 -> mz;
		};
	}

	public int wz(int x, int z) {
		int mx = mirror == Mirror.FRONT_BACK ? s.sx - 1 - x : x;
		int mz = mirror == Mirror.LEFT_RIGHT ? s.sz - 1 - z : z;
		return switch (rotation) {
			case NONE -> mz;
			case CLOCKWISE_90 -> mx;
			case CLOCKWISE_180 -> s.sz - 1 - mz;
			case COUNTERCLOCKWISE_90 -> s.sx - 1 - mx;
		};
	}

	/** World position of a schematic volume index. */
	public BlockPos worldPos(int idx) {
		int x = s.xOf(idx), y = s.yOf(idx), z = s.zOf(idx);
		return new BlockPos(origin.getX() + wx(x, z), origin.getY() + y, origin.getZ() + wz(x, z));
	}

	/** Schematic volume index for a world position, or -1 when outside. */
	public int localIndex(int wxp, int wyp, int wzp) {
		int ax = wxp - origin.getX(), ay = wyp - origin.getY(), az = wzp - origin.getZ();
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
		int x = mirror == Mirror.FRONT_BACK ? s.sx - 1 - mx : mx;
		int z = mirror == Mirror.LEFT_RIGHT ? s.sz - 1 - mz : mz;
		return s.index(x, ay, z);
	}

	/** The block the placed schematic wants at a volume index (rotated / mirrored). */
	public BlockState expected(int idx) {
		return tpal[s.data[idx]];
	}

	public BlockState expectedAt(BlockPos p) {
		int i = localIndex(p.getX(), p.getY(), p.getZ());
		return i < 0 ? null : expected(i);
	}

	// ============================================================================================ layers
	public boolean layerVisible(int localY) {
		if (localY < hideBelow) {
			return false;
		}
		return switch (layerMode) {
			case ALL -> true;
			case SINGLE -> localY == layer;
			case UP_TO -> localY <= layer;
		};
	}

	public void clampLayers() {
		layer = Math.max(0, Math.min(s.sy - 1, layer));
		hideBelow = Math.max(0, Math.min(s.sy - 1, hideBelow));
	}

	// ============================================================================================ checking
	private static final Set<String> CONNECTION_PROPS = Set.of("north", "south", "east", "west", "up", "down", "distance", "waterlogged", "power", "persistent");

	public static boolean sameState(BlockState world, BlockState want, boolean lenient) {
		if (world == want) {
			return true;
		}
		if (!lenient || world.getBlock() != want.getBlock()) {
			return false;
		}
		for (Property<?> p : want.getProperties()) {
			String n = p.getName();
			if (CONNECTION_PROPS.contains(n) || (n.equals("shape") && want.getBlock() instanceof StairBlock)) {
				continue;
			}
			if (!world.getValue(p).equals(want.getValue(p))) {
				return false;
			}
		}
		return true;
	}

	public static byte classify(BlockState world, BlockState want, boolean lenient) {
		if (sameState(world, want, lenient)) {
			return CORRECT;
		}
		if (world.isAir() || (world.canBeReplaced() && world.getBlock() != want.getBlock())) {
			return MISSING;
		}
		return world.getBlock() == want.getBlock() ? WRONG_STATE : WRONG;
	}

	/** Re-checks up to budget blocks against the world. Returns true when anything changed. */
	public boolean tickCheck(Level level, int budget, boolean lenient, boolean checkExtra) {
		if (s.solid.length == 0) {
			return false;
		}
		boolean changed = false;
		BlockPos.MutableBlockPos mp = new BlockPos.MutableBlockPos();
		int n = Math.min(budget, s.solid.length);
		for (int k = 0; k < n; k++) {
			int e = cursor;
			cursor = (cursor + 1) % s.solid.length;
			if (cursor == 0) {
				passes++;
			}
			int idx = s.solid[e];
			int x = s.xOf(idx), y = s.yOf(idx), z = s.zOf(idx);
			mp.set(origin.getX() + wx(x, z), origin.getY() + y, origin.getZ() + wz(x, z));
			byte st;
			if (!level.isLoaded(mp) || level.isOutsideBuildHeight(mp)) {
				st = UNKNOWN;
			} else {
				BlockState ws = level.getBlockState(mp);
				st = ignoreType ? (ws.isAir() || ws.canBeReplaced() ? MISSING : CORRECT) : classify(ws, expected(idx), lenient);
			}
			if (status[e] != st) {
				status[e] = st;
				changed = true;
			}
		}
		if (checkExtra) {
			int vol = s.volume();
			int m = Math.min(budget * 4, vol);
			for (int k = 0; k < m; k++) {
				int idx = extraCursor;
				extraCursor = (extraCursor + 1) % vol;
				if (!s.palette[s.data[idx]].isAir()) {
					continue;
				}
				int x = s.xOf(idx), y = s.yOf(idx), z = s.zOf(idx);
				mp.set(origin.getX() + wx(x, z), origin.getY() + y, origin.getZ() + wz(x, z));
				boolean ex = level.isLoaded(mp) && !level.getBlockState(mp).isAir() && !level.getBlockState(mp).canBeReplaced();
				if (extra.get(idx) != ex) {
					extra.set(idx, ex);
					changed = true;
				}
			}
		}
		if (changed) {
			version++;
		}
		return changed;
	}

	/** Checks everything at once (used after a load and by tests). */
	public void checkAll(Level level, boolean lenient, boolean checkExtra) {
		cursor = 0;
		tickCheck(level, s.solid.length, lenient, false);
		if (checkExtra) {
			extraCursor = 0;
			tickCheck(level, 0, lenient, false);
			int vol = s.volume();
			BlockPos.MutableBlockPos mp = new BlockPos.MutableBlockPos();
			for (int idx = 0; idx < vol; idx++) {
				if (!s.palette[s.data[idx]].isAir()) {
					continue;
				}
				int x = s.xOf(idx), y = s.yOf(idx), z = s.zOf(idx);
				mp.set(origin.getX() + wx(x, z), origin.getY() + y, origin.getZ() + wz(x, z));
				extra.set(idx, level.isLoaded(mp) && !level.getBlockState(mp).isAir() && !level.getBlockState(mp).canBeReplaced());
			}
			version++;
		}
	}

	public int count(byte st) {
		int n = 0;
		for (byte b : status) {
			if (b == st) {
				n++;
			}
		}
		return n;
	}

	/** Status of the schematic block at a volume index, or -1 if the schematic has air there. */
	public int statusOf(int idx) {
		int e = java.util.Arrays.binarySearch(s.solid, idx);
		return e < 0 ? -1 : status[e];
	}
}
