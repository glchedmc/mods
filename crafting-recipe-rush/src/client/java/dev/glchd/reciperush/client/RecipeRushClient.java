package dev.glchd.reciperush.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.brigadier.arguments.StringArgumentType;
import dev.glchd.reciperush.core.RecipeBook;
import dev.glchd.reciperush.core.RrConfig;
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

public final class RecipeRushClient implements ClientModInitializer {
	public static final String MOD_ID = "reciperush";
	public static final Logger LOGGER = LoggerFactory.getLogger("Crafting Recipe Rush");
	private static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(Identifier.fromNamespaceAndPath(MOD_ID, "main"));

	public static KeyMapping OPEN_KEY;
	public static KeyMapping SETTINGS_KEY;

	private static RrConfig config;

	public static RrConfig config() {
		if (config == null) {
			config = RrConfig.load(configFile());
		}
		return config;
	}

	private static Path configFile() {
		return FabricLoader.getInstance().getConfigDir().resolve("reciperush.json");
	}

	public static void saveConfig() {
		try {
			config().save(configFile());
		} catch (Exception e) {
			LOGGER.warn("Could not save config/reciperush.json", e);
		}
	}

	@Override
	public void onInitializeClient() {
		config();
		Online.init(RecipeRushOnline.INSTANCE);
		OPEN_KEY = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.reciperush.open", InputConstants.UNKNOWN.getValue(), CATEGORY));
		SETTINGS_KEY = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.reciperush.settings", InputConstants.UNKNOWN.getValue(), CATEGORY));

		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			while (OPEN_KEY.consumeClick()) {
				if (mc.gui.screen() == null && config().enabled) {
					mc.gui.setScreen(new RecipeRushScreen(null, false));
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
			ClientCommands.literal("reciperush")
				.executes(c -> open(false))
				.then(ClientCommands.literal("settings").executes(c -> openSettings()))
				.then(ClientCommands.literal("new").executes(c -> open(false)))
				.then(ClientCommands.literal("online").executes(c -> open(true)))
				.then(ClientCommands.literal("queue").executes(c -> { Online.joinQueue(); return open(true); }))
				.then(ClientCommands.literal("challenge").then(ClientCommands.argument("player", StringArgumentType.word()).executes(c -> {
					Online.challenge(StringArgumentType.getString(c, "player"), false);
					return open(true);
				})))
				.then(ClientCommands.literal("accept").then(ClientCommands.argument("player", StringArgumentType.word()).executes(c -> {
					String p = StringArgumentType.getString(c, "player");
					Online.Invite inv = Online.incomingFrom(p);
					if (inv != null) Online.accept(inv);
					else msg("No pending Recipe Rush challenge from " + p + ".");
					return open(true);
				})))
				.then(ClientCommands.literal("decline").then(ClientCommands.argument("player", StringArgumentType.word()).executes(c -> {
					Online.Invite inv = Online.incomingFrom(StringArgumentType.getString(c, "player"));
					if (inv != null) Online.decline(inv);
					return 1;
				})))
		));

		LOGGER.info("Crafting Recipe Rush ready ({} recipes). /reciperush to play.", RecipeBook.all().size());
	}

	private static int open(boolean online) {
		Minecraft mc = Minecraft.getInstance();
		mc.execute(() -> mc.gui.setScreen(new RecipeRushScreen(null, online)));
		return 1;
	}

	public static void msg(String text) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player != null) {
			mc.player.sendSystemMessage(Component.literal("[Crafting Recipe Rush] " + text));
		}
	}

	private static int openSettings() {
		Minecraft mc = Minecraft.getInstance();
		mc.execute(() -> mc.gui.setScreen(new SettingsScreen(null)));
		return 1;
	}
}
