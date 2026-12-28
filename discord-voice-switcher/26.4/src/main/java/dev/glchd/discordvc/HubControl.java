package dev.glchd.discordvc;

/** Mod Hub (F8) master on/off. Called by reflection. */
public final class HubControl {
	private HubControl() {
	}

	public static boolean isEnabled() {
		return DiscordVoiceSwitcher.config() == null || DiscordVoiceSwitcher.config().enabled;
	}

	public static void setEnabled(boolean on) {
		if (DiscordVoiceSwitcher.config() != null) {
			DiscordVoiceSwitcher.config().enabled = on;
			if (!on) {
				SvcBridge.release();
			}
			DiscordVoiceSwitcher.save();
		}
	}
}
