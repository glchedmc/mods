package dev.glchd.fullchunkrender.mixin.sodium;

import dev.glchd.fullchunkrender.Stats;
import dev.glchd.fullchunkrender.sodium.SodiumBackend;
import net.caffeinemc.mods.sodium.client.render.chunk.occlusion.OcclusionCuller;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Sodium's culler stops at render distance vertically too; keep the horizontal limit only (visibility rules unchanged). */
@Mixin(value = OcclusionCuller.class, remap = false)
public abstract class OcclusionCullerMixin {
	@Inject(method = "isWithinCylinderDistance", at = @At("HEAD"), cancellable = true)
	private static void fcr$fullHeight(float xzThreshold, float yThreshold, float maxDistance, CallbackInfoReturnable<Boolean> cir) {
		if (SodiumBackend.fullHeight()) {
			if (yThreshold >= maxDistance) {
				Stats.fullHeightOverrides++;
			}
			cir.setReturnValue(xzThreshold < maxDistance * maxDistance);
		}
	}
}
