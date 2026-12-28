package dev.glchd.replaystudio.mixin;

import com.mojang.blaze3d.audio.Channel;
import com.mojang.blaze3d.audio.SoundBuffer;
import dev.glchd.replaystudio.audio.AudioCapture;
import net.minecraft.client.sounds.AudioStream;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Tracks each OpenAL channel's sound, volume, pitch, position and play state for the clip audio mixer. */
@Mixin(Channel.class)
public abstract class ChannelMixin {
	@Inject(method = "attachStaticBuffer", at = @At("HEAD"))
	private void replaystudio$static(SoundBuffer buffer, CallbackInfo ci) {
		try {
			AudioCapture.onAttachStatic(this, buffer);
		} catch (Throwable ignored) {
		}
	}

	@ModifyVariable(method = "attachBufferStream", at = @At("HEAD"), argsOnly = true)
	private AudioStream replaystudio$stream(AudioStream stream) {
		try {
			return AudioCapture.onAttachStream(this, stream);
		} catch (Throwable t) {
			return stream;
		}
	}

	@Inject(method = "play", at = @At("HEAD"))
	private void replaystudio$play(CallbackInfo ci) {
		try {
			AudioCapture.onPlay(this);
		} catch (Throwable ignored) {
		}
	}

	@Inject(method = "unpause", at = @At("HEAD"))
	private void replaystudio$unpause(CallbackInfo ci) {
		try {
			AudioCapture.onPause(this, false);
		} catch (Throwable ignored) {
		}
	}

	@Inject(method = "pause", at = @At("HEAD"))
	private void replaystudio$pause(CallbackInfo ci) {
		try {
			AudioCapture.onPause(this, true);
		} catch (Throwable ignored) {
		}
	}

	@Inject(method = "stop", at = @At("HEAD"))
	private void replaystudio$stop(CallbackInfo ci) {
		try {
			AudioCapture.onStop(this);
		} catch (Throwable ignored) {
		}
	}

	@Inject(method = "destroy", at = @At("HEAD"))
	private void replaystudio$destroy(CallbackInfo ci) {
		try {
			AudioCapture.onDestroy(this);
		} catch (Throwable ignored) {
		}
	}

	@Inject(method = "setVolume", at = @At("HEAD"))
	private void replaystudio$volume(float volume, CallbackInfo ci) {
		try {
			AudioCapture.onVolume(this, volume);
		} catch (Throwable ignored) {
		}
	}

	@Inject(method = "setPitch", at = @At("HEAD"))
	private void replaystudio$pitch(float pitch, CallbackInfo ci) {
		try {
			AudioCapture.onPitch(this, pitch);
		} catch (Throwable ignored) {
		}
	}

	@Inject(method = "setLooping", at = @At("HEAD"))
	private void replaystudio$loop(boolean looping, CallbackInfo ci) {
		try {
			AudioCapture.onLooping(this, looping);
		} catch (Throwable ignored) {
		}
	}

	@Inject(method = "setSelfPosition", at = @At("HEAD"))
	private void replaystudio$pos(Vec3 pos, CallbackInfo ci) {
		try {
			AudioCapture.onPosition(this, pos.x, pos.y, pos.z);
		} catch (Throwable ignored) {
		}
	}

	@Inject(method = "setRelative", at = @At("HEAD"))
	private void replaystudio$relative(boolean relative, CallbackInfo ci) {
		try {
			AudioCapture.onRelative(this, relative);
		} catch (Throwable ignored) {
		}
	}

	@Inject(method = "linearAttenuation", at = @At("HEAD"))
	private void replaystudio$linear(float distance, CallbackInfo ci) {
		try {
			AudioCapture.onAttenuation(this, true, distance);
		} catch (Throwable ignored) {
		}
	}

	@Inject(method = "disableAttenuation", at = @At("HEAD"))
	private void replaystudio$noAtten(CallbackInfo ci) {
		try {
			AudioCapture.onAttenuation(this, false, 0f);
		} catch (Throwable ignored) {
		}
	}
}
