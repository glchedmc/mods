package dev.glchd.modhub.getmods;

import com.mojang.blaze3d.platform.NativeImage;
import dev.glchd.modhub.ModHubClient;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

/** Downloads and caches mod icons (PNG directly; WebP via the bundled TwelveMonkeys decoder; JPEG/GIF via ImageIO). */
public final class IconCache {
	private static final Map<String, Identifier> READY = new ConcurrentHashMap<>();
	private static final Set<String> STARTED = ConcurrentHashMap.newKeySet();
	private static final ExecutorService POOL = Executors.newFixedThreadPool(3, r -> {
		Thread t = new Thread(r, "mod_hub-icons");
		t.setDaemon(true);
		return t;
	});

	private IconCache() {
	}

	public static int loadedCount() {
		return READY.size();
	}

	/** The icon's texture, or null while it loads (or if it can't be decoded). */
	public static @Nullable Identifier get(@Nullable String url) {
		if (url == null || url.isEmpty()) {
			return null;
		}
		Identifier id = READY.get(url);
		if (id != null || !STARTED.add(url)) {
			return id;
		}
		POOL.execute(() -> {
			try {
				byte[] data = Http.bytes(url, 2L * 1024 * 1024);
				NativeImage img = decode(data);
				if (img == null) {
					return;
				}
				Identifier tex = Identifier.fromNamespaceAndPath("mod_hub", "getmods/icon_" + Integer.toHexString(url.hashCode()));
				Minecraft.getInstance().execute(() -> {
					try {
						IconGfx.register(tex, img);
						READY.put(url, tex);
					} catch (Throwable t) {
						ModHubClient.LOGGER.debug("Get Mods: icon upload failed {}", url, t);
					}
				});
			} catch (Throwable t) {
				ModHubClient.LOGGER.debug("Get Mods: icon failed {}: {}", url, t.toString());
			}
		});
		return null;
	}

	static @Nullable NativeImage decode(byte[] d) throws Exception {
		if (d.length > 8 && (d[0] & 0xFF) == 0x89 && d[1] == 'P' && d[2] == 'N' && d[3] == 'G') {
			return NativeImage.read(d);
		}
		BufferedImage bi = null;
		if (d.length > 12 && d[0] == 'R' && d[1] == 'I' && d[2] == 'F' && d[3] == 'F' && d[8] == 'W' && d[9] == 'E' && d[10] == 'B' && d[11] == 'P') {
			javax.imageio.ImageReader r = new com.twelvemonkeys.imageio.plugins.webp.WebPImageReaderSpi().createReaderInstance();
			try (javax.imageio.stream.ImageInputStream in = new javax.imageio.stream.MemoryCacheImageInputStream(new ByteArrayInputStream(d))) {
				r.setInput(in);
				bi = r.read(0);
			} finally {
				r.dispose();
			}
		} else {
			bi = javax.imageio.ImageIO.read(new ByteArrayInputStream(d));
		}
		if (bi == null) {
			return null;
		}
		int w = Math.min(bi.getWidth(), 256), h = Math.min(bi.getHeight(), 256);
		NativeImage img = new NativeImage(w, h, false);
		for (int y = 0; y < h; y++) {
			for (int x = 0; x < w; x++) {
				img.setPixel(x, y, bi.getRGB(x, y));
			}
		}
		return img;
	}

	public static void draw(GuiGraphicsExtractor g, Identifier tex, int x, int y, int size) {
		IconGfx.draw(g, tex, x, y, size);
	}
}
