package dev.glchd.fullchunkrender;

import dev.glchd.fullchunkrender.mixin.vanilla.LevelExtractorAccessor;
import dev.glchd.fullchunkrender.mixin.vanilla.ViewAreaAccessor;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongList;
import net.minecraft.client.Minecraft;
import net.minecraft.client.SectionUpdateTracker;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.ViewArea;
import net.minecraft.client.renderer.chunk.CompiledSectionMesh;
import net.minecraft.client.renderer.chunk.RenderRegionCache;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ChunkTrackingView;

/**
 * Vanilla renderer. Vanilla only compiles sections in its visible list (camera flood-fill + frustum), so sections in
 * caves and deep under the surface stay uncompiled until the moment they come into view: that is the pop-in. Here,
 * after vanilla queued its visible sections, the remaining dirty sections in render distance are compiled in the
 * background, nearest first. Drawing still uses only vanilla's visible list, so nothing hidden is drawn.
 */
public final class VanillaBackend implements SectionBackend {
	private final Candidates candidates = new Candidates();
	private final Long2IntOpenHashMap strikes = new Long2IntOpenHashMap();
	private long frame;

	@Override
	public String name() {
		return "vanilla";
	}

	private static SectionRenderDispatcher.RenderSection section(long node) {
		ViewArea va = Minecraft.getInstance().levelRenderer.viewArea();
		if (va == null) {
			return null;
		}
		SectionRenderDispatcher.RenderSection rs = ((ViewAreaAccessor) va).fcr$getRenderSection(node);
		return rs != null && rs.getSectionNode() == node ? rs : null;
	}

	@Override
	public int state(long node) {
		SectionRenderDispatcher.RenderSection rs = section(node);
		if (rs == null) {
			return -1;
		}
		return rs.sectionMesh.get() != CompiledSectionMesh.UNCOMPILED ? 1 : 0;
	}

	private static SectionUpdateTracker tracker() {
		return ((LevelExtractorAccessor) Minecraft.getInstance().levelExtractor).fcr$tracker();
	}

	/** Called every frame from LevelExtractor.extract, right after vanilla queued its visible sections. */
	public void afterVisibleSectionUpdates(SectionUpdateTracker tracker, ClientLevel level) {
		frame++;
		if (!FullChunkRender.buildHiddenActive() || tracker == null || level == null) {
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		ViewArea va = mc.levelRenderer.viewArea();
		SectionRenderDispatcher dispatcher = mc.levelRenderer.sectionRenderDispatcher();
		if (va == null || dispatcher == null) {
			return;
		}
		FcrConfig c = FcrConfig.get();
		int budget = c.buildsPerFrame;
		// keep the compile queue short, so visible sections are never stuck behind hidden ones
		int room = Math.max(0, budget * 2 - dispatcher.getCompileQueueSize());
		if (room == 0) {
			return;
		}
		if (!candidates.hasNext() && frame - candidates.lastScanFrame >= 10) {
			scan(tracker, level, va, c.hiddenScope);
			candidates.lastScanFrame = frame;
		}
		RenderRegionCache cache = null;
		int started = 0;
		while (started < Math.min(budget, room) && candidates.hasNext()) {
			long node = candidates.next();
			SectionUpdateTracker.SectionDirtyState dirty = tracker.getDirtyState(node);
			SectionRenderDispatcher.RenderSection rs = section(node);
			if (dirty == null || rs == null || !dirty.isDirty()) {
				continue;
			}
			if (rs.sectionMesh.get() == CompiledSectionMesh.UNCOMPILED && !tracker.hasAllNeighbors(level, node)) {
				continue;
			}
			if (cache == null) {
				cache = new RenderRegionCache();
			}
			rs.compileAsync(cache.createRegion(level, node));
			dirty.setNotDirty();
			started++;
		}
		Stats.extraBuilds += started;
		Stats.hookFrames++;
	}

	private void scan(SectionUpdateTracker tracker, ClientLevel level, ViewArea va, int scope) {
		candidates.clear();
		SectionPos cam = va.getCameraSectionPos();
		int rd = va.getViewDistance();
		int minY = va.minSectionY(), maxY = scope == 0 ? Math.min(-1, va.maxSectionY()) : va.maxSectionY();
		for (int dx = -rd; dx <= rd; dx++) {
			for (int dz = -rd; dz <= rd; dz++) {
				int x = cam.x() + dx, z = cam.z() + dz;
				if (!ChunkTrackingView.isInViewDistance(cam.x(), cam.z(), rd, x, z) || !level.getChunkSource().hasChunk(x, z)) {
					continue;
				}
				for (int y = minY; y <= maxY; y++) {
					long node = SectionPos.asLong(x, y, z);
					SectionUpdateTracker.SectionDirtyState dirty = tracker.getDirtyState(node);
					if (dirty != null && dirty.isDirty()) {
						float ddy = (y - cam.y()) * 1f;
						candidates.add(node, dx * dx + dz * dz + ddy * ddy);
					}
				}
			}
		}
		candidates.sort();
	}

	@Override
	public void repair(LongList pending) {
		SectionUpdateTracker tracker = tracker();
		SectionRenderDispatcher dispatcher = Minecraft.getInstance().levelRenderer.sectionRenderDispatcher();
		if (tracker == null || dispatcher == null) {
			strikes.clear();
			return;
		}
		Long2IntOpenHashMap next = new Long2IntOpenHashMap();
		boolean idle = dispatcher.getCompileQueueSize() == 0;
		for (int i = 0; i < pending.size(); i++) {
			long node = pending.getLong(i);
			SectionUpdateTracker.SectionDirtyState dirty = tracker.getDirtyState(node);
			SectionRenderDispatcher.RenderSection rs = section(node);
			if (dirty == null || rs == null || dirty.isDirty() || rs.sectionMesh.get() != CompiledSectionMesh.UNCOMPILED) {
				continue;
			}
			// uncompiled, not queued: if it stays like that for 3 checks while the builder is idle, queue it again
			int s = strikes.get(node) + 1;
			if (s >= 3 && idle) {
				dirty.setDirty(false);
				Stats.repaired++;
			} else {
				next.put(node, s);
			}
		}
		strikes.clear();
		strikes.putAll(next);
	}
}
