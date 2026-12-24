package dev.glchd.memorymatch.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.brigadier.arguments.StringArgumentType;
import dev.glchd.memorymatch.core.GameProtocol;
import dev.glchd.memorymatch.core.MemoryConfig;
import dev.glchd.memorymatch.core.MemoryDeck;
import dev.glchd.memorymatch.core.MemoryGame;
import java.nio.file.Path;
import java.util.Random;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class MemoryMatchClient implements ClientModInitializer {
	public static final String MOD_ID = "memorymatch";
	public static final Logger LOGGER = LoggerFactory.getLogger("In-Game Memory Match");
	private static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(Identifier.fromNamespaceAndPath(MOD_ID, "main"));
	public static KeyMapping OPEN_KEY;

	private static MemoryConfig config;
	private static MemoryGame solo;
	private static final Random RNG = new Random();

	public static Random rng() {
		return RNG;
	}

	public static MemoryConfig config() {
		if (config == null) {
			config = MemoryConfig.load(configFile());
		}
		return config;
	}

	private static Path configFile() {
		return FabricLoader.getInstance().getConfigDir().resolve("memorymatch.json");
	}

	public static void saveConfig() {
		try {
			config().save(configFile());
		} catch (Exception e) {
			LOGGER.warn("Could not save config/memorymatch.json", e);
		}
	}

	public static MemoryGame solo() {
		if (solo == null) {
			solo = newSolo(config().size(), config().theme());
		}
		return solo;
	}

	public static MemoryGame newSolo(MemoryDeck.BoardSize size, MemoryDeck.Theme theme) {
		solo = new MemoryGame(size, theme, RNG.nextLong());
		return solo;
	}

	@Override
	public void onInitializeClient() {
		config();
		OPEN_KEY = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.memorymatch.open", InputConstants.UNKNOWN.getValue(), CATEGORY));

		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			while (OPEN_KEY.consumeClick()) {
				if (mc.gui.screen() == null && config().enabled) {
					mc.gui.setScreen(new MemoryMatchScreen(null));
				}
			}
			GameNet.tick(mc);
			Online.tick();
			MemoryOnline.tick();
		});

		ClientPlayConnectionEvents.DISCONNECT.register((handler, mc) -> {
			MemoryOnline.disconnected();
			saveConfig();
		});
		ClientLifecycleEvents.CLIENT_STOPPING.register(mc -> saveConfig());

		ClientReceiveMessageEvents.ALLOW_GAME.register((message, overlay) -> overlay || GameNet.allow(message, false));
		ClientReceiveMessageEvents.ALLOW_CHAT.register((message, signed, sender, params, time) -> GameNet.allowChat(message, sender, params));

		ClientCommandRegistrationCallback.EVENT.register((dispatcher, ctx) -> dispatcher.register(
			ClientCommands.literal("memory")
				.executes(c -> open(0))
				.then(ClientCommands.literal("settings").executes(c -> open(3)))
				.then(ClientCommands.literal("new").executes(c -> open(1)))
				.then(ClientCommands.literal("online").executes(c -> open(2)))
				.then(ClientCommands.literal("queue").executes(c -> {
					if (!config().enabled) {
						msg("In-Game Memory Match is turned off (Mod Hub).");
						return 0;
					}
					Minecraft.getInstance().execute(() -> {
						Online.joinQueue();
						Minecraft.getInstance().gui.setScreen(new MemoryOnlineScreen(null));
					});
					return 1;
				}))
				.then(ClientCommands.literal("challenge").then(ClientCommands.argument("player", StringArgumentType.word()).executes(c -> {
					String p = StringArgumentType.getString(c, "player");
					if (!GameProtocol.NAME.matcher(p).matches() || !GameNet.isOnline(p)) {
						msg(p + " is not online here.");
						return 0;
					}
					if (Online.challenge(p, false)) {
						msg("Challenge sent to " + p + ". They need In-Game Memory Match too.");
					}
					return 1;
				})))
				.then(ClientCommands.literal("accept").then(ClientCommands.argument("player", StringArgumentType.word()).executes(c -> {
					Online.Invite inv = Online.incomingFrom(StringArgumentType.getString(c, "player"));
					if (inv == null) {
						msg("No open challenge from that player.");
						return 0;
					}
					Online.accept(inv);
					msg("Accepted - starting the match with " + inv.player + "...");
					return 1;
				})))
				.then(ClientCommands.literal("decline").then(ClientCommands.argument("player", StringArgumentType.word()).executes(c -> {
					Online.Invite inv = Online.incomingFrom(StringArgumentType.getString(c, "player"));
					if (inv != null) {
						Online.decline(inv);
						msg("Declined " + inv.player + "'s challenge.");
					}
					return 1;
				})))));

		LOGGER.info("In-Game Memory Match ready. /memory to play, /memory queue for matchmaking.");
	}

	private static int open(int what) {
		Minecraft mc = Minecraft.getInstance();
		if (!config().enabled) {
			msg("In-Game Memory Match is turned off (Mod Hub).");
			return 0;
		}
		mc.execute(() -> {
			if (what == 1) {
				newSolo(config().size(), config().theme());
			}
			mc.gui.setScreen(what == 3 ? new SettingsScreen(null) : what == 2 ? new MemoryOnlineScreen(null) : new MemoryMatchScreen(null));
		});
		return 1;
	}

	public static void msg(String text) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player != null) {
			mc.player.sendSystemMessage(Component.literal("[In-Game Memory Match] " + text));
		}
	}
}
