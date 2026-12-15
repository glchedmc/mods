package dev.glchd.fpsboost.mixin;

import com.mojang.blaze3d.platform.FramerateLimitTracker;
import dev.glchd.fpsboost.FpsBoost;
import dev.glchd.fpsboost.FpsConfig;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(FramerateLimitTracker.class)
public class FramerateLimitTrackerMixin {
	@Inject(method = "getFramerateLimit", at = @At("RETURN"), cancellable = true)
	private void fpsBoost$unfocused(CallbackInfoReturnable<Integer> cir) {
		FpsConfig c = FpsConfig.get();
		if (!c.enabled || !c.unfocusedCap || FpsBoost.dynamicFpsLoaded()) {
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		boolean unfocused = FpsBoost.testForceUnfocused || (mc.getWindow() != null && !mc.getWindow().isFocused());
		if (unfocused && cir.getReturnValueI() > c.unfocusedFps) {
			FpsBoost.cappedUnfocused++;
			cir.setReturnValue(c.unfocusedFps);
		}
	}
}
