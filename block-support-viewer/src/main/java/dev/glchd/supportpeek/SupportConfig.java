package dev.glchd.supportpeek;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.nio.file.Files;
import java.nio.file.Path;
import net.fabricmc.loader.api.FabricLoader;

/** Settings, stored in config/support-peek.json. */
public final class SupportConfig {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static SupportConfig INSTANCE = new SupportConfig();

	/** Show the panel next to the crosshair. */
	public boolean hudEnabled = true;
	/** Show the block's tags and blockstate properties in the panel. */
	public boolean showTags = false;
	/** Draw the support block (green) / hazard (red) boxes through walls. */
	public boolean outlines = true;
	/** Show the panel for blocks that ignore gravity too (it then only lists the block under it). */
	public boolean showForNonGravityBlocks = true;
	/** How far down (in blocks) to follow a column of falling blocks. */
	public int maxColumnDepth = 96;
	/** Maximum tag lines shown before "+N more". */
	public int maxTags = 14;
	/** Panel offset from the crosshair, in GUI pixels. */
	public int panelOffsetX = 14;
	public int panelOffsetY = 10;
	/** Outline line width (GUI pixels at scale 2). */
	public float outlineWidth = 2.0f;
	/** Draw faint boxes on the rest of a falling-block column. */
	public boolean columnOutlines = true;
	/** Outline colours (RGB). */
	public int supportColor = 0x60F070;
	public int hazardColor = 0xFF4A40;
	public int columnColor = 0xFFD84A;
	/** Panel background opacity, 0.2..1. */
	public float panelOpacity = 0.85f;
	/** Show the "[U] tags & blockstate" hint line when tags are hidden. */
	public boolean showKeyHint = true;

	public static SupportConfig get() {
		return INSTANCE;
	}

	private static Path file() {
		return FabricLoader.getInstance().getConfigDir().resolve("support-peek.json");
	}

	public static void load() {
		Path f = file();
		if (Files.exists(f)) {
			try {
				SupportConfig c = GSON.fromJson(Files.readString(f), SupportConfig.class);
				if (c != null) {
					INSTANCE = c;
				}
			} catch (Exception e) {
				SupportPeekMod.LOGGER.warn("Could not read {}, using defaults: {}", f, e.toString());
			}
		}
		INSTANCE.maxColumnDepth = Math.max(4, Math.min(384, INSTANCE.maxColumnDepth));
		INSTANCE.maxTags = Math.max(1, Math.min(64, INSTANCE.maxTags));
		INSTANCE.outlineWidth = Math.max(0.5f, Math.min(6f, INSTANCE.outlineWidth));
		INSTANCE.panelOpacity = Math.max(0.2f, Math.min(1f, INSTANCE.panelOpacity));
		INSTANCE.panelOffsetX = Math.max(-200, Math.min(200, INSTANCE.panelOffsetX));
		INSTANCE.panelOffsetY = Math.max(-150, Math.min(150, INSTANCE.panelOffsetY));
		save();
	}

	public static void save() {
		try {
			Files.createDirectories(file().getParent());
			Files.writeString(file(), GSON.toJson(INSTANCE));
		} catch (Exception e) {
			SupportPeekMod.LOGGER.warn("Could not save config: {}", e.toString());
		}
	}
}
