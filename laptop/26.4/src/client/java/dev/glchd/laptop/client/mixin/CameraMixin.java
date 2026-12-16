package dev.glchd.laptop.client.mixin;

import dev.glchd.laptop.client.Cam;
import dev.glchd.laptop.client.LaptopView;
import net.minecraft.client.Camera;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Laptop camera: (1) the FaceTime pass moves the front camera in close; (2) while you use the laptop in first person the
 * view glides down to the screen (lower when seated). View only: your player's real position and rotation never change.
 */
@Mixin(Camera.class)
public abstract class CameraMixin implements Cam.CamAccess {
	@Shadow
	private @Nullable Entity entity;

	@Shadow
	private float eyeHeight;

	@Shadow
	private float eyeHeightOld;

	@Shadow
	private float xRot;

	@Shadow
	private float yRot;

	@Shadow
	private Vec3 position;

	@Shadow
	protected abstract void move(float forwards, float up, float left);

	@Shadow
	protected abstract void setRotation(float yRot, float xRot);

	@Shadow
	protected abstract void setPosition(Vec3 position);

	@Inject(method = "alignWithEntity", at = @At("TAIL"))
	private void laptop$view(float partialTicks, CallbackInfo ci) {
		if (Cam.active) {
			// vanilla pulls the front camera in when a wall is behind it, so measure the real distance first
			float dist = this.entity == null ? 4.0f : (float) this.position.distanceTo(this.entity.getEyePosition(partialTicks));
			this.move(dist - Cam.DIST, -Cam.DROP, 0f);
			return;
		}
		if (LaptopView.cameraWanted()) {
			float[] out = LaptopView.camera(this.position.x, this.position.y, this.position.z, this.yRot, this.xRot);
			if (out != null) {
				this.setPosition(new Vec3(out[0], out[1], out[2]));
				this.setRotation(out[3], out[4]);
			}
		}
	}

	@Override
	public @Nullable Entity laptop$getEntity() {
		return this.entity;
	}

	@Override
	public void laptop$setEntity(Entity e, boolean snapEye) {
		this.entity = e;
		if (snapEye) {
			this.eyeHeight = e.getEyeHeight();
			this.eyeHeightOld = this.eyeHeight;
		}
	}

	@Override
	public float laptop$getEye() {
		return this.eyeHeight;
	}

	@Override
	public float laptop$getEyeOld() {
		return this.eyeHeightOld;
	}

	@Override
	public void laptop$setEye(float eye, float old) {
		this.eyeHeight = eye;
		this.eyeHeightOld = old;
	}
}
