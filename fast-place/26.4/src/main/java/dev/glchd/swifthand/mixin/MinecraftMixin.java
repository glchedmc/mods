package dev.glchd.swifthand.mixin;

import dev.glchd.swifthand.SwiftHandMod;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Shortens Minecraft.rightClickDelay after each use, and prevents a second
 * startUseItem in the same tick when the delay is set to 0 (a fresh click also
 * satisfies the hold-to-use check).
 */
@Mixin(Minecraft.class)
public class MinecraftMixin {
	@Shadow
	private int rightClickDelay;

	@Unique
	private boolean swiftHand$usedThisTick;

	@Inject(method = "tick", at = @At("HEAD"))
	private void swiftHand$beginTick(CallbackInfo ci) {
		this.swiftHand$usedThisTick = false;
	}

	@Inject(method = "startUseItem", at = @At("HEAD"), cancellable = true)
	private void swiftHand$guard(CallbackInfo ci) {
		if (this.swiftHand$usedThisTick) {
			ci.cancel();
		}
	}

	@Inject(method = "startUseItem", at = @At("RETURN"))
	private void swiftHand$adjustDelay(CallbackInfo ci) {
		Minecraft mc = (Minecraft) (Object) this;
		if (mc.gameMode == null || mc.gameMode.isDestroying()) {
			return;
		}
		this.swiftHand$usedThisTick = true;
		if (SwiftHandMod.shouldAdjustDelay(mc)) {
			this.rightClickDelay = SwiftHandMod.delayTicks();
		}
	}
}
