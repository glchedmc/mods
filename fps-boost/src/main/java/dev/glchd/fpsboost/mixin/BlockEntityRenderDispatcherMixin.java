package dev.glchd.fpsboost.mixin;

import dev.glchd.fpsboost.FpsBoost;
import dev.glchd.fpsboost.FpsConfig;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(BlockEntityRenderDispatcher.class)
public class BlockEntityRenderDispatcherMixin {
	@Shadow
	private Vec3 cameraPos;

	@Inject(method = "tryExtractRenderState", at = @At("HEAD"), cancellable = true)
	private <E extends BlockEntity, S extends BlockEntityRenderState> void fpsBoost$cullFar(E blockEntity, float partialTicks,
			net.minecraft.client.renderer.feature.ModelFeatureRenderer.CrumblingOverlay breakProgress, boolean isGloballyRendered, CallbackInfoReturnable<S> cir) {
		FpsConfig c = FpsConfig.get();
		boolean occ = dev.glchd.fpsboost.Occlusion.active();
		if (!c.enabled || (!c.cullBlockEntities && !occ) || cameraPos == null || isGloballyRendered) {
			return;
		}
		net.minecraft.core.BlockPos p = blockEntity.getBlockPos();
		double d2 = p.distToCenterSqr(cameraPos);
		double max = c.blockEntityDistance;
		if (c.cullBlockEntities && d2 > max * max) {
			FpsBoost.culledBlockEntities++;
			cir.setReturnValue(null);
			return;
		}
		if (occ && d2 > 16.0 && dev.glchd.fpsboost.Occlusion.hidden(p.asLong(), cameraPos, p.getX(), p.getY(), p.getZ(), p.getX() + 1, p.getY() + 1, p.getZ() + 1)) {
			FpsBoost.occludedBlockEntities++;
			cir.setReturnValue(null);
		}
	}
}
