package dev.glchd.modhub.getmods;

import com.mojang.blaze3d.platform.NativeImage;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;

/** 26.3 texture upload and drawing (26.4 has its own copy of this file). */
final class IconGfx {
	private static final Map<Identifier, int[]> SIZE = new HashMap<>();

	private IconGfx() {
	}

	static void register(Identifier id, NativeImage img) {
		SIZE.put(id, new int[] {img.getWidth(), img.getHeight()});
		Minecraft.getInstance().getTextureManager().register(id, new DynamicTexture(() -> "mod_hub icon", img));
	}

	static void draw(GuiGraphicsExtractor g, Identifier id, int x, int y, int size) {
		int[] s = SIZE.getOrDefault(id, new int[] {size, size});
		g.blit(RenderPipelines.GUI_TEXTURED, id, x, y, 0, 0, size, size, s[0], s[1], s[0], s[1]);
	}
}
