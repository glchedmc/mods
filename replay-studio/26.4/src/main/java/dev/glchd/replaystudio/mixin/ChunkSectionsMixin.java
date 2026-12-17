package dev.glchd.replaystudio.mixin;

import dev.glchd.replaystudio.replay.Playback;
import net.minecraft.client.renderer.chunk.ChunkSectionsToRender;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Green screen "hide terrain" (26.4 copy): skip every chunk draw, so only entities/players are drawn over the chroma colour. */
@Mixin(ChunkSectionsToRender.class)
public abstract class ChunkSectionsMixin {
	@Inject(method = "renderGroup", at = @At("HEAD"), cancellable = true)
	private void replaystudio$hideGroup(CallbackInfo ci) {
		if (Playback.hideTerrain()) {
			ci.cancel();
		}
	}

	@Inject(method = "renderLayers", at = @At("HEAD"), cancellable = true)
	private void replaystudio$hideLayers(CallbackInfo ci) {
		if (Playback.hideTerrain()) {
			ci.cancel();
		}
	}
}
