package mc.glched.clearskies.mixin;

import mc.glched.clearskies.ClearSkiesConfig;

import net.minecraft.world.level.saveddata.WeatherData;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(WeatherData.class)
public abstract class WeatherDataMixin {
	@Inject(method = "isRaining", at = @At("HEAD"), cancellable = true)
	private void clearSkies$neverRaining(CallbackInfoReturnable<Boolean> cir) {
		if (!ClearSkiesConfig.world()) {
			return;
		}
		cir.setReturnValue(false);
	}

	@Inject(method = "isThundering", at = @At("HEAD"), cancellable = true)
	private void clearSkies$neverThundering(CallbackInfoReturnable<Boolean> cir) {
		if (!ClearSkiesConfig.world()) {
			return;
		}
		cir.setReturnValue(false);
	}

	@ModifyVariable(method = "setRaining", at = @At("HEAD"), argsOnly = true)
	private boolean clearSkies$forceNotRaining(boolean raining) {
		return ClearSkiesConfig.world() ? false : raining;
	}

	@ModifyVariable(method = "setThundering", at = @At("HEAD"), argsOnly = true)
	private boolean clearSkies$forceNotThundering(boolean thundering) {
		return ClearSkiesConfig.world() ? false : thundering;
	}
}
