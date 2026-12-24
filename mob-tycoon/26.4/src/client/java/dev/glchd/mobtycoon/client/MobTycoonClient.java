package dev.glchd.mobtycoon.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.brigadier.arguments.StringArgumentType;
import dev.glchd.mobtycoon.core.Tycoon;
import dev.glchd.mobtycoon.core.TycoonConfig;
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

public final class MobTycoonClient implements ClientModInitializer {
	public static final String MOD_ID = "mobtycoon";
	public static final Logger LOGGER = LoggerFactory.getLogger("Mob Tycoon");
	private static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(Identifier.fromNamespaceAndPath(MOD_ID, "main"));

	public static KeyMapping OPEN_KEY;
	public static KeyMapping SETTINGS_KEY;

	private static TycoonConfig config;
	private static Tycoon solo;
	static final Random RNG = new Random();

	/** Offline earnings waiting to be shown when the tycoon screen opens. */
	public static double pendingOffline;
	public static double pendingOfflineSeconds;
	private static boolean offlineComputed;

	public static TycoonConfig config() {
		if (config == null) {
			config = TycoonConfig.load(configFile());
		}
		return config;
	}

	private static Path configFile() {
		return FabricLoader.getInstance().getConfigDir().resolve("mobtycoon.json");
	}

	public static void saveConfig() {
		try {
			TycoonConfig c = config();
			if (solo != null) {
				c.store(solo);
			}
			c.lastSavedMs = System.currentTimeMillis();
			c.save(configFile());
		} catch (Exception e) {
			LOGGER.warn("Could not save config/mobtycoon.json", e);
		}
	}

	/** The persistent solo tycoon (never touched by online sprints). */
	public static Tycoon solo() {
		if (solo == null) {
			solo = new Tycoon(RNG.nextLong());
			TycoonConfig c = config();
			c.restore(solo);
			if (!offlineComputed) {
				offlineComputed = true;
				if (c.lastSavedMs > 0) {
					double secs = (System.currentTimeMillis() - c.lastSavedMs) / 1000.0;
					double earned = solo.offlineEarnings(secs);
					if (earned > 0) {
						solo.earn(earned);
						pendingOffline = earned;
						pendingOfflineSeconds = secs;
					}
				}
			}
		}
		return solo;
	}

	/** Deletes the solo save and starts fresh (settings and online stats are kept). */
	public static void resetSolo() {
		TycoonConfig c = config();
		c.resetSolo();
		solo = new Tycoon(RNG.nextLong());
		pendingOffline = 0;
		saveConfig();
	}

	@Override
	public void onInitializeClient() {
		config();
		OPEN_KEY = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.mobtycoon.open", InputConstants.UNKNOWN.getValue(), CATEGORY));
		SETTINGS_KEY = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.mobtycoon.settings", InputConstants.UNKNOWN.getValue(), CATEGORY));

		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			while (OPEN_KEY.consumeClick()) {
				if (mc.gui.screen() == null && config().enabled) {
					mc.gui.setScreen(new MobTycoonScreen(null, 0));
				}
			}
			while (SETTINGS_KEY.consumeClick()) {
				if (mc.gui.screen() == null) {
					mc.gui.setScreen(new SettingsScreen(null));
				}
			}
			TycoonNet.tick(mc);
			Online.tick();
			MobTycoonScreen.backgroundTick();
		});

		ClientReceiveMessageEvents.ALLOW_GAME.register((message, overlay) -> overlay || TycoonNet.allow(message, false));
		ClientReceiveMessageEvents.ALLOW_CHAT.register((message, signed, sender, params, time) -> TycoonNet.allowChat(message, sender, params));

		ClientPlayConnectionEvents.DISCONNECT.register((handler, mc) -> {
			Online.leaveQueue();
			Online.match = null;
			saveConfig();
		});
		ClientLifecycleEvents.CLIENT_STOPPING.register(mc -> saveConfig());

		ClientCommandRegistrationCallback.EVENT.register((dispatcher, ctx) -> dispatcher.register(
			ClientCommands.literal("tycoon")
				.executes(c -> open(0))
				.then(ClientCommands.literal("queue").executes(c -> open(1)))
				.then(ClientCommands.literal("online").executes(c -> open(2)))
				.then(ClientCommands.literal("settings").executes(c -> {
					Minecraft mc = Minecraft.getInstance();
					mc.execute(() -> mc.gui.setScreen(new SettingsScreen(null)));
					return 1;
				}))
				.then(ClientCommands.literal("challenge").then(ClientCommands.argument("player", StringArgumentType.word()).executes(c -> {
					String p = StringArgumentType.getString(c, "player");
					if (!config().enabled) {
						msg("Mob Tycoon is turned off (Mod Hub).");
						return 0;
					}
					if (Online.challenge(p)) {
						msg("Challenge sent to " + p + ".");
						return 1;
					}
					return 0;
				})))
				.then(ClientCommands.literal("accept").then(ClientCommands.argument("player", StringArgumentType.word()).executes(c -> {
					Online.Invite inv = Online.incomingFrom(StringArgumentType.getString(c, "player"));
					if (inv == null) {
						msg("No open challenge from that player.");
						return 0;
					}
					Online.accept(inv);
					msg("Accepted - starting the sprint with " + inv.player + "...");
					return 1;
				})))
				.then(ClientCommands.literal("decline").then(ClientCommands.argument("player", StringArgumentType.word()).executes(c -> {
					Online.Invite inv = Online.incomingFrom(StringArgumentType.getString(c, "player"));
					if (inv != null) {
						Online.decline(inv);
						msg("Declined " + inv.player + "'s challenge.");
					}
					return 1;
				})))
		));

		LOGGER.info("Mob Tycoon ready. /tycoon to play, /tycoon queue for matchmaking, /tycoon settings for settings.");
	}

	/** mode 0 = solo tycoon, 1 = online tab and join queue, 2 = online tab. */
	private static int open(int mode) {
		Minecraft mc = Minecraft.getInstance();
		if (!config().enabled) {
			msg("Mob Tycoon is turned off (Mod Hub).");
			return 0;
		}
		mc.execute(() -> mc.gui.setScreen(new MobTycoonScreen(null, mode)));
		return 1;
	}

	public static void msg(String text) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player != null) {
			mc.player.sendSystemMessage(Component.literal("[Mob Tycoon] " + text));
		}
	}
}
