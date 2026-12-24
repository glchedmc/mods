package dev.glchd.mobguesswho.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.LivingEntity;

/** The only version-specific file (26.4 copy): the UI sound call and the GUI entity renderer. */
final class Ver {
	private Ver() {
	}

	static SoundEvent sfx(String id) {
		return SoundEvent.createVariableRangeEvent(net.minecraft.resources.Identifier.withDefaultNamespace(id));
	}

	static void ui(SoundEvent sound, float pitch, float volume) {
		Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(net.minecraft.core.Holder.direct(sound), pitch, volume));
	}

	/** Draws a real 3D living entity inside the GUI rectangle (26.4: EntityPortraitWidget). */
	static void entity(GuiGraphicsExtractor g, int x0, int y0, int x1, int y1, int size, float mouseX, float mouseY, LivingEntity e) {
		net.minecraft.client.gui.screens.social.EntityPortraitWidget.extractEntityInInventoryFollowsMouse(g, x0, y0, x1, y1, (float) size, 0.0625F, e);
	}
}
