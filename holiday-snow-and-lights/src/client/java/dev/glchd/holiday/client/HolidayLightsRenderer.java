package dev.glchd.holiday.client;

import dev.glchd.holiday.core.HolidayConfig;
import dev.glchd.holiday.core.HolidayMath;
import dev.glchd.holiday.core.HolidayMath.Target;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

/** Scans nearby loaded blocks (cached, rescanned every few seconds or when you move) and draws twinkling holiday bulbs with gizmos. */
public final class HolidayLightsRenderer {
	private record Bulb(int x, int y, int z, double bx, double by, double bz, Target t) {
	}

	private static final List<Bulb> BULBS = new ArrayList<>();
	private static final int MAX_BULBS = 2500;
	private static int ticksSinceScan = 1000;
	private static BlockPos lastCenter = BlockPos.ZERO;
	private static int lastRadius = -1;
	private static double lastDensity = -1;
	private static int lastMask = -1;
	private static Level lastLevel;

	private HolidayLightsRenderer() {
	}

	static void tick(Minecraft mc) {
		HolidayConfig c = HolidayConfigStore.get();
		if (!c.enabled || !c.lights || mc.level == null || mc.player == null) {
			BULBS.clear();
			ticksSinceScan = 1000;
			return;
		}
		ticksSinceScan++;
		BlockPos center = mc.player.blockPosition();
		int mask = mask(c);
		boolean moved = center.distSqr(lastCenter) > 36;
		if (mc.level != lastLevel || c.lightsRadius != lastRadius || c.lightsDensity != lastDensity || mask != lastMask
			|| (ticksSinceScan >= 40 && moved) || ticksSinceScan >= 200) {
			scan(mc.level, center, c, mask);
		}
	}

	private static int mask(HolidayConfig c) {
		return (c.lightsOnLeaves ? 1 : 0) | (c.lightsOnLanterns ? 2 : 0) | (c.lightsOnFences ? 4 : 0) | (c.lightsOnLogs ? 8 : 0);
	}

	private static void scan(Level level, BlockPos center, HolidayConfig c, int mask) {
		BULBS.clear();
		ticksSinceScan = 0;
		lastCenter = center;
		lastRadius = c.lightsRadius;
		lastDensity = c.lightsDensity;
		lastMask = mask;
		lastLevel = level;
		int r = c.lightsRadius;
		int vr = Math.min(r, 20);
		BlockPos.MutableBlockPos mp = new BlockPos.MutableBlockPos();
		for (int dx = -r; dx <= r && BULBS.size() < MAX_BULBS; dx++) {
			for (int dz = -r; dz <= r && BULBS.size() < MAX_BULBS; dz++) {
				if (dx * dx + dz * dz > r * r) {
					continue;
				}
				int x = center.getX() + dx, z = center.getZ() + dz;
				if (!level.hasChunk(x >> 4, z >> 4)) {
					continue;
				}
				for (int dy = -vr; dy <= vr; dy++) {
					int y = center.getY() + dy;
					mp.set(x, y, z);
					BlockState s = level.getBlockState(mp);
					if (s.isAir()) {
						continue;
					}
					Target t = classify(s, mask);
					if (t == null) {
						continue;
					}
					if ((t == Target.LEAVES || t == Target.LOG) && !exposed(level, mp)) {
						continue;
					}
					if (!HolidayMath.hasBulb(x, y, z, t, c.lightsDensity)) {
						continue;
					}
					double[] o = HolidayMath.bulbOffset(x, y, z, t);
					BULBS.add(new Bulb(x, y, z, x + o[0], y + o[1], z + o[2], t));
					if (BULBS.size() >= MAX_BULBS) {
						break;
					}
				}
			}
		}
	}

	private static Target classify(BlockState s, int mask) {
		if ((mask & 1) != 0 && s.is(Blocks.SPRUCE_LEAVES)) {
			return Target.LEAVES;
		}
		if ((mask & 2) != 0 && (s.is(Blocks.LANTERN) || s.is(Blocks.SOUL_LANTERN))) {
			return Target.LANTERN;
		}
		if ((mask & 4) != 0 && s.is(BlockTags.FENCES)) {
			return Target.FENCE;
		}
		if ((mask & 8) != 0 && (s.is(Blocks.SPRUCE_LOG) || s.is(Blocks.SPRUCE_WOOD))) {
			return Target.LOG;
		}
		return null;
	}

	private static boolean exposed(Level level, BlockPos p) {
		BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
		int[][] dirs = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
		for (int[] d : dirs) {
			m.set(p.getX() + d[0], p.getY() + d[1], p.getZ() + d[2]);
			BlockState n = level.getBlockState(m);
			if (n.isAir() || !n.canOcclude()) {
				return true;
			}
		}
		return false;
	}

	static void render() {
		HolidayConfig c = HolidayConfigStore.get();
		if (!c.enabled || !c.lights || BULBS.isEmpty()) {
			return;
		}
		int[] pal = HolidayMath.palette(c.lightPreset, new int[]{c.customColor1, c.customColor2, c.customColor3, c.customColor4});
		double time = System.nanoTime() / 1.0e9;
		for (Bulb b : BULBS) {
			int rgb = HolidayMath.bulbColor(b.x, b.y, b.z, pal) & 0xFFFFFF;
			float tw = HolidayMath.twinkle(b.x, b.y, b.z, time, c.twinkleSpeed);
			double size = b.t == Target.LANTERN ? 0.07 : 0.085;
			int fill = ((int) (255 * Math.min(1f, 0.55f + 0.45f * tw)) << 24) | rgb;
			int glow = ((int) (70 * tw) << 24) | rgb;
			Gizmos.cuboid(new AABB(b.bx - size * 2.1, b.by - size * 2.1, b.bz - size * 2.1, b.bx + size * 2.1, b.by + size * 2.1, b.bz + size * 2.1), GizmoStyle.fill(glow));
			Gizmos.cuboid(new AABB(b.bx - size, b.by - size, b.bz - size, b.bx + size, b.by + size, b.bz + size), GizmoStyle.fill(fill));
		}
	}
}
