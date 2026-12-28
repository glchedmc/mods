package dev.glchd.replaystudio.mixin;

import dev.glchd.replaystudio.replay.Playback;
import net.minecraft.client.Camera;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Replay camera: position, rotation and FOV come from the editor while a replay is open (view only). */
@Mixin(Camera.class)
public abstract class CameraMixin {
	@Shadow
	private boolean detached;

	@Shadow
	@org.spongepowered.asm.mixin.Final
	private org.joml.Quaternionf rotation;

	@Shadow
	protected abstract void setRotation(float yRot, float xRot);

	@Shadow
	protected abstract void setPosition(double x, double y, double z);

	@Inject(method = "alignWithEntity", at = @At("TAIL"))
	private void replaystudio$camera(float partialTicks, CallbackInfo ci) {
		double[] p = Playback.cameraPose();
		if (p == null) {
			p = dev.glchd.replaystudio.pov.PovCamera.cameraPose();
			if (p != null) {
				this.setRotation((float) p[3], (float) p[4]);
				this.setPosition(p[0], p[1], p[2]);
				this.detached = true;
				if (p[5] != 0) {
					this.rotation.rotateZ((float) Math.toRadians(p[5]));
				}
				return;
			}
		}
		if (p != null) {
			this.setRotation((float) p[3], (float) p[4]);
			this.setPosition(p[0], p[1], p[2]);
			this.detached = true;
		}
	}

	@Inject(method = "calculateFov", at = @At("RETURN"), cancellable = true)
	private void replaystudio$fov(float partialTicks, CallbackInfoReturnable<Float> cir) {
		double[] p = Playback.cameraPose();
		if (p != null) {
			cir.setReturnValue((float) Math.max(5, Math.min(170, p[5])));
			return;
		}
		double[] q = dev.glchd.replaystudio.pov.PovCamera.cameraPose();
		if (q != null) {
			cir.setReturnValue((float) Math.max(5, Math.min(170, q[6])));
		}
	}
}
