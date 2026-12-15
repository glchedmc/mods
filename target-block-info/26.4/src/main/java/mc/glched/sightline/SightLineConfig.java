package mc.glched.sightline;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.nio.file.Files;
import java.nio.file.Path;
import net.fabricmc.loader.api.FabricLoader;

/** Target Block Info settings, saved to config/sight-line.json (new in 1.1.0; the HUD toggle used to reset on restart). */
public final class SightLineConfig {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static SightLineConfig INSTANCE = new SightLineConfig();

	public enum Position { TOP, BELOW_CROSSHAIR, BOTTOM }

	public boolean hudEnabled = true;
	/** Max trace distance in chunks (also capped by your render distance). */
	public int maxRangeChunks = 32;
	public boolean showDistance = true;
	public boolean showBlock = true;
	public boolean showCoords = true;
	public boolean showOutOfRange = true;
	/** Stop at water / lava surfaces instead of looking through them. */
	public boolean hitFluids = false;
	public int decimals = 1;
	public Position position = Position.TOP;
	/** Themed panel (Entity ESP look) or the original plain text backdrop. */
	public boolean themedPanel = true;
	public float panelOpacity = 0.85f;
	public int accentColor = 0x4F8CFF;

	public static SightLineConfig get() {
		return INSTANCE;
	}

	private static Path file() {
		return FabricLoader.getInstance().getConfigDir().resolve("sight-line.json");
	}

	public static void load() {
		Path f = file();
		if (Files.isRegularFile(f)) {
			try {
				SightLineConfig c = GSON.fromJson(Files.readString(f), SightLineConfig.class);
				if (c != null) {
					INSTANCE = c;
				}
			} catch (Exception e) {
				SightLineClient.LOGGER.warn("Could not read {}, using defaults: {}", f, e.toString());
			}
		}
		SightLineConfig c = INSTANCE;
		if (c.position == null) {
			c.position = Position.TOP;
		}
		c.maxRangeChunks = Math.max(1, Math.min(64, c.maxRangeChunks));
		c.decimals = Math.max(0, Math.min(3, c.decimals));
		c.panelOpacity = Math.max(0.2f, Math.min(1f, c.panelOpacity));
		save();
	}

	public static void save() {
		try {
			Files.createDirectories(file().getParent());
			Files.writeString(file(), GSON.toJson(INSTANCE));
		} catch (Exception e) {
			SightLineClient.LOGGER.warn("Could not save config: {}", e.toString());
		}
	}
}
