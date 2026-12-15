package dev.glchd.sortstorm.mixin;

import dev.glchd.sortstorm.search.SearchHooks;
import net.minecraft.client.KeyboardHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.input.CharacterEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Typed characters for the search. Hooked here instead of overriding charTyped on the container screen,
 * so it still works if the old standalone search mod (which overrides that method) is installed too.
 */
@Mixin(KeyboardHandler.class)
public abstract class KeyboardHandlerMixin {
	@Inject(method = "charTyped", at = @At("HEAD"), cancellable = true)
	private void sortStorm$searchChar(long window, CharacterEvent event, CallbackInfo ci) {
		if (Minecraft.getInstance().gui.screen() instanceof AbstractContainerScreen<?> screen && SearchHooks.onChar(screen, event)) {
			ci.cancel();
		}
	}
}
