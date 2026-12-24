package dev.glchd.ingamewordle.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.minecraft.network.chat.Component;
import dev.glchd.ingamewordle.core.WordLists;
import dev.glchd.ingamewordle.core.WordleConfig;
import dev.glchd.ingamewordle.core.WordleGame;
import dev.glchd.ingamewordle.core.WordleMode;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.Random;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class InGameWordleClient implements ClientModInitializer {
	public static final String MOD_ID = "ingamewordle";
	public static final Logger LOGGER = LoggerFactory.getLogger("In-Game Wordle");
	private static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(Identifier.fromNamespaceAndPath(MOD_ID, "main"));

	public static KeyMapping OPEN_KEY;
	public static KeyMapping SETTINGS_KEY;

	private static WordleConfig config;
	private static WordLists wordLists;
	private static final Random RNG = new Random();

	// Keep in-memory sessions for Unlimited & Minecraft so closing/reopening doesn't lose a mid-game board
	private static WordleGame unlimitedSession;
	private static WordleGame minecraftSession;
	private static WordleGame dailySession;

	public static WordleConfig config() {
		if (config == null) {
			config = WordleConfig.load(configFile());
		}
		return config;
	}

	public static WordLists wordLists() {
		if (wordLists == null) {
			try {
				wordLists = WordLists.loadFromClasspath();
			} catch (Exception e) {
				LOGGER.error("Failed to load In-Game Wordle word lists", e);
				throw new RuntimeException(e);
			}
		}
		return wordLists;
	}

	private static Path configFile() {
		return FabricLoader.getInstance().getConfigDir().resolve("ingamewordle.json");
	}

	public static void saveConfig() {
		try {
			config().save(configFile());
		} catch (Exception e) {
			LOGGER.warn("Could not save config/ingamewordle.json", e);
		}
	}

	/** Gets or creates the active game session for the given mode. Daily resumes from config for today's date. */
	public static WordleGame getOrCreateGame(WordleMode mode) {
		WordLists lists = wordLists();
		WordleConfig cfg = config();
		if (mode == WordleMode.DAILY) {
			LocalDate today = LocalDate.now();
			String target = lists.dailyWord(today);
			if (dailySession != null && today.equals(dailySession.dailyDate()) && target.equals(dailySession.target())) {
				return dailySession;
			}
			dailySession = new WordleGame(WordleMode.DAILY, target, today, lists.dailyNumber(today));
			if (cfg.hasDailyFor(today, target)) {
				dailySession.restoreGuesses(cfg.daily.guesses);
			}
			return dailySession;
		} else if (mode == WordleMode.UNLIMITED) {
			if (unlimitedSession == null) {
				unlimitedSession = new WordleGame(WordleMode.UNLIMITED, lists.randomWord(WordleMode.UNLIMITED, RNG, null), null, 0);
			}
			return unlimitedSession;
		} else {
			if (minecraftSession == null) {
				minecraftSession = new WordleGame(WordleMode.MINECRAFT, lists.randomWord(WordleMode.MINECRAFT, RNG, null), null, 0);
			}
			return minecraftSession;
		}
	}

	/** Starts a fresh random word for Unlimited or Minecraft mode. */
	public static WordleGame newRandomGame(WordleMode mode) {
		WordLists lists = wordLists();
		if (mode == WordleMode.UNLIMITED) {
			String prev = unlimitedSession != null ? unlimitedSession.target() : null;
			unlimitedSession = new WordleGame(WordleMode.UNLIMITED, lists.randomWord(WordleMode.UNLIMITED, RNG, prev), null, 0);
			return unlimitedSession;
		} else if (mode == WordleMode.MINECRAFT) {
			String prev = minecraftSession != null ? minecraftSession.target() : null;
			minecraftSession = new WordleGame(WordleMode.MINECRAFT, lists.randomWord(WordleMode.MINECRAFT, RNG, prev), null, 0);
			return minecraftSession;
		}
		return getOrCreateGame(WordleMode.DAILY);
	}

	@Override
	public void onInitializeClient() {
		config();
		wordLists();
		Online.init(WordleOnline.INSTANCE);
		OPEN_KEY = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.ingamewordle.open", InputConstants.UNKNOWN.getValue(), CATEGORY));
		SETTINGS_KEY = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.ingamewordle.settings", InputConstants.UNKNOWN.getValue(), CATEGORY));

		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			while (OPEN_KEY.consumeClick()) {
				if (mc.gui.screen() == null && config().enabled) {
					mc.gui.setScreen(new WordleScreen(null, null));
				}
			}
			GameNet.tick(mc);
			Online.tick();
			while (SETTINGS_KEY.consumeClick()) {
				if (mc.gui.screen() == null) {
					mc.gui.setScreen(new SettingsScreen(null));
				}
			}
		});

		ClientPlayConnectionEvents.DISCONNECT.register((handler, mc) -> saveConfig());
		ClientLifecycleEvents.CLIENT_STOPPING.register(mc -> saveConfig());

		ClientReceiveMessageEvents.ALLOW_GAME.register((message, overlay) -> overlay || GameNet.allow(message, false));
		ClientReceiveMessageEvents.ALLOW_CHAT.register((message, signed, sender, params, time) -> GameNet.allowChat(message, sender, params));

		ClientCommandRegistrationCallback.EVENT.register((dispatcher, ctx) -> dispatcher.register(
			ClientCommands.literal("wordle")
				.executes(c -> openGame(null))
				.then(ClientCommands.literal("settings").executes(c -> openSettings()))
				.then(ClientCommands.literal("daily").executes(c -> openGame(WordleMode.DAILY)))
				.then(ClientCommands.literal("unlimited").executes(c -> openGame(WordleMode.UNLIMITED)))
				.then(ClientCommands.literal("minecraft").executes(c -> openGame(WordleMode.MINECRAFT)))
				.then(ClientCommands.literal("online").executes(c -> openOnline()))
				.then(ClientCommands.literal("queue").executes(c -> { Online.joinQueue(); return openOnline(); }))
				.then(ClientCommands.literal("challenge").then(ClientCommands.argument("player", StringArgumentType.word()).executes(c -> {
					Online.challenge(StringArgumentType.getString(c, "player"), false);
					return openOnline();
				})))
				.then(ClientCommands.literal("accept").then(ClientCommands.argument("player", StringArgumentType.word()).executes(c -> {
					Online.Invite inv = Online.incomingFrom(StringArgumentType.getString(c, "player"));
					if (inv != null) Online.accept(inv);
					else msg("No pending Wordle challenge from " + StringArgumentType.getString(c, "player") + ".");
					return 1;
				})))
				.then(ClientCommands.literal("decline").then(ClientCommands.argument("player", StringArgumentType.word()).executes(c -> {
					Online.Invite inv = Online.incomingFrom(StringArgumentType.getString(c, "player"));
					if (inv != null) Online.decline(inv);
					return 1;
				})))
		));

		LOGGER.info("In-Game Wordle ready ({} solutions, {} valid guesses, {} Minecraft words). /wordle to play.",
			wordLists.solutions().size(), wordLists.validGuesses().size(), wordLists.minecraftWords().size());
	}

	private static int openGame(WordleMode mode) {
		Minecraft mc = Minecraft.getInstance();
		mc.execute(() -> mc.gui.setScreen(new WordleScreen(null, mode)));
		return 1;
	}

	private static int openOnline() {
		Minecraft mc = Minecraft.getInstance();
		mc.execute(() -> mc.gui.setScreen(new WordleOnlineScreen(null)));
		return 1;
	}

	public static void msg(String text) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player != null) {
			mc.player.sendSystemMessage(Component.literal("[In-Game Wordle] " + text));
		}
	}

	private static int openSettings() {
		Minecraft mc = Minecraft.getInstance();
		mc.execute(() -> mc.gui.setScreen(new SettingsScreen(null)));
		return 1;
	}
}
