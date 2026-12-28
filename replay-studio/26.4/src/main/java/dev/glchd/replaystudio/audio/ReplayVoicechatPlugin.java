package dev.glchd.replaystudio.audio;

import de.maxhenkel.voicechat.api.VoicechatPlugin;
import de.maxhenkel.voicechat.api.events.ClientReceiveSoundEvent;
import de.maxhenkel.voicechat.api.events.ClientSoundEvent;
import de.maxhenkel.voicechat.api.events.EventRegistration;

/**
 * Optional Simple Voice Chat integration (entrypoint "voicechat"). Only loaded by Simple Voice Chat itself, so the mod
 * starts normally without it. Copies incoming and outgoing voice frames into the clip audio recorder; never modifies audio.
 */
public class ReplayVoicechatPlugin implements VoicechatPlugin {
	@Override
	public String getPluginId() {
		return "replaystudio";
	}

	@Override
	public void registerEvents(EventRegistration registration) {
		registration.registerEvent(ClientSoundEvent.class, event -> {
			try {
				AudioCapture.voiceFrame(event.getRawAudio(), "You");
			} catch (Throwable ignored) {
			}
		});
		registration.registerEvent(ClientReceiveSoundEvent.class, event -> {
			try {
				AudioCapture.voiceFrame(event.getRawAudio(), null);
			} catch (Throwable ignored) {
			}
		});
	}
}
