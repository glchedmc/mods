package dev.glchd.replaystudio.mixin;

import dev.glchd.replaystudio.replay.Playback;
import dev.glchd.replaystudio.replay.PoseKey;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.state.ArmedEntityRenderState;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Hands a ghost's keyframed limb pose and recorded arm swing to its render state. */
@Mixin(EntityRenderer.class)
public abstract class EntityRendererMixin {
	@Inject(method = "createRenderState(Lnet/minecraft/world/entity/Entity;F)Lnet/minecraft/client/renderer/entity/state/EntityRenderState;", at = @At("RETURN"))
	private void replaystudio$pose(Entity entity, float partialTicks, CallbackInfoReturnable<EntityRenderState> cir) {
		if (!Playback.active() || !Playback.isGhost(entity)) {
			return;
		}
		EntityRenderState state = cir.getReturnValue();
		state.setData(PoseKey.KEY, Playback.poseFor(entity));
		float swing = Playback.swingFor(entity);
		if (!Float.isNaN(swing) && state instanceof ArmedEntityRenderState a) {
			a.swingAnimation = swing;
		}
	}
}
