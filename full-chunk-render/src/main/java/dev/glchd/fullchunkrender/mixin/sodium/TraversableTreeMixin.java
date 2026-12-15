package dev.glchd.fullchunkrender.mixin.sodium;

import dev.glchd.fullchunkrender.sodium.SodiumBackend;
import net.caffeinemc.mods.sodium.client.render.chunk.tree.TraversableTree;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Same vertical limit in Sodium's render list tree (cylindrical fog mode only; spherical fog is left alone). */
@Mixin(value = TraversableTree.class, remap = false)
public abstract class TraversableTreeMixin {
	@Shadow
	private boolean isSphericalDistance;

	@Inject(method = "isWithinDistance", at = @At("HEAD"), cancellable = true)
	private void fcr$fullHeight(float dx, float dy, float dz, float distanceLimit, CallbackInfoReturnable<Boolean> cir) {
		if (!this.isSphericalDistance && SodiumBackend.fullHeight()) {
			cir.setReturnValue(dx * dx + dz * dz < distanceLimit * distanceLimit);
		}
	}
}
