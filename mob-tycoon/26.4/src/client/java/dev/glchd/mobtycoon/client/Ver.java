package dev.glchd.mobtycoon.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.social.EntityPortraitWidget;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.LivingEntity;

/** Version-specific calls (26.4 copy): UI sounds and drawing a real 3D entity model inside the GUI. */
final class Ver {
	private Ver() {
	}

	static void ui(SoundEvent sound, float pitch, float volume) {
		Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(net.minecraft.core.Holder.direct(sound), pitch, volume));
	}

	/** Vanilla hit sound of the mineable block for its tier (0 wood .. 7 beacon). */
	static void mineHit(int blockTier, float pitch, float volume) {
		try {
			var coll = switch (blockTier) {
				case 0 -> SoundEvents.WOOD;
				case 6 -> SoundEvents.ANCIENT_DEBRIS;
				default -> SoundEvents.STONE;
			};
			var h = coll.hitSound();
			if (h.isPresent()) {
				Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(h.get(), pitch, volume));
			} else {
				ui(SoundEvents.AMETHYST_BLOCK_CHIME, pitch, volume);
			}
		} catch (RuntimeException ignored) {
		}
	}

	/** Draws the real vanilla 3D model of {@code e} inside the rectangle. */
	static void entity(GuiGraphicsExtractor g, LivingEntity e, int x0, int y0, int x1, int y1, float scale, float lookX, float lookY) {
		EntityPortraitWidget.extractEntityInInventoryFollowsMouse(g, x0, y0, x1, y1, scale, 0.0f, e);
	}
}
