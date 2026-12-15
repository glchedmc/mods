package mc.glched.clearskies.mixin;

import mc.glched.clearskies.ClearSkiesConfig;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.WeatherEffectRenderer;
import net.minecraft.client.renderer.state.level.WeatherRenderState;
import net.minecraft.world.phys.Vec3;

import com.mojang.renderpearl.api.commands.RenderPass;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(WeatherEffectRenderer.class)
public abstract class WeatherEffectRendererMixin {
	@Inject(method = "extractRenderState", at = @At("HEAD"), cancellable = true)
	private void clearSkies$noWeatherRenderState(ClientLevel level, float partialTick, Vec3 cameraPosition, WeatherRenderState renderState, CallbackInfo ci) {
		if (!ClearSkiesConfig.visuals()) {
			return;
		}
		if (!ClearSkiesConfig.visuals()) {
			return;
		}
		renderState.rainColumns.clear();
		renderState.snowColumns.clear();
		ci.cancel();
	}

	@Inject(method = "prepare", at = @At("HEAD"), cancellable = true)
	private void clearSkies$noWeatherPrepare(Vec3 cameraPosition, WeatherRenderState renderState, CallbackInfo ci) {
		if (!ClearSkiesConfig.visuals()) {
			return;
		}
		renderState.rainColumns.clear();
		renderState.snowColumns.clear();
		ci.cancel();
	}

	@Inject(method = "render(Lnet/minecraft/client/renderer/state/level/WeatherRenderState;Lcom/mojang/renderpearl/api/commands/RenderPass;Lnet/minecraft/client/renderer/oit/OitStage;)V", at = @At("HEAD"), cancellable = true)
	private void clearSkies$noWeatherRender(WeatherRenderState renderState, RenderPass renderPass, net.minecraft.client.renderer.oit.OitStage oitStage, CallbackInfo ci) {
		ci.cancel();
	}
}
