package dev.glchd.holidaycosmetics.client;

import dev.glchd.holidaycosmetics.core.CosmeticMath;
import dev.glchd.holidaycosmetics.core.CosmeticsConfig;
import java.util.Random;
import net.minecraft.client.Minecraft;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/** Client-side snowflake + sparkle trail behind moving players. Only spawned on your own client. */
public final class SnowflakeTrail {
	private static final Random RAND = new Random();

	private SnowflakeTrail() {
	}

	static void tick(Minecraft mc) {
		CosmeticsConfig c = CosmeticsStore.get();
		if (!c.enabled || !c.snowTrail || mc.level == null || mc.player == null || mc.isPaused()) {
			return;
		}
		for (var e : mc.level.players()) {
			if (!(e instanceof Player p) || !p.isAlive() || p.isInvisible() || p.isSpectator()) {
				continue;
			}
			boolean self = p == mc.player;
			if (self ? !c.showOnSelf : !c.showOnOthers) {
				continue;
			}
			if (!self && p.distanceToSqr(mc.player) > 48 * 48) {
				continue;
			}
			Vec3 v = p.getDeltaMovement();
			double hs = Math.sqrt(v.x * v.x + v.z * v.z);
			boolean flying = p.isFallFlying() || p.getAbilities().flying;
			int n = CosmeticMath.trailParticles(c.trailDensity, hs, p.isSprinting(), flying, RAND.nextDouble());
			if (n == 0) {
				continue;
			}
			// behind = opposite of movement
			double bx = hs > 1e-4 ? -v.x / hs : 0, bz = hs > 1e-4 ? -v.z / hs : 0;
			for (int i = 0; i < n; i++) {
				double back = 0.3 + RAND.nextDouble() * 0.3;
				double side = (RAND.nextDouble() - 0.5) * 0.6;
				double x = p.getX() + bx * back - bz * side;
				double z = p.getZ() + bz * back + bx * side;
				double y = p.getY() + 0.2 + RAND.nextDouble() * Math.max(0.6, p.getBbHeight() * 0.8);
				if (RAND.nextInt(4) == 0) {
					mc.level.addParticle(ParticleTypes.END_ROD, x, y, z, 0, 0.005, 0);
				} else {
					mc.level.addParticle(ParticleTypes.SNOWFLAKE, x, y, z, bx * 0.01, -0.01, bz * 0.01);
				}
			}
		}
	}
}
