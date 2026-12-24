package dev.glchd.ingametrivia.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.brigadier.arguments.StringArgumentType;
import dev.glchd.ingametrivia.core.QuestionBank;
import dev.glchd.ingametrivia.core.TriviaConfig;
import dev.glchd.ingametrivia.core.TriviaGame;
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
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class InGameTriviaClient implements ClientModInitializer {
	public static final String MOD_ID = "ingametrivia";
	public static final Logger LOGGER = LoggerFactory.getLogger("In-Game Trivia");
	private static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(Identifier.fromNamespaceAndPath(MOD_ID, "main"));

	public static KeyMapping OPEN_KEY;
	public static KeyMapping SETTINGS_KEY;

	private static TriviaConfig config;

	public static TriviaConfig config() {
		if (config == null) config = TriviaConfig.load(configFile());
		return config;
	}

	private static Path configFile() {
		return FabricLoader.getInstance().getConfigDir().resolve("ingametrivia.json");
	}

	public static void saveConfig() {
		try {
			config().save(configFile());
		} catch (Exception e) {
			LOGGER.warn("Could not save config/ingametrivia.json", e);
		}
	}

	@Override
	public void onInitializeClient() {
		config();
		QuestionBank bank = QuestionBank.get();
		Online.init(TriviaOnline.INSTANCE);
		OPEN_KEY = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.ingametrivia.open", InputConstants.UNKNOWN.getValue(), CATEGORY));
		SETTINGS_KEY = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.ingametrivia.settings", InputConstants.UNKNOWN.getValue(), CATEGORY));

		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			while (OPEN_KEY.consumeClick()) {
				if (mc.gui.screen() == null && config().enabled) mc.gui.setScreen(new TriviaScreen(null, null));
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
			ClientCommands.literal("trivia")
				.executes(c -> openGame(null))
				.then(ClientCommands.literal("settings").executes(c -> openSettings()))
				.then(ClientCommands.literal("new").executes(c -> openGame(config().lastModeEnum())))
				.then(ClientCommands.literal("quick").executes(c -> openGame(TriviaGame.Mode.QUICK10)))
				.then(ClientCommands.literal("endless").executes(c -> openGame(TriviaGame.Mode.ENDLESS)))
				.then(ClientCommands.literal("practice").executes(c -> openGame(TriviaGame.Mode.PRACTICE)))
				.then(ClientCommands.literal("online").executes(c -> openOnline()))
				.then(ClientCommands.literal("queue").executes(c -> { Online.joinQueue(); return openOnline(); }))
				.then(ClientCommands.literal("challenge").then(ClientCommands.argument("player", StringArgumentType.word()).executes(c -> {
					Online.challenge(StringArgumentType.getString(c, "player"), false);
					return openOnline();
				})))
				.then(ClientCommands.literal("accept").then(ClientCommands.argument("player", StringArgumentType.word()).executes(c -> {
					Online.Invite inv = Online.incomingFrom(StringArgumentType.getString(c, "player"));
					if (inv != null) Online.accept(inv);
					else msg("No pending Trivia challenge from " + StringArgumentType.getString(c, "player") + ".");
					return 1;
				})))
				.then(ClientCommands.literal("decline").then(ClientCommands.argument("player", StringArgumentType.word()).executes(c -> {
					Online.Invite inv = Online.incomingFrom(StringArgumentType.getString(c, "player"));
					if (inv != null) Online.decline(inv);
					return 1;
				})))
		));

		LOGGER.info("In-Game Trivia ready ({} questions). /trivia to play.", bank.size());
	}

	private static int openGame(TriviaGame.@Nullable Mode mode) {
		Minecraft mc = Minecraft.getInstance();
		mc.execute(() -> mc.gui.setScreen(new TriviaScreen(null, mode)));
		return 1;
	}

	private static int openOnline() {
		Minecraft mc = Minecraft.getInstance();
		mc.execute(() -> mc.gui.setScreen(new TriviaOnlineScreen(null)));
		return 1;
	}

	public static void msg(String text) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player != null) mc.player.sendSystemMessage(Component.literal("[In-Game Trivia] " + text));
	}

	private static int openSettings() {
		Minecraft mc = Minecraft.getInstance();
		mc.execute(() -> mc.gui.setScreen(new SettingsScreen(null)));
		return 1;
	}
}
