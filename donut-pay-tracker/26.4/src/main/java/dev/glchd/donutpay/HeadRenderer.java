package dev.glchd.donutpay;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.PlayerFaceExtractor;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.world.entity.player.PlayerSkin;
import net.minecraft.world.item.component.ResolvableProfile;

/** Player head from the tab list, or a skin lookup, or the default head. */
public final class HeadRenderer {
	private HeadRenderer() {
	}

	public static void draw(GuiGraphicsExtractor g, String name, int x, int y, int size) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.getConnection() != null && name != null && !name.isBlank()) {
			PlayerInfo info = mc.getConnection().getPlayerInfoIgnoreCase(name);
			if (info != null) {
				PlayerSkin skin = info.getSkin();
				PlayerFaceExtractor.extractRenderState(g, skin, x, y, size);
				return;
			}
		}
		if (name != null && !name.isBlank()) {
			try {
				PlayerFaceExtractor.extractRenderState(g, ResolvableProfile.createUnresolved(name), x, y, size);
				return;
			} catch (Exception ignored) {
			}
		}
		PlayerFaceExtractor.extractRenderState(g, DefaultPlayerSkin.getDefaultSkin(), x, y, size);
	}
}
