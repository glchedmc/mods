package dev.glchd.ingameuno.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvent;

/** Version-specific UI sound call (26.4 copy). */
final class Ver {
	private Ver() {
	}

	static void ui(SoundEvent sound, float pitch, float volume) {
		Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(net.minecraft.core.Holder.direct(sound), pitch, volume));
	}
}
