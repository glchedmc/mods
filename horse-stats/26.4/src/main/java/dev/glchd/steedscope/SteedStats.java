package dev.glchd.steedscope;

import dev.glchd.steedscope.ui.Ui;
import net.minecraft.client.Minecraft;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityReference;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.camel.Camel;
import net.minecraft.world.entity.animal.equine.AbstractChestedHorse;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.entity.animal.equine.Horse;
import net.minecraft.world.entity.animal.equine.Llama;
import net.minecraft.world.entity.animal.equine.SkeletonHorse;
import net.minecraft.world.entity.animal.equine.ZombieHorse;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Horse stat math and focus picking, using only client-synced data on multiplayer.
 *
 * <p>Vanilla horse speed in blocks/sec is {@code movement_speed × 42.16} (the same factor
 * {@code ZombieHorse} uses when generating its speed). Jump height is simulated from
 * {@code jump_strength} with the entity's gravity and the vanilla 0.98 air drag.
 * In 26.3, {@code movement_speed}, {@code jump_strength} and {@code max_health} are all
 * marked syncable, so the numbers are valid on servers. The owner UUID on
 * {@code AbstractHorse} is not synced — only the tamed flag is — so the owner name is
 * available in singleplayer (via the integrated server) and usually not on multiplayer.
 */
public final class SteedStats {
	/** Vanilla conversion from the movement_speed attribute to ridden blocks/sec. */
	public static final double SPEED_TO_BPS = 42.16;

	// generateSpeed(() -> 0) / generateSpeed(() -> 1)
	public static final double HORSE_SPEED_MIN = 0.1125;
	public static final double HORSE_SPEED_MAX = 0.3375;
	// generateJumpStrength(() -> 0) / generateJumpStrength(() -> 1)
	public static final double HORSE_JUMP_MIN = 0.4;
	public static final double HORSE_JUMP_MAX = 1.0;
	// generateMaxHealth: 15 + [0..7] + [0..8]
	public static final double HORSE_HEALTH_MIN = 15.0;
	public static final double HORSE_HEALTH_MAX = 30.0;

	public static final class Range {
		public final double speedMin, speedMax, jumpMin, jumpMax, healthMin, healthMax;
		public final boolean speedVaries, jumpVaries, healthVaries;

		Range(double speedMin, double speedMax, boolean speedVaries, double jumpMin, double jumpMax, boolean jumpVaries,
			double healthMin, double healthMax, boolean healthVaries) {
			this.speedMin = speedMin;
			this.speedMax = speedMax;
			this.speedVaries = speedVaries;
			this.jumpMin = jumpMin;
			this.jumpMax = jumpMax;
			this.jumpVaries = jumpVaries;
			this.healthMin = healthMin;
			this.healthMax = healthMax;
			this.healthVaries = healthVaries;
		}
	}

	public static final Range HORSE = new Range(HORSE_SPEED_MIN, HORSE_SPEED_MAX, true, HORSE_JUMP_MIN, HORSE_JUMP_MAX, true, HORSE_HEALTH_MIN, HORSE_HEALTH_MAX, true);
	public static final Range DONKEY = new Range(0.175, 0.175, false, 0.5, 0.5, false, HORSE_HEALTH_MIN, HORSE_HEALTH_MAX, true);
	public static final Range LLAMA = DONKEY;
	public static final Range SKELETON = new Range(0.2, 0.2, false, HORSE_JUMP_MIN, HORSE_JUMP_MAX, true, 15.0, 15.0, false);
	// Zombie horse: speed (9..12)/42.16, jump 0.5..0.7, health 25
	public static final Range ZOMBIE = new Range(9.0 / SPEED_TO_BPS, 12.0 / SPEED_TO_BPS, true, 0.5, 0.7, true, 25.0, 25.0, false);
	public static final Range CAMEL = new Range(0.09, 0.09, false, 0.42, 0.42, false, 32.0, 32.0, false);

	private SteedStats() {
	}

	public static Range rangeFor(AbstractHorse horse) {
		if (horse instanceof Horse) {
			return HORSE;
		}
		if (horse instanceof ZombieHorse) {
			return ZOMBIE;
		}
		if (horse instanceof SkeletonHorse) {
			return SKELETON;
		}
		if (horse instanceof Llama) {
			return LLAMA;
		}
		if (horse instanceof Camel) {
			return CAMEL;
		}
		if (horse instanceof AbstractChestedHorse) {
			return DONKEY;
		}
		return HORSE;
	}

	public static boolean hasSpeed(AbstractHorse horse) {
		return horse.getAttributes().hasAttribute(Attributes.MOVEMENT_SPEED);
	}

	public static boolean hasJump(AbstractHorse horse) {
		return horse.getAttributes().hasAttribute(Attributes.JUMP_STRENGTH);
	}

	public static boolean hasMaxHealth(AbstractHorse horse) {
		return horse.getAttributes().hasAttribute(Attributes.MAX_HEALTH);
	}

	public static double movementSpeed(AbstractHorse horse) {
		return horse.getAttributeValue(Attributes.MOVEMENT_SPEED);
	}

	public static double jumpStrength(AbstractHorse horse) {
		return horse.getAttributeValue(Attributes.JUMP_STRENGTH);
	}

	public static double blocksPerSec(double movementSpeed) {
		return movementSpeed * SPEED_TO_BPS;
	}

	/**
	 * Blocks of jump height for a given jump_strength, using the entity's gravity (default 0.08)
	 * and vanilla air drag of 0.98 applied after gravity each tick.
	 */
	public static double jumpHeight(double jumpStrength, double gravity) {
		if (jumpStrength <= 0.0) {
			return 0.0;
		}
		if (gravity <= 0.0) {
			gravity = 0.08;
		}
		double vy = jumpStrength;
		double y = 0.0;
		for (int i = 0; i < 1000 && vy > 0.0; i++) {
			y += vy;
			vy = (vy - gravity) * 0.98;
		}
		return y;
	}

	public static double jumpHeight(AbstractHorse horse) {
		double gravity = horse.getAttributes().hasAttribute(Attributes.GRAVITY) ? horse.getAttributeValue(Attributes.GRAVITY) : 0.08;
		return jumpHeight(jumpStrength(horse), gravity);
	}

	/** 0..1 quality of a value in [min, max]; 1 if the stat does not vary. */
	public static double quality(double value, double min, double max, boolean varies) {
		if (!varies || max <= min) {
			return 1.0;
		}
		return Math.clamp((value - min) / (max - min), 0.0, 1.0);
	}

	public static int qualityColor(double t) {
		if (t >= 0.80) {
			return Ui.C_GOOD;
		}
		if (t >= 0.50) {
			return Ui.C_WARN;
		}
		return Ui.C_BAD;
	}

	public static String stars(double t) {
		int n = (int) Math.round(Math.clamp(t, 0.0, 1.0) * 5.0);
		char[] c = new char[5];
		for (int i = 0; i < 5; i++) {
			c[i] = i < n ? '★' : '☆';
		}
		return new String(c);
	}

	/**
	 * Average of the stats that actually roll on this species, or NaN if none vary
	 * (camels, and similar fixed-stat mounts).
	 */
	public static double overallQuality(AbstractHorse horse) {
		Range r = rangeFor(horse);
		double sum = 0.0;
		int n = 0;
		if (r.speedVaries && hasSpeed(horse)) {
			sum += quality(movementSpeed(horse), r.speedMin, r.speedMax, true);
			n++;
		}
		if (r.jumpVaries && hasJump(horse)) {
			sum += quality(jumpStrength(horse), r.jumpMin, r.jumpMax, true);
			n++;
		}
		if (r.healthVaries && hasMaxHealth(horse)) {
			sum += quality(horse.getMaxHealth(), r.healthMin, r.healthMax, true);
			n++;
		}
		return n == 0 ? Double.NaN : sum / n;
	}

	public static String typeName(AbstractHorse horse) {
		String name = horse.getName().getString();
		if (name == null || name.isBlank()) {
			return horse.getType().getDescription().getString();
		}
		return name;
	}

	public static String ownerText(AbstractHorse horse) {
		if (!horse.isTamed()) {
			return "Wild";
		}
		LivingEntity owner = horse.getOwner();
		if (owner != null) {
			return owner.getName().getString();
		}
		EntityReference<LivingEntity> ref = horse.getOwnerReference();
		if (ref != null) {
			LivingEntity resolved = ref.getEntity(horse.level(), LivingEntity.class);
			if (resolved != null) {
				return resolved.getName().getString();
			}
		}
		LivingEntity fromServer = ownerFromIntegratedServer(horse);
		if (fromServer != null) {
			return fromServer.getName().getString();
		}
		return "Tamed";
	}

	private static @Nullable LivingEntity ownerFromIntegratedServer(AbstractHorse clientHorse) {
		Minecraft mc = Minecraft.getInstance();
		MinecraftServer server = mc.getSingleplayerServer();
		if (server == null || mc.level == null) {
			return null;
		}
		ServerLevel sl = server.getLevel(mc.level.dimension());
		if (sl == null) {
			return null;
		}
		Entity se = sl.getEntity(clientHorse.getUUID());
		if (se instanceof AbstractHorse sh) {
			return sh.getOwner();
		}
		return null;
	}

	/**
	 * The mount to show on the HUD: the one being ridden, otherwise the one under the
	 * crosshair (custom ray up to {@code lookRange} blocks, past vanilla reach).
	 */
	public static @Nullable AbstractHorse findFocus(Minecraft mc, SteedScopeConfig cfg) {
		if (mc.player == null || mc.level == null) {
			return null;
		}
		if (cfg.showWhileRiding && mc.player.getVehicle() instanceof AbstractHorse ridden && ridden.isAlive()) {
			return ridden;
		}
		if (!cfg.showWhenLooking) {
			return null;
		}
		return lookAt(mc, cfg.lookRange);
	}

	public static @Nullable AbstractHorse lookAt(Minecraft mc, double range) {
		if (mc.player == null || mc.level == null) {
			return null;
		}
		if (mc.crosshairPickEntity instanceof AbstractHorse h && h.isAlive() && mc.player.distanceTo(h) <= range) {
			return h;
		}
		if (mc.hitResult instanceof EntityHitResult er && er.getType() != HitResult.Type.MISS && er.getEntity() instanceof AbstractHorse h && h.isAlive()
			&& mc.player.distanceTo(h) <= range) {
			return h;
		}
		Vec3 from = mc.player.getEyePosition();
		Vec3 to = from.add(mc.player.getViewVector(1.0F).scale(range));
		AABB box = mc.player.getBoundingBox().expandTowards(to.subtract(from)).inflate(1.0);
		EntityHitResult hit = ProjectileUtil.getEntityHitResult(
			mc.player,
			from,
			to,
			box,
			e -> e instanceof AbstractHorse && e.isAlive() && e != mc.player,
			range * range
		);
		if (hit != null && hit.getEntity() instanceof AbstractHorse h) {
			return h;
		}
		return null;
	}
}
