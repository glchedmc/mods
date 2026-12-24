package dev.glchd.memorymatch.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.LivingEntity;

/** The only version-specific file (26.3 copy): the UI sound call and the GUI entity renderer. */
final class Ver {
	private Ver() {
	}

	static SoundEvent sfx(String id) {
		return SoundEvent.createVariableRangeEvent(net.minecraft.resources.Identifier.withDefaultNamespace(id));
	}

	static void ui(SoundEvent sound, float pitch, float volume) {
		Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(sound, pitch, volume));
	}

	/** Draws a real 3D living entity inside the GUI rectangle, turning to follow the (virtual) mouse. */
	static void entity(GuiGraphicsExtractor g, int x0, int y0, int x1, int y1, int size, float mouseX, float mouseY, LivingEntity e) {
		InventoryScreen.extractEntityInInventoryFollowsMouse(g, x0, y0, x1, y1, size, 0.0625F, mouseX, mouseY, e);
	}
}
