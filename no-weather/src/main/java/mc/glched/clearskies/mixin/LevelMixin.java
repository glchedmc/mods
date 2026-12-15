package mc.glched.clearskies.mixin;

import mc.glched.clearskies.ClearSkiesConfig;

import net.minecraft.world.level.Level;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Level.class)
public abstract class LevelMixin {
	@Shadow
	protected float oRainLevel;

	@Shadow
	protected float rainLevel;

	@Shadow
	protected float oThunderLevel;

	@Shadow
	protected float thunderLevel;

	@Inject(method = "getRainLevel", at = @At("HEAD"), cancellable = true)
	private void clearSkies$noRainLevel(float partialTick, CallbackInfoReturnable<Float> cir) {
		if (!ClearSkiesConfig.world() && !(ClearSkiesConfig.visuals() && ((Level) (Object) this).isClientSide())) {
			return;
		}
		cir.setReturnValue(0.0F);
	}

	@Inject(method = "getThunderLevel", at = @At("HEAD"), cancellable = true)
	private void clearSkies$noThunderLevel(float partialTick, CallbackInfoReturnable<Float> cir) {
		if (!ClearSkiesConfig.world() && !(ClearSkiesConfig.visuals() && ((Level) (Object) this).isClientSide())) {
			return;
		}
		cir.setReturnValue(0.0F);
	}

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

	@Inject(method = "setRainLevel", at = @At("HEAD"), cancellable = true)
	private void clearSkies$blockSetRainLevel(float level, CallbackInfo ci) {
		if (!ClearSkiesConfig.world()) {
			return;
		}
		this.oRainLevel = 0.0F;
		this.rainLevel = 0.0F;
		ci.cancel();
	}

	@Inject(method = "setThunderLevel", at = @At("HEAD"), cancellable = true)
	private void clearSkies$blockSetThunderLevel(float level, CallbackInfo ci) {
		if (!ClearSkiesConfig.world()) {
			return;
		}
		this.oThunderLevel = 0.0F;
		this.thunderLevel = 0.0F;
		ci.cancel();
	}
}
