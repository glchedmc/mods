package dev.glchd.replaystudio.replay;

import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;

/** Render-state slot for a ghost's keyframed limb pose: [mask, 18 radians]. */
public final class PoseKey {
	public static final RenderStateDataKey<float[]> KEY = RenderStateDataKey.create(() -> "replaystudio:pose");

	private PoseKey() {
	}
}
