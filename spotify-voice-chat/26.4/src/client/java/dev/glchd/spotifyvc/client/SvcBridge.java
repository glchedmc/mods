package dev.glchd.spotifyvc.client;

import net.fabricmc.loader.api.FabricLoader;

/** Everything about Simple Voice Chat that is safe to call when it is not installed. */
public final class SvcBridge {
	private SvcBridge() {
	}

	public static boolean installed() {
		return FabricLoader.getInstance().isModLoaded("voicechat");
	}

	public static boolean hooked() {
		if (!installed()) {
			return false;
		}
		try {
			return (boolean) Class.forName("dev.glchd.spotifyvc.client.svc.SpotifyVoicechatPlugin").getField("registered").get(null);
		} catch (Throwable t) {
			return false;
		}
	}

	public static String badge() {
		return installed() ? "Simple Voice Chat: Connected" : "Simple Voice Chat: Not detected";
	}
}
