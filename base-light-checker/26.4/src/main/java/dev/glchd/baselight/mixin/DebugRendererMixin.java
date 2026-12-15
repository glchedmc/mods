package dev.glchd.baselight.mixin;

import dev.glchd.baselight.BaseLightRenderer;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.debug.DebugRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin({DebugRenderer.class})
public class DebugRendererMixin {
   @Inject(
      method = {"emitGizmos"},
      at = {@At("RETURN")}
   )
   private void baseLight$emitSpawnMarks(Frustum frustum, double camX, double camY, double camZ, float partialTick, CallbackInfo ci) {
      BaseLightRenderer.emit(camX, camY, camZ);
   }
}
