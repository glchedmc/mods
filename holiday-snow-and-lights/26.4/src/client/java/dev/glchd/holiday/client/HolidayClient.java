package dev.glchd.holiday.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.glchd.holiday.core.HolidayConfig;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

public final class HolidayClient implements ClientModInitializer {
	public static final String MOD_ID = "holiday_snow_and_lights";
	public static final org.slf4j.Logger LOGGER = org.slf4j.LoggerFactory.getLogger("Holiday Snow and Lights");
	private static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(Identifier.fromNamespaceAndPath(MOD_ID, "main"));
	public static @Nullable KeyMapping OPEN;

	@Override
	public void onInitializeClient() {
		HolidayConfigStore.load();
		// Unbound by default so it never clashes with another mod.
		OPEN = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.holiday_snow_and_lights.open", InputConstants.UNKNOWN.getValue(), CATEGORY));
		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			while (OPEN.consumeClick()) {
				if (mc.gui.screen() == null) {
					mc.gui.setScreen(new HolidaySettingsScreen(null));
				}
			}
			try {
				HolidayChime.tick();
				SnowfallEngine.tick(mc);
				HolidayLightsRenderer.tick(mc);
			} catch (Throwable t) {
				LOGGER.debug("Holiday tick failed: {}", t.toString());
			}
		});
		LevelRenderEvents.BEFORE_GIZMOS.register(context -> {
			try {
				Minecraft mc = Minecraft.getInstance();
				HolidayLightsRenderer.render();
				float partial = mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
				SantaHatRenderer.render(mc, partial);
			} catch (Throwable t) {
				LOGGER.debug("Holiday render failed: {}", t.toString());
			}
		});
		HudElementRegistry.addLast(Identifier.fromNamespaceAndPath(MOD_ID, "hud"), HolidayHud::render);
		ClientCommandRegistrationCallback.EVENT.register((dispatcher, ctx) -> {
			for (String name : new String[]{"holiday", "festive"}) {
				dispatcher.register(ClientCommands.literal(name)
					.executes(c -> open())
					.then(ClientCommands.literal("toggle").executes(c -> {
						HolidayConfig cfg = HolidayConfigStore.get();
						cfg.enabled = !cfg.enabled;
						HolidayConfigStore.save();
						say("Holiday Snow and Lights: " + (cfg.enabled ? "On" : "Off"));
						return 1;
					}))
					.then(ClientCommands.literal("snow").executes(c -> {
						HolidayConfig cfg = HolidayConfigStore.get();
						cfg.snow = !cfg.snow;
						HolidayConfigStore.save();
						say("Festive snowfall: " + (cfg.snow ? "On" : "Off"));
						return 1;
					}))
					.then(ClientCommands.literal("hats").executes(c -> {
						HolidayConfig cfg = HolidayConfigStore.get();
						cfg.hats = !cfg.hats;
						HolidayConfigStore.save();
						say("Santa hats: " + (cfg.hats ? "On" : "Off"));
						return 1;
					}))
					.then(ClientCommands.literal("lights").executes(c -> {
						HolidayConfig cfg = HolidayConfigStore.get();
						cfg.lights = !cfg.lights;
						HolidayConfigStore.save();
						say("Twinkling holiday lights: " + (cfg.lights ? "On" : "Off"));
						return 1;
					}))
					.then(ClientCommands.literal("chime").executes(c -> {
						HolidayChime.play();
						return 1;
					})));
			}
		});
		LOGGER.info("Holiday Snow and Lights ready: /holiday or /festive, Mod Hub, Mod Menu.");
	}

	private static int open() {
		Minecraft mc = Minecraft.getInstance();
		mc.execute(() -> mc.gui.setScreen(new HolidaySettingsScreen(null)));
		return 1;
	}

	private static void say(String msg) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player != null) {
			mc.player.sendSystemMessage(Component.literal("[Holiday] " + msg));
		}
	}
}
