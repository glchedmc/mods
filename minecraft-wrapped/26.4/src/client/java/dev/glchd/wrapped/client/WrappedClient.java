package dev.glchd.wrapped.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class WrappedClient implements ClientModInitializer {
	public static final String MOD_ID = "minecraft_wrapped";
	public static final Logger LOGGER = LoggerFactory.getLogger("Minecraft Wrapped");
	private static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(Identifier.fromNamespaceAndPath(MOD_ID, "main"));
	public static KeyMapping OPEN;

	@Override
	public void onInitializeClient() {
		WrappedConfig.load();
		// Unbound by default (no clash with any other mod); set one in Options > Controls if wanted.
		OPEN = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.minecraft_wrapped.open", InputConstants.UNKNOWN.getValue(), CATEGORY));
		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			while (OPEN.consumeClick()) {
				if (WrappedConfig.get().enabled && mc.gui.screen() == null) {
					mc.gui.setScreen(new WrappedScreen(null));
				}
			}
		});
		ClientCommandRegistrationCallback.EVENT.register((dispatcher, ctx) -> dispatcher.register(ClientCommands.literal("wrapped")
			.executes(c -> open(false))
			.then(ClientCommands.literal("settings").executes(c -> open(true)))
			.then(ClientCommands.literal("rescan").executes(c -> {
				WrappedManager.startScan();
				msg("Searching your computer for Minecraft data again...");
				return 1;
			}))));
		ScreenEvents.AFTER_INIT.register((client, screen, w, h) -> {
			WrappedConfig cfg = WrappedConfig.get();
			if (!cfg.enabled || !cfg.menuButtons) {
				return;
			}
			boolean title = screen instanceof TitleScreen;
			boolean pause = screen instanceof PauseScreen ps && ps.showsPauseMenu();
			if (title || pause) {
				// top-left corner: empty on both screens, so it never covers a vanilla button
				Screens.getWidgets(screen).add(Button.builder(Component.literal("\u2726 Wrapped"), b -> client.gui.setScreen(new WrappedScreen(screen)))
					.bounds(4, 4, 66, 20)
					.tooltip(Tooltip.create(Component.literal("Minecraft Wrapped: your year in Minecraft, from every launcher on this computer")))
					.build());
			}
		});
		LOGGER.info("Minecraft Wrapped ready: /wrapped, Title/Pause menu button, Mod Hub, Mod Menu.");
	}

	private static int open(boolean settings) {
		Minecraft mc = Minecraft.getInstance();
		if (!WrappedConfig.get().enabled) {
			msg("Minecraft Wrapped is turned off (Mod Hub).");
			return 0;
		}
		mc.execute(() -> mc.gui.setScreen(settings ? new WrappedSettingsScreen(null) : new WrappedScreen(null)));
		return 1;
	}

	public static void msg(String text) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player != null) {
			mc.player.sendSystemMessage(Component.literal("[Minecraft Wrapped] " + text));
		}
	}

	public static Screen settings(@Nullable Screen parent) {
		return new WrappedSettingsScreen(parent);
	}
}
