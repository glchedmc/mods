package dev.glchd.laptop.client.mixin;

import dev.glchd.laptop.client.Cam;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.Gui;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Gui.class)
public abstract class GuiMixin {
	/** The FaceTime pass only needs the world: skip the GUI while it runs. */
	@Inject(method = "extractRenderState", at = @At("HEAD"), cancellable = true)
	private void laptop$noGuiInCamPass(DeltaTracker deltaTracker, boolean shouldRenderLevel, boolean resourcesLoaded, CallbackInfo ci) {
		if (Cam.active) {
			ci.cancel();
		}
	}
}
