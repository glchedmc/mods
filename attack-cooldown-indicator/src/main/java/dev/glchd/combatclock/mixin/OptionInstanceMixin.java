package dev.glchd.combatclock.mixin;

import dev.glchd.combatclock.ClockMod;
import net.minecraft.client.AttackIndicatorStatus;
import net.minecraft.client.OptionInstance;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(OptionInstance.class)
public class OptionInstanceMixin {
	@Inject(method = "get", at = @At("RETURN"), cancellable = true)
	private void combatClock$hideVanillaIndicator(CallbackInfoReturnable<Object> cir) {
		if (ClockMod.hidingVanillaIndicator && cir.getReturnValue() instanceof AttackIndicatorStatus) {
			cir.setReturnValue(AttackIndicatorStatus.OFF);
		}
	}
}
