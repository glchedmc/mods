package dev.glchd.oceanbattleship.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.glchd.oceanbattleship.core.BattleshipConfig;
import dev.glchd.oceanbattleship.core.BattleshipGame;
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

public final class OceanBattleshipClient implements ClientModInitializer {
	public static final String MOD_ID = "oceanbattleship";
	public static final Logger LOGGER = LoggerFactory.getLogger("Ocean Battleship");
	private static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(Identifier.fromNamespaceAndPath(MOD_ID, "main"));

	public static KeyMapping OPEN_KEY;

	private static BattleshipConfig config;
	private static BattleshipGame session;
	private static final Random RNG = new Random();

	public static Random rng() {
		return RNG;
	}

	public static BattleshipConfig config() {
		if (config == null) {
			config = BattleshipConfig.load(configFile());
		}
		return config;
	}

	private static Path configFile() {
		return FabricLoader.getInstance().getConfigDir().resolve("oceanbattleship.json");
	}

	public static void saveConfig() {
		try {
			config().save(configFile());
		} catch (Exception e) {
			LOGGER.warn("Could not save config/oceanbattleship.json", e);
		}
	}

	/** Current match, resumed when reopening the screen. */
	public static BattleshipGame game() {
		if (session == null) {
			session = newMatch();
		}
		return session;
	}

	private static BattleshipGame newMatch() {
		BattleshipConfig c = config();
		return new BattleshipGame(c.difficultyEnum(), c.salvoMode, RNG);
	}

	/** Starts a fresh match using the saved difficulty and salvo settings. */
	public static BattleshipGame newGame() {
		session = newMatch();
		return session;
	}

	/** Records a finished match into the persistent stats (once per match). */
	public static void recordIfFinished(BattleshipGame g) {
		if (g != null && g.phase() == BattleshipGame.Phase.OVER && !g.resultRecorded()) {
			g.markResultRecorded();
			config().recordResult(g.playerWon(), g.playerShots(), g.playerHits());
			saveConfig();
		}
	}

	@Override
	public void onInitializeClient() {
		config();
		OPEN_KEY = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.oceanbattleship.open", InputConstants.UNKNOWN.getValue(), CATEGORY));

		net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			while (OPEN_KEY.consumeClick()) {
				if (mc.gui.screen() == null && config().enabled) {
					mc.gui.setScreen(new BattleshipScreen(null));
				}
			}
		});

		ClientPlayConnectionEvents.DISCONNECT.register((handler, mc) -> saveConfig());
		ClientLifecycleEvents.CLIENT_STOPPING.register(mc -> saveConfig());

		ClientCommandRegistrationCallback.EVENT.register((dispatcher, ctx) -> dispatcher.register(
			ClientCommands.literal("battleship")
				.executes(c -> open(false, false))
				.then(ClientCommands.literal("settings").executes(c -> open(true, false)))
				.then(ClientCommands.literal("new").executes(c -> open(false, true)))
		));

		LOGGER.info("Ocean Battleship ready. /battleship to play.");
	}

	private static int open(boolean settings, boolean fresh) {
		Minecraft mc = Minecraft.getInstance();
		mc.execute(() -> {
			if (fresh) {
				newGame();
			}
			mc.gui.setScreen(settings ? new SettingsScreen(null) : new BattleshipScreen(null));
		});
		return 1;
	}
}
