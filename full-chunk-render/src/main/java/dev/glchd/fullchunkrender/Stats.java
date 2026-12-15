package dev.glchd.fullchunkrender;

import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongList;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ChunkTrackingView;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.status.ChunkStatus;

/**
 * Counts, twice a second, every non-empty section in render distance whose chunk and 8 neighbours are loaded on the
 * client (a section can only be meshed when its neighbours are there), and how many of them have a mesh.
 */
public final class Stats {
	private Stats() {
	}

	public static volatile int total, built, deepTotal, deepBuilt, chunks, edgeChunks, missingChunks;
	public static long extraBuilds, repaired, hookFrames, scans;
	public static int fullHeightOverrides;
	private static LongArrayList pending = new LongArrayList();

	public static void reset() {
		total = built = deepTotal = deepBuilt = chunks = edgeChunks = missingChunks = 0;
		pending = new LongArrayList();
	}

	public static LongList pendingNodes() {
		return pending;
	}

	public static int pendingCount() {
		return total - built;
	}

	public static void scan(Minecraft mc) {
		ClientLevel level = mc.level;
		if (level == null || mc.player == null) {
			reset();
			return;
		}
		SectionBackend b = Backends.get();
		int rd = mc.options.getEffectiveRenderDistance();
		SectionPos cam = SectionPos.of(mc.gameRenderer.mainCamera().position());
		int cx = cam.x(), cz = cam.z();
		int minS = level.getMinSectionY(), maxS = level.getMaxSectionY();
		int t = 0, bu = 0, dt = 0, db = 0, ch = 0, edge = 0, miss = 0;
		LongArrayList pend = new LongArrayList();
		for (int dx = -rd; dx <= rd; dx++) {
			for (int dz = -rd; dz <= rd; dz++) {
				int x = cx + dx, z = cz + dz;
				if (!ChunkTrackingView.isInViewDistance(cx, cz, rd, x, z)) {
					continue;
				}
				LevelChunk chunk = level.getChunkSource().getChunk(x, z, ChunkStatus.FULL, false);
				if (chunk == null) {
					miss++;
					continue;
				}
				if (!neighboursReady(level, x, z)) {
					edge++;
					continue;
				}
				ch++;
				LevelChunkSection[] secs = chunk.getSections();
				for (int sy = minS; sy <= maxS; sy++) {
					int idx = level.getSectionIndexFromSectionY(sy);
					if (idx < 0 || idx >= secs.length || secs[idx].hasOnlyAir()) {
						continue;
					}
					long node = SectionPos.asLong(x, sy, z);
					int st = b.state(node);
					t++;
					boolean deep = sy < 0;
					if (deep) {
						dt++;
					}
					if (st == 1) {
						bu++;
						if (deep) {
							db++;
						}
					} else {
						pend.add(node);
					}
				}
			}
		}
		total = t;
		built = bu;
		deepTotal = dt;
		deepBuilt = db;
		chunks = ch;
		edgeChunks = edge;
		missingChunks = miss;
		pending = pend;
		scans++;
	}

	static boolean neighboursReady(ClientLevel level, int x, int z) {
		for (int ox = -1; ox <= 1; ox++) {
			for (int oz = -1; oz <= 1; oz++) {
				if (ox == 0 && oz == 0) {
					continue;
				}
				if (level.getChunkSource().getChunk(x + ox, z + oz, ChunkStatus.FULL, false) == null
					|| !level.getLightEngine().lightOnInColumn(SectionPos.getZeroNode(x + ox, z + oz))) {
					return false;
				}
			}
		}
		return true;
	}

	public static String pct(int a, int b) {
		return b == 0 ? "100%" : (int) Math.floor(a * 100.0 / b) + "%";
	}
}
