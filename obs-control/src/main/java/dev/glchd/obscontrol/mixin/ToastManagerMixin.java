package dev.glchd.obscontrol.mixin;

import dev.glchd.obscontrol.Events;
import net.minecraft.client.gui.components.toasts.AdvancementToast;
import net.minecraft.client.gui.components.toasts.Toast;
import net.minecraft.client.gui.components.toasts.ToastManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** An advancement or challenge toast popping up means one was just earned. */
@Mixin(ToastManager.class)
public class ToastManagerMixin {
	@Inject(method = "addToast", at = @At("HEAD"))
	private void obs$onToast(Toast toast, CallbackInfo ci) {
		if (toast instanceof AdvancementToast) {
			Events.advancement();
		}
	}
}
