package dev.glchd.voicechanger.svc;

import de.maxhenkel.voicechat.api.VoicechatApi;
import de.maxhenkel.voicechat.api.VoicechatClientApi;
import de.maxhenkel.voicechat.api.VoicechatPlugin;
import de.maxhenkel.voicechat.api.audiochannel.ClientStaticAudioChannel;
import de.maxhenkel.voicechat.api.events.ClientSoundEvent;
import de.maxhenkel.voicechat.api.events.ClientVoicechatConnectionEvent;
import de.maxhenkel.voicechat.api.events.EventRegistration;
import dev.glchd.voicechanger.AudioEngine;
import dev.glchd.voicechanger.VcConfig;
import dev.glchd.voicechanger.VoiceChanger;
import java.util.UUID;

/**
 * Simple Voice Chat plugin (loaded by SVC through the "voicechat" entrypoint, so only when SVC is installed).
 * It only rewrites this player's own microphone frames in ClientSoundEvent, right before SVC encodes and sends them.
 * No packets of its own, nothing on the server.
 */
public final class VcVoicechatPlugin implements VoicechatPlugin {
	public static volatile boolean registered;
	public static volatile String apiInfo = "";
	private static volatile ClientStaticAudioChannel monitor;
	private static final UUID MONITOR_ID = UUID.nameUUIDFromBytes("voice_changer:monitor".getBytes());

	@Override
	public String getPluginId() {
		return VoiceChanger.MOD_ID;
	}

	@Override
	public void initialize(VoicechatApi api) {
		apiInfo = api.getClass().getSimpleName();
	}

	@Override
	public void registerEvents(EventRegistration reg) {
		// lowest priority: run after other plugins have added their audio, so the whole outgoing frame is changed
		reg.registerEvent(ClientSoundEvent.class, VcVoicechatPlugin::onSound, -100);
		reg.registerEvent(ClientVoicechatConnectionEvent.class, e -> {
			if (!e.isConnected()) {
				monitor = null;
			}
		});
		registered = true;
		VoiceChanger.LOGGER.info("Voice Changer hooked into Simple Voice Chat");
	}

	private static void onSound(ClientSoundEvent e) {
		short[] in = e.getRawAudio();
		short[] out = AudioEngine.SEND.process(in);
		if (out != in) {
			e.setRawAudio(out);
		}
		VcConfig c = VcConfig.get();
		if (c.monitor && out != null && out.length > 0) {
			try {
				ClientStaticAudioChannel ch = monitor;
				if (ch == null) {
					VoicechatClientApi api = e.getVoicechat();
					ch = api.createStaticAudioChannel(MONITOR_ID);
					monitor = ch;
				}
				short[] m = out;
				if (c.monitorVolume < 99.5) {
					m = new short[out.length];
					double g = c.monitorVolume / 100.0;
					for (int i = 0; i < out.length; i++) {
						m[i] = (short) Math.round(out[i] * g);
					}
				}
				ch.play(m);
			} catch (Throwable t) {
				monitor = null;
				VoiceChanger.LOGGER.debug("monitor playback failed: {}", t.toString());
			}
		}
	}
}
