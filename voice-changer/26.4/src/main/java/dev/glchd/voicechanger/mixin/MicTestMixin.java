package dev.glchd.voicechanger.mixin;

import de.maxhenkel.voicechat.voice.client.MicThread;
import dev.glchd.voicechanger.AudioEngine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Makes Simple Voice Chat's own "Test microphone" button play your changed voice, so you can preview it anywhere
 * (even in the main menu). Optional: if SVC is missing or changes this code, the mixin is skipped and nothing breaks.
 */
@Pseudo
@Mixin(targets = "de.maxhenkel.voicechat.gui.widgets.MicTestButton$VoiceThread", remap = false)
public abstract class MicTestMixin {
	@Redirect(method = "run", at = @At(value = "INVOKE", target = "Lde/maxhenkel/voicechat/voice/client/MicThread;pollProcessedAudio(Z)[S"), require = 0, remap = false)
	private short[] voice_changer$changeTestAudio(MicThread mic, boolean b) {
		short[] in = mic.pollProcessedAudio(b);
		return in == null ? null : AudioEngine.TEST.process(in);
	}
}
