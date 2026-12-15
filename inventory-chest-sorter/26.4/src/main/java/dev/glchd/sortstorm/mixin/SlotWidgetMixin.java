package dev.glchd.sortstorm.mixin;

import dev.glchd.sortstorm.search.SearchHooks;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.inventory.SlotWidget;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 26.4: slots are drawn by SlotWidget; hides slots that do not match the search (when that option is on). */
@Mixin(SlotWidget.class)
public abstract class SlotWidgetMixin {
	@Inject(method = "extractWidgetRenderState", at = @At("HEAD"), cancellable = true)
	private void sortStorm$searchHide(GuiGraphicsExtractor graphics, CallbackInfo ci) {
		if (SearchHooks.hideSlot(((SlotWidget) (Object) this).slot())) {
			ci.cancel();
		}
	}
}
