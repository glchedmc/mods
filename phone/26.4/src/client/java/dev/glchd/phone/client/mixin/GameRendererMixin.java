package dev.glchd.phone.client.mixin;

import com.mojang.blaze3d.pipeline.RenderTarget;
import dev.glchd.phone.client.SelfieCam;
import dev.glchd.phone.client.TargetSwap;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameRenderer.class)
public abstract class GameRendererMixin implements TargetSwap {
	@Shadow
	@Final
	@Mutable
	private RenderTarget mainRenderTarget;

	@Override
	public RenderTarget phone$getTarget() {
		return this.mainRenderTarget;
	}

	@Override
	public void phone$setTarget(RenderTarget target) {
		this.mainRenderTarget = target;
	}

	@Inject(method = "extract", at = @At("HEAD"))
	private void phone$selfiePass(DeltaTracker deltaTracker, boolean advanceGameTime, CallbackInfo ci) {
		SelfieCam.pre((GameRenderer) (Object) this, this, deltaTracker, advanceGameTime);
	}
}
