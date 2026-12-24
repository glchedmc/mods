package dev.glchd.redstonepinball.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.minecraft.network.chat.Component;
import dev.glchd.redstonepinball.core.PinballConfig;
import dev.glchd.redstonepinball.core.PinballTable;
import java.nio.file.Path;
import java.util.Random;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class RedstonePinballClient implements ClientModInitializer {
	public static final String MOD_ID = "redstonepinball";
	public static final Logger LOGGER = LoggerFactory.getLogger("Redstone Pinball");
	private static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(Identifier.fromNamespaceAndPath(MOD_ID, "main"));

	public static KeyMapping OPEN_KEY;

	private static PinballConfig config;
	private static PinballTable session;
	private static final Random RNG = new Random();

	public static Random rng() {
		return RNG;
	}

	public static PinballConfig config() {
		if (config == null) {
			config = PinballConfig.load(configFile());
		}
		return config;
	}

	private static Path configFile() {
		return FabricLoader.getInstance().getConfigDir().resolve("redstonepinball.json");
	}

	public static void saveConfig() {
		try {
			config().save(configFile());
		} catch (Exception e) {
			LOGGER.warn("Could not save config/redstonepinball.json", e);
		}
	}

	/** Current solo game, resumed when reopening the screen. */
	public static PinballTable game() {
		if (session == null || session.phase == PinballTable.Phase.READY) {
			session = newGame();
		}
		return session;
	}

	/** Starts a fresh solo game. */
	public static PinballTable newGame() {
		session = new PinballTable(new Random(RNG.nextLong()));
		session.newGame();
		return session;
	}

	@Override
	public void onInitializeClient() {
		config();
		Online.init(PinballOnline.INSTANCE);
		OPEN_KEY = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.redstonepinball.open", InputConstants.UNKNOWN.getValue(), CATEGORY));

		net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			GameNet.tick(mc);
			Online.tick();
			while (OPEN_KEY.consumeClick()) {
				if (mc.gui.screen() == null && config().enabled) {
					mc.gui.setScreen(new PinballScreen(null));
				}
			}
		});

		ClientPlayConnectionEvents.DISCONNECT.register((handler, mc) -> saveConfig());
		ClientLifecycleEvents.CLIENT_STOPPING.register(mc -> saveConfig());

		ClientReceiveMessageEvents.ALLOW_GAME.register((message, overlay) -> overlay || GameNet.allow(message, false));
		ClientReceiveMessageEvents.ALLOW_CHAT.register((message, signed, sender, params, time) -> GameNet.allowChat(message, sender, params));

		ClientCommandRegistrationCallback.EVENT.register((dispatcher, ctx) -> dispatcher.register(
			ClientCommands.literal("pinball")
				.executes(c -> open(false, false))
				.then(ClientCommands.literal("settings").executes(c -> open(true, false)))
				.then(ClientCommands.literal("new").executes(c -> open(false, true)))
				.then(ClientCommands.literal("online").executes(c -> openOnline()))
				.then(ClientCommands.literal("queue").executes(c -> { Online.joinQueue(); return openOnline(); }))
				.then(ClientCommands.literal("challenge").then(ClientCommands.argument("player", StringArgumentType.word()).executes(c -> {
					Online.challenge(StringArgumentType.getString(c, "player"), false);
					return openOnline();
				})))
				.then(ClientCommands.literal("accept").then(ClientCommands.argument("player", StringArgumentType.word()).executes(c -> {
					Online.Invite inv = Online.incomingFrom(StringArgumentType.getString(c, "player"));
					if (inv != null) Online.accept(inv);
					else msg("No pending Pinball challenge from " + StringArgumentType.getString(c, "player") + ".");
					return 1;
				})))
				.then(ClientCommands.literal("decline").then(ClientCommands.argument("player", StringArgumentType.word()).executes(c -> {
					Online.Invite inv = Online.incomingFrom(StringArgumentType.getString(c, "player"));
					if (inv != null) Online.decline(inv);
					return 1;
				})))
		));

		LOGGER.info("Redstone Pinball ready. /pinball to play.");
	}

	private static int openOnline() {
		Minecraft mc = Minecraft.getInstance();
		mc.execute(() -> mc.gui.setScreen(PinballOnline.match != null ? new PinballScreen(null, true) : new PinballOnlineScreen(null)));
		return 1;
	}

	public static void msg(String text) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player != null) {
			mc.player.sendSystemMessage(Component.literal("[Redstone Pinball] " + text));
		}
	}

	private static int open(boolean settings, boolean fresh) {
		Minecraft mc = Minecraft.getInstance();
		mc.execute(() -> {
			if (fresh) {
				newGame();
			}
			mc.gui.setScreen(settings ? new SettingsScreen(null) : new PinballScreen(null));
		});
		return 1;
	}
}
