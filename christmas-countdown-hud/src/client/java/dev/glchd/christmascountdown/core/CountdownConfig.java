package dev.glchd.christmascountdown.core;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import dev.glchd.christmascountdown.core.CountdownMath.Target;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;

/** Settings + last daily-burst date, stored in config/christmascountdown.json. Pure Java (Gson). */
public final class CountdownConfig {
	public static final String[] CORNERS = {"Top-Left", "Top-Right", "Bottom-Left", "Bottom-Right"};
	public static final String[] TARGETS = {"Auto", "Christmas", "New Year"};
	public static final int DEF_ACCENT = 0xE23B3B;
	public static final int DEF_TEXT = 0xF2F7FF;
	public static final int DEF_BG = 0x101016;

	public boolean enabled = true;
	public boolean hudEnabled = true;
	public int target = 0;
	public int corner = 1;
	public int offsetX = 4;
	public int offsetY = 4;
	public double scale = 1.0;
	public double bgOpacity = 0.92;
	public boolean showSeconds = true;
	public boolean compact = false;
	public boolean dailyBurst = true;
	public boolean chime = true;
	public int accentColor = DEF_ACCENT;
	public int textColor = DEF_TEXT;
	public int bgColor = DEF_BG;
	/** ISO date (yyyy-MM-dd) of the last day the daily login burst played, or "" if never. */
	public String lastBurstDate = "";

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	public Target targetMode() {
		return Target.values()[Math.floorMod(target, Target.values().length)];
	}

	public void sanitize() {
		target = Math.floorMod(target, TARGETS.length);
		corner = Math.floorMod(corner, CORNERS.length);
		offsetX = Math.max(0, Math.min(400, offsetX));
		offsetY = Math.max(0, Math.min(400, offsetY));
		if (Double.isNaN(scale)) {
			scale = 1.0;
		}
		scale = Math.max(0.5, Math.min(3.0, scale));
		if (Double.isNaN(bgOpacity)) {
			bgOpacity = 0.92;
		}
		bgOpacity = Math.max(0.0, Math.min(1.0, bgOpacity));
		accentColor &= 0xFFFFFF;
		textColor &= 0xFFFFFF;
		bgColor &= 0xFFFFFF;
		if (lastBurstDate == null) {
			lastBurstDate = "";
		}
		if (!lastBurstDate.isEmpty()) {
			try {
				LocalDate.parse(lastBurstDate);
			} catch (Exception e) {
				lastBurstDate = "";
			}
		}
	}

	/** True if the daily burst has not played yet on {@code today}. */
	public boolean burstDue(LocalDate today) {
		return dailyBurst && !today.toString().equals(lastBurstDate);
	}

	public void markBurst(LocalDate today) {
		lastBurstDate = today.toString();
	}

	public static CountdownConfig load(Path file) {
		CountdownConfig c = null;
		try {
			if (Files.exists(file)) {
				c = GSON.fromJson(Files.readString(file, StandardCharsets.UTF_8), CountdownConfig.class);
			}
		} catch (Exception e) {
			c = null;
		}
		if (c == null) {
			c = new CountdownConfig();
		}
		c.sanitize();
		return c;
	}

	public void save(Path file) throws Exception {
		sanitize();
		if (file.getParent() != null) {
			Files.createDirectories(file.getParent());
		}
		Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
		Files.writeString(tmp, GSON.toJson(this), StandardCharsets.UTF_8);
		Files.move(tmp, file, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
	}
}
