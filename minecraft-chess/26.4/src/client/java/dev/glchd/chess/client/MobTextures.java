package dev.glchd.chess.client;

import com.mojang.blaze3d.platform.NativeImage;
import java.io.InputStream;
import java.util.EnumMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.ResourceManager;
import org.jspecify.annotations.Nullable;

/**
 * Loads and caches real vanilla Minecraft mob textures (ARGB pixel arrays) from the client ResourceManager.
 * Works identically on Minecraft 26.3 and 26.4. Generates the Albino Dragon texture by recoloring the real
 * Ender Dragon texture to luminous pearl-white/ivory scales with glowing ice-pink/magenta eyes.
 */
public final class MobTextures {
	public enum Kind {
		PIG("textures/entity/pig/pig_temperate.png"),
		VILLAGER("textures/entity/villager/villager.png"),
		ZOMBIE("textures/entity/zombie/zombie.png"),
		IRON_GOLEM("textures/entity/iron_golem/iron_golem.png"),
		PIGLIN("textures/entity/piglin/piglin.png"),
		HORSE("textures/entity/horse/horse_brown.png"),
		SKELETON_HORSE("textures/entity/horse/horse_skeleton.png"),
		EVOKER("textures/entity/illager/evoker.png"),
		WITCH("textures/entity/witch/witch.png"),
		ENDER_DRAGON("textures/entity/enderdragon/dragon.png"),
		ALBINO_DRAGON(null),
		CREEPER("textures/entity/creeper/creeper.png"),
		SKELETON("textures/entity/skeleton/skeleton.png"),
		WITHER_SKELETON("textures/entity/skeleton/wither_skeleton.png"),
		ENDERMAN("textures/entity/enderman/enderman.png"),
		PILLAGER("textures/entity/illager/pillager.png"),
		STEVE("textures/entity/player/wide/steve.png"),
		ALEX("textures/entity/player/slim/alex.png");

		final @Nullable String path;

		Kind(@Nullable String path) {
			this.path = path;
		}
	}

	public static final class Tex {
		public final int w, h;
		public final int[] argb;

		public Tex(int w, int h, int[] argb) {
			this.w = w;
			this.h = h;
			this.argb = argb;
		}

		public int pixel(int x, int y) {
			if (x < 0 || y < 0 || x >= w || y >= h) {
				return 0;
			}
			return argb[y * w + x];
		}
	}

	private static final Map<Kind, Tex> CACHE = new EnumMap<>(Kind.class);
	private static boolean loaded;

	private MobTextures() {
	}

	public static @Nullable Tex get(Kind kind) {
		if (!loaded) {
			loadAll();
		}
		return CACHE.get(kind);
	}

	public static void reload() {
		CACHE.clear();
		loaded = false;
		loadAll();
	}

	private static void loadAll() {
		loaded = true;
		Minecraft mc = Minecraft.getInstance();
		if (mc == null) {
			return;
		}
		ResourceManager rm = mc.getResourceManager();
		if (rm == null) {
			return;
		}
		for (Kind k : Kind.values()) {
			if (k.path != null) {
				Tex t = loadOne(rm, k.path);
				if (t != null) {
					CACHE.put(k, t);
				}
			}
		}
		// Composite glowing purple eyes onto Enderman
		Tex enderman = CACHE.get(Kind.ENDERMAN);
		Tex emanEyes = loadOne(rm, "textures/entity/enderman/enderman_eyes.png");
		if (enderman != null && emanEyes != null && emanEyes.w == enderman.w && emanEyes.h == enderman.h) {
			int[] merged = enderman.argb.clone();
			for (int i = 0; i < merged.length; i++) {
				int ep = emanEyes.argb[i];
				if (((ep >>> 24) & 0xFF) > 20) {
					merged[i] = ep;
				}
			}
			CACHE.put(Kind.ENDERMAN, new Tex(enderman.w, enderman.h, merged));
		}
		// Composite glowing magenta eyes onto Ender Dragon & generate Albino Dragon
		Tex dragon = CACHE.get(Kind.ENDER_DRAGON);
		Tex eyes = loadOne(rm, "textures/entity/enderdragon/dragon_eyes.png");
		if (dragon != null) {
			if (eyes != null && eyes.w == dragon.w && eyes.h == dragon.h) {
				int[] merged = dragon.argb.clone();
				for (int i = 0; i < merged.length; i++) {
					int ep = eyes.argb[i];
					if (((ep >>> 24) & 0xFF) > 20) {
						merged[i] = ep;
					}
				}
				CACHE.put(Kind.ENDER_DRAGON, new Tex(dragon.w, dragon.h, merged));
			}
			int[] alb = new int[dragon.argb.length];
			for (int i = 0; i < dragon.argb.length; i++) {
				int ep = (eyes != null && eyes.w == dragon.w && eyes.h == dragon.h) ? eyes.argb[i] : 0;
				if (((ep >>> 24) & 0xFF) > 20) {
					int er = (ep >>> 16) & 0xFF;
					int eg = (ep >>> 8) & 0xFF;
					int eb = ep & 0xFF;
					int lum = (er + eg + eb) / 3;
					int r = Math.min(255, 232 + lum / 8);
					int g = Math.min(255, 90 + lum / 2);
					int b = Math.min(255, 205 + lum / 6);
					alb[i] = (0xFF << 24) | (r << 16) | (g << 8) | b;
					continue;
				}
				int p = dragon.argb[i];
				int a = (p >>> 24) & 0xFF;
				if (a < 10) {
					alb[i] = 0;
					continue;
				}
				int r = (p >>> 16) & 0xFF;
				int g = (p >>> 8) & 0xFF;
				int b = p & 0xFF;
				int lum = (r * 30 + g * 59 + b * 11) / 100;
				float norm = Math.min(1f, lum / 110f);
				int baseVal = Math.round(174 + norm * 78);
				int ar = Math.min(255, baseVal + 4);
				int ag = Math.min(255, baseVal + 2);
				int ab = Math.min(255, baseVal + 7);
				alb[i] = (a << 24) | (ar << 16) | (ag << 8) | ab;
			}
			CACHE.put(Kind.ALBINO_DRAGON, new Tex(dragon.w, dragon.h, alb));
		}
	}

	private static @Nullable Tex loadOne(ResourceManager rm, String path) {
		try (InputStream in = rm.open(Identifier.withDefaultNamespace(path));
			 NativeImage img = NativeImage.read(in)) {
			int w = img.getWidth();
			int h = img.getHeight();
			int[] out = new int[w * h];
			for (int y = 0; y < h; y++) {
				for (int x = 0; x < w; x++) {
					out[y * w + x] = img.getPixel(x, y);
				}
			}
			return new Tex(w, h, out);
		} catch (Exception e) {
			ChessClient.LOGGER.warn("Could not load vanilla mob texture {}", path, e);
			return null;
		}
	}
}
