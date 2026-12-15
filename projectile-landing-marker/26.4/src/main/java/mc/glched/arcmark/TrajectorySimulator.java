package mc.glched.arcmark;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Steps a projectile the same way vanilla 26.3 does, with no random inaccuracy.
 */
public final class TrajectorySimulator {
	public static final int MAX_STEPS = 300;

	public enum Kind {
		/** AbstractArrow: water drag before the move, air drag then gravity after. */
		ARROW,
		/** ThrowableProjectile: gravity, then drag, then move. */
		THROWABLE,
		/** AbstractHurtingProjectile: (velocity + accel * dir) * inertia, then move. */
		HURTING
	}

	public record Profile(Kind kind, double gravity, float airDrag, float waterDrag, double acceleration) {
		public static final Profile ARROW = new Profile(Kind.ARROW, 0.05, 0.99F, 0.6F, 0.0);
		public static final Profile THROWABLE = new Profile(Kind.THROWABLE, 0.03, 0.99F, 0.8F, 0.0);
		public static final Profile POTION = new Profile(Kind.THROWABLE, 0.05, 0.99F, 0.8F, 0.0);
		public static final Profile EXPERIENCE_BOTTLE = new Profile(Kind.THROWABLE, 0.07, 0.99F, 0.8F, 0.0);
		public static final Profile WIND_CHARGE = new Profile(Kind.HURTING, 0.0, 1.0F, 1.0F, 0.0);
		public static final Profile HURTING = new Profile(Kind.HURTING, 0.0, 0.95F, 0.8F, 0.1);
	}

	public static final class Path {
		public final List<Vec3> points = new ArrayList<>();
		public Vec3 hit;
		public Direction face;
		public boolean entityHit;
		public boolean landed;
	}

	private TrajectorySimulator() {
	}

	/**
	 * Inaccuracy-free version of {@code Projectile.shootFromRotation}, including the
	 * shooter's inherited movement.
	 */
	public static Vec3 launchVelocity(LocalPlayer player, float xRot, float yRot, float pitchOffset, float speed) {
		float x = -Mth.sin(yRot * ((float) Math.PI / 180.0F)) * Mth.cos(xRot * ((float) Math.PI / 180.0F));
		float y = -Mth.sin((xRot + pitchOffset) * ((float) Math.PI / 180.0F));
		float z = Mth.cos(yRot * ((float) Math.PI / 180.0F)) * Mth.cos(xRot * ((float) Math.PI / 180.0F));
		Vec3 velocity = new Vec3(x, y, z).normalize().scale(speed);
		Vec3 movement = player.getKnownMovement();
		double inheritedY = player.onGround() ? 0.0 : movement.y;
		return velocity.add(movement.x, inheritedY, movement.z);
	}

	public static Vec3 throwableStart(Vec3 position, Vec3 eyePosition) {
		return new Vec3(position.x, eyePosition.y - 0.1, position.z);
	}

	public static Vec3 windChargeStart(Vec3 position, Vec3 eyePosition) {
		return new Vec3(position.x, eyePosition.y, position.z);
	}

	public static Path simulate(
		Level level,
		Entity source,
		Vec3 start,
		Vec3 velocity,
		Profile profile,
		Predicate<Entity> canHit
	) {
		Path path = new Path();
		path.points.add(start);
		Vec3 pos = start;
		Vec3 vel = velocity;
		int minY = level.getMinY() - 16;
		int maxY = level.getMaxY() + 32;

		for (int step = 0; step < MAX_STEPS; step++) {
			if (!level.hasChunkAt(BlockPos.containing(pos))) {
				break;
			}
			if (pos.y < minY || pos.y > maxY) {
				break;
			}

			boolean inWater = isWater(level, pos);
			Vec3 moveVel = vel;
			if (profile.kind == Kind.THROWABLE) {
				vel = vel.add(0.0, -profile.gravity, 0.0);
				float drag = inWater ? profile.waterDrag : profile.airDrag;
				vel = vel.scale(drag);
				moveVel = vel;
			} else if (profile.kind == Kind.HURTING) {
				float drag = inWater ? profile.waterDrag : profile.airDrag;
				double accel = profile.acceleration;
				Vec3 accelStep = moveVel.lengthSqr() > 1.0E-8 ? moveVel.normalize().scale(accel) : Vec3.ZERO;
				vel = vel.add(accelStep).scale(drag);
				moveVel = vel;
			} else {
				if (inWater) {
					vel = vel.scale(profile.waterDrag);
					moveVel = vel;
				}
			}

			Vec3 next = pos.add(moveVel);
			if (!level.hasChunkAt(BlockPos.containing(next))) {
				break;
			}

			HitResult hit = clip(level, source, pos, next, canHit);
			if (hit.getType() != HitResult.Type.MISS) {
				path.points.add(hit.getLocation());
				path.hit = hit.getLocation();
				path.landed = true;
				if (hit instanceof BlockHitResult blockHit) {
					path.face = blockHit.getDirection();
				} else {
					path.entityHit = true;
				}
				return path;
			}

			pos = next;
			path.points.add(pos);

			if (profile.kind == Kind.ARROW) {
				if (!inWater) {
					vel = vel.scale(profile.airDrag);
				}
				vel = vel.add(0.0, -profile.gravity, 0.0);
			}
		}
		return path;
	}

	private static boolean isWater(Level level, Vec3 pos) {
		return level.getFluidState(BlockPos.containing(pos)).is(FluidTags.WATER);
	}

	private static HitResult clip(Level level, Entity source, Vec3 from, Vec3 to, Predicate<Entity> canHit) {
		BlockHitResult blockHit = level.clipIncludingBorder(new ClipContext(
			from,
			to,
			ClipContext.Block.COLLIDER,
			ClipContext.Fluid.NONE,
			source
		));
		Vec3 blockPoint = blockHit.getType() == HitResult.Type.MISS ? to : blockHit.getLocation();
		AABB sweep = new AABB(from, blockPoint).inflate(1.0);
		EntityHitResult entityHit = ProjectileUtil.getEntityHitResult(
			level,
			source,
			from,
			blockPoint,
			sweep,
			canHit,
			ProjectileUtil.DEFAULT_ENTITY_HIT_RESULT_MARGIN
		);
		if (entityHit == null) {
			return blockHit;
		}
		if (blockHit.getType() == HitResult.Type.MISS) {
			return entityHit;
		}
		if (from.distanceToSqr(entityHit.getLocation()) < from.distanceToSqr(blockHit.getLocation())) {
			return entityHit;
		}
		return blockHit;
	}
}
