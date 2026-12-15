package dev.glchd.coordhider;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.ThreadLocalRandom;
import net.fabricmc.loader.api.FabricLoader;

/** Settings in config/coordinate-hider.json. */
public final class CoordHiderConfig {
	public enum Mode {
		HIDE,
		OFFSET,
		Y_ONLY
	}

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static CoordHiderConfig INSTANCE = new CoordHiderConfig();

	public boolean enabled = true;
	public String mode = Mode.HIDE.name();
	/** Persistent X/Z offset added in OFFSET mode so fake coordinates stay consistent. */
	public int offsetX = 0;
	public int offsetZ = 0;
	public boolean offsetY = false;
	public int offsetYAmount = 0;
	public boolean redactOtherHuds = true;

	public static CoordHiderConfig get() {
		return INSTANCE;
	}

	public Mode mode() {
		try {
			return Mode.valueOf(mode);
		} catch (Exception e) {
			return Mode.HIDE;
		}
	}

	public void setMode(Mode m) {
		mode = m.name();
	}

	private static Path file() {
		return FabricLoader.getInstance().getConfigDir().resolve("coordinate-hider.json");
	}

	public static void load() {
		Path f = file();
		if (Files.exists(f)) {
			try {
				CoordHiderConfig c = GSON.fromJson(Files.readString(f), CoordHiderConfig.class);
				if (c != null) {
					INSTANCE = c;
				}
			} catch (Exception e) {
				CoordHiderMod.LOGGER.warn("Could not read {}, using defaults: {}", f, e.toString());
			}
		}
		INSTANCE.sanitize();
		save();
	}

	public void sanitize() {
		if (mode == null) {
			mode = Mode.HIDE.name();
		}
		try {
			Mode.valueOf(mode);
		} catch (Exception e) {
			mode = Mode.HIDE.name();
		}
		if (offsetX == 0 && offsetZ == 0) {
			// Stay well inside the world border so fake chunk / region names look real.
			offsetX = ThreadLocalRandom.current().nextInt(-2_500_000, 2_500_001);
			offsetZ = ThreadLocalRandom.current().nextInt(-2_500_000, 2_500_001);
		}
		offsetYAmount = Math.max(-10000, Math.min(10000, offsetYAmount));
	}

	public void rerollOffset() {
		offsetX = ThreadLocalRandom.current().nextInt(-2_500_000, 2_500_001);
		offsetZ = ThreadLocalRandom.current().nextInt(-2_500_000, 2_500_001);
		if (offsetY) {
			offsetYAmount = ThreadLocalRandom.current().nextInt(-40, 41);
		}
	}

	public static void save() {
		INSTANCE.sanitize();
		try {
			Files.createDirectories(file().getParent());
			Files.writeString(file(), GSON.toJson(INSTANCE));
		} catch (Exception e) {
			CoordHiderMod.LOGGER.warn("Could not save config: {}", e.toString());
		}
	}
}
