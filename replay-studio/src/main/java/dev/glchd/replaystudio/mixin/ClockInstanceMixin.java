package dev.glchd.replaystudio.mixin;

import dev.glchd.replaystudio.replay.Playback;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Time-of-day override for the sky while a replay is open (local view only). */
@Mixin(targets = "net.minecraft.client.ClientClockManager$ClientClockInstance")
public abstract class ClockInstanceMixin {
	@Inject(method = "totalTicks", at = @At("RETURN"), cancellable = true)
	private void replaystudio$time(CallbackInfoReturnable<Long> cir) {
		long t = Playback.timeOverride();
		if (t != Long.MIN_VALUE) {
			cir.setReturnValue(t);
		}
	}

	@Inject(method = "partialTick", at = @At("RETURN"), cancellable = true)
	private void replaystudio$partial(CallbackInfoReturnable<Float> cir) {
		if (Playback.timeOverride() != Long.MIN_VALUE) {
			cir.setReturnValue(0f);
		}
	}
}
