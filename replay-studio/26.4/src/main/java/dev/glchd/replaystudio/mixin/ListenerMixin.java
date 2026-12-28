package dev.glchd.replaystudio.mixin;

import com.mojang.blaze3d.audio.Listener;
import com.mojang.blaze3d.audio.ListenerTransform;
import dev.glchd.replaystudio.audio.AudioCapture;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Remembers the sound listener position/orientation for distance and stereo panning of recorded game audio. */
@Mixin(Listener.class)
public abstract class ListenerMixin {
	@Inject(method = "setTransform", at = @At("HEAD"))
	private void replaystudio$listener(ListenerTransform t, CallbackInfo ci) {
		try {
			AudioCapture.listener(t.position().x, t.position().y, t.position().z, t.forward().x, t.forward().y, t.forward().z);
		} catch (Throwable ignored) {
		}
	}
}
