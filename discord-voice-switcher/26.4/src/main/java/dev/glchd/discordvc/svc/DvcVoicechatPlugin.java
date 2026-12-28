package dev.glchd.discordvc.svc;

import de.maxhenkel.voicechat.api.VoicechatApi;
import de.maxhenkel.voicechat.api.VoicechatPlugin;
import de.maxhenkel.voicechat.api.events.ClientReceiveSoundEvent;
import de.maxhenkel.voicechat.api.events.ClientSoundEvent;
import de.maxhenkel.voicechat.api.events.ClientVoicechatConnectionEvent;
import de.maxhenkel.voicechat.api.events.EventRegistration;
import dev.glchd.discordvc.DiscordVoiceSwitcher;
import dev.glchd.discordvc.SvcBridge;
import dev.glchd.discordvc.core.DvcConfig;

/**
 * Simple Voice Chat plugin (loaded by SVC through the "voicechat" entrypoint, only when SVC is installed).
 * - ClientSoundEvent: measures your mic level and silences outgoing frames while the SVC mic is switched off.
 * - ClientReceiveSoundEvent: measures incoming voice chat audio and ducks it while someone talks in Discord.
 */
public final class DvcVoicechatPlugin implements VoicechatPlugin {
	public static volatile boolean registered;

	@Override
	public String getPluginId() {
		return "discordvc";
	}

	@Override
	public void initialize(VoicechatApi api) {
	}

	@Override
	public void registerEvents(EventRegistration reg) {
		reg.registerEvent(ClientSoundEvent.class, DvcVoicechatPlugin::onSound, 100);
		reg.registerEvent(ClientReceiveSoundEvent.class, DvcVoicechatPlugin::onReceive);
		reg.registerEvent(ClientReceiveSoundEvent.EntitySound.class, DvcVoicechatPlugin::onReceive);
		reg.registerEvent(ClientReceiveSoundEvent.LocationalSound.class, DvcVoicechatPlugin::onReceive);
		reg.registerEvent(ClientReceiveSoundEvent.StaticSound.class, DvcVoicechatPlugin::onReceive);
		reg.registerEvent(ClientVoicechatConnectionEvent.class, e -> SvcBridge.connected = e.isConnected());
		registered = true;
		DiscordVoiceSwitcher.LOGGER.info("Discord Voice Chat Switcher hooked into Simple Voice Chat");
	}

	private static void onSound(ClientSoundEvent e) {
		try {
			short[] audio = e.getRawAudio();
			SvcBridge.MIC.feed(audio);
			DvcConfig c = DiscordVoiceSwitcher.config();
			if (c != null && c.enabled && c.silenceSvcFrames && !DiscordVoiceSwitcher.vcMicLive() && audio != null) {
				e.setRawAudio(new short[audio.length]);
			}
		} catch (Throwable t) {
			DiscordVoiceSwitcher.LOGGER.debug("svc sound hook failed: {}", t.toString());
		}
	}

	private static void onReceive(ClientReceiveSoundEvent e) {
		try {
			short[] audio = e.getRawAudio();
			if (audio == null) {
				return;
			}
			SvcBridge.INCOMING.feed(audio);
			float g = DiscordVoiceSwitcher.svcDuckGain();
			if (g < 0.999f) {
				short[] out = new short[audio.length];
				for (int i = 0; i < audio.length; i++) {
					out[i] = (short) Math.round(audio[i] * g);
				}
				e.setRawAudio(out);
			}
		} catch (Throwable t) {
			DiscordVoiceSwitcher.LOGGER.debug("svc receive hook failed: {}", t.toString());
		}
	}
}
