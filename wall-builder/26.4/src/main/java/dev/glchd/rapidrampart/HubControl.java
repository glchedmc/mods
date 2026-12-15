package dev.glchd.rapidrampart;

import net.minecraft.client.Minecraft;

/** Mod Hub (F8) master on/off. Called by reflection; see ui-kit/MOD-CONTROL.md. */
public final class HubControl {
	private HubControl() {
	}

	public static boolean isEnabled() {
		return RampartConfig.get().enabled;
	}

	public static void setEnabled(boolean on) {
		RampartConfig.get().enabled = on;
		RampartConfig.save();
		if (!on) {
			RapidRampartMod.buildMode = false;
			RapidRampartMod.clearSelection();
			if (Builder.active()) {
				Builder.cancel(Minecraft.getInstance(), "Wall Builder turned off");
			}
		}
	}
}
