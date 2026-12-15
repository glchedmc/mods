package dev.glchd.skinchanger;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import org.lwjgl.system.MemoryUtil;

/** A GPU texture filled from an ARGB int[] (skins, the 3D view, colour squares). */
public final class Tex implements AutoCloseable {
	public final Identifier id;
	private DynamicTexture texture;
	public int width, height;

	public Tex(String name, int w, int h) {
		this.id = Identifier.fromNamespaceAndPath("skin_changer", name);
		resize(w, h);
	}

	public void resize(int w, int h) {
		if (texture != null && w == width && h == height) {
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		if (texture != null) {
			mc.getTextureManager().release(id);
		}
		width = w;
		height = h;
		texture = new DynamicTexture(() -> "skin_changer " + id.getPath(), w, h, true);
		mc.getTextureManager().register(id, texture);
	}

	public void upload(int[] argb) {
		NativeImage img = texture.getPixels();
		int n = width * height;
		java.nio.IntBuffer buf = MemoryUtil.memIntBuffer(img.getPointer(), n);
		for (int i = 0; i < n; i++) {
			int c = argb[i];
			buf.put(i, (c & 0xFF00FF00) | ((c >> 16) & 0xFF) | ((c & 0xFF) << 16));
		}
		texture.upload();
	}

	@Override
	public void close() {
		if (texture != null) {
			Minecraft.getInstance().getTextureManager().release(id);
			texture = null;
		}
	}
}
