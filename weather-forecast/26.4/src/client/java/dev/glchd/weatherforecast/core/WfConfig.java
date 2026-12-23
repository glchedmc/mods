package dev.glchd.weatherforecast.core;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/** Weather Forecast settings, saved to config/weather_forecast.json. Pure Java (Gson) so the self-test can round-trip it. */
public final class WfConfig {
	public static final String[] CORNERS = {"Top-Left", "Top-Right", "Bottom-Left", "Bottom-Right"};

	public boolean enabled = true;
	public boolean hudEnabled = true;
	public int corner = 1;
	public int offsetX = 4;
	public int offsetY = 4;
	public double scale = 1.0;
	public boolean compact = false;
	public boolean showWhenClear = true;
	public boolean showInOtherDimensions = true;
	public boolean showThunder = true;
	public int accentColor = 0x4F8CFF;
	public int rainColor = 0x5AA9FF;
	public int snowColor = 0xDFF3FF;
	public int thunderColor = 0xC89BFF;
	public boolean alerts = true;
	public boolean alertChat = true;
	public boolean alertSound = true;
	public boolean alertHighlight = true;
	public double warningMinutes = 1.0;

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	public void sanitize() {
		corner = Math.floorMod(corner, CORNERS.length);
		offsetX = Math.max(0, Math.min(400, offsetX));
		offsetY = Math.max(0, Math.min(400, offsetY));
		if (Double.isNaN(scale)) {
			scale = 1.0;
		}
		scale = Math.max(0.5, Math.min(2.0, scale));
		if (Double.isNaN(warningMinutes)) {
			warningMinutes = 1.0;
		}
		warningMinutes = Math.max(0.25, Math.min(10.0, warningMinutes));
		accentColor &= 0xFFFFFF;
		rainColor &= 0xFFFFFF;
		snowColor &= 0xFFFFFF;
		thunderColor &= 0xFFFFFF;
	}

	public static WfConfig load(Path file) {
		try {
			if (Files.isRegularFile(file)) {
				WfConfig c = GSON.fromJson(Files.readString(file, StandardCharsets.UTF_8), WfConfig.class);
				if (c != null) {
					c.sanitize();
					return c;
				}
			}
		} catch (Exception ignored) {
			// fall through to defaults
		}
		return new WfConfig();
	}

	public void save(Path file) throws java.io.IOException {
		sanitize();
		Files.createDirectories(file.getParent());
		Files.writeString(file, GSON.toJson(this), StandardCharsets.UTF_8);
	}

	public int warningTicks() {
		return (int) Math.round(warningMinutes * 60 * 20);
	}
}
