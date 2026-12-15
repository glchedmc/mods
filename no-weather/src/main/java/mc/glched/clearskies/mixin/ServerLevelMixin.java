package mc.glched.clearskies.mixin;

import mc.glched.clearskies.ClearSkiesConfig;

import mc.glched.clearskies.ClearSkiesConfig;

import net.minecraft.network.protocol.game.ClientboundGameEventPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.saveddata.WeatherData;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerLevel.class)
public abstract class ServerLevelMixin extends LevelMixin {
	@Shadow
	public abstract WeatherData getWeatherData();

	@Shadow
	public abstract MinecraftServer getServer();

	@Inject(method = "advanceWeatherCycle", at = @At("HEAD"), cancellable = true)
	private void clearSkies$stopWeatherCycle(CallbackInfo ci) {
		if (!ClearSkiesConfig.world()) {
			return;
		}
		ServerLevel self = (ServerLevel) (Object) this;
		WeatherData data = this.getWeatherData();
		boolean wasRaining = this.rainLevel > 0.0F || this.oRainLevel > 0.0F;
		boolean wasThundering = this.thunderLevel > 0.0F || this.oThunderLevel > 0.0F;
		float oldRain = this.rainLevel;
		float oldThunder = this.thunderLevel;

		data.setRaining(false);
		data.setThundering(false);
		if (data.getClearWeatherTime() <= 0) {
			data.setClearWeatherTime(Integer.MAX_VALUE);
		}

		this.oRainLevel = 0.0F;
		this.rainLevel = 0.0F;
		this.oThunderLevel = 0.0F;
		this.thunderLevel = 0.0F;

		if (oldRain != 0.0F || wasRaining) {
			this.getServer().getPlayerList().broadcastAll(
				new ClientboundGameEventPacket(ClientboundGameEventPacket.RAIN_LEVEL_CHANGE, 0.0F),
				self.dimension()
			);
		}
		if (oldThunder != 0.0F || wasThundering) {
			this.getServer().getPlayerList().broadcastAll(
				new ClientboundGameEventPacket(ClientboundGameEventPacket.THUNDER_LEVEL_CHANGE, 0.0F),
				self.dimension()
			);
		}
		if (wasRaining) {
			this.getServer().getPlayerList().broadcastAll(
				new ClientboundGameEventPacket(ClientboundGameEventPacket.STOP_RAINING, 0.0F)
			);
		}

		ci.cancel();
	}

	@Inject(method = "tickThunder", at = @At("HEAD"), cancellable = true)
	private void clearSkies$noLightning(LevelChunk chunk, CallbackInfo ci) {
		if (!ClearSkiesConfig.lightning()) {
			return;
		}
		ci.cancel();
	}

	@Inject(method = "prepareWeather", at = @At("HEAD"), cancellable = true)
	private void clearSkies$prepareClear(WeatherData weatherData, CallbackInfo ci) {
		if (!ClearSkiesConfig.world()) {
			return;
		}
		this.rainLevel = 0.0F;
		this.oRainLevel = 0.0F;
		this.thunderLevel = 0.0F;
		this.oThunderLevel = 0.0F;
		ci.cancel();
	}
}
