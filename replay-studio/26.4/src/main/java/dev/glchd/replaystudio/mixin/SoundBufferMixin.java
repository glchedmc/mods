package dev.glchd.replaystudio.mixin;

import com.mojang.blaze3d.audio.SoundBuffer;
import dev.glchd.replaystudio.audio.AudioCapture;
import java.nio.ByteBuffer;
import javax.sound.sampled.AudioFormat;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Keeps a copy of every decoded sound buffer so clip recording can mix game audio (view/record only, never changes sound). */
@Mixin(SoundBuffer.class)
public abstract class SoundBufferMixin {
	@Inject(method = "<init>", at = @At("RETURN"))
	private void replaystudio$copy(ByteBuffer data, AudioFormat format, CallbackInfo ci) {
		try {
			AudioCapture.onBufferCreated(this, data, format);
		} catch (Throwable ignored) {
		}
	}
}
