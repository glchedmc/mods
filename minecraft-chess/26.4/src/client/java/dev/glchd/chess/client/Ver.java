package dev.glchd.chess.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvent;

/** The only version-specific file (26.4 copy): the UI sound call. */
final class Ver {
	private Ver() {
	}

	/** A vanilla sound by its id (e.g. "block.wood.place"), so the same code works on every version. */
	static SoundEvent sfx(String id) {
		return SoundEvent.createVariableRangeEvent(net.minecraft.resources.Identifier.withDefaultNamespace(id));
	}

	static void ui(SoundEvent sound, float pitch, float volume) {
		Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(net.minecraft.core.Holder.direct(sound), pitch, volume));
	}
}
