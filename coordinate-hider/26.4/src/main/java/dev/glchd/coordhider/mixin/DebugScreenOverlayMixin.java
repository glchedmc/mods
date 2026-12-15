package dev.glchd.coordhider.mixin;

import dev.glchd.coordhider.CoordHiderMod;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.DebugScreenOverlay;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(DebugScreenOverlay.class)
public class DebugScreenOverlayMixin {
	@Inject(method = "extractRenderState", at = @At("HEAD"))
	private void coordhider$begin(GuiGraphicsExtractor graphics, CallbackInfo ci) {
		CoordHiderMod.drawingDebug = true;
	}

	@Inject(method = "extractRenderState", at = @At("RETURN"))
	private void coordhider$end(GuiGraphicsExtractor graphics, CallbackInfo ci) {
		CoordHiderMod.drawingDebug = false;
	}
}
