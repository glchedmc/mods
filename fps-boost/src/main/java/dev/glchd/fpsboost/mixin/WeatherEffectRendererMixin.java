package dev.glchd.fpsboost.mixin;

import dev.glchd.fpsboost.FpsBoost;
import dev.glchd.fpsboost.FpsConfig;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.WeatherEffectRenderer;
import net.minecraft.client.renderer.state.level.WeatherRenderState;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(WeatherEffectRenderer.class)
public class WeatherEffectRendererMixin {
	@Inject(method = "extractRenderState", at = @At("HEAD"), cancellable = true)
	private void fpsBoost$hide(ClientLevel level, float partialTicks, Vec3 cameraPos, WeatherRenderState renderState, CallbackInfo ci) {
		FpsConfig c = FpsConfig.get();
		if (c.enabled && c.hideWeather) {
			renderState.reset();
			if (level.getRainLevel(partialTicks) > 0) {
				FpsBoost.hiddenWeatherFrames++;
			}
			ci.cancel();
		}
	}
}
