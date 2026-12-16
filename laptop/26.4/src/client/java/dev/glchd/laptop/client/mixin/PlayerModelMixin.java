package dev.glchd.laptop.client.mixin;

import dev.glchd.laptop.client.LaptopView;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Your own player (only on your screen): typing pose at the laptop, legs folded and body lowered when seated. */
@Mixin(PlayerModel.class)
public abstract class PlayerModelMixin {
	@Inject(method = "setupAnim(Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;)V", at = @At("TAIL"))
	private void laptop$pose(AvatarRenderState state, CallbackInfo ci) {
		LaptopView.pose((PlayerModel) (Object) this, state);
	}
}
