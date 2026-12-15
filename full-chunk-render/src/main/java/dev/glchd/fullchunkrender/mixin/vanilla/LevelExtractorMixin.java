package dev.glchd.fullchunkrender.mixin.vanilla;

import dev.glchd.fullchunkrender.Backends;
import dev.glchd.fullchunkrender.VanillaBackend;
import net.minecraft.client.SectionUpdateTracker;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.extract.LevelExtractor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LevelExtractor.class)
public abstract class LevelExtractorMixin {
	@Shadow
	private SectionUpdateTracker sectionUpdateTracker;
	@Shadow
	private ClientLevel level;

	/** Right after vanilla queued the dirty sections it can see, queue the ones it cannot see (yet). */
	@Inject(method = "extract", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/extract/LevelExtractor;extractVisibleEntities"))
	private void fcr$buildHidden(CallbackInfo ci) {
		if (Backends.get() instanceof VanillaBackend vb) {
			vb.afterVisibleSectionUpdates(this.sectionUpdateTracker, this.level);
		}
	}
}
