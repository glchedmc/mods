package dev.glchd.breedtimer;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientEntityEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class BreedMod implements ClientModInitializer {
	public static final String MOD_ID = "breed_timer";
	public static final Logger LOGGER = LoggerFactory.getLogger("BreedTimer");
	private static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(Identifier.fromNamespaceAndPath(MOD_ID, "main"));
	public static KeyMapping TOGGLE;
	public static KeyMapping OPEN_MENU;

	@Override
	public void onInitializeClient() {
		BreedConfig.load();
		TOGGLE = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.breed_timer.toggle", InputConstants.KEY_HOME, CATEGORY));
		OPEN_MENU = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.breed_timer.open_menu", InputConstants.KEY_NUMPAD0, CATEGORY));
		HudElementRegistry.addLast(Identifier.fromNamespaceAndPath(MOD_ID, "labels"), BreedHud::render);
		ClientTickEvents.END_CLIENT_TICK.register(BreedMod::onTick);
		ClientEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			try {
				BreedTracker.onEntityLoad(entity);
			} catch (Exception e) {
				LOGGER.debug("Entity load hook failed: {}", e.toString());
			}
		});
		LOGGER.info("Breed Cooldown Timer ready. Toggle with Home; settings with Numpad 0, or Mod Hub (F8).");
	}

	private static void onTick(Minecraft mc) {
		try {
			if (mc.gui.screen() == null) {
				while (OPEN_MENU.consumeClick()) {
					if (mc.player != null) {
						mc.gui.setScreen(new BreedScreen(null));
					}
				}
				while (TOGGLE.consumeClick()) {
					BreedConfig cfg = BreedConfig.get();
					cfg.enabled = !cfg.enabled;
					BreedConfig.save();
					say(mc, "Breed Cooldown Timer: " + (cfg.enabled ? "ON" : "OFF"), cfg.enabled);
				}
			} else {
				while (TOGGLE.consumeClick() || OPEN_MENU.consumeClick()) {
				}
			}
			BreedTracker.tick(mc);
		} catch (Exception e) {
			LOGGER.debug("Tick failed: {}", e.toString());
		}
	}

	private static void say(Minecraft mc, String msg, boolean on) {
		if (mc.player != null) {
			mc.gui.hud.setOverlayMessage(Component.literal(msg).withStyle(on ? ChatFormatting.GREEN : ChatFormatting.GRAY), false);
		}
	}
}
