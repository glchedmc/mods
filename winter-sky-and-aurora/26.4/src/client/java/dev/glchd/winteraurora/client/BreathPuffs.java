package dev.glchd.winteraurora.client;

import dev.glchd.winteraurora.core.AuroraConfig;
import java.util.Random;
import net.minecraft.client.Minecraft;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** Gentle frosty breath puffs in front of the player every few seconds. Client-only particles. */
public final class BreathPuffs {
	private static final Random RNG = new Random();
	private static int timer = 60;

	private BreathPuffs() {
	}

	static void tick(Minecraft mc) {
		AuroraConfig c = AuroraConfigStore.get();
		if (!c.enabled || !c.breath || mc.level == null || mc.player == null || mc.isPaused()) {
			return;
		}
		if (--timer > 0) {
			return;
		}
		timer = (int) Math.max(20, (70 + RNG.nextInt(40)) / c.breathAmount);
		Level level = mc.level;
		if (c.overworldOnly && level.dimensionType().skybox() != net.minecraft.world.level.dimension.DimensionType.Skybox.OVERWORLD) {
			return;
		}
		Entity cam = mc.getCameraEntity() != null ? mc.getCameraEntity() : mc.player;
		if (cam.isUnderWater()) {
			return;
		}
		if (c.breathColdOnly && level.getBiome(cam.blockPosition()).value().getBaseTemperature() > 0.15f) {
			return;
		}
		Vec3 eye = cam.getEyePosition();
		Vec3 look = cam.getViewVector(1.0f);
		Vec3 flat = new Vec3(look.x, 0, look.z);
		if (flat.lengthSqr() < 1.0e-4) {
			flat = new Vec3(0, 0, 1);
		}
		flat = flat.normalize();
		Vec3 side = new Vec3(-flat.z, 0, flat.x);
		int n = 4 + RNG.nextInt(3);
		for (int i = 0; i < n; i++) {
			double fwd = 0.45 + RNG.nextDouble() * 0.25;
			double sx = (RNG.nextDouble() - 0.5) * 0.12;
			double x = eye.x + flat.x * fwd + side.x * sx;
			double y = eye.y - 0.22 + look.y * 0.3 + (RNG.nextDouble() - 0.5) * 0.06;
			double z = eye.z + flat.z * fwd + side.z * sx;
			double sp = 0.012 + RNG.nextDouble() * 0.012;
			level.addParticle(ParticleTypes.CLOUD, x, y, z, flat.x * sp + look.x * sp, 0.004 + look.y * sp * 0.5, flat.z * sp + look.z * sp);
		}
	}
}
