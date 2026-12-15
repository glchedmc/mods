package dev.glchd.villagertrades;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.nio.file.Files;
import java.nio.file.Path;
import net.fabricmc.loader.api.FabricLoader;

public final class TradeConfig {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static TradeConfig INSTANCE = new TradeConfig();

	public boolean enabled = true;
	public boolean showTrades = true;
	public boolean showUses = true;
	public boolean showLastSeen = true;
	public int maxDistance = 8;
	public int maxTradesShown = 16;
	public int panelOffsetX = 16;
	public int panelOffsetY = 14;
	public float panelOpacity = 0.88f;
	public int accentColor = 0x5AC8FA;
	public int okColor = 0x60F070;
	public int warnColor = 0xFFD84A;
	public int stockColor = 0xFF4A40;

	public static TradeConfig get() {
		return INSTANCE;
	}

	private static Path file() {
		return FabricLoader.getInstance().getConfigDir().resolve("villager-trade-lookup.json");
	}

	public static void load() {
		Path f = file();
		if (Files.exists(f)) {
			try {
				TradeConfig c = GSON.fromJson(Files.readString(f), TradeConfig.class);
				if (c != null) {
					INSTANCE = c;
				}
			} catch (Exception e) {
				TradeMod.LOGGER.warn("Could not read {}, using defaults: {}", f, e.toString());
			}
		}
		INSTANCE.sanitize();
		save();
	}

	public void sanitize() {
		maxDistance = Math.max(2, Math.min(32, maxDistance));
		maxTradesShown = Math.max(4, Math.min(64, maxTradesShown));
		panelOpacity = Math.max(0.2f, Math.min(1f, panelOpacity));
		panelOffsetX = Math.max(-200, Math.min(200, panelOffsetX));
		panelOffsetY = Math.max(-150, Math.min(150, panelOffsetY));
		accentColor &= 0xFFFFFF;
		okColor &= 0xFFFFFF;
		warnColor &= 0xFFFFFF;
		stockColor &= 0xFFFFFF;
	}

	public static void save() {
		INSTANCE.sanitize();
		try {
			Files.createDirectories(file().getParent());
			Files.writeString(file(), GSON.toJson(INSTANCE));
		} catch (Exception e) {
			TradeMod.LOGGER.warn("Could not save config: {}", e.toString());
		}
	}
}
