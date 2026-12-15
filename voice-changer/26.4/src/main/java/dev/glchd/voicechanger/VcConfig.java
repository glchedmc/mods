package dev.glchd.voicechanger;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import dev.glchd.voicechanger.dsp.Presets;
import dev.glchd.voicechanger.dsp.VoiceSettings;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import net.fabricmc.loader.api.FabricLoader;

public final class VcConfig {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static volatile VcConfig INSTANCE = new VcConfig();

	/** Master switch (Mod Hub, toggle key and menu header all flip this). Off = SVC gets your mic untouched. */
	public boolean enabled = true;
	/** The live sliders. */
	public VoiceSettings voice = new VoiceSettings();
	/** Name of the preset the sliders came from, or "Custom" once a slider is moved. */
	public String preset = "Off";
	/** Your own saved presets. */
	public Map<String, VoiceSettings> custom = new LinkedHashMap<>();
	/** "Hear myself": play your changed voice back to you while you talk (use headphones). */
	public boolean monitor = false;
	public double monitorVolume = 80;
	/** Chat message when the toggle key is pressed. */
	public boolean toggleMessage = true;

	public static VcConfig get() {
		return INSTANCE;
	}

	private static Path file() {
		return FabricLoader.getInstance().getConfigDir().resolve("voice-changer.json");
	}

	public static void load() {
		Path f = file();
		if (Files.exists(f)) {
			try {
				VcConfig c = GSON.fromJson(Files.readString(f), VcConfig.class);
				if (c != null) {
					INSTANCE = c;
				}
			} catch (Exception e) {
				VoiceChanger.LOGGER.warn("Could not read {}, using defaults: {}", f, e.toString());
			}
		}
		save();
	}

	public void sanitize() {
		if (voice == null) {
			voice = new VoiceSettings();
		}
		voice.sanitize();
		if (custom == null) {
			custom = new LinkedHashMap<>();
		}
		custom.values().removeIf(v -> v == null);
		custom.values().forEach(VoiceSettings::sanitize);
		if (preset == null) {
			preset = "Custom";
		}
		monitorVolume = Math.max(0, Math.min(100, monitorVolume));
	}

	public static synchronized void save() {
		INSTANCE.sanitize();
		try {
			Files.createDirectories(file().getParent());
			Files.writeString(file(), GSON.toJson(INSTANCE));
		} catch (Exception e) {
			VoiceChanger.LOGGER.warn("Could not save config: {}", e.toString());
		}
	}

	/** Loads a built-in or saved preset into the sliders. */
	public void apply(String name) {
		VoiceSettings s = Presets.BUILT_IN.get(name);
		if (s == null) {
			s = custom.get(name);
		}
		if (s != null) {
			voice.copyFrom(s);
			preset = name;
		}
	}

	/** Saves the current sliders as your own preset (a built-in name gets " (mine)" added). */
	public String saveAs(String name) {
		String n = name == null ? "" : name.trim();
		if (n.isEmpty()) {
			n = "My voice " + (custom.size() + 1);
		}
		if (n.length() > 24) {
			n = n.substring(0, 24);
		}
		if (Presets.BUILT_IN.containsKey(n) || n.equals("Custom")) {
			n = n + " (mine)";
		}
		custom.put(n, voice.copy());
		preset = n;
		return n;
	}
}
