package dev.glchd.donutpay;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Pattern;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.world.item.ItemStack;

/** Settings in config/donutpay/settings.json. The payment log lives beside it. */
public final class DonutPayConfig {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
	private static DonutPayConfig INSTANCE = new DonutPayConfig();
	private transient Pattern compiledPattern = PaymentParser.compile(PaymentParser.DEFAULT_PATTERN);

	public boolean trackingEnabled = true;
	/** Editable regex. Group 1 = player, group 2 = amount. */
	public String paymentPattern = PaymentParser.DEFAULT_PATTERN;

	/** Master switch (Mod Hub F8). Off = no payment tracking and no HUD. */
	public boolean enabled = true;
	public boolean hudEnabled = true;
	public int hudX = 8;
	public int hudY = 8;
	public float hudOpacity = 0.88f;
	public int accentColor = 0x4F8CFF;

	public boolean auctionSectionVisible = true;
	/** Last auction length the streamer set, in seconds. Remembered across restarts. */
	public int auctionDurationSec = 60;
	/** "Who paid the most in the last N seconds" window. */
	public int bidWindowSec = 60;
	public String auctionMode = AuctionState.Mode.BLOCK_AUCTION.name();
	public String auctionItemJson = "";

	public static DonutPayConfig get() {
		return INSTANCE;
	}

	public static Path dir() {
		return FabricLoader.getInstance().getConfigDir().resolve("donutpay");
	}

	private static Path file() {
		return dir().resolve("settings.json");
	}

	public Pattern pattern() {
		return compiledPattern;
	}

	public AuctionState.Mode mode() {
		try {
			return AuctionState.Mode.valueOf(auctionMode);
		} catch (Exception e) {
			return AuctionState.Mode.BLOCK_AUCTION;
		}
	}

	public void setMode(AuctionState.Mode mode) {
		auctionMode = mode.name();
	}

	public ItemStack auctionItem() {
		return ItemsIo.decode(auctionItemJson);
	}

	public void setAuctionItem(ItemStack stack) {
		auctionItemJson = ItemsIo.encode(stack == null ? ItemStack.EMPTY : stack);
	}

	public void setDuration(int sec) {
		auctionDurationSec = Money.clampDuration(sec);
	}

	public void setWindow(int sec) {
		bidWindowSec = Money.clampWindow(sec);
	}

	public static void load() {
		Path f = file();
		if (Files.exists(f)) {
			try {
				DonutPayConfig c = GSON.fromJson(Files.readString(f), DonutPayConfig.class);
				if (c != null) {
					INSTANCE = c;
				}
			} catch (Exception e) {
				DonutPayMod.LOGGER.warn("Could not read {}, using defaults: {}", f, e.toString());
			}
		}
		INSTANCE.sanitize();
		save();
	}

	public void sanitize() {
		if (paymentPattern == null || paymentPattern.isBlank()) {
			paymentPattern = PaymentParser.DEFAULT_PATTERN;
		}
		compiledPattern = PaymentParser.compile(paymentPattern);
		auctionDurationSec = Money.clampDuration(auctionDurationSec);
		bidWindowSec = Money.clampWindow(bidWindowSec);
		hudOpacity = Math.max(0.2f, Math.min(1f, hudOpacity));
		hudX = Math.max(0, Math.min(2000, hudX));
		hudY = Math.max(0, Math.min(1200, hudY));
		accentColor = accentColor & 0xFFFFFF;
		if (auctionMode == null) {
			auctionMode = AuctionState.Mode.BLOCK_AUCTION.name();
		}
		if (auctionItemJson == null) {
			auctionItemJson = "";
		}
	}

	public static void save() {
		INSTANCE.sanitize();
		try {
			Files.createDirectories(dir());
			Path tmp = file().resolveSibling("settings.json.tmp");
			Files.writeString(tmp, GSON.toJson(INSTANCE));
			Files.move(tmp, file(), java.nio.file.StandardCopyOption.REPLACE_EXISTING, java.nio.file.StandardCopyOption.ATOMIC_MOVE);
		} catch (Exception e) {
			try {
				Files.writeString(file(), GSON.toJson(INSTANCE));
			} catch (Exception e2) {
				DonutPayMod.LOGGER.warn("Could not save settings: {}", e2.toString());
			}
		}
	}
}
