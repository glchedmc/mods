package dev.glchd.phone.client.mixin;

import dev.glchd.phone.client.SelfieCam;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Selfie pose: only inside the phone's own camera render, the subject holds both arms out toward the camera. */
@Mixin(PlayerModel.class)
public abstract class PlayerModelMixin { private static int DBG2;
	@Inject(method = "setupAnim(Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;)V", at = @At("TAIL"))
	private void phone$selfiePose(AvatarRenderState state, CallbackInfo ci) {
		if (SelfieCam.active && SelfieCam.poseSubject && state.id == SelfieCam.poseId) {
			SelfieCam.pose((PlayerModel) (Object) this);
		}
	}
}
