package dev.glchd.wrapped.client;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.loader.api.FabricLoader;

/** Settings, saved to config/minecraft_wrapped.json. */
public final class WrappedConfig {
	public boolean enabled = true;
	public boolean deepScan = true;
	public int deepDepth = 6;
	public boolean autoAdvance = true;
	public int slideSeconds = 7;
	public boolean menuButtons = true;
	/** -1 = this year, 0 = All Time, otherwise a year. */
	public int year = -1;
	public List<String> extraFolders = new ArrayList<>();
	/** Music disc track played during the slideshow ("pigstep" by default, "off" = none). */
	public String musicTrack = "pigstep";
	/** 0..1 */
	public float musicVolume = 0.7f;
	/** macOS: hide the "allow access" banner in the slideshow. */
	public boolean hideMacPermissionBanner;

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static WrappedConfig instance;

	public static WrappedConfig get() {
		if (instance == null) {
			load();
		}
		return instance;
	}

	private static Path file() {
		return FabricLoader.getInstance().getConfigDir().resolve("minecraft_wrapped.json");
	}

	public static void load() {
		try {
			Path f = file();
			if (Files.isRegularFile(f)) {
				WrappedConfig c = GSON.fromJson(Files.readString(f, StandardCharsets.UTF_8), WrappedConfig.class);
				if (c != null) {
					if (c.extraFolders == null) {
						c.extraFolders = new ArrayList<>();
					}
					c.deepDepth = Math.max(2, Math.min(10, c.deepDepth));
					c.slideSeconds = Math.max(3, Math.min(20, c.slideSeconds));
					c.musicTrack = WrappedMusic.normalize(c.musicTrack);
					c.musicVolume = Math.max(0f, Math.min(1f, c.musicVolume));
					instance = c;
					return;
				}
			}
		} catch (Exception e) {
			WrappedClient.LOGGER.warn("Could not read Minecraft Wrapped settings, using defaults", e);
		}
		instance = new WrappedConfig();
	}

	public static void save() {
		try {
			Path f = file();
			Files.createDirectories(f.getParent());
			Files.writeString(f, GSON.toJson(get()), StandardCharsets.UTF_8);
		} catch (Exception e) {
			WrappedClient.LOGGER.warn("Could not save Minecraft Wrapped settings", e);
		}
	}
}
