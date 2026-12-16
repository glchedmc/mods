package dev.glchd.laptop.client;

import net.minecraft.client.Minecraft;

/** Look of the desktop: wallpapers, accent colours, light/dark palette. */
public final class Desktop {
	public record Wallpaper(String name, int[] colors, boolean waves) {
	}

	public static final Wallpaper[] WALLPAPERS = {
		new Wallpaper("Sequoia", new int[] {0xFF1B2A6B, 0xFF5B3FA8, 0xFFE0679A}, true),
		new Wallpaper("Sonoma", new int[] {0xFF0E5E6F, 0xFF3AA59B, 0xFFF2C66D}, true),
		new Wallpaper("Sunset", new int[] {0xFF2B1055, 0xFFD7385E, 0xFFFFB86C}, true),
		new Wallpaper("Nether", new int[] {0xFF1A0505, 0xFF7A1414, 0xFFFF7B2E}, true),
		new Wallpaper("End", new int[] {0xFF06060F, 0xFF2D1B4E, 0xFFB98BE8}, true),
		new Wallpaper("Overworld", new int[] {0xFF5EA7FF, 0xFF9FD3FF, 0xFF5D9B3A}, false),
		new Wallpaper("Graphite", new int[] {0xFF1C1C1E, 0xFF3A3A3F, 0xFF5A5A62}, true),
		new Wallpaper("Purple Haze", new int[] {0xFF240046, 0xFF7B2CBF, 0xFFC77DFF}, true),
	};

	public static final int[] ACCENTS = {0xFF0A84FF, 0xFFBF5AF2, 0xFFFF375F, 0xFFFF453A, 0xFFFF9F0A, 0xFFFFD60A, 0xFF30D158, 0xFF8E8E93};
	public static final String[] ACCENT_NAMES = {"Blue", "Purple", "Pink", "Red", "Orange", "Yellow", "Green", "Graphite"};
	/** Dock order: Finder, Clips, Messages, FaceTime, Notes, Calculator, 2048, Settings. */
	public static final int[] DOCK_COLORS = {0xFF2D9BF0, 0xFFF2A23A, 0xFF34C759, 0xFF2FBF5B, 0xFFFFD54A, 0xFF5A5A60, 0xFFEDC22E, 0xFF8E8E96};

	private Desktop() {
	}

	public static boolean dark() {
		LaptopData d = LaptopData.get();
		if (d.appearance == 2) {
			Minecraft mc = Minecraft.getInstance();
			if (mc.level == null) {
				return true;
			}
			long t = Math.floorMod(mc.level.getOverworldClockTime(), 24000L);
			return t > 12500 && t < 23500;
		}
		return d.appearance == 1;
	}

	public static int accent() {
		return ACCENTS[Math.floorMod(LaptopData.get().accent, ACCENTS.length)];
	}

	/** Colour at t (0 top .. 1 bottom) of a 3-stop gradient. */
	public static int gradAt(int[] c, float t) {
		t = Math.max(0f, Math.min(1f, t));
		if (t < 0.5f) {
			return mix(c[0], c[1], t * 2f);
		}
		return mix(c[1], c[2], (t - 0.5f) * 2f);
	}

	public static int mix(int a, int b, float t) {
		int ar = a >> 16 & 255, ag = a >> 8 & 255, ab = a & 255, aa = a >>> 24;
		int br = b >> 16 & 255, bg = b >> 8 & 255, bb = b & 255, ba = b >>> 24;
		int r = (int) (ar + (br - ar) * t), g = (int) (ag + (bg - ag) * t), bl = (int) (ab + (bb - ab) * t), al = (int) (aa + (ba - aa) * t);
		return (al << 24) | (r << 16) | (g << 8) | bl;
	}
}
