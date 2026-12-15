package dev.glchd.redstonesignal;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.nio.file.Files;
import java.nio.file.Path;
import net.fabricmc.loader.api.FabricLoader;

public final class SignalConfig {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static SignalConfig INSTANCE = new SignalConfig();

	public boolean enabled = true;
	public boolean showNearbyDust = true;
	public boolean showZeroDust = false;
	public boolean showReceivedOnAnyBlock = true;
	public boolean hudEnabled = true;
	public int radius = 12;
	public int panelOffsetX = 16;
	public int panelOffsetY = 14;
	public float panelOpacity = 0.88f;
	public float labelOpacity = 0.82f;
	public int accentColor = 0xFF4A40;
	public int lowColor = 0x8A8A8A;
	public int midColor = 0xFFD84A;
	public int highColor = 0xFF4A40;

	public static SignalConfig get() {
		return INSTANCE;
	}

	private static Path file() {
		return FabricLoader.getInstance().getConfigDir().resolve("redstone-signal-viewer.json");
	}

	public static void load() {
		Path f = file();
		if (Files.exists(f)) {
			try {
				SignalConfig c = GSON.fromJson(Files.readString(f), SignalConfig.class);
				if (c != null) {
					INSTANCE = c;
				}
			} catch (Exception e) {
				SignalMod.LOGGER.warn("Could not read {}, using defaults: {}", f, e.toString());
			}
		}
		INSTANCE.sanitize();
		save();
	}

	public void sanitize() {
		radius = Math.max(4, Math.min(32, radius));
		panelOpacity = Math.max(0.2f, Math.min(1f, panelOpacity));
		labelOpacity = Math.max(0.2f, Math.min(1f, labelOpacity));
		panelOffsetX = Math.max(-200, Math.min(200, panelOffsetX));
		panelOffsetY = Math.max(-150, Math.min(150, panelOffsetY));
		accentColor &= 0xFFFFFF;
		lowColor &= 0xFFFFFF;
		midColor &= 0xFFFFFF;
		highColor &= 0xFFFFFF;
	}

	public static void save() {
		INSTANCE.sanitize();
		try {
			Files.createDirectories(file().getParent());
			Files.writeString(file(), GSON.toJson(INSTANCE));
		} catch (Exception e) {
			SignalMod.LOGGER.warn("Could not save config: {}", e.toString());
		}
	}

	public int colorForPower(int power) {
		int p = Math.max(0, Math.min(15, power));
		if (p <= 0) {
			return lowColor;
		}
		if (p <= 7) {
			return lerp(lowColor, midColor, p / 7.0f);
		}
		return lerp(midColor, highColor, (p - 7) / 8.0f);
	}

	private static int lerp(int a, int b, float t) {
		t = Math.max(0f, Math.min(1f, t));
		int ar = (a >> 16) & 0xFF, ag = (a >> 8) & 0xFF, ab = a & 0xFF;
		int br = (b >> 16) & 0xFF, bg = (b >> 8) & 0xFF, bb = b & 0xFF;
		int r = (int) (ar + (br - ar) * t);
		int g = (int) (ag + (bg - ag) * t);
		int bl = (int) (ab + (bb - ab) * t);
		return (r << 16) | (g << 8) | bl;
	}
}
