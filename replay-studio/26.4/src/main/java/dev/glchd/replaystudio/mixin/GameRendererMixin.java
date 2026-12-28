package dev.glchd.replaystudio.mixin;

import dev.glchd.replaystudio.capture.Capture;
import dev.glchd.replaystudio.replay.Playback;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameRenderer.class)
public abstract class GameRendererMixin {
	@Inject(method = "extract", at = @At("HEAD"))
	private void replaystudio$playback(DeltaTracker deltaTracker, boolean advanceGameTime, CallbackInfo ci) {
		Playback.frame();
	}

	/** World (and post effects) done, GUI not drawn yet: render-job frames are taken here. */
	@Inject(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/render/GuiRenderer;render()V"))
	private void replaystudio$beforeGui(CallbackInfo ci) {
		Capture.onFrame(((GameRenderer) (Object) this).mainRenderTarget(), false);
		dev.glchd.replaystudio.capture.PhotoCapture.onFrame(((GameRenderer) (Object) this).mainRenderTarget(), false);
	}

	@Inject(method = "render", at = @At("RETURN"))
	private void replaystudio$afterFrame(CallbackInfo ci) {
		Capture.onFrame(((GameRenderer) (Object) this).mainRenderTarget(), true);
		dev.glchd.replaystudio.capture.PhotoCapture.onFrame(((GameRenderer) (Object) this).mainRenderTarget(), true);
	}
}
