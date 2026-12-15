package dev.glchd.modhub.getmods;

import com.mojang.blaze3d.platform.NativeImage;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.renderer.texture.ExternalTextureProvider;
import net.minecraft.client.renderer.texture.TextureResources;
import net.minecraft.resources.Identifier;

/** 26.4 texture upload and drawing (no DynamicTexture in 26.4). */
final class IconGfx {
	private static final Map<Identifier, int[]> SIZE = new HashMap<>();

	private IconGfx() {
	}

	static void register(Identifier id, NativeImage img) {
		SIZE.put(id, new int[] {img.getWidth(), img.getHeight()});
		TextureResources res = TextureResources.from2dImage(() -> "mod_hub icon", img);
		Minecraft.getInstance().getTextureManager().registerProvider(id, new ExternalTextureProvider(res));
	}

	static void draw(GuiGraphicsExtractor g, Identifier id, int x, int y, int size) {
		int[] s = SIZE.getOrDefault(id, new int[] {size, size});
		g.blit(GuiPipeline.TEXTURED, id, x, y, 0, 0, size, size, s[0], s[1], s[0], s[1]);
	}
}
