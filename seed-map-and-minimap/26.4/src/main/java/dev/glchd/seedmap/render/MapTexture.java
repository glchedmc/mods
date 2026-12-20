package dev.glchd.seedmap.render;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.ExternalTextureProvider;
import net.minecraft.client.renderer.texture.TextureResources;
import net.minecraft.resources.Identifier;
import org.lwjgl.system.MemoryUtil;

/** A GPU texture the mod fills from an int[] of ARGB pixels (26.4: NativeImage + TextureResources). */
public final class MapTexture implements AutoCloseable {
	public final Identifier id;
	private NativeImage image;
	private TextureResources res;
	public int width;
	public int height;

	public MapTexture(String name, int w, int h) {
		this.id = Identifier.fromNamespaceAndPath("seed_map", name);
		resize(w, h);
	}

	public void resize(int w, int h) {
		if (res != null && w == width && h == height) {
			return;
		}
		close();
		width = w;
		height = h;
		image = new NativeImage(w, h, true);
		res = TextureResources.from2dImage(() -> "seed_map " + id.getPath(), image);
		Minecraft.getInstance().getTextureManager().registerProvider(id, new ExternalTextureProvider(res));
	}

	public void upload(int[] argb) {
		if (res == null) {
			int w0 = width, h0 = height;
			width = -1;
			resize(w0, h0);
		}
		int n = width * height;
		java.nio.IntBuffer buf = MemoryUtil.memIntBuffer(image.getPointer(), n);
		for (int i = 0; i < n; i++) {
			int c = argb[i];
			// ARGB -> ABGR
			buf.put(i, (c & 0xFF00FF00) | ((c >> 16) & 0xFF) | ((c & 0xFF) << 16));
		}
		image.writeToGpuTexture(RenderSystem.getDevice().createCommandEncoder(), res.texture());
	}

	@Override
	public void close() {
		if (res != null) {
			Minecraft.getInstance().getTextureManager().release(id);
			res = null;
		}
		if (image != null) {
			image.close();
			image = null;
		}
	}
}
