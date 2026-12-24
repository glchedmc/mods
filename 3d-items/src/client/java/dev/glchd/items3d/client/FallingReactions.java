package dev.glchd.items3d.client;

import dev.glchd.items3d.core.FallingTracker;
import dev.glchd.items3d.core.Items3dConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.item.ItemStack;

/** Tracks whether the local player is falling and plays the custom meme chest scream (client-side only). */
public final class FallingReactions {
	private FallingReactions() {}

	private static final FallingTracker TRACKER = new FallingTracker();

	public static boolean isFalling() {
		return TRACKER.isFalling();
	}

	private static String path(ItemStack s) {
		return s == null || s.isEmpty() ? null : Items3dModels.itemId(s);
	}

	public static void tick(Minecraft mc) {
		LocalPlayer p = mc.player;
		Items3dConfig cfg = Items3dClient.config();
		if (p == null || mc.level == null) {
			TRACKER.reset();
			return;
		}
		boolean raw = FallingTracker.rawFalling(true, p.onGround(), p.isInWater(), p.isFallFlying(), p.getAbilities().flying,
			p.fallDistance, p.getDeltaMovement().y);
		boolean holdingChest = FallingTracker.isChestLike(path(p.getMainHandItem())) || FallingTracker.isChestLike(path(p.getOffhandItem()));
		boolean scream = TRACKER.tick(raw, holdingChest, cfg.enabled && cfg.customModels && cfg.fallingReactions(), cfg.chestScreamSound());
		if (scream) {
			try {
				Ver.ui(Ver.modSfx("items3d", "chest_fall_scream"), 1.0f, 0.95f);
				Ver.ui(Ver.sfx("block.chest.open"), 1.85f, 0.35f);
			} catch (Throwable t) {
				// sound is optional
			}
		}
	}
}
