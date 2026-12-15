package mc.glched.arcmark;

import java.util.function.Predicate;

import mc.glched.arcmark.mixin.AbstractArrowAccessor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.Direction;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.FireworkRocketEntity;
import net.minecraft.world.entity.projectile.FishingHook;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ShulkerBullet;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.entity.projectile.hurtingprojectile.AbstractHurtingProjectile;
import net.minecraft.world.entity.projectile.hurtingprojectile.windcharge.AbstractWindCharge;
import net.minecraft.world.entity.projectile.throwableitemprojectile.AbstractThrownPotion;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrownExperienceBottle;
import net.minecraft.world.entity.projectile.ThrowableProjectile;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.EggItem;
import net.minecraft.world.item.EnderpearlItem;
import net.minecraft.world.item.ExperienceBottleItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.SnowballItem;
import net.minecraft.world.item.ThrowablePotionItem;
import net.minecraft.world.item.TridentItem;
import net.minecraft.world.item.WindChargeItem;
import net.minecraft.world.item.component.ChargedProjectiles;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.phys.Vec3;

public final class ArcMarkRenderer {
	private static final float MARK_STROKE = 2.25F;
	private static final double MARK_SIZE = 0.18;

	private ArcMarkRenderer() {
	}

	public static void emit(float partialTick) {
		if (!ArcMarkConfig.enabled) {
			return;
		}
		Minecraft minecraft = Minecraft.getInstance();
		ClientLevel level = minecraft.level;
		LocalPlayer player = minecraft.player;
		if (level == null || player == null) {
			return;
		}

		if (ArcMarkConfig.showAimed) {
			emitAimed(level, player, partialTick);
		}
		if (ArcMarkConfig.showInFlight) {
			emitInFlight(level, player, partialTick);
		}
	}

	private static void emitAimed(ClientLevel level, LocalPlayer player, float partialTick) {
		Launch launch = findLaunch(player, partialTick);
		if (launch == null) {
			return;
		}
		Predicate<Entity> canHit = target -> canHitEntity(target, player, true);
		TrajectorySimulator.Path path = TrajectorySimulator.simulate(
			level,
			player,
			launch.start,
			launch.velocity,
			launch.profile,
			canHit
		);
		drawPath(path, ArcMarkConfig.aimColor, true);
	}

	private static void emitInFlight(ClientLevel level, LocalPlayer player, float partialTick) {
		for (Entity entity : level.entitiesForRendering()) {
			if (!(entity instanceof Projectile projectile) || !shouldTraceInFlight(projectile)) {
				continue;
			}
			TrajectorySimulator.Profile profile = profileForEntity(projectile);
			if (profile == null) {
				continue;
			}
			Vec3 start = projectile.getPosition(partialTick);
			Vec3 velocity = projectile.getDeltaMovement();
			if (velocity.lengthSqr() < 1.0E-10) {
				continue;
			}
			Predicate<Entity> canHit = target -> canHitEntity(target, projectile, false);
			TrajectorySimulator.Path path = TrajectorySimulator.simulate(
				level,
				projectile,
				start,
				velocity,
				profile,
				canHit
			);
			drawPath(path, ArcMarkConfig.flightColor, false);
		}
	}

	private static boolean shouldTraceInFlight(Projectile projectile) {
		if (!projectile.isAlive() || projectile.isRemoved()) {
			return false;
		}
		if (projectile instanceof AbstractArrow arrow && ((AbstractArrowAccessor) arrow).arcMark$isInGround()) {
			return false;
		}
		if (projectile instanceof FireworkRocketEntity
			|| projectile instanceof FishingHook
			|| projectile instanceof ShulkerBullet) {
			return false;
		}
		return true;
	}

	private static TrajectorySimulator.Profile profileForEntity(Projectile projectile) {
		if (projectile instanceof AbstractWindCharge wind) {
			return new TrajectorySimulator.Profile(
				TrajectorySimulator.Kind.HURTING,
				0.0,
				1.0F,
				1.0F,
				wind.accelerationPower
			);
		}
		if (projectile instanceof AbstractHurtingProjectile hurting) {
			return new TrajectorySimulator.Profile(
				TrajectorySimulator.Kind.HURTING,
				0.0,
				0.95F,
				0.8F,
				hurting.accelerationPower
			);
		}
		if (projectile instanceof AbstractArrow) {
			return TrajectorySimulator.Profile.ARROW;
		}
		if (projectile instanceof ThrownExperienceBottle) {
			return TrajectorySimulator.Profile.EXPERIENCE_BOTTLE;
		}
		if (projectile instanceof AbstractThrownPotion) {
			return TrajectorySimulator.Profile.POTION;
		}
		if (projectile instanceof ThrowableProjectile) {
			return TrajectorySimulator.Profile.THROWABLE;
		}
		return null;
	}

	private static boolean canHitEntity(Entity target, Entity source, boolean aimedAtSelf) {
		if (target == null || target == source || !target.isAlive() || target.isRemoved() || !target.isPickable() || target.isSpectator()) {
			return false;
		}
		Entity owner = source instanceof Projectile projectile ? projectile.getOwner() : source;
		if (aimedAtSelf && (target == owner || (owner != null && target.isPassengerOfSameVehicle(owner)))) {
			// Ignore the shooter until the shot has left their box, matching vanilla leftOwner.
			return !target.getBoundingBox().inflate(0.3).contains(source.position()) && source.distanceTo(target) > 1.0F;
		}
		if (target == owner) {
			return source.distanceTo(target) > 0.75F;
		}
		return true;
	}

	private record Launch(Vec3 start, Vec3 velocity, TrajectorySimulator.Profile profile) {
	}

	private static Launch findLaunch(LocalPlayer player, float partialTick) {
		if (player.isUsingItem()) {
			ItemStack used = player.getUseItem();
			Item item = used.getItem();
			if (item instanceof BowItem) {
				int usedTicks = player.getTicksUsingItem();
				float power = BowItem.getPowerForTime(usedTicks);
				if (power < 0.1F) {
					return null;
				}
				return arrowLaunch(player, partialTick, power * 3.0F);
			}
			if (item instanceof CrossbowItem) {
				return crossbowLaunch(player, partialTick, used, true);
			}
			if (item instanceof TridentItem) {
				if (player.getTicksUsingItem() < 10) {
					return null;
				}
				if (EnchantmentHelper.getTridentSpinAttackStrength(used, player) > 0.0F
					&& player.isInWaterOrRain()
					&& !player.isPassenger()) {
					return null;
				}
				return arrowLaunch(player, partialTick, TridentItem.PROJECTILE_SHOOT_POWER);
			}
		}

		ItemStack main = player.getMainHandItem();
		Launch fromMain = heldLaunch(player, partialTick, main);
		if (fromMain != null) {
			return fromMain;
		}
		return heldLaunch(player, partialTick, player.getOffhandItem());
	}

	private static Launch heldLaunch(LocalPlayer player, float partialTick, ItemStack stack) {
		if (stack.isEmpty()) {
			return null;
		}
		Item item = stack.getItem();
		if (item instanceof CrossbowItem && CrossbowItem.isCharged(stack)) {
			return crossbowLaunch(player, partialTick, stack, false);
		}
		if (item instanceof SnowballItem || item instanceof EggItem || item instanceof EnderpearlItem) {
			return throwableLaunch(player, partialTick, 0.0F, 1.5F, TrajectorySimulator.Profile.THROWABLE);
		}
		if (item instanceof ExperienceBottleItem) {
			return throwableLaunch(player, partialTick, -20.0F, 0.7F, TrajectorySimulator.Profile.EXPERIENCE_BOTTLE);
		}
		if (item instanceof ThrowablePotionItem) {
			return throwableLaunch(player, partialTick, -20.0F, ThrowablePotionItem.PROJECTILE_SHOOT_POWER, TrajectorySimulator.Profile.POTION);
		}
		if (item instanceof WindChargeItem) {
			Vec3 position = player.getPosition(partialTick);
			Vec3 eye = player.getEyePosition(partialTick);
			Vec3 start = TrajectorySimulator.windChargeStart(position, eye);
			Vec3 velocity = TrajectorySimulator.launchVelocity(
				player,
				player.getXRot(partialTick),
				player.getYRot(partialTick),
				0.0F,
				WindChargeItem.PROJECTILE_SHOOT_POWER
			);
			return new Launch(start, velocity, TrajectorySimulator.Profile.WIND_CHARGE);
		}
		return null;
	}

	private static Launch crossbowLaunch(LocalPlayer player, float partialTick, ItemStack stack, boolean charging) {
		if (charging && !CrossbowItem.isCharged(stack)) {
			// Still drawing: show the path a fully charged shot would take, unless it's a firework.
			ItemStack ammo = player.getProjectile(stack);
			if (!ammo.isEmpty() && ammo.is(Items.FIREWORK_ROCKET)) {
				return null;
			}
			return arrowLaunch(player, partialTick, 3.15F);
		}
		ChargedProjectiles charged = stack.getOrDefault(DataComponents.CHARGED_PROJECTILES, ChargedProjectiles.EMPTY);
		if (charged.contains(Items.FIREWORK_ROCKET)) {
			return null;
		}
		return arrowLaunch(player, partialTick, 3.15F);
	}

	private static Launch arrowLaunch(LocalPlayer player, float partialTick, float speed) {
		Vec3 position = player.getPosition(partialTick);
		Vec3 eye = player.getEyePosition(partialTick);
		Vec3 start = TrajectorySimulator.throwableStart(position, eye);
		Vec3 velocity = TrajectorySimulator.launchVelocity(
			player,
			player.getXRot(partialTick),
			player.getYRot(partialTick),
			0.0F,
			speed
		);
		return new Launch(start, velocity, TrajectorySimulator.Profile.ARROW);
	}

	private static Launch throwableLaunch(
		LocalPlayer player,
		float partialTick,
		float pitchOffset,
		float speed,
		TrajectorySimulator.Profile profile
	) {
		Vec3 position = player.getPosition(partialTick);
		Vec3 eye = player.getEyePosition(partialTick);
		Vec3 start = TrajectorySimulator.throwableStart(position, eye);
		Vec3 velocity = TrajectorySimulator.launchVelocity(
			player,
			player.getXRot(partialTick),
			player.getYRot(partialTick),
			pitchOffset,
			speed
		);
		return new Launch(start, velocity, profile);
	}

	private static void drawPath(
		TrajectorySimulator.Path path,
		int rgb,
		boolean aimed
	) {
		rgb &= 0xFFFFFF;
		int arcColor = ((int) (ArcMarkConfig.arcOpacity * 255) << 24) | rgb;
		int markColor = 0xFF000000 | rgb;
		int fillColor = 0x44000000 | rgb;
		if (path.points.isEmpty()) {
			return;
		}
		if (ArcMarkConfig.showArc && path.points.size() > 1) {
			int last = path.points.size() - 1;
			int stride = path.points.size() > 80 ? 2 : 1;
			for (int i = 0; i < last; i += stride) {
				int j = Math.min(i + stride, last);
				Gizmos.line(path.points.get(i), path.points.get(j), arcColor, ArcMarkConfig.arcWidth);
			}
		}
		if (!path.landed || path.hit == null) {
			return;
		}
		boolean ent = path.entityHit && ArcMarkConfig.highlightEntityHits;
		int stroke = ent ? 0xFF000000 | ArcMarkConfig.entityColor : markColor;
		int fill = ent ? 0x66000000 | ArcMarkConfig.entityColor : fillColor;
		drawMarker(path.hit, path.face, stroke, fill, aimed);
	}

	private static void drawMarker(Vec3 hit, Direction face, int stroke, int fill, boolean aimed) {
		double size = (aimed ? MARK_SIZE : 0.14) * ArcMarkConfig.markerScale;
		Direction dir = face != null ? face : Direction.UP;
		Vec3 normal = new Vec3(dir.getStepX(), dir.getStepY(), dir.getStepZ());
		Vec3 center = hit.add(normal.scale(0.01));
		Vec3 min = new Vec3(center.x - size, center.y - size, center.z - size);
		Vec3 max = new Vec3(center.x + size, center.y + size, center.z + size);
		Gizmos.rect(min, max, dir, GizmoStyle.strokeAndFill(stroke, MARK_STROKE, fill));
		double inner = size * 0.45;
		Vec3 innerMin = new Vec3(center.x - inner, center.y - inner, center.z - inner);
		Vec3 innerMax = new Vec3(center.x + inner, center.y + inner, center.z + inner);
		Gizmos.rect(innerMin, innerMax, dir, GizmoStyle.stroke(stroke, 1.5F));
		Gizmos.point(center, stroke, aimed ? 4.0F : 3.0F);
	}
}
