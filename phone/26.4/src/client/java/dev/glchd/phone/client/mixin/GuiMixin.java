package dev.glchd.phone.client.mixin;

import dev.glchd.phone.client.SelfieCam;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.Gui;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Gui.class)
public abstract class GuiMixin {
	/** The selfie pass only needs the world: skip the GUI while it runs so nothing is drawn or advanced twice. */
	@Inject(method = "extractRenderState", at = @At("HEAD"), cancellable = true)
	private void phone$noGuiInSelfiePass(DeltaTracker deltaTracker, boolean shouldRenderLevel, boolean resourcesLoaded, CallbackInfo ci) {
		if (SelfieCam.active) {
			ci.cancel();
		}
	}
}
