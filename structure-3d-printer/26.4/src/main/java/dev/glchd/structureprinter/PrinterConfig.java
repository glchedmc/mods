package dev.glchd.structureprinter;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.nio.file.Files;
import java.nio.file.Path;
import net.fabricmc.loader.api.FabricLoader;

/** config/structure-printer.json (server side; in singleplayer your own game). */
public final class PrinterConfig {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static PrinterConfig instance = new PrinterConfig();

	/** Fastest speed anyone can pick in the printer menu, in blocks per second. */
	public int maxBlocksPerSecond = 200;
	/** Speed a new printer starts with. */
	public int defaultBlocksPerSecond = 20;
	/** Allow the creative/free mode switch at all (only ops or the singleplayer owner can turn it on). */
	public boolean allowFreeMode = true;
	/** Largest schematic box (x*y*z) a printer will load. */
	public int maxVolume = 8_000_000;
	/** Largest schematic a printer will resize itself around: width/depth (x or z) in blocks. */
	public int maxSizeXZ = 256;
	/** Largest schematic height in blocks. */
	public int maxSizeY = 256;
	/** Refuse to start when something is standing in the space the machine needs (never removes anything). */
	public boolean requireClearSpace = true;
	/** Largest schematic file a printer will read, in megabytes. */
	public int maxFileMegabytes = 64;
	/** How many connected chests/barrels/hoppers the printer pulls from (chains of touching containers). */
	public int maxInputContainers = 64;
	/** Folder (relative to the server folder or .minecraft) with the schematic files. */
	public String schematicsFolder = "schematics";

	public static PrinterConfig get() {
		return instance;
	}

	private static Path file() {
		return FabricLoader.getInstance().getConfigDir().resolve("structure-printer.json");
	}

	public static void load() {
		Path f = file();
		try {
			if (Files.exists(f)) {
				PrinterConfig c = GSON.fromJson(Files.readString(f), PrinterConfig.class);
				if (c != null) {
					instance = c;
				}
			}
		} catch (Exception e) {
			StructurePrinterMod.LOGGER.warn("Could not read {}: {}", f, e.toString());
		}
		instance.maxBlocksPerSecond = Math.max(1, Math.min(2000, instance.maxBlocksPerSecond));
		instance.defaultBlocksPerSecond = Math.max(1, Math.min(instance.maxBlocksPerSecond, instance.defaultBlocksPerSecond));
		instance.maxSizeXZ = Math.max(16, Math.min(1024, instance.maxSizeXZ));
		instance.maxSizeY = Math.max(16, Math.min(1024, instance.maxSizeY));
		instance.maxInputContainers = Math.max(1, Math.min(512, instance.maxInputContainers));
		save();
	}

	public static void save() {
		try {
			Files.createDirectories(file().getParent());
			Files.writeString(file(), GSON.toJson(instance));
		} catch (Exception e) {
			StructurePrinterMod.LOGGER.warn("Could not save {}: {}", file(), e.toString());
		}
	}
}
