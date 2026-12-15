package dev.glchd.phone.client;

import com.mojang.blaze3d.pipeline.RenderTarget;

/** Duck interface implemented by the GameRenderer mixin so the selfie pass can swap the main render target. */
public interface TargetSwap {
	RenderTarget phone$getTarget();

	void phone$setTarget(RenderTarget target);
}
