package dev.glchd.pixelartstudio.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.brigadier.arguments.StringArgumentType;
import dev.glchd.pixelartstudio.core.PictionaryMatch;
import dev.glchd.pixelartstudio.core.StudioConfig;
import java.nio.file.Path;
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

public final class PixelArtStudioClient implements ClientModInitializer {
	public static final String MOD_ID = "pixelartstudio";
	public static final Logger LOGGER = LoggerFactory.getLogger("In-Game Pixel Art Studio");
	private static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(Identifier.fromNamespaceAndPath(MOD_ID, "main"));

	public static KeyMapping OPEN_KEY;
	public static KeyMapping SETTINGS_KEY;

	private static StudioConfig config;

	public static StudioConfig config() {
		if (config == null) config = StudioConfig.load(configFile());
		return config;
	}

	private static Path configFile() {
		return FabricLoader.getInstance().getConfigDir().resolve("pixelartstudio.json");
	}

	public static Path exportDir() {
		return FabricLoader.getInstance().getGameDir().resolve("screenshots").resolve("pixelart");
	}

	public static void saveConfig() {
		try {
			config().save(configFile());
		} catch (Exception e) {
			LOGGER.warn("Could not save config/pixelartstudio.json", e);
		}
	}

	@Override
	public void onInitializeClient() {
		config();
		Online.init(PixelArtOnline.INSTANCE);
		OPEN_KEY = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.pixelartstudio.open", InputConstants.UNKNOWN.getValue(), CATEGORY));
		SETTINGS_KEY = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.pixelartstudio.settings", InputConstants.UNKNOWN.getValue(), CATEGORY));

		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			while (OPEN_KEY.consumeClick()) {
				if (mc.gui.screen() == null && config().enabled) mc.gui.setScreen(new PixelArtScreen(null));
			}
			GameNet.tick(mc);
			Online.tick();
			while (SETTINGS_KEY.consumeClick()) {
				if (mc.gui.screen() == null) mc.gui.setScreen(new SettingsScreen(null));
			}
		});

		ClientPlayConnectionEvents.DISCONNECT.register((handler, mc) -> saveConfig());
		ClientLifecycleEvents.CLIENT_STOPPING.register(mc -> saveConfig());

		ClientReceiveMessageEvents.ALLOW_GAME.register((message, overlay) -> overlay || GameNet.allow(message, false));
		ClientReceiveMessageEvents.ALLOW_CHAT.register((message, signed, sender, params, time) -> GameNet.allowChat(message, sender, params));

		ClientCommandRegistrationCallback.EVENT.register((dispatcher, ctx) -> dispatcher.register(
			ClientCommands.literal("pixelart")
				.executes(c -> openStudio())
				.then(ClientCommands.literal("settings").executes(c -> openSettings()))
				.then(ClientCommands.literal("online").executes(c -> openOnline()))
				.then(ClientCommands.literal("pictionary").executes(c -> openOnline()))
				.then(ClientCommands.literal("queue").executes(c -> { Online.joinQueue(); return openOnline(); }))
				.then(ClientCommands.literal("challenge").then(ClientCommands.argument("player", StringArgumentType.word()).executes(c -> {
					Online.challenge(StringArgumentType.getString(c, "player"), false);
					return openOnline();
				})))
				.then(ClientCommands.literal("accept").then(ClientCommands.argument("player", StringArgumentType.word()).executes(c -> {
					Online.Invite inv = Online.incomingFrom(StringArgumentType.getString(c, "player"));
					if (inv != null) Online.accept(inv);
					else msg("No pending Pictionary challenge from " + StringArgumentType.getString(c, "player") + ".");
					return 1;
				})))
				.then(ClientCommands.literal("decline").then(ClientCommands.argument("player", StringArgumentType.word()).executes(c -> {
					Online.Invite inv = Online.incomingFrom(StringArgumentType.getString(c, "player"));
					if (inv != null) Online.decline(inv);
					return 1;
				})))
		));

		LOGGER.info("In-Game Pixel Art Studio ready ({} Pictionary prompts). /pixelart to draw.", PictionaryMatch.PROMPTS.length);
	}

	private static int openStudio() {
		Minecraft mc = Minecraft.getInstance();
		mc.execute(() -> mc.gui.setScreen(new PixelArtScreen(null)));
		return 1;
	}

	private static int openOnline() {
		Minecraft mc = Minecraft.getInstance();
		mc.execute(() -> mc.gui.setScreen(new PixelArtOnlineScreen(null)));
		return 1;
	}

	public static void msg(String text) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player != null) mc.player.sendSystemMessage(Component.literal("[In-Game Pixel Art Studio] " + text));
	}

	private static int openSettings() {
		Minecraft mc = Minecraft.getInstance();
		mc.execute(() -> mc.gui.setScreen(new SettingsScreen(null)));
		return 1;
	}
}
