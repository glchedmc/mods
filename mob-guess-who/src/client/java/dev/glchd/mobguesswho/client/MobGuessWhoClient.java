package dev.glchd.mobguesswho.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.brigadier.arguments.StringArgumentType;
import dev.glchd.mobguesswho.core.GuessAi;
import dev.glchd.mobguesswho.core.GuessGame;
import dev.glchd.mobguesswho.core.GwConfig;
import dev.glchd.mobguesswho.core.GwProtocol;
import dev.glchd.mobguesswho.core.Mobs;
import java.nio.file.Path;
import java.util.IdentityHashMap;
import java.util.Map;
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

public final class MobGuessWhoClient implements ClientModInitializer {
	public static final String MOD_ID = "mobguesswho";
	public static final Logger LOGGER = LoggerFactory.getLogger("Mob Guess Who");
	private static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(Identifier.fromNamespaceAndPath(MOD_ID, "main"));
	public static KeyMapping OPEN_KEY;

	private static GwConfig config;
	private static GuessGame aiGame;
	private static GuessGame onlineGame;
	private static final Random RNG = new Random();
	private static final Map<GuessGame, String> NONCES = new IdentityHashMap<>();
	/** True when the Online tab should be shown when the screen opens. */
	public static boolean openOnlineTab;

	public static Random rng() {
		return RNG;
	}

	public static GwConfig config() {
		if (config == null) {
			config = GwConfig.load(configFile());
		}
		return config;
	}

	private static Path configFile() {
		return FabricLoader.getInstance().getConfigDir().resolve("mobguesswho.json");
	}

	public static void saveConfig() {
		try {
			config().save(configFile());
		} catch (Exception e) {
			LOGGER.warn("Could not save config/mobguesswho.json", e);
		}
	}

	public static GuessGame aiGame() {
		if (aiGame == null) {
			aiGame = newAiGame();
		}
		return aiGame;
	}

	private static GuessGame newAiGame() {
		return new GuessGame(GuessGame.Mode.AI, "AI", "local", config().difficultyEnum(), true, RNG);
	}

	public static GuessGame newAiGame(GuessAi.Difficulty d) {
		recordIfFinished(aiGame);
		config().difficulty = d.name();
		aiGame = newAiGame();
		return aiGame;
	}

	public static @Nullable GuessGame onlineGame() {
		return onlineGame;
	}

	public static void startOnline(String opponent, String gameId, boolean firstMine) {
		recordIfFinished(onlineGame);
		onlineGame = new GuessGame(GuessGame.Mode.ONLINE, opponent, gameId, config().difficultyEnum(), firstMine, RNG);
		NONCES.put(onlineGame, GwProtocol.newNonce(RNG));
		openOnlineTab = false;
	}

	public static String nonce(GuessGame g) {
		return NONCES.getOrDefault(g, "0");
	}

	/** Confirms the local secret; online games send the commitment hash (never the secret). */
	public static void confirmSecret(GuessGame g) {
		if (!g.confirmSecret()) {
			return;
		}
		if (g.mode == GuessGame.Mode.ONLINE) {
			g.myCommit = GwProtocol.commit(g.mySecret, nonce(g));
			GwNet.send(g.opponent, "cm", g.gameId, g.myCommit);
		}
	}

	public static void ask(GuessGame g, Mobs.Trait t) {
		if (!g.canAsk()) {
			return;
		}
		g.ask(t);
		if (g.mode == GuessGame.Mode.ONLINE && g.waitingReply) {
			GwNet.send(g.opponent, "qa", g.gameId, String.valueOf(t.ordinal()));
		}
	}

	public static void guess(GuessGame g, Mobs.Mob m) {
		if (!g.canAsk()) {
			return;
		}
		g.guess(m);
		if (g.mode == GuessGame.Mode.ONLINE && g.waitingReply) {
			GwNet.send(g.opponent, "gs", g.gameId, m.id(), g.mySecret.id(), nonce(g));
		}
		recordIfFinished(g);
	}

	public static void leaveOnline() {
		GuessGame g = onlineGame;
		if (g != null) {
			if (!g.over) {
				GwNet.send(g.opponent, "lv", g.gameId);
				g.finish(false, "You left the match.");
				recordIfFinished(g);
			}
		}
		onlineGame = null;
	}

	public static void requestRematch() {
		GuessGame g = onlineGame;
		if (g == null || !g.over || g.rematchAskedByMe) {
			return;
		}
		g.rematchAskedByMe = true;
		if (g.rematchAskedByThem) {
			Online.Invite inv = Online.incomingFrom(g.opponent);
			if (inv != null) {
				Online.accept(inv);
				return;
			}
		}
		Online.challenge(g.opponent, true);
	}

	public static void recordIfFinished(GuessGame g) {
		if (g != null && g.over && !g.resultRecorded) {
			g.resultRecorded = true;
			if (!g.opponentLeft || g.won) {
				config().recordResult(g.won, g.mode == GuessGame.Mode.ONLINE, g.myQuestions);
			}
			saveConfig();
		}
	}

	@Override
	public void onInitializeClient() {
		config();
		OPEN_KEY = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.mobguesswho.open", InputConstants.UNKNOWN.getValue(), CATEGORY));

		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			while (OPEN_KEY.consumeClick()) {
				if (mc.gui.screen() == null && config().enabled) {
					mc.gui.setScreen(new GuessWhoScreen(null));
				}
			}
			GwNet.tick(mc);
			Online.tick();
			GuessGame a = aiGame;
			if (a != null && a.aiAt > 0 && System.currentTimeMillis() >= a.aiAt && !(mc.gui.screen() instanceof GuessWhoScreen)) {
				a.aiTurn();
				recordIfFinished(a);
			}
		});

		ClientPlayConnectionEvents.DISCONNECT.register((handler, mc) -> {
			GuessGame g = onlineGame;
			if (g != null && !g.over) {
				g.opponentLeft();
			}
			saveConfig();
		});
		ClientLifecycleEvents.CLIENT_STOPPING.register(mc -> saveConfig());

		ClientReceiveMessageEvents.ALLOW_GAME.register((message, overlay) -> overlay || GwNet.allow(message, false));
		ClientReceiveMessageEvents.ALLOW_CHAT.register((message, signed, sender, params, time) -> GwNet.allowChat(message, sender, params));

		ClientCommandRegistrationCallback.EVENT.register((dispatcher, ctx) -> dispatcher.register(
			ClientCommands.literal("guesswho")
				.executes(c -> open(0))
				.then(ClientCommands.literal("settings").executes(c -> open(3)))
				.then(ClientCommands.literal("new").executes(c -> open(1)))
				.then(ClientCommands.literal("queue").executes(c -> {
					if (!config().enabled) {
						msg("Mob Guess Who is turned off (Mod Hub).");
						return 0;
					}
					Minecraft.getInstance().execute(() -> {
						Online.joinQueue();
						openOnlineTab = true;
						Minecraft.getInstance().gui.setScreen(new GuessWhoScreen(null));
					});
					return 1;
				}))
				.then(ClientCommands.literal("challenge").then(ClientCommands.argument("player", StringArgumentType.word()).executes(c -> {
					String p = StringArgumentType.getString(c, "player");
					if (!GwNet.isOnline(p)) {
						msg(p + " is not online here.");
						return 0;
					}
					if (Online.challenge(p, false)) {
						msg("Challenge sent to " + p + ". They need Mob Guess Who too.");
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

		LOGGER.info("Mob Guess Who ready. /guesswho to play, /guesswho queue for matchmaking.");
	}

	private static int open(int what) {
		Minecraft mc = Minecraft.getInstance();
		if (!config().enabled) {
			msg("Mob Guess Who is turned off (Mod Hub).");
			return 0;
		}
		mc.execute(() -> {
			if (what == 1) {
				newAiGame(config().difficultyEnum());
			}
			mc.gui.setScreen(what == 3 ? new SettingsScreen(null) : new GuessWhoScreen(null));
		});
		return 1;
	}

	public static void msg(String text) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player != null) {
			mc.player.sendSystemMessage(Component.literal("[Mob Guess Who] " + text));
		}
	}
}
