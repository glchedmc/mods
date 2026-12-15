package dev.glchd.modhub.getmods;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.loader.api.FabricLoader;

/** Get Mods settings (config/mod_hub/get-mods.json) and the API endpoints (tests point these at a local mock server). */
public final class GetModsConfig {
	/** The GLCHD shared Mods folder on Google Drive (26.3 jars at the top, 26.4 jars in a "26.4" subfolder). */
	public static final String GLCHD_FOLDER = "1yKrFxJWnpycKAZXVSpeti4VT8NcoDtRB";

	public static volatile String MODRINTH = System.getProperty("modhub.modrinthApi", "https://api.modrinth.com/v2");
	public static volatile String CURSEFORGE = System.getProperty("modhub.curseforgeApi", "https://api.curseforge.com/v1");
	public static volatile String DRIVE = System.getProperty("modhub.driveBase", "https://drive.google.com");

	/** Your own free CurseForge API key (console.curseforge.com). Empty = CurseForge search is off. */
	public String curseforgeKey = "";
	/** Extra Google Drive folder links or ids to install from. */
	public List<String> driveFolders = new ArrayList<>();
	/** Show the GLCHD Mods folder in the Google Drive tab. */
	public boolean glchdFolder = true;

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static GetModsConfig instance;

	public static Path dir() {
		return FabricLoader.getInstance().getConfigDir().resolve("mod_hub");
	}

	public static synchronized GetModsConfig get() {
		if (instance == null) {
			Path p = dir().resolve("get-mods.json");
			try {
				if (Files.exists(p)) {
					instance = GSON.fromJson(Files.readString(p), GetModsConfig.class);
				}
			} catch (Exception ignored) {
			}
			if (instance == null) {
				instance = new GetModsConfig();
			}
			if (instance.driveFolders == null) {
				instance.driveFolders = new ArrayList<>();
			}
			if (instance.curseforgeKey == null) {
				instance.curseforgeKey = "";
			}
		}
		return instance;
	}

	public synchronized void save() {
		try {
			Files.createDirectories(dir());
			Files.writeString(dir().resolve("get-mods.json"), GSON.toJson(this));
		} catch (Exception ignored) {
		}
	}
}
