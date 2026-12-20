package dev.glchd.seedmap.render;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import org.lwjgl.system.MemoryUtil;

/** A GPU texture the mod fills from an int[] of ARGB pixels. */
public final class MapTexture implements AutoCloseable {
	public final Identifier id;
	private DynamicTexture texture;
	public int width;
	public int height;

	public MapTexture(String name, int w, int h) {
		this.id = Identifier.fromNamespaceAndPath("seed_map", name);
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
		texture = new DynamicTexture(() -> "seed_map " + id.getPath(), w, h, true);
		mc.getTextureManager().register(id, texture);
	}

	public void upload(int[] argb) {
		NativeImage img = texture.getPixels();
		int n = width * height;
		long ptr = img.getPointer();
		java.nio.IntBuffer buf = MemoryUtil.memIntBuffer(ptr, n);
		for (int i = 0; i < n; i++) {
			int c = argb[i];
			// ARGB -> ABGR
			buf.put(i, (c & 0xFF00FF00) | ((c >> 16) & 0xFF) | ((c & 0xFF) << 16));
		}
		texture.upload();
	}

	@Override
	public void close() {
		Minecraft.getInstance().getTextureManager().release(id);
		texture = null;
	}
}
