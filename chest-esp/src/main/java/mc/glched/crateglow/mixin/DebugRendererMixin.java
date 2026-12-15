package mc.glched.crateglow.mixin;

import mc.glched.crateglow.CrateGlowRenderer;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.debug.DebugRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Runs while the per-frame GizmoCollector is still active, and before
 * LevelExtractor drains gizmos for this frame's render.
 */
@Mixin(DebugRenderer.class)
public class DebugRendererMixin {
	@Inject(method = "emitGizmos", at = @At("RETURN"))
	private void crateGlow$emitStorageOutlines(Frustum frustum, double camX, double camY, double camZ, float partialTick, CallbackInfo ci) {
		CrateGlowRenderer.emit(camX, camY, camZ);
	}
}
