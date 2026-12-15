package mc.glched.clearskies.mixin;

import mc.glched.clearskies.ClearSkiesConfig;

import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.WeatherData;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MinecraftServer.class)
public abstract class MinecraftServerMixin {
	@Shadow
	public abstract WeatherData getWeatherData();

	@Inject(method = "setWeatherParameters", at = @At("HEAD"), cancellable = true)
	private void clearSkies$commandsStayClear(int clearWeatherTime, int weatherTime, boolean raining, boolean thundering, CallbackInfo ci) {
		if (!ClearSkiesConfig.world()) {
			return;
		}
		WeatherData data = this.getWeatherData();
		data.setClearWeatherTime(Math.max(clearWeatherTime, weatherTime));
		data.setRainTime(0);
		data.setThunderTime(0);
		data.setRaining(false);
		data.setThundering(false);
		ci.cancel();
	}
}
