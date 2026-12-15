package dev.glchd.fpsboost;

import it.unimi.dsi.fastutil.longs.Long2BooleanOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * "Only render what you can see": skips entities and block entities whose view from the camera is fully blocked by
 * solid, opaque blocks. Rays walk the block grid (no allocation), results are cached for 100 ms per object.
 * Chunks are already occlusion-culled by Sodium (and vanilla). If the Entity Culling mod is installed it does this
 * job better (async), so FPS Boost leaves it alone.
 */
public final class Occlusion {
	private Occlusion() {
	}

	private static final long RECHECK_NS = 100_000_000L;
	private static final Long2LongOpenHashMap CHECKED = new Long2LongOpenHashMap();
	private static final Long2BooleanOpenHashMap HIDDEN = new Long2BooleanOpenHashMap();
	private static final BlockPos.MutableBlockPos POS = new BlockPos.MutableBlockPos();
	private static ClientLevel lastLevel;

	public static boolean entityCullingModLoaded() {
		return FabricLoader.getInstance().isModLoaded("entityculling");
	}

	public static boolean active() {
		FpsConfig c = FpsConfig.get();
		return c.enabled && c.occlusion && !entityCullingModLoaded();
	}

	/** key: any stable id (entity id or block pos). Returns true if every test point is hidden behind opaque blocks. */
	public static boolean hidden(long key, Vec3 cam, double x0, double y0, double z0, double x1, double y1, double z1) {
		Minecraft mc = Minecraft.getInstance();
		ClientLevel level = mc.level;
		if (level == null) {
			return false;
		}
		if (level != lastLevel || CHECKED.size() > 20000) {
			CHECKED.clear();
			HIDDEN.clear();
			lastLevel = level;
		}
		long now = System.nanoTime();
		long at = CHECKED.getOrDefault(key, Long.MIN_VALUE);
		if (at != Long.MIN_VALUE && now - at < RECHECK_NS) {
			return HIDDEN.get(key);
		}
		boolean h = blocked(level, cam, (x0 + x1) / 2, (y0 + y1) / 2, (z0 + z1) / 2)
			&& blocked(level, cam, (x0 + x1) / 2, y1 - 0.05, (z0 + z1) / 2)
			&& blocked(level, cam, x0 + 0.05, y0 + 0.05, z0 + 0.05)
			&& blocked(level, cam, x1 - 0.05, y0 + 0.05, z1 - 0.05);
		CHECKED.put(key, now);
		HIDDEN.put(key, h);
		return h;
	}

	/** Voxel walk (Amanatides-Woo) from the camera to the point; true if an opaque full block is in between. */
	static boolean blocked(ClientLevel level, Vec3 cam, double tx, double ty, double tz) {
		double dx = tx - cam.x, dy = ty - cam.y, dz = tz - cam.z;
		double len = Math.sqrt(dx * dx + dy * dy + dz * dz);
		if (len < 1.0e-4) {
			return false;
		}
		dx /= len;
		dy /= len;
		dz /= len;
		int x = Mth.floor(cam.x), y = Mth.floor(cam.y), z = Mth.floor(cam.z);
		int ex = Mth.floor(tx), ey = Mth.floor(ty), ez = Mth.floor(tz);
		int sx = dx > 0 ? 1 : -1, sy = dy > 0 ? 1 : -1, sz = dz > 0 ? 1 : -1;
		double tdx = dx == 0 ? Double.MAX_VALUE : Math.abs(1 / dx);
		double tdy = dy == 0 ? Double.MAX_VALUE : Math.abs(1 / dy);
		double tdz = dz == 0 ? Double.MAX_VALUE : Math.abs(1 / dz);
		double tmx = dx == 0 ? Double.MAX_VALUE : ((sx > 0 ? (x + 1 - cam.x) : (cam.x - x)) * tdx);
		double tmy = dy == 0 ? Double.MAX_VALUE : ((sy > 0 ? (y + 1 - cam.y) : (cam.y - y)) * tdy);
		double tmz = dz == 0 ? Double.MAX_VALUE : ((sz > 0 ? (z + 1 - cam.z) : (cam.z - z)) * tdz);
		for (int i = 0; i < 512; i++) {
			if (tmx < tmy && tmx < tmz) {
				if (tmx > len) {
					return false;
				}
				x += sx;
				tmx += tdx;
			} else if (tmy < tmz) {
				if (tmy > len) {
					return false;
				}
				y += sy;
				tmy += tdy;
			} else {
				if (tmz > len) {
					return false;
				}
				z += sz;
				tmz += tdz;
			}
			if (x == ex && y == ey && z == ez) {
				return false;
			}
			POS.set(x, y, z);
			if (!level.isLoaded(POS)) {
				return false;
			}
			if (level.getBlockState(POS).isSolidRender()) {
				return true;
			}
		}
		return false;
	}
}
