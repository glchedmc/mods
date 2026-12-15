package dev.glchd.schematicbuilder;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.HashSet;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

/**
 * Smart snap: the ghost follows the crosshair and sits on the surface you look at.
 * Floor: the lowest solid layer sits on the highest ground block under the footprint. Wall: flush against the face.
 * Ceiling: the highest solid layer hangs just below. Scroll or [ ] turn it, a click locks it where it is.
 */
public final class SmartSnap {
	/** Snap is on: the placement follows the crosshair. */
	public static boolean on;
	/** What the last update snapped to: "floor", "wall", "ceiling" or "" (nothing in reach). */
	public static String surface = "";

	private static boolean lbDown, rbDown;
	private static double scrollAcc;

	// footprint of the solid blocks, relative to the placement origin, cached per placement / rotation / mirror
	private static Placement cachedFor;
	private static int cachedRot = -1, cachedMir = -1, cachedSolid = -1;
	private static int minX, maxX, minZ, maxZ, minY, maxY;
	private static int[] baseCols = new int[0]; // x,z pairs of the lowest solid layer
	private static int[] topCols = new int[0]; // x,z pairs of the highest solid layer

	private SmartSnap() {
	}

	public static boolean active() {
		Minecraft mc = Minecraft.getInstance();
		return on && SchematicBuilderMod.placement != null && mc.player != null && mc.level != null && mc.gui.screen() == null && BuilderConfig.get().enabled;
	}

	public static void toggle() {
		if (on) {
			off("Smart snap off. The ghost stays where it is");
			return;
		}
		if (SchematicBuilderMod.placement == null) {
			SchematicBuilderMod.message("Load a schematic first (open the menu)", 0xFFD24A);
			return;
		}
		on = true;
		surface = "";
		scrollAcc = 0;
		SchematicBuilderMod.placement.visible = true;
		SchematicBuilderMod.message("Smart snap on: aim at a surface, scroll or [ ] to turn, click to lock", 0x4FC3F7);
	}

	public static void off(String msg) {
		on = false;
		surface = "";
		SchematicBuilderMod.savePlacement();
		if (msg != null) {
			SchematicBuilderMod.message(msg, 0x7DDC9A);
		}
	}

	/** A click while snapping locks the position. Returns true when the click was used up. */
	public static boolean consumeClick() {
		if (!active()) {
			return false;
		}
		Placement p = SchematicBuilderMod.placement;
		off("Locked at " + Selection.pos(p.origin()) + ". Smart snap is off");
		return true;
	}

	/** Scroll while snapping turns the schematic. Returns true when the scroll was used up. */
	public static boolean scroll(double dy) {
		if (!active()) {
			scrollAcc = 0;
			return false;
		}
		scrollAcc += dy;
		if (Math.abs(scrollAcc) >= 1.0 || Math.abs(dy) >= 0.5) {
			rotate(scrollAcc > 0 ? 1 : -1);
			scrollAcc = 0;
		}
		return true;
	}

	public static void rotate(int dir) {
		Placement p = SchematicBuilderMod.placement;
		if (p == null) {
			return;
		}
		p.setRotation(p.rotation().getRotated(dir >= 0 ? Rotation.CLOCKWISE_90 : Rotation.COUNTERCLOCKWISE_90));
		p.markAllMissing();
		update(Minecraft.getInstance());
	}

	/** Client tick. */
	public static void tick(Minecraft mc) {
		if (!on) {
			return;
		}
		if (!active()) {
			lbDown = rbDown = false;
			return;
		}
		boolean l = InputConstants.isKeyDown(InputConstants.KEY_LBRACKET);
		boolean r = InputConstants.isKeyDown(InputConstants.KEY_RBRACKET);
		if (l && !lbDown) {
			rotate(-1);
		}
		if (r && !rbDown) {
			rotate(1);
		}
		lbDown = l;
		rbDown = r;
		update(mc);
	}

	private static void measure(Placement p) {
		int rot = p.rotation().ordinal(), mir = p.mirror().ordinal();
		if (cachedFor == p && cachedRot == rot && cachedMir == mir && cachedSolid == p.s.solid.length) {
			return;
		}
		cachedFor = p;
		cachedRot = rot;
		cachedMir = mir;
		cachedSolid = p.s.solid.length;
		int x0 = Integer.MAX_VALUE, x1 = Integer.MIN_VALUE, z0 = Integer.MAX_VALUE, z1 = Integer.MIN_VALUE, y0 = Integer.MAX_VALUE, y1 = Integer.MIN_VALUE;
		for (int idx : p.s.solid) {
			int x = p.wx(p.s.xOf(idx), p.s.zOf(idx)), z = p.wz(p.s.xOf(idx), p.s.zOf(idx)), y = p.s.yOf(idx);
			x0 = Math.min(x0, x);
			x1 = Math.max(x1, x);
			z0 = Math.min(z0, z);
			z1 = Math.max(z1, z);
			y0 = Math.min(y0, y);
			y1 = Math.max(y1, y);
		}
		if (x0 == Integer.MAX_VALUE) {
			x0 = 0;
			x1 = p.sizeX() - 1;
			z0 = 0;
			z1 = p.sizeZ() - 1;
			y0 = 0;
			y1 = p.sizeY() - 1;
		}
		minX = x0;
		maxX = x1;
		minZ = z0;
		maxZ = z1;
		minY = y0;
		maxY = y1;
		Set<Long> base = new HashSet<>(), top = new HashSet<>();
		for (int idx : p.s.solid) {
			int y = p.s.yOf(idx);
			if (y == y0 || y == y1) {
				long key = ((long) p.wx(p.s.xOf(idx), p.s.zOf(idx)) << 32) | (p.wz(p.s.xOf(idx), p.s.zOf(idx)) & 0xFFFFFFFFL);
				if (y == y0) {
					base.add(key);
				}
				if (y == y1) {
					top.add(key);
				}
			}
		}
		baseCols = cols(base);
		topCols = cols(top);
	}

	/** At most about 1500 columns are sampled so a huge floor does not slow the tick. */
	private static int[] cols(Set<Long> set) {
		int stride = Math.max(1, set.size() / 1500);
		int[] out = new int[(set.size() / stride + 1) * 2];
		int n = 0, i = 0;
		for (long k : set) {
			if (i++ % stride == 0) {
				out[n++] = (int) (k >> 32);
				out[n++] = (int) k;
			}
		}
		return java.util.Arrays.copyOf(out, n);
	}

	private static boolean isGround(Level level, BlockPos pos) {
		BlockState st = level.getBlockState(pos);
		return !st.isAir() && !st.is(BlockTags.LEAVES) && !st.getCollisionShape(level, pos).isEmpty();
	}

	/** Moves the placement onto the surface under the crosshair. */
	public static void update(Minecraft mc) {
		Placement p = SchematicBuilderMod.placement;
		if (p == null || mc.player == null || mc.level == null || p.s.solid.length == 0) {
			return;
		}
		HitResult hr = mc.player.pick(BuilderConfig.get().wandReach, 1.0f, false);
		if (!(hr instanceof BlockHitResult bh) || hr.getType() != HitResult.Type.BLOCK) {
			surface = "";
			return;
		}
		measure(p);
		Level level = mc.level;
		BlockPos hit = bh.getBlockPos();
		Direction face = bh.getDirection();
		int hx = hit.getX(), hy = hit.getY(), hz = hit.getZ();
		int cx = (minX + maxX) / 2, cz = (minZ + maxZ) / 2;
		int ox, oy, oz;
		if (face == Direction.UP) {
			surface = "floor";
			ox = hx - cx;
			oz = hz - cz;
			int ground = hy;
			for (int i = 0; i < baseCols.length; i += 2) {
				int wx = ox + baseCols[i], wz = oz + baseCols[i + 1];
				for (int y = hy + 6; y > ground; y--) {
					BlockPos q = new BlockPos(wx, y, wz);
					if (level.isLoaded(q) && isGround(level, q)) {
						ground = y;
						break;
					}
				}
			}
			oy = ground + 1 - minY;
		} else if (face == Direction.DOWN) {
			surface = "ceiling";
			ox = hx - cx;
			oz = hz - cz;
			int bottom = hy;
			for (int i = 0; i < topCols.length; i += 2) {
				int wx = ox + topCols[i], wz = oz + topCols[i + 1];
				for (int y = hy - 6; y < bottom; y++) {
					BlockPos q = new BlockPos(wx, y, wz);
					if (level.isLoaded(q) && isGround(level, q)) {
						bottom = y;
						break;
					}
				}
			}
			oy = bottom - 1 - maxY;
		} else {
			surface = "wall";
			oy = hy - minY;
			ox = hx - cx;
			oz = hz - cz;
			switch (face) {
				case EAST -> ox = hx + 1 - minX;
				case WEST -> ox = hx - 1 - maxX;
				case SOUTH -> oz = hz + 1 - minZ;
				default -> oz = hz - 1 - maxZ;
			}
		}
		BlockPos o = new BlockPos(ox, oy, oz);
		if (!o.equals(p.origin())) {
			p.snapTo(o);
		}
	}
}
