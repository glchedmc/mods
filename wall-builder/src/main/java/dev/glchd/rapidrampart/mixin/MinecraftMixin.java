package dev.glchd.rapidrampart.mixin;

import dev.glchd.rapidrampart.RapidRampartMod;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
public class MinecraftMixin {
	@Shadow
	private int rightClickDelay;

	@Inject(method = "startUseItem", at = @At("HEAD"), cancellable = true)
	private void rapidRampart$onUse(CallbackInfo ci) {
		if (RapidRampartMod.onUse((Minecraft) (Object) this)) {
			this.rightClickDelay = 4;
			ci.cancel();
		}
	}
}
