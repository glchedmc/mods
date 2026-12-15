package dev.glchd.fullchunkrender.sodium;

import dev.glchd.fullchunkrender.Candidates;
import dev.glchd.fullchunkrender.FcrConfig;
import dev.glchd.fullchunkrender.FullChunkRender;
import dev.glchd.fullchunkrender.SectionBackend;
import dev.glchd.fullchunkrender.Stats;
import dev.glchd.fullchunkrender.mixin.sodium.SodiumWorldRendererAccessor;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongList;
import net.caffeinemc.mods.sodium.client.SodiumClientMod;
import net.caffeinemc.mods.sodium.client.render.SodiumWorldRenderer;
import net.caffeinemc.mods.sodium.client.render.chunk.DeferMode;
import net.caffeinemc.mods.sodium.client.render.chunk.RenderSection;
import net.caffeinemc.mods.sodium.client.render.chunk.RenderSectionManager;
import net.caffeinemc.mods.sodium.client.render.chunk.storage.SectionStorage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ChunkTrackingView;
import org.joml.Vector3dc;

/**
 * Sodium renderer. Sodium also only schedules builds for sections its occlusion culler reaches, so hidden sections
 * keep a pending "initial build" until they come into view. After Sodium submitted its own work for the frame, the
 * remaining pending builds in render distance are submitted nearest first, within Sodium's own per-frame time and
 * upload budgets. Sodium still draws only what its culler says is visible.
 */
public final class SodiumBackend implements SectionBackend {
	public static final int REBUILD = 2, INITIAL_BUILD = 8;
	private static final Candidates CANDIDATES = new Candidates();
	private static long frame;
	private final Long2IntOpenHashMap strikes = new Long2IntOpenHashMap();

	@Override
	public String name() {
		return "sodium";
	}

	static RenderSectionManager manager() {
		SodiumWorldRenderer r = SodiumWorldRenderer.instanceNullable();
		return r == null ? null : ((SodiumWorldRendererAccessor) r).fcr$manager();
	}

	static SectionStorage storage() {
		RenderSectionManager m = manager();
		return m == null ? null : ((SodiumManagerAccess) m).fcr$sections();
	}

	@Override
	public int state(long node) {
		SectionStorage s = storage();
		if (s == null) {
			return -1;
		}
		RenderSection rs = s.getConsistent(node);
		if (rs == null) {
			return -1;
		}
		return rs.isBuilt() ? 1 : 0;
	}

	/** True when this frame's extra builds may run. */
	public static boolean active() {
		return FullChunkRender.buildHiddenActive();
	}

	/** Next candidate section node, rescanning when the list ran out (at most every 10 frames). */
	public static boolean prepare(SectionStorage sections, Vector3dc cam, ClientLevel level) {
		frame++;
		Stats.hookFrames++;
		if (!CANDIDATES.hasNext() && frame - CANDIDATES.lastScanFrame >= 10 && cam != null && level != null) {
			CANDIDATES.lastScanFrame = frame;
			CANDIDATES.clear();
			int scope = FcrConfig.get().hiddenScope;
			int rd = Minecraft.getInstance().options.getEffectiveRenderDistance();
			int cx = SectionPos.blockToSectionCoord(cam.x()), cy = SectionPos.blockToSectionCoord(cam.y()), cz = SectionPos.blockToSectionCoord(cam.z());
			int minY = level.getMinSectionY(), maxY = scope == 0 ? Math.min(-1, level.getMaxSectionY()) : level.getMaxSectionY();
			for (int dx = -rd; dx <= rd; dx++) {
				for (int dz = -rd; dz <= rd; dz++) {
					int x = cx + dx, z = cz + dz;
					if (!ChunkTrackingView.isInViewDistance(cx, cz, rd, x, z)) {
						continue;
					}
					for (int y = minY; y <= maxY; y++) {
						RenderSection rs = sections.getConsistent(SectionPos.asLong(x, y, z));
						if (rs != null && !rs.isDisposed() && (rs.getPendingUpdate() & (REBUILD | INITIAL_BUILD)) != 0) {
							float ddy = y - cy;
							CANDIDATES.add(SectionPos.asLong(x, y, z), dx * dx + dz * dz + ddy * ddy);
						}
					}
				}
			}
			CANDIDATES.sort();
		}
		return CANDIDATES.hasNext();
	}

	public static long nextCandidate() {
		return CANDIDATES.hasNext() ? CANDIDATES.next() : Long.MIN_VALUE;
	}

	@Override
	public void repair(LongList pending) {
		SectionStorage s = storage();
		if (s == null) {
			strikes.clear();
			return;
		}
		Long2IntOpenHashMap next = new Long2IntOpenHashMap();
		for (int i = 0; i < pending.size(); i++) {
			long node = pending.getLong(i);
			RenderSection rs = s.getConsistent(node);
			if (rs == null || rs.isDisposed() || rs.isBuilt() || rs.getPendingUpdate() != 0) {
				continue;
			}
			int k = strikes.get(node) + 1;
			if (k >= 3) {
				rs.setPendingUpdate(INITIAL_BUILD, System.nanoTime());
				Stats.repaired++;
			} else {
				next.put(node, k);
			}
		}
		strikes.clear();
		strikes.putAll(next);
	}

	public static void setInstantNearby(boolean on) {
		FcrConfig c = FcrConfig.get();
		var perf = SodiumClientMod.options().performance;
		if (on) {
			if (perf.chunkBuildDeferMode != DeferMode.ZERO_FRAMES) {
				c.prevSodiumDefer = perf.chunkBuildDeferMode.name();
				perf.chunkBuildDeferMode = DeferMode.ZERO_FRAMES;
			}
		} else if (!c.prevSodiumDefer.isEmpty()) {
			try {
				perf.chunkBuildDeferMode = DeferMode.valueOf(c.prevSodiumDefer);
			} catch (IllegalArgumentException e) {
				perf.chunkBuildDeferMode = DeferMode.ONE_FRAME;
			}
			c.prevSodiumDefer = "";
		}
	}

	public static String deferMode() {
		return SodiumClientMod.options().performance.chunkBuildDeferMode.name().toLowerCase(java.util.Locale.ROOT);
	}

	public static boolean fullHeight() {
		FcrConfig c = FcrConfig.get();
		return c.enabled && c.fullHeight;
	}
}
