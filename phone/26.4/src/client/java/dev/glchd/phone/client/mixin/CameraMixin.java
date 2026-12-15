package dev.glchd.phone.client.mixin;

import dev.glchd.phone.client.SelfieCam;
import net.minecraft.client.Camera;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Camera.class)
public abstract class CameraMixin {
	@Shadow
	protected abstract void setRotation(float yRot, float xRot);

	@Shadow
	protected abstract void setPosition(double x, double y, double z);

	@Inject(method = "alignWithEntity", at = @At("RETURN"))
	private void phone$pose(float partialTicks, CallbackInfo ci) {
		if (SelfieCam.active && SelfieCam.hasPose()) {
			this.setRotation(SelfieCam.yaw, SelfieCam.pitch);
			this.setPosition(SelfieCam.x, SelfieCam.y, SelfieCam.z);
		}
	}

	@Inject(method = "calculateFov", at = @At("RETURN"), cancellable = true)
	private void phone$fov(float partialTicks, CallbackInfoReturnable<Float> cir) {
		if (SelfieCam.active && SelfieCam.hasPose()) {
			cir.setReturnValue(SelfieCam.fov);
		}
	}
}
