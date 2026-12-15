package dev.glchd.skinchanger;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.loader.api.FabricLoader;

/** Settings in config/skin-changer/config.json. Never holds any login token. */
public final class Cfg {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static Cfg INSTANCE = new Cfg();

	public boolean enabled = true;
	public int color = 0x7C4DFF;
	public int opacity = 100;
	public List<Integer> recent = new ArrayList<>();
	/** Local-only preview: library file shown on your own screen. */
	public boolean localPreview = false;
	public String localFile = "";
	public boolean localSlim = false;
	public boolean grid = true;

	public static Path dir() {
		return FabricLoader.getInstance().getConfigDir().resolve("skin-changer");
	}

	public static Path skinsDir() {
		return dir().resolve("skins");
	}

	public static Cfg get() {
		return INSTANCE;
	}

	public static void load() {
		Path f = dir().resolve("config.json");
		try {
			Files.createDirectories(skinsDir());
			if (Files.exists(f)) {
				Cfg c = GSON.fromJson(Files.readString(f), Cfg.class);
				if (c != null) {
					if (c.recent == null) {
						c.recent = new ArrayList<>();
					}
					INSTANCE = c;
				}
			}
		} catch (Exception e) {
			SkinChanger.LOGGER.warn("Skin Changer: could not read config ({})", e.toString());
		}
	}

	public static void save() {
		try {
			Files.createDirectories(dir());
			Files.writeString(dir().resolve("config.json"), GSON.toJson(INSTANCE));
		} catch (Exception e) {
			SkinChanger.LOGGER.warn("Skin Changer: could not save config ({})", e.toString());
		}
	}

	public void pushRecent(int rgb) {
		rgb &= 0xFFFFFF;
		recent.remove((Integer) rgb);
		recent.add(0, rgb);
		while (recent.size() > 12) {
			recent.remove(recent.size() - 1);
		}
	}
}
