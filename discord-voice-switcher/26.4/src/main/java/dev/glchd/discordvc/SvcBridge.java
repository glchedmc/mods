package dev.glchd.discordvc;

import dev.glchd.discordvc.core.LevelMeter;
import net.fabricmc.loader.api.FabricLoader;

/**
 * Simple Voice Chat integration that is safe to call when SVC is not installed.
 * Mute control uses SVC's own client mute (ClientPlayerStateManager.setMuted) through reflection, so the mod
 * still loads if SVC changes; silencing outgoing frames in the plugin is the backup.
 */
public final class SvcBridge {
	public static final LevelMeter MIC = new LevelMeter();
	public static final LevelMeter INCOMING = new LevelMeter();
	public static volatile boolean connected;
	public static volatile long lastIncoming;

	/** SVC mute state before this mod muted it; null = we did not change it. */
	private static Boolean savedMute;
	private static Boolean lastApplied;

	private SvcBridge() {
	}

	public static boolean installed() {
		return FabricLoader.getInstance().isModLoaded("voicechat");
	}

	public static String version() {
		return FabricLoader.getInstance().getModContainer("voicechat").map(m -> m.getMetadata().getVersion().getFriendlyString()).orElse("");
	}

	public static boolean hooked() {
		if (!installed()) {
			return false;
		}
		try {
			return (boolean) Class.forName("dev.glchd.discordvc.svc.DvcVoicechatPlugin").getField("registered").get(null);
		} catch (Throwable t) {
			return false;
		}
	}

	private static Object stateManager() throws Exception {
		return Class.forName("de.maxhenkel.voicechat.voice.client.ClientManager").getMethod("getPlayerStateManager").invoke(null);
	}

	public static Boolean isMuted() {
		if (!installed()) {
			return null;
		}
		try {
			Object m = stateManager();
			return (Boolean) m.getClass().getMethod("isMuted").invoke(m);
		} catch (Throwable t) {
			return null;
		}
	}

	private static boolean setMuted(boolean muted) {
		try {
			Object m = stateManager();
			m.getClass().getMethod("setMuted", boolean.class).invoke(m, muted);
			return true;
		} catch (Throwable t) {
			DiscordVoiceSwitcher.LOGGER.debug("SVC setMuted failed: {}", t.toString());
			return false;
		}
	}

	/** Makes the SVC mic live or muted. Must run on the client thread. */
	public static synchronized void applyMic(boolean live) {
		if (!installed()) {
			return;
		}
		Boolean cur = isMuted();
		if (cur == null) {
			return;
		}
		boolean wantMuted = !live;
		if (lastApplied != null && lastApplied == wantMuted && cur == wantMuted) {
			return;
		}
		if (savedMute == null && wantMuted) {
			savedMute = cur;
		}
		if (!wantMuted && savedMute != null) {
			// going live: unmute, and forget the saved state (the user chose to talk on VC)
			savedMute = null;
		}
		if (cur != wantMuted) {
			setMuted(wantMuted);
		}
		lastApplied = wantMuted;
	}

	/** Gives SVC's mute back to how it was before the mod touched it (mod disabled / game closing). */
	public static synchronized void release() {
		if (!installed()) {
			return;
		}
		if (savedMute != null) {
			Boolean cur = isMuted();
			if (cur != null && cur != savedMute) {
				setMuted(savedMute);
			}
		}
		savedMute = null;
		lastApplied = null;
	}

	public static boolean svcTalking() {
		return INCOMING.recent(400);
	}

	public static String status() {
		if (!installed()) {
			return "Simple Voice Chat not installed";
		}
		if (!hooked()) {
			return "SVC " + version() + " found, waiting to hook";
		}
		Boolean m = isMuted();
		return "SVC " + version() + " hooked" + (connected ? ", connected" : ", not in a voice chat server") + (m != null && m ? ", mic muted" : "");
	}
}
