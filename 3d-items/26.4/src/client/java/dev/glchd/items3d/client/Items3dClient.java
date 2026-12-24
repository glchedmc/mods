package dev.glchd.items3d.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.glchd.items3d.core.Items3dConfig;
import java.nio.file.Path;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class Items3dClient implements ClientModInitializer {
	public static final String MOD_ID = "items3d";
	public static final Logger LOGGER = LoggerFactory.getLogger("3D Items");
	private static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(Identifier.fromNamespaceAndPath(MOD_ID, "main"));

	public static KeyMapping SETTINGS_KEY;
	private static Items3dConfig config;

	public static Items3dConfig config() {
		if (config == null) config = Items3dConfig.load(configFile());
		return config;
	}

	private static Path configFile() {
		return FabricLoader.getInstance().getConfigDir().resolve("items3d.json");
	}

	public static void saveConfig() {
		try {
			config().save(configFile());
		} catch (Exception e) {
			LOGGER.warn("Could not save config/items3d.json", e);
		}
	}

	@Override
	public void onInitializeClient() {
		config();
		Items3dModels.register();
		SETTINGS_KEY = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.items3d.settings", InputConstants.UNKNOWN.getValue(), CATEGORY));

		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			FallingReactions.tick(mc);
			while (SETTINGS_KEY.consumeClick()) {
				if (mc.gui.screen() == null) mc.gui.setScreen(new SettingsScreen(null));
			}
		});
		ClientLifecycleEvents.CLIENT_STOPPING.register(mc -> saveConfig());

		ClientCommandRegistrationCallback.EVENT.register((dispatcher, ctx) -> dispatcher.register(
			ClientCommands.literal("3ditems")
				.executes(c -> openSettings())
				.then(ClientCommands.literal("settings").executes(c -> openSettings()))
		));
		LOGGER.info("3D Items ready. /3ditems settings opens the settings.");
	}

	private static int openSettings() {
		Minecraft mc = Minecraft.getInstance();
		mc.execute(() -> mc.gui.setScreen(new SettingsScreen(null)));
		return 1;
	}
}
