package dev.glchd.mobtowerdefense.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.LivingEntity;

/** Version-specific calls (26.3 copy): UI sounds and drawing a real 3D entity model inside the GUI. */
final class Ver {
	private Ver() {
	}

	static void ui(SoundEvent sound, float pitch, float volume) {
		Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(sound, pitch, volume));
	}

	/** Draws the real vanilla 3D model of {@code e} inside the rectangle. Mouse placed at the centre = faces forward. */
	static void entity(GuiGraphicsExtractor g, LivingEntity e, int x0, int y0, int x1, int y1, float scale, float lookX, float lookY) {
		InventoryScreen.extractEntityInInventoryFollowsMouse(g, x0, y0, x1, y1, Math.max(1, Math.round(scale)), 0.0f, lookX, lookY, e);
	}
}
