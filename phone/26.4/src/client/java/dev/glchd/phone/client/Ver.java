package dev.glchd.phone.client;

import com.mojang.blaze3d.platform.NativeImage;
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
final class Ver {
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
			Identifier id = Identifier.fromNamespaceAndPath("phone", "photo/" + (seq++));
			int w = img.getWidth(), h = img.getHeight();
			TextureResources res = TextureResources.from2dImage(() -> "phone photo", img);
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

	static void ui(Holder<SoundEvent> sound, float pitch) {
		Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(sound, pitch, 1.0f));
	}
}
