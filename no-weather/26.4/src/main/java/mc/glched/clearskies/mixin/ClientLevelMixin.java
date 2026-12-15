package mc.glched.clearskies.mixin;

import mc.glched.clearskies.ClearSkiesConfig;

import net.minecraft.client.multiplayer.ClientLevel;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientLevel.class)
public abstract class ClientLevelMixin {
	@Shadow
	private int rainSoundTime;

	@Inject(method = "tickWeatherEffects", at = @At("HEAD"), cancellable = true)
	private void clearSkies$noWeatherEffects(CallbackInfo ci) {
		if (!ClearSkiesConfig.sounds()) {
			return;
		}
		this.rainSoundTime = 0;
		ci.cancel();
	}
}
