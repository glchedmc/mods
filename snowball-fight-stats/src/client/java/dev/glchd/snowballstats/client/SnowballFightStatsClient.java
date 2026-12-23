package dev.glchd.snowballstats.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.glchd.snowballstats.core.SnowConfig;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class SnowballFightStatsClient implements ClientModInitializer {
	public static final String MOD_ID = "snowball_fight_stats";
	public static final Logger LOGGER = LoggerFactory.getLogger("Snowball Fight Stats");
	private static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(Identifier.fromNamespaceAndPath(MOD_ID, "main"));
	public static KeyMapping SETTINGS;
	private static SnowConfig config;

	public static SnowConfig config() {
		if (config == null) {
			config = SnowConfig.load(FabricLoader.getInstance().getConfigDir().resolve("snowball_fight_stats.json"));
		}
		return config;
	}

	public static void saveConfig() {
		try {
			config().save(FabricLoader.getInstance().getConfigDir().resolve("snowball_fight_stats.json"));
		} catch (Exception e) {
			LOGGER.warn("Could not save config/snowball_fight_stats.json", e);
		}
	}

	@Override
	public void onInitializeClient() {
		config();
		Tracker.ensureLoaded();
		SETTINGS = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.snowball_fight_stats.settings", InputConstants.UNKNOWN.getValue(), CATEGORY));
		HudElementRegistry.addLast(Identifier.fromNamespaceAndPath(MOD_ID, "hud"), SnowHud::render);
		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			while (SETTINGS.consumeClick()) {
				if (mc.gui.screen() == null) {
					mc.gui.setScreen(new SettingsScreen(null));
				}
			}
			if (!config().enabled) {
				return;
			}
			try {
				Tracker.tick(mc);
			} catch (Exception e) {
				LOGGER.debug("Snowball tracking tick failed: {}", e.toString());
			}
		});
		ClientPlayConnectionEvents.DISCONNECT.register((handler, mc) -> Tracker.save());
		ClientLifecycleEvents.CLIENT_STOPPING.register(mc -> Tracker.save());
		ClientCommandRegistrationCallback.EVENT.register((dispatcher, ctx) -> dispatcher.register(ClientCommands.literal("snowballstats")
			.executes(c -> open())
			.then(ClientCommands.literal("toggle").executes(c -> {
				SnowConfig cfg = config();
				cfg.hudEnabled = !cfg.hudEnabled;
				saveConfig();
				c.getSource().sendFeedback(Component.literal("Snowball Fight Stats HUD " + (cfg.hudEnabled ? "shown" : "hidden")));
				return 1;
			}))
			.then(ClientCommands.literal("reset").executes(c -> {
				Tracker.reset();
				c.getSource().sendFeedback(Component.literal("Snowball Fight Stats reset"));
				return 1;
			}))
			.then(ClientCommands.literal("stats").executes(c -> {
				var s = Tracker.STATS;
				c.getSource().sendFeedback(Component.literal("Snowballs: thrown " + s.thrown + ", hits " + s.hits + ", misses " + s.misses
					+ ", accuracy " + s.accuracyText() + ", streak " + s.streak + ", best " + s.bestStreak));
				return 1;
			}))));
		LOGGER.info("Snowball Fight Stats ready. /snowballstats opens settings.");
	}

	private static int open() {
		Minecraft mc = Minecraft.getInstance();
		mc.execute(() -> mc.gui.setScreen(new SettingsScreen(null)));
		return 1;
	}
}
