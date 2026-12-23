package dev.glchd.snowballstats.client.mixin;

import dev.glchd.snowballstats.client.Tracker;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.throwableitemprojectile.Snowball;
import net.minecraft.world.phys.HitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Observes client-side snowball impacts. Snowball.onHit (26.3) / ThrowableBallProjectile.onHit (26.4) both call
 * super = Projectile.onHit, which exists in both versions. Not required: if it ever fails to apply, throws still count
 * and unresolved snowballs become misses.
 */
@Mixin(Projectile.class)
public abstract class ProjectileMixin {
	@Inject(method = "onHit(Lnet/minecraft/world/phys/HitResult;)V", at = @At("HEAD"), require = 0)
	private void snowballstats$onHit(HitResult result, CallbackInfo ci) {
		if ((Object) this instanceof Snowball s) {
			Tracker.onSnowballHit(s, result);
		}
	}
}
