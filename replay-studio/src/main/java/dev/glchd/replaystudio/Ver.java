package dev.glchd.replaystudio;

import com.mojang.blaze3d.Blaze3D;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.textures.GpuTexture;
import java.nio.ByteBuffer;
import java.nio.file.Path;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

/** The only version-specific file (26.3 copy). The 26.4 copy lives in ver-26.4/. */
public final class Ver {
	public record Img(@Nullable Identifier id, int w, int h) {
	}

	public static final Img NONE = new Img(null, 1, 1);
	private static int seq;

	public interface Pixels {
		void accept(ByteBuffer rgbaBottomUp, int w, int h);
	}

	private Ver() {
	}

	/** Async GPU readback of a render target's colour texture; cb runs on the render thread once the copy is done. */
	public static boolean readback(RenderTarget target, Pixels cb) {
		GpuTexture tex = target.getColorTexture();
		if (tex == null || tex.getFormat().blockSize() != 4) {
			return false;
		}
		int w = target.width, h = target.height;
		GpuBuffer buf = RenderSystem.getDevice().createBuffer(() -> "Replay Studio capture", 9, (long) w * h * 4);
		RenderSystem.getDevice().createCommandEncoder().copyTextureToBuffer(tex, buf, 0L, () -> {
			try (GpuBufferSlice.MappedView v = buf.map(true, false)) {
				cb.accept(v.data(), w, h);
			} catch (Throwable t) {
				ReplayStudio.LOG.warn("Replay Studio: frame readback failed", t);
			} finally {
				buf.close();
			}
		}, 0);
		return true;
	}

	public static Img upload(NativeImage img) {
		try {
			Identifier id = Identifier.fromNamespaceAndPath("replaystudio", "thumb/" + (seq++));
			int w = img.getWidth(), h = img.getHeight();
			Minecraft.getInstance().getTextureManager().register(id, new DynamicTexture(() -> "replaystudio thumbnail", img));
			return new Img(id, w, h);
		} catch (RuntimeException e) {
			return NONE;
		}
	}

	public static void release(Img i) {
		if (i.id() != null) {
			Minecraft.getInstance().getTextureManager().release(i.id());
		}
	}

	public static void draw(GuiGraphicsExtractor g, Img t, int x, int y, int w, int h) {
		if (t.id() != null) {
			g.blit(RenderPipelines.GUI_TEXTURED, t.id(), x, y, 0f, 0f, w, h, t.w(), t.h(), t.w(), t.h());
		}
	}


	/** Returns normalized {x, y, leftPressed(0/1)} cursor state. */
	public static float[] cursor(Minecraft mc) {
		var w = mc.getWindow();
		int sw = Math.max(1, w.getGuiScaledWidth());
		int sh = Math.max(1, w.getGuiScaledHeight());
		float nx = (float) Math.max(0.0, Math.min(1.0, mc.mouseHandler.getScaledXPos(w) / sw));
		float ny = (float) Math.max(0.0, Math.min(1.0, mc.mouseHandler.getScaledYPos(w) / sh));
		float clk = mc.mouseHandler.isLeftPressed() ? 1f : 0f;
		return new float[] {nx, ny, clk};
	}

	public static void openPath(Path p) {
		Blaze3D.openPath(p);
	}
}
