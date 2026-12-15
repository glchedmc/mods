package dev.glchd.skinchanger;

import com.mojang.blaze3d.platform.NativeImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;

/** 64x64 ARGB skins as int[]: PNG read/write through NativeImage (no AWT), legacy 64x32 conversion. */
public final class SkinImage {
	private SkinImage() {
	}

	public static int[] read(byte[] png) throws IOException {
		try (InputStream in = new ByteArrayInputStream(png); NativeImage img = NativeImage.read(in)) {
			return fromImage(img);
		}
	}

	public static int[] read(Path file) throws IOException {
		return read(Files.readAllBytes(file));
	}

	private static int[] fromImage(NativeImage img) throws IOException {
		int w = img.getWidth(), h = img.getHeight();
		if (w != 64 || (h != 64 && h != 32)) {
			throw new IOException("A skin must be 64x64 or 64x32 pixels (this one is " + w + "x" + h + ")");
		}
		int[] px = new int[64 * 64];
		for (int y = 0; y < h; y++) {
			for (int x = 0; x < 64; x++) {
				px[y * 64 + x] = img.getPixel(x, y);
			}
		}
		if (h == 32) {
			convertLegacy(px);
		}
		return px;
	}

	/** Same copies as vanilla SkinTextureDownloader for old 64x32 skins (right arm/leg mirrored onto the left). */
	static void convertLegacy(int[] px) {
		copy(px, 4, 16, 16, 32, 4, 4, true);
		copy(px, 8, 16, 16, 32, 4, 4, true);
		copy(px, 0, 20, 24, 32, 4, 12, true);
		copy(px, 4, 20, 16, 32, 4, 12, true);
		copy(px, 8, 20, 8, 32, 4, 12, true);
		copy(px, 12, 20, 16, 32, 4, 12, true);
		copy(px, 44, 16, -8, 32, 4, 4, true);
		copy(px, 48, 16, -8, 32, 4, 4, true);
		copy(px, 40, 20, 0, 32, 4, 12, true);
		copy(px, 44, 20, -8, 32, 4, 12, true);
		copy(px, 48, 20, -16, 32, 4, 12, true);
		copy(px, 52, 20, -8, 32, 4, 12, true);
	}

	private static void copy(int[] px, int sx, int sy, int ox, int oy, int w, int h, boolean mirrorX) {
		for (int y = 0; y < h; y++) {
			for (int x = 0; x < w; x++) {
				int fx = mirrorX ? w - 1 - x : x;
				px[(sy + oy + y) * 64 + sx + ox + x] = px[(sy + y) * 64 + sx + fx];
			}
		}
	}

	public static byte[] png(int[] px) throws IOException {
		Path tmp = Files.createTempFile("skin-changer", ".png");
		try {
			write(px, tmp);
			return Files.readAllBytes(tmp);
		} finally {
			Files.deleteIfExists(tmp);
		}
	}

	public static void write(int[] px, Path file) throws IOException {
		try (NativeImage img = new NativeImage(64, 64, true)) {
			for (int y = 0; y < 64; y++) {
				for (int x = 0; x < 64; x++) {
					img.setPixel(x, y, px[y * 64 + x]);
				}
			}
			Files.createDirectories(file.toAbsolutePath().getParent());
			img.writeToFile(file);
		}
	}

	/** A plain starter skin: one colour, simple face, no outer layer. */
	public static int[] blank(int rgb) {
		int[] px = new int[64 * 64];
		Model m = new Model(false);
		for (Model.Face f : m.faces) {
			if (f.layer != Model.BASE) {
				continue;
			}
			for (int v = f.rv0; v < f.rv1; v++) {
				for (int u = f.ru0; u < f.ru1; u++) {
					px[v * 64 + u] = 0xFF000000 | rgb;
				}
			}
		}
		return px;
	}
}
