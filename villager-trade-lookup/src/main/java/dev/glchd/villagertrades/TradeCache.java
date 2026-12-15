package dev.glchd.villagertrades;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;

public final class TradeCache {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final TypeToken<Map<String, Entry>> TYPE = new TypeToken<Map<String, Entry>>() {
	};

	private static String loadedKey;
	private static Map<String, Entry> entries = new HashMap<>();

	public static final class Offer {
		public String costA = "";
		public String costB = "";
		public String result = "";
		public int uses;
		public int maxUses;
		public boolean outOfStock;
	}

	public static final class Entry {
		public String uuid = "";
		public String kind = "villager";
		public String name = "";
		public String profession = "";
		public int level;
		public String levelName = "";
		public long lastSeen;
		public List<Offer> trades = new ArrayList<>();
	}

	private TradeCache() {
	}

	public static String worldKey(Minecraft mc) {
		if (mc.isLocalServer() && mc.getSingleplayerServer() != null) {
			return "sp-" + safe(mc.getSingleplayerServer().getWorldData().getLevelName());
		}
		ServerData server = mc.getCurrentServer();
		if (server != null && server.ip != null && !server.ip.isBlank()) {
			return "mp-" + safe(server.ip);
		}
		if (mc.getConnection() != null && mc.getConnection().getServerData() != null) {
			ServerData data = mc.getConnection().getServerData();
			if (data.ip != null && !data.ip.isBlank()) {
				return "mp-" + safe(data.ip);
			}
		}
		return "unknown";
	}

	public static void ensureLoaded(Minecraft mc) {
		String key = worldKey(mc);
		if (key.equals(loadedKey)) {
			return;
		}
		save();
		loadedKey = key;
		entries = new HashMap<>();
		Path f = fileFor(key);
		if (Files.exists(f)) {
			try {
				Map<String, Entry> read = GSON.fromJson(Files.readString(f), TYPE.getType());
				if (read != null) {
					entries.putAll(read);
				}
			} catch (Exception e) {
				TradeMod.LOGGER.warn("Could not read trade cache {}: {}", f, e.toString());
			}
		}
	}

	public static Entry get(UUID id) {
		return entries.get(id.toString());
	}

	public static void remember(UUID id, String kind, String name, String profession, int level, String levelName, MerchantOffers offers) {
		Entry e = entries.computeIfAbsent(id.toString(), k -> new Entry());
		e.uuid = id.toString();
		e.kind = kind;
		e.name = name == null ? "" : name;
		if (e.profession != null && !e.profession.isBlank() && profession != null && !profession.isBlank() && !e.profession.equals(profession)) {
			// Job changed; old trades no longer apply.
			e.trades = new ArrayList<>();
		}
		e.profession = profession == null ? "" : profession;
		e.level = level;
		e.levelName = levelName == null ? "" : levelName;
		e.lastSeen = System.currentTimeMillis();
		if (offers != null) {
			e.trades = copyOffers(offers);
		}
		save();
	}

	public static void touch(UUID id, String kind, String name, String profession, int level, String levelName) {
		Entry e = entries.get(id.toString());
		if (e == null) {
			return;
		}
		e.kind = kind;
		if (name != null && !name.isBlank()) {
			e.name = name;
		}
		if (profession != null && !profession.isBlank() && !profession.equals(e.profession)) {
			e.profession = profession;
			e.trades = new ArrayList<>();
		}
		e.level = level;
		e.levelName = levelName == null ? "" : levelName;
		e.lastSeen = System.currentTimeMillis();
	}

	public static void clearAll() {
		entries.clear();
		save();
	}

	public static int size() {
		return entries.size();
	}

	public static void save() {
		if (loadedKey == null) {
			return;
		}
		Path f = fileFor(loadedKey);
		try {
			Files.createDirectories(f.getParent());
			Files.writeString(f, GSON.toJson(entries));
		} catch (Exception e) {
			TradeMod.LOGGER.warn("Could not save trade cache {}: {}", f, e.toString());
		}
	}

	public static String formatRelative(long when) {
		if (when <= 0) {
			return "unknown";
		}
		long ago = Math.max(0L, System.currentTimeMillis() - when);
		long sec = ago / 1000L;
		if (sec < 10) {
			return "just now";
		}
		if (sec < 60) {
			return sec + "s ago";
		}
		long min = sec / 60L;
		if (min < 60) {
			return min + "m ago";
		}
		long hours = min / 60L;
		if (hours < 48) {
			return hours + "h ago";
		}
		long days = hours / 24L;
		return days + "d ago";
	}

	public static String stackText(ItemStack stack) {
		if (stack == null || stack.isEmpty()) {
			return "";
		}
		String name = stack.getHoverName().getString();
		if (stack.getCount() > 1) {
			return stack.getCount() + "× " + name;
		}
		return name;
	}

	public static String offerText(Offer offer) {
		String left = offer.costA;
		if (offer.costB != null && !offer.costB.isBlank()) {
			left = left + " + " + offer.costB;
		}
		return left + "  →  " + offer.result;
	}

	private static List<Offer> copyOffers(MerchantOffers offers) {
		List<Offer> out = new ArrayList<>();
		for (MerchantOffer offer : offers) {
			Offer row = new Offer();
			row.costA = stackText(offer.getCostA());
			row.costB = stackText(offer.getCostB());
			row.result = stackText(offer.getResult());
			row.uses = offer.getUses();
			row.maxUses = offer.getMaxUses();
			row.outOfStock = offer.isOutOfStock();
			out.add(row);
		}
		return out;
	}

	private static Path fileFor(String key) {
		return FabricLoader.getInstance().getConfigDir().resolve("villager-trade-lookup").resolve(key + ".json");
	}

	private static String safe(String raw) {
		String s = raw.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9._-]+", "_");
		if (s.length() > 80) {
			s = s.substring(0, 80);
		}
		return s.isBlank() ? "world" : s;
	}
}
