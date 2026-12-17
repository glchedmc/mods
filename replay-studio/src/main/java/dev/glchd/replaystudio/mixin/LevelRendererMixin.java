package dev.glchd.replaystudio.mixin;

import dev.glchd.replaystudio.replay.Playback;
import net.minecraft.client.renderer.LevelRenderer;
import org.joml.Vector4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** Green screen: clear to the chroma colour and skip the sky pass. */
@Mixin(LevelRenderer.class)
public abstract class LevelRendererMixin {
	@ModifyVariable(method = "render", at = @At("HEAD"), argsOnly = true)
	private Vector4f replaystudio$chromaClear(Vector4f fogColor) {
		if (Playback.chroma()) {
			int c = Playback.chromaColor();
			return new Vector4f((c >> 16 & 255) / 255f, (c >> 8 & 255) / 255f, (c & 255) / 255f, 1f);
		}
		return fogColor;
	}

	@ModifyVariable(method = "render", at = @At("HEAD"), argsOnly = true, ordinal = 1)
	private boolean replaystudio$noSky(boolean shouldRenderSky) {
		return shouldRenderSky && !Playback.chroma();
	}
}
