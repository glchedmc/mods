package dev.glchd.voicechanger;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.screens.Screen;
import org.jspecify.annotations.Nullable;

/** Everything about Simple Voice Chat that is safe to call when it is not installed. */
public final class SvcBridge {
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
			return (boolean) Class.forName("dev.glchd.voicechanger.svc.VcVoicechatPlugin").getField("registered").get(null);
		} catch (Throwable t) {
			return false;
		}
	}

	/** True when SVC's mic-test hook was applied (checked by looking for the merged mixin handler). */
	public static boolean micTestHooked() {
		if (!installed()) {
			return false;
		}
		try {
			Class<?> c = Class.forName("de.maxhenkel.voicechat.gui.widgets.MicTestButton$VoiceThread");
			for (var m : c.getDeclaredMethods()) {
				if (m.getName().contains("voice_changer$changeTestAudio")) {
					return true;
				}
			}
		} catch (Throwable ignored) {
		}
		return false;
	}

	/** Opens SVC's voice chat settings (the "Test microphone" button is there), or null if unavailable. */
	public static @Nullable Screen settingsScreen(Screen parent) {
		if (!installed()) {
			return null;
		}
		try {
			return (Screen) Class.forName("de.maxhenkel.voicechat.gui.VoiceChatSettingsScreen").getConstructor(Screen.class).newInstance(parent);
		} catch (Throwable t) {
			VoiceChanger.LOGGER.warn("Could not open the voice chat settings: {}", t.toString());
			return null;
		}
	}

	public static String status() {
		if (!installed()) {
			return "Simple Voice Chat is required";
		}
		if (!hooked()) {
			return "SVC " + version() + " found, waiting to hook";
		}
		return "SVC " + version() + " hooked";
	}
}
