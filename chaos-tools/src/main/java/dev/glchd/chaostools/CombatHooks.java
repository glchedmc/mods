package dev.glchd.chaostools;

import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.loot.v3.LootTableEvents;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.Vec3;

/** Diet, Echo, Tariff, Rebound and Collateral. */
public final class CombatHooks {
	private static final double DIET_SHRINK_PER_HIT_PER_LEVEL = 0.03;
	private static final double DIET_SCALE_FLOOR = 0.15;
	private static final int ECHO_DELAY_TICKS = 16;
	/** True while an echo hit or a tariff reflection is being applied, so they never trigger each other. */
	private static boolean busy;

	private CombatHooks() {
	}

	public static void register() {
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> onDamage(entity, source, amount));
		ServerLivingEntityEvents.AFTER_DEATH.register(CombatHooks::onDeath);

		// Diet: a kill with a Diet weapon drops a single item
		LootTableEvents.MODIFY_DROPS.register((key, context, drops) -> {
			Object thisEntity = context.getOptional(LootContextParams.THIS_ENTITY);
			if (!(thisEntity instanceof LivingEntity)) {
				return;
			}
			Object killer = context.getOptional(LootContextParams.DIRECT_ATTACKING_ENTITY);
			if (!(killer instanceof ServerPlayer player)) {
				return;
			}
			if (Ench.DIET.level(player.level(), player.getMainHandItem()) <= 0 || drops.isEmpty()) {
				return;
			}
			ItemStack keep = drops.get(0).copyWithCount(1);
			drops.clear();
			drops.add(keep);
		});
	}

	private static boolean onDamage(LivingEntity victim, DamageSource source, float amount) {
		if (!(victim.level() instanceof ServerLevel level)) {
			return true;
		}

		// Rebound: fall damage becomes a bounce
		if (source.is(DamageTypeTags.IS_FALL) && !victim.isShiftKeyDown()) {
			int rebound = Ench.REBOUND.level(level, victim.getItemBySlot(EquipmentSlot.FEET));
			if (rebound > 0) {
				double up = Math.min(0.6 + 0.25 * rebound, 0.25 + 0.12 * amount);
				Vec3 v = victim.getDeltaMovement();
				victim.setDeltaMovement(v.x, up, v.z);
				victim.needsSync = true;
				if (victim instanceof ServerPlayer sp) {
					sp.connection.send(new ClientboundSetEntityMotionPacket(sp));
				}
				victim.resetFallDistance();
				return false;
			}
		}

		if (busy) {
			return true;
		}
		Entity attacker = source.getEntity();

		// Tariff: melee attackers pay
		if (attacker instanceof LivingEntity foe && source.getDirectEntity() == foe && !source.is(DamageTypes.THORNS) && foe != victim) {
			int tariff = Ench.TARIFF.level(level, victim.getItemBySlot(EquipmentSlot.CHEST));
			if (tariff > 0) {
				busy = true;
				try {
					foe.hurtServer(level, level.damageSources().thorns(victim), Math.max(1.0f, amount * 0.2f * tariff));
					ItemStack weapon = foe.getMainHandItem();
					if (weapon.isDamageableItem()) {
						weapon.hurtAndBreak(2 * tariff, foe, EquipmentSlot.MAINHAND);
					}
				} finally {
					busy = false;
				}
			}
		}

		if (attacker instanceof ServerPlayer player) {
			ItemStack weapon = player.getMainHandItem();

			// Diet: shrink the target
			int diet = Ench.DIET.level(level, weapon);
			if (diet > 0) {
				AttributeInstance scale = victim.getAttribute(Attributes.SCALE);
				if (scale != null) {
					scale.setBaseValue(Math.max(DIET_SCALE_FLOOR, scale.getBaseValue() - DIET_SHRINK_PER_HIT_PER_LEVEL * diet));
				}
			}

			// Echo: the same hit again a moment later, at reduced strength
			int echo = Ench.ECHO.level(level, weapon);
			if (echo > 0 && source.getDirectEntity() == player && amount > 0 && victim != player) {
				float echoDamage = amount * (0.3f + 0.2f * echo);
				Scheduler.later(ECHO_DELAY_TICKS, () -> {
					if (!victim.isAlive() || victim.isRemoved() || !(victim.level() instanceof ServerLevel sl) || player.isRemoved()) {
						return;
					}
					busy = true;
					try {
						victim.setInvulnerableTime(0);
						victim.hurtServer(sl, sl.damageSources().playerAttack(player), echoDamage);
					} finally {
						busy = false;
					}
				});
			}
		}
		return true;
	}

	/** Collateral: an arrow kill blasts the hostile mobs around the victim. */
	private static void onDeath(LivingEntity dead, DamageSource source) {
		if (!(dead.level() instanceof ServerLevel level) || busy) {
			return;
		}
		if (!(source.getDirectEntity() instanceof AbstractArrow arrow) || !(arrow.getOwner() instanceof ServerPlayer player)) {
			return;
		}
		ItemStack weapon = arrow.getWeaponItem();
		if (weapon == null) {
			return;
		}
		int lvl = Ench.COLLATERAL.level(level, weapon);
		if (lvl <= 0 || !(dead instanceof Enemy)) {
			return;
		}
		double radius = 2.0 + 1.5 * lvl;
		busy = true;
		try {
			for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, dead.getBoundingBox().inflate(radius), x -> x != dead && x instanceof Enemy && x.isAlive())) {
				e.hurtServer(level, level.damageSources().playerAttack(player), 3.0f * lvl);
			}
		} finally {
			busy = false;
		}
	}
}
