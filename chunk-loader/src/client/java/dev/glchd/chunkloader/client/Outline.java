package dev.glchd.chunkloader.client;

import dev.glchd.chunkloader.net.Payloads;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.client.Minecraft;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.util.ARGB;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;

/** Faint outline around the outer edge of the kept chunks near you (only where a kept chunk meets a normal one). */
public final class Outline {
	private static final int RANGE = 10;
	private static final int COLOR = ARGB.colorFromFloat(0.55F, 0.35F, 0.95F, 0.55F);
	private static final int COLOR_HERE = ARGB.colorFromFloat(0.8F, 1.0F, 0.85F, 0.3F);
	private static int cachedVersion = -1;
	private static LongOpenHashSet set = new LongOpenHashSet();
	/** Lines drawn last frame (tests read it). */
	public static volatile int lastLines;

	private Outline() {
	}

	public static void emit() {
		lastLines = 0;
		ClientCfg cfg = ClientCfg.get();
		Minecraft mc = Minecraft.getInstance();
		Payloads.State st = Link.state;
		if (!cfg.enabled || !cfg.outline || st == null || mc.level == null) {
			return;
		}
		Entity cam = mc.getCameraEntity();
		if (cam == null || !mc.level.dimension().identifier().toString().equals(st.dimension())) {
			return;
		}
		if (cachedVersion != Link.version) {
			cachedVersion = Link.version;
			set = new LongOpenHashSet(st.chunks());
		}
		ChunkPos cc = cam.chunkPosition();
		double y0 = Math.max(mc.level.getMinY(), Math.floor(cam.getY()) - 24);
		double y1 = Math.min(mc.level.getMaxY() + 1, y0 + 64);
		double ym = (y0 + y1) / 2;
		int lines = 0;
		for (int dx = -RANGE; dx <= RANGE; dx++) {
			for (int dz = -RANGE; dz <= RANGE; dz++) {
				int cx = cc.x() + dx, cz = cc.z() + dz;
				if (!set.contains(ChunkPos.pack(cx, cz))) {
					continue;
				}
				int color = dx == 0 && dz == 0 ? COLOR_HERE : COLOR;
				double minX = cx * 16.0, minZ = cz * 16.0, maxX = minX + 16, maxZ = minZ + 16;
				if (!set.contains(ChunkPos.pack(cx, cz - 1))) {
					lines += edge(minX, minZ, maxX, minZ, y0, ym, y1, color);
				}
				if (!set.contains(ChunkPos.pack(cx, cz + 1))) {
					lines += edge(minX, maxZ, maxX, maxZ, y0, ym, y1, color);
				}
				if (!set.contains(ChunkPos.pack(cx - 1, cz))) {
					lines += edge(minX, minZ, minX, maxZ, y0, ym, y1, color);
				}
				if (!set.contains(ChunkPos.pack(cx + 1, cz))) {
					lines += edge(maxX, minZ, maxX, maxZ, y0, ym, y1, color);
				}
			}
		}
		lastLines = lines;
	}

	private static int edge(double x1, double z1, double x2, double z2, double y0, double ym, double y1, int color) {
		Gizmos.line(new Vec3(x1, y0, z1), new Vec3(x1, y1, z1), color, 2.0F);
		Gizmos.line(new Vec3(x2, y0, z2), new Vec3(x2, y1, z2), color, 2.0F);
		Gizmos.line(new Vec3(x1, y0, z1), new Vec3(x2, y0, z2), color, 1.5F);
		Gizmos.line(new Vec3(x1, ym, z1), new Vec3(x2, ym, z2), color, 1.0F);
		Gizmos.line(new Vec3(x1, y1, z1), new Vec3(x2, y1, z2), color, 1.5F);
		return 5;
	}
}
