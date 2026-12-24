package dev.glchd.mobtowerdefense.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.brigadier.arguments.StringArgumentType;
import dev.glchd.mobtowerdefense.core.MtdConfig;
import dev.glchd.mobtowerdefense.core.TdGame;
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
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class MobTowerDefenseClient implements ClientModInitializer {
	public static final String MOD_ID = "mobtowerdefense";
	public static final Logger LOGGER = LoggerFactory.getLogger("Mob Tower Defense");
	private static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(Identifier.fromNamespaceAndPath(MOD_ID, "main"));

	public static KeyMapping OPEN_KEY;
	public static KeyMapping SETTINGS_KEY;

	private static MtdConfig config;
	private static TdGame solo;
	private static TdGame versus;
	static final Random RNG = new Random();

	public static MtdConfig config() {
		if (config == null) {
			config = MtdConfig.load(configFile());
		}
		return config;
	}

	private static Path configFile() {
		return FabricLoader.getInstance().getConfigDir().resolve("mobtowerdefense.json");
	}

	public static void saveConfig() {
		try {
			config().save(configFile());
		} catch (Exception e) {
			LOGGER.warn("Could not save config/mobtowerdefense.json", e);
		}
	}

	/** Current solo game (resumed when reopening); a finished one is replaced. */
	public static TdGame soloGame(boolean fresh) {
		if (solo == null || fresh || solo.over()) {
			MtdConfig c = config();
			solo = new TdGame(dev.glchd.mobtowerdefense.core.TdMap.byOrdinal(c.lastMap), c.lastEndless, false, RNG.nextLong());
			solo.autoWave = c.autoWaveDefault;
		}
		return solo;
	}

	public static TdGame newSolo(dev.glchd.mobtowerdefense.core.TdMap map, boolean endless) {
		MtdConfig c = config();
		c.lastMap = map.ordinal();
		c.lastEndless = endless;
		solo = new TdGame(map, endless, false, RNG.nextLong());
		solo.autoWave = c.autoWaveDefault;
		saveConfig();
		return solo;
	}

	public static @Nullable TdGame versusGame() {
		return versus;
	}

	public static void startVersus(Online.Opponent m) {
		versus = new TdGame(m.map, true, true, m.seed);
		versus.autoWave = true;
	}

	public static void clearVersus() {
		versus = null;
	}

	@Override
	public void onInitializeClient() {
		config();
		OPEN_KEY = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.mobtowerdefense.open", InputConstants.UNKNOWN.getValue(), CATEGORY));
		SETTINGS_KEY = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.mobtowerdefense.settings", InputConstants.UNKNOWN.getValue(), CATEGORY));

		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			while (OPEN_KEY.consumeClick()) {
				if (mc.gui.screen() == null && config().enabled) {
					mc.gui.setScreen(new MobTdScreen(null, false));
				}
			}
			while (SETTINGS_KEY.consumeClick()) {
				if (mc.gui.screen() == null) {
					mc.gui.setScreen(new SettingsScreen(null));
				}
			}
			MtdNet.tick(mc);
			Online.tick();
		});

		ClientReceiveMessageEvents.ALLOW_GAME.register((message, overlay) -> overlay || MtdNet.allow(message, false));
		ClientReceiveMessageEvents.ALLOW_CHAT.register((message, signed, sender, params, time) -> MtdNet.allowChat(message, sender, params));

		ClientPlayConnectionEvents.DISCONNECT.register((handler, mc) -> {
			Online.leaveQueue();
			Online.match = null;
			versus = null;
			saveConfig();
		});
		ClientLifecycleEvents.CLIENT_STOPPING.register(mc -> saveConfig());

		ClientCommandRegistrationCallback.EVENT.register((dispatcher, ctx) -> dispatcher.register(
			ClientCommands.literal("mobtd")
				.executes(c -> open(false, false))
				.then(ClientCommands.literal("new").executes(c -> open(true, false)))
				.then(ClientCommands.literal("queue").executes(c -> open(false, true)))
				.then(ClientCommands.literal("settings").executes(c -> {
					Minecraft mc = Minecraft.getInstance();
					mc.execute(() -> mc.gui.setScreen(new SettingsScreen(null)));
					return 1;
				}))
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
				})))
		));

		LOGGER.info("Mob Tower Defense ready. /mobtd to play, /mobtd queue for matchmaking, /mobtd settings for settings.");
	}

	private static int open(boolean fresh, boolean queue) {
		Minecraft mc = Minecraft.getInstance();
		if (!config().enabled) {
			msg("Mob Tower Defense is turned off (Mod Hub).");
			return 0;
		}
		mc.execute(() -> {
			MobTdScreen s = new MobTdScreen(null, fresh);
			if (queue) {
				s.openOnlineAndQueue();
			}
			mc.gui.setScreen(s);
		});
		return 1;
	}

	public static void msg(String text) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player != null) {
			mc.player.sendSystemMessage(Component.literal("[Mob Tower Defense] " + text));
		}
	}
}
