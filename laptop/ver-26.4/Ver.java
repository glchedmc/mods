package dev.glchd.laptop.client;

import com.mojang.blaze3d.pipeline.MainTarget;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.FilterMode;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.renderer.texture.ExternalTextureProvider;
import net.minecraft.client.renderer.texture.TextureResources;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.Holder;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import org.jspecify.annotations.Nullable;

/** The only version-specific file (26.4 copy): GPU textures for Photos and the UI sound call. */
public final class Ver {
	record Img(@Nullable Identifier id, int w, int h) {
	}

	static final Img NONE = new Img(null, 1, 1);
	private static final Map<Identifier, TextureResources> RES = new HashMap<>();
	private static int seq;

	private Ver() {
	}

	/** Uploads the image as a GUI texture and takes ownership of it. */
	static Img upload(NativeImage img) {
		try {
			Identifier id = Identifier.fromNamespaceAndPath("laptop", "img/" + (seq++));
			int w = img.getWidth(), h = img.getHeight();
			TextureResources res = TextureResources.from2dImage(() -> "laptop image", img);
			img.close();
			Minecraft.getInstance().getTextureManager().registerProvider(id, new ExternalTextureProvider(res));
			RES.put(id, res);
			return new Img(id, w, h);
		} catch (RuntimeException e) {
			return NONE;
		}
	}

	static void release(Img i) {
		if (i.id() != null) {
			Minecraft.getInstance().getTextureManager().release(i.id());
			TextureResources r = RES.remove(i.id());
			if (r != null) {
				r.close();
			}
		}
	}

	static void draw(GuiGraphicsExtractor g, Img t, int x, int y, int w, int h) {
		if (t.id() != null) {
			g.blit(GuiPipeline.TEXTURED, t.id(), x, y, 0f, 0f, w, h, t.w(), t.h(), t.w(), t.h());
		}
	}

	/** Offscreen render target for the selfie camera (same colour and depth formats as the main target). */
	static RenderTarget newTarget(int w, int h) {
		return new MainTarget(w, h);
	}

	static void drawTarget(GuiGraphicsExtractor g, RenderTarget t, int x0, int y0, int x1, int y1, boolean mirror) {
		var view = t.getColorTextureView();
		if (view == null) {
			return;
		}
		var sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
		g.blit(view, sampler, x0, y0, x1, y1, mirror ? 1f : 0f, mirror ? 0f : 1f, 1f, 0f);
	}

	static void ui(Holder<SoundEvent> sound, float pitch) {
		Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(sound, pitch, 1.0f));
	}
	static void pageTurn(float pitch) {
		ui(net.minecraft.sounds.SoundEvents.BOOK_PAGE_TURN, pitch);
	}

	public static net.minecraft.client.input.KeyEvent escKey() {
		return new net.minecraft.client.input.KeyEvent(com.mojang.blaze3d.platform.InputConstants.KEY_ESCAPE, 0, 0, false);
	}

	static net.minecraft.world.level.levelgen.RandomState randomState(net.minecraft.core.HolderGetter<net.minecraft.world.level.levelgen.synth.NormalNoise> noises, long seed,
		net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator gen, net.minecraft.world.level.levelgen.NoiseGeneratorSettings set, net.minecraft.world.level.LevelHeightAccessor h) {
		return net.minecraft.world.level.levelgen.RandomState.createForGenerator(noises, seed, gen, h);
	}

	static Object resolver(net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator gen, net.minecraft.world.level.levelgen.RandomState rs) {
		return gen.getBiomeSource().createUncachedResolver(rs);
	}

	static Holder<net.minecraft.world.level.biome.Biome> biome(Object res, int qx, int qy, int qz) {
		return ((net.minecraft.world.level.biome.NoiseBiomeResolver) res).getNoiseBiome(qx, qy, qz);
	}
}
