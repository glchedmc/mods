package dev.glchd.replaystudio.mixin;

import dev.glchd.replaystudio.replay.Playback;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Green screen (26.4 copy): the main pass clears to the camera fog colour, so set that to the chroma colour and skip the sky. */
@Mixin(LevelRenderer.class)
public abstract class LevelRendererMixin {
	@Shadow
	@Final
	private LevelRenderState levelRenderState;

	@Inject(method = "render", at = @At("HEAD"))
	private void replaystudio$chromaClear(CallbackInfo ci) {
		if (Playback.chroma() && levelRenderState.cameraRenderState != null && levelRenderState.cameraRenderState.fogData != null) {
			int c = Playback.chromaColor();
			levelRenderState.cameraRenderState.fogData.color.set((c >> 16 & 255) / 255f, (c >> 8 & 255) / 255f, (c & 255) / 255f, 1f);
		}
	}

	@Inject(method = "shouldRenderSky", at = @At("HEAD"), cancellable = true)
	private void replaystudio$noSky(CallbackInfoReturnable<Boolean> cir) {
		if (Playback.chroma()) {
			cir.setReturnValue(false);
		}
	}
}
