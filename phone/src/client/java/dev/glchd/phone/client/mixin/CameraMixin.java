package dev.glchd.phone.client.mixin;

import dev.glchd.phone.client.SelfieCam;
import net.minecraft.client.Camera;
import net.minecraft.world.entity.Entity;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * The selfie / FaceTime pass uses the vanilla third-person front camera (CameraType.THIRD_PERSON_FRONT). For another player
 * (FaceTime friend view) the camera is pointed at that player for the pass, so vanilla places it in front of their face.
 */
@Mixin(Camera.class)
public abstract class CameraMixin implements SelfieCam.CamAccess {
	@Shadow
	private @Nullable Entity entity;

	@Shadow
	private float eyeHeight;

	@Shadow
	private float eyeHeightOld;

	@Shadow
	private float xRot;

	@Shadow
	protected abstract void move(float forwards, float up, float left);

	@Shadow
	protected abstract void setRotation(float yRot, float xRot);

	@Shadow
	protected abstract void setPosition(double x, double y, double z);

	@Shadow
	private float yRot;

	/**
	 * Custom selfie camera: placed in front of the subject, above and to the subject's left (top-left angle), looking down at them.
	 */
	@Inject(method = "alignWithEntity", at = @At("TAIL"))
	private void phone$selfieFraming(float partialTicks, CallbackInfo ci) {
		if (!SelfieCam.active || !SelfieCam.poseSubject || this.entity == null) {
			return;
		}
		Entity e = this.entity;
		double ex = net.minecraft.util.Mth.lerp(partialTicks, e.xo, e.getX());
		double ey = net.minecraft.util.Mth.lerp(partialTicks, e.yo, e.getY()) + e.getEyeHeight();
		double ez = net.minecraft.util.Mth.lerp(partialTicks, e.zo, e.getZ());
		float bodyYaw = e instanceof net.minecraft.world.entity.LivingEntity le ? le.yBodyRot : e.getYRot();
		double yaw = Math.toRadians(bodyYaw);
		double fx = -Math.sin(yaw), fz = Math.cos(yaw);   // facing
		double lx = Math.cos(yaw), lz = Math.sin(yaw);    // subject's left
		double cx = ex + fx * SelfieCam.CAM_FWD + lx * SelfieCam.CAM_LEFT;
		double cy = ey + SelfieCam.CAM_UP;
		double cz = ez + fz * SelfieCam.CAM_FWD + lz * SelfieCam.CAM_LEFT;
		this.setPosition(cx, cy, cz);
		double tx = ex, ty = ey - SelfieCam.CAM_LOOK_DROP, tz = ez;
		double dx = tx - cx, dy = ty - cy, dz = tz - cz;
		double horiz = Math.sqrt(dx * dx + dz * dz);
		float lookYaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
		float lookPitch = (float) Math.toDegrees(Math.atan2(-dy, horiz));
		this.setRotation(lookYaw, lookPitch);
	}

	@Override
	public @Nullable Entity phone$getEntity() {
		return this.entity;
	}

	@Override
	public void phone$setEntity(Entity e, boolean snapEye) {
		this.entity = e;
		if (snapEye) {
			this.eyeHeight = e.getEyeHeight();
			this.eyeHeightOld = this.eyeHeight;
		}
	}

	@Override
	public float phone$getEye() {
		return this.eyeHeight;
	}

	@Override
	public float phone$getEyeOld() {
		return this.eyeHeightOld;
	}

	@Override
	public void phone$setEye(float eye, float old) {
		this.eyeHeight = eye;
		this.eyeHeightOld = old;
	}

	@Inject(method = "calculateFov", at = @At("RETURN"), cancellable = true)
	private void phone$fov(float partialTicks, CallbackInfoReturnable<Float> cir) {
		if (SelfieCam.active && SelfieCam.fovScale != 1f) {
			cir.setReturnValue(Math.max(10f, Math.min(110f, cir.getReturnValue() * SelfieCam.fovScale)));
		}
	}
}
