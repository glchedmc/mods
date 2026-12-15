package dev.glchd.fpsboost.mixin;

import dev.glchd.fpsboost.FpsBoost;
import dev.glchd.fpsboost.FpsConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ParticleEngine.class)
public class ParticleEngineMixin {
	@Inject(method = "createParticle", at = @At("HEAD"), cancellable = true)
	private void fpsBoost$cullFar(ParticleOptions options, double x, double y, double z, double xa, double ya, double za, CallbackInfoReturnable<Particle> cir) {
		FpsConfig c = FpsConfig.get();
		if (!c.enabled || !c.cullParticles) {
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		if (mc.gameRenderer == null) {
			return;
		}
		Vec3 cam = mc.gameRenderer.mainCamera().position();
		double dx = x - cam.x, dy = y - cam.y, dz = z - cam.z;
		double max = c.particleDistance;
		if (dx * dx + dy * dy + dz * dz > max * max) {
			FpsBoost.culledParticles++;
			cir.setReturnValue(null);
		}
	}
}
