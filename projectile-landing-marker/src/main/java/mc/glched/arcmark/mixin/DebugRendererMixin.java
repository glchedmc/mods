package mc.glched.arcmark.mixin;

import mc.glched.arcmark.ArcMarkRenderer;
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
	private void arcMark$emitLandingMarkers(Frustum frustum, double camX, double camY, double camZ, float partialTick, CallbackInfo ci) {
		ArcMarkRenderer.emit(partialTick);
	}
}
