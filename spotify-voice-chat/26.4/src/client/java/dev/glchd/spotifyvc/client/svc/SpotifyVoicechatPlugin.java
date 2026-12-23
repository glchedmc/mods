package dev.glchd.spotifyvc.client.svc;

import de.maxhenkel.voicechat.api.VoicechatApi;
import de.maxhenkel.voicechat.api.VoicechatClientApi;
import de.maxhenkel.voicechat.api.VoicechatPlugin;
import de.maxhenkel.voicechat.api.events.ClientSoundEvent;
import de.maxhenkel.voicechat.api.events.ClientVoicechatConnectionEvent;
import de.maxhenkel.voicechat.api.events.EventRegistration;
import de.maxhenkel.voicechat.api.events.MergeClientSoundEvent;
import dev.glchd.spotifyvc.client.SpotifyVoiceChatClient;
import dev.glchd.spotifyvc.core.AudioHub;

/**
 * Simple Voice Chat plugin (loaded by SVC through the "voicechat" entrypoint, only when SVC is installed).
 * MergeClientSoundEvent fires for every outgoing 20 ms frame, even when muted or not talking, so music keeps
 * streaming while you are silent. ClientSoundEvent then strips the mic in Music Only mode.
 */
public final class SpotifyVoicechatPlugin implements VoicechatPlugin {
	public static volatile boolean registered;
	private static final ThreadLocal<short[]> MERGED = new ThreadLocal<>();

	@Override
	public String getPluginId() {
		return "spotify_voice_chat";
	}

	@Override
	public void initialize(VoicechatApi api) {
	}

	@Override
	public void registerEvents(EventRegistration reg) {
		reg.registerEvent(MergeClientSoundEvent.class, SpotifyVoicechatPlugin::onMerge);
		reg.registerEvent(ClientSoundEvent.class, SpotifyVoicechatPlugin::onSound, 50);
		reg.registerEvent(ClientVoicechatConnectionEvent.class, e -> {
			AudioHub hub = SpotifyVoiceChatClient.hub();
			if (hub != null) {
				hub.connected = e.isConnected();
			}
		});
		registered = true;
		SpotifyVoiceChatClient.LOGGER.info("Spotify Voice Chat hooked into Simple Voice Chat");
	}

	private static void onMerge(MergeClientSoundEvent e) {
		MERGED.remove();
		AudioHub hub = SpotifyVoiceChatClient.hub();
		if (hub == null) {
			return;
		}
		try {
			hub.connected = true;
			boolean talking = false;
			try {
				VoicechatClientApi api = e.getVoicechat();
				talking = api != null && api.isTalking();
			} catch (Throwable ignored) {
			}
			short[] music = hub.musicForFrame(960, talking);
			if (music != null) {
				e.mergeAudio(music);
				MERGED.set(music);
			}
		} catch (Throwable t) {
			SpotifyVoiceChatClient.LOGGER.debug("merge failed: {}", t.toString());
		}
	}

	private static void onSound(ClientSoundEvent e) {
		short[] music = MERGED.get();
		MERGED.remove();
		AudioHub hub = SpotifyVoiceChatClient.hub();
		if (hub == null || music == null) {
			return;
		}
		try {
			short[] only = hub.musicOnly(music);
			if (only != null) {
				short[] frame = e.getRawAudio();
				if (frame != null && frame.length != only.length) {
					short[] fit = new short[frame.length];
					System.arraycopy(only, 0, fit, 0, Math.min(frame.length, only.length));
					only = fit;
				}
				e.setRawAudio(only);
			}
		} catch (Throwable t) {
			SpotifyVoiceChatClient.LOGGER.debug("music-only failed: {}", t.toString());
		}
	}
}
