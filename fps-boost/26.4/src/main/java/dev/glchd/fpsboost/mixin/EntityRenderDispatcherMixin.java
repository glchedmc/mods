package dev.glchd.fpsboost.mixin;

import dev.glchd.fpsboost.FpsBoost;
import dev.glchd.fpsboost.FpsConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(EntityRenderDispatcher.class)
public class EntityRenderDispatcherMixin {
	@Inject(method = "shouldRender", at = @At("HEAD"), cancellable = true)
	private <E extends Entity> void fpsBoost$cullFar(E entity, Frustum culler, double camX, double camY, double camZ, float partialTicks, CallbackInfoReturnable<Boolean> cir) {
		FpsConfig c = FpsConfig.get();
		boolean occ = dev.glchd.fpsboost.Occlusion.active();
		if (!c.enabled || (!c.cullEntities && !occ)) {
			return;
		}
		if (c.keepPlayers && entity instanceof Player) {
			return;
		}
		if (entity.isCurrentlyGlowing()) {
			return; // ESP / spectral highlights stay visible
		}
		Minecraft mc = Minecraft.getInstance();
		Entity cam = mc.getCameraEntity();
		if (entity == cam || (cam != null && (entity.hasPassenger(cam) || cam.hasPassenger(entity)))) {
			return;
		}
		double d2 = entity.distanceToSqr(camX, camY, camZ);
		double max = c.entityDistance;
		if (c.cullEntities && d2 > max * max) {
			FpsBoost.culledEntities++;
			cir.setReturnValue(false);
			return;
		}
		if (occ && d2 > 16.0) {
			net.minecraft.world.phys.AABB b = entity.getBoundingBox();
			if (dev.glchd.fpsboost.Occlusion.hidden(entity.getId() | (1L << 62), new net.minecraft.world.phys.Vec3(camX, camY, camZ), b.minX, b.minY, b.minZ, b.maxX, b.maxY, b.maxZ)) {
				FpsBoost.occludedEntities++;
				cir.setReturnValue(false);
			}
		}
	}
}
