package dev.glchd.phone.client;

import com.mojang.blaze3d.platform.NativeImage;
import dev.glchd.phone.PhoneMod;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/** Photo files: the "phone_photos" folder in the game directory (copies also go to screenshots), plus capture, filters and thumbnails. */
final class Photos {
	static boolean dirty = true;

	private Photos() {
	}

	static Path dir() {
		return Minecraft.getInstance().gameDirectory.toPath().resolve("phone_photos");
	}

	static Path shots() {
		return Minecraft.getInstance().gameDirectory.toPath().resolve("screenshots");
	}

	static List<Path> list(boolean screenshots) {
		List<Path> out = new ArrayList<>();
		Path d = screenshots ? shots() : dir();
		if (Files.isDirectory(d)) {
			try (Stream<Path> s = Files.list(d)) {
				out = new ArrayList<>(s.filter(p -> p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".png"))
					.sorted((a, b) -> Long.compare(b.toFile().lastModified(), a.toFile().lastModified())).limit(80).toList());
			} catch (Exception ignored) {
			}
		}
		return out;
	}

	/** Box-filtered copy of the image no wider than maxW. The source is left open. */
	static NativeImage scaleDown(NativeImage src, int maxW) {
		int w = src.getWidth(), h = src.getHeight();
		if (w <= maxW) {
			return copy(src, 0, 0, w, h, w, h);
		}
		int dw = maxW, dh = Math.max(1, h * maxW / w);
		return copy(src, 0, 0, w, h, dw, dh);
	}

	private static NativeImage copy(NativeImage src, int cx, int cy, int cw, int ch, int dw, int dh) {
		NativeImage out = new NativeImage(dw, dh, false);
		int n = Math.max(1, Math.min(3, Math.min(cw / dw, ch / dh)));
		for (int y = 0; y < dh; y++) {
			for (int x = 0; x < dw; x++) {
				int r = 0, g = 0, b = 0;
				for (int j = 0; j < n; j++) {
					for (int i = 0; i < n; i++) {
						int sx = cx + Math.min(cw - 1, (int) ((x + (i + 0.5f) / n) * cw / dw));
						int sy = cy + Math.min(ch - 1, (int) ((y + (j + 0.5f) / n) * ch / dh));
						int p = src.getPixel(sx, sy);
						r += p >> 16 & 255;
						g += p >> 8 & 255;
						b += p & 255;
					}
				}
				int c = n * n;
				out.setPixel(x, y, 0xFF000000 | (r / c) << 16 | (g / c) << 8 | b / c);
			}
		}
		return out;
	}

	/** Reads a PNG and uploads a downscaled copy as a GUI texture (works on 26.3 and 26.4 through Ver). */
	static Ver.Img load(Path p, int maxW) {
		try (InputStream in = Files.newInputStream(p)) {
			NativeImage full = NativeImage.read(in);
			NativeImage small = scaleDown(full, maxW);
			full.close();
			return Ver.upload(small);
		} catch (Exception e) {
			return Ver.NONE;
		}
	}

	private static int filter(int p, int mode, boolean lift) {
		int r = p >> 16 & 255, g = p >> 8 & 255, b = p & 255;
		switch (mode) {
			case 1 -> {
				int l = (int) (r * 0.3f + g * 0.59f + b * 0.11f);
				r = l;
				g = l;
				b = l;
			}
			case 2 -> {
				r = Math.min(255, (int) (r * 1.10f + 8));
				g = Math.min(255, (int) (g * 1.02f + 2));
				b = (int) (b * 0.86f);
			}
			case 3 -> {
				r = (int) (r * 0.88f);
				g = Math.min(255, (int) (g * 1.02f + 2));
				b = Math.min(255, (int) (b * 1.10f + 8));
			}
			default -> {
			}
		}
		if (lift) {
			r = Math.min(255, r + (255 - r) / 9);
			g = Math.min(255, g + (255 - g) / 9);
			b = Math.min(255, b + (255 - b) / 9);
		}
		return 0xFF000000 | r << 16 | g << 8 | b;
	}

	/**
	 * Takes a picture of what is on screen right now. rect = {x, y, w, h} in GUI units for the selfie view, or null for the whole
	 * frame (back camera). Applies the quality scale, filter and flash light, saves into phone_photos and copies to screenshots.
	 */
	static void capture(Minecraft mc, int @Nullable [] rect, PhoneData.Cam cam) {
		save(mc, mc.gameRenderer.mainRenderTarget(), rect, cam, true);
	}

	/** Saves the offscreen selfie world render as it is (not mirrored), at the camera's own resolution. */
	static void captureTarget(Minecraft mc, com.mojang.blaze3d.pipeline.RenderTarget t, PhoneData.Cam cam) {
		save(mc, t, null, cam, false);
	}

	static volatile Path lastSaved;

	private static void save(Minecraft mc, com.mojang.blaze3d.pipeline.RenderTarget target, int @Nullable [] rect, PhoneData.Cam cam, boolean scaled) {
		final int guiW = Math.max(1, mc.getWindow().getGuiScaledWidth());
		Screenshot.takeScreenshot(target, img -> {
			try {
				int iw = img.getWidth(), ih = img.getHeight();
				int cx = 0, cy = 0, cw = iw, ch = ih;
				if (rect != null) {
					double k = iw / (double) guiW;
					cx = Math.max(0, Math.min(iw - 2, (int) Math.round(rect[0] * k)));
					cy = Math.max(0, Math.min(ih - 2, (int) Math.round(rect[1] * k)));
					cw = Math.max(2, Math.min(iw - cx, (int) Math.round(rect[2] * k)));
					ch = Math.max(2, Math.min(ih - cy, (int) Math.round(rect[3] * k)));
				}
				float scale = !scaled ? 1f : cam.quality == 0 ? 0.4f : cam.quality == 1 ? 0.7f : 1f;
				int ow = Math.max(16, (int) (cw * scale)), oh = Math.max(16, (int) (ch * scale));
				NativeImage out = copy(img, cx, cy, cw, ch, ow, oh);
				img.close();
				if (cam.filter != 0 || cam.flash) {
					boolean lift = cam.flash;
					for (int y = 0; y < oh; y++) {
						for (int x = 0; x < ow; x++) {
							out.setPixel(x, y, filter(out.getPixel(x, y), cam.filter, lift));
						}
					}
				}
				String name = "photo_" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd_HH.mm.ss")) + ".png";
				Path file = dir().resolve(name);
				Files.createDirectories(file.getParent());
				out.writeToFile(file);
				out.close();
				try {
					Files.createDirectories(shots());
					Files.copy(file, shots().resolve(name), StandardCopyOption.REPLACE_EXISTING);
				} catch (Exception ignored) {
				}
				lastSaved = file;
				dirty = true;
				mc.execute(() -> PhoneNet.notify(Component.literal("Camera"), Component.literal("Photo saved to phone_photos"), -1f));
			} catch (Exception e) {
				PhoneMod.LOGGER.warn("Could not save photo", e);
			}
		});
	}
}
