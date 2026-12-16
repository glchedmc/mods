package dev.glchd.laptop.client;

import com.mojang.blaze3d.pipeline.RenderTarget;

/** GameRendererMixin: swap the main render target for the FaceTime camera pass. */
public interface TargetSwap {
	RenderTarget laptop$getTarget();

	void laptop$setTarget(RenderTarget target);
}
