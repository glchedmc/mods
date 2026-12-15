package dev.glchd.elytrahud;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Copies vanilla elytra travel for a few ticks and raycasts for a crash. */
public final class ElytraPredictor {
	public enum Kind {
		NONE,
		GROUND,
		WALL
	}

	public record Forecast(Kind kind, int ticks, double distance) {
		public static final Forecast CLEAR = new Forecast(Kind.NONE, 0, 0);
	}

	private ElytraPredictor() {
	}

	public static Forecast predict(LocalPlayer player, int ticks) {
		if (!player.isFallFlying() || player.level() == null) {
			return Forecast.CLEAR;
		}
		Vec3 pos = player.position();
		Vec3 mov = player.getDeltaMovement();
		Vec3 look = player.getLookAngle();
		float lean = player.getXRot() * (float) (Math.PI / 180.0);
		double gravity = player.getGravity();
		for (int i = 1; i <= ticks; i++) {
			mov = step(mov, look, lean, gravity);
			Vec3 next = pos.add(mov);
			BlockHitResult hit = player.level().clip(new ClipContext(pos, next, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
			if (hit.getType() == HitResult.Type.BLOCK) {
				double dist = pos.distanceTo(hit.getLocation());
				boolean ground = hit.getDirection().getAxis().isVertical() || mov.y < -0.15 && Math.abs(hit.getLocation().y - next.y) < 0.6;
				// Horizontal slam (fly-into-wall style) vs hitting the floor.
				boolean wall = hit.getDirection().getAxis().isHorizontal() && mov.horizontalDistance() > 0.4;
				Kind kind = wall && !ground ? Kind.WALL : Kind.GROUND;
				return new Forecast(kind, i, dist);
			}
			pos = next;
		}
		return Forecast.CLEAR;
	}

	/** Mirrors LivingEntity.updateFallFlyingMovement. */
	private static Vec3 step(Vec3 movement, Vec3 lookAngle, float leanAngle, double gravity) {
		double lookHorLength = Math.sqrt(lookAngle.x * lookAngle.x + lookAngle.z * lookAngle.z);
		double moveHorLength = movement.horizontalDistance();
		double liftForce = Mth.square(Math.cos(leanAngle));
		movement = movement.add(0.0, gravity * (-1.0 + liftForce * 0.75), 0.0);
		if (movement.y < 0.0 && lookHorLength > 0.0) {
			double convert = movement.y * -0.1 * liftForce;
			movement = movement.add(lookAngle.x * convert / lookHorLength, convert, lookAngle.z * convert / lookHorLength);
		}
		if (leanAngle < 0.0F && lookHorLength > 0.0) {
			double convert = moveHorLength * -Mth.sin(leanAngle) * 0.04;
			movement = movement.add(-lookAngle.x * convert / lookHorLength, convert * 3.2, -lookAngle.z * convert / lookHorLength);
		}
		if (lookHorLength > 0.0) {
			movement = movement.add(
				(lookAngle.x / lookHorLength * moveHorLength - movement.x) * 0.1,
				0.0,
				(lookAngle.z / lookHorLength * moveHorLength - movement.z) * 0.1
			);
		}
		return movement.multiply(0.99F, 0.98F, 0.99F);
	}
}
