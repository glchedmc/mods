package dev.glchd.steedscope;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class SteedScopeMod implements ClientModInitializer {
	public static final String MOD_ID = "steed_scope";
	public static final Logger LOGGER = LoggerFactory.getLogger("SteedScope");
	private static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(Identifier.fromNamespaceAndPath(MOD_ID, "main"));
	public static KeyMapping OPEN_MENU;

	@Override
	public void onInitializeClient() {
		SteedScopeConfig.load();
		OPEN_MENU = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.steed_scope.open_menu", InputConstants.KEY_DELETE, CATEGORY));
		HudElementRegistry.addLast(Identifier.fromNamespaceAndPath(MOD_ID, "hud"), SteedScopeHud::render);
		HudElementRegistry.addLast(Identifier.fromNamespaceAndPath(MOD_ID, "labels"), SteedLabels::render);
		ClientTickEvents.END_CLIENT_TICK.register(SteedScopeMod::onTick);
		LOGGER.info("Horse Stats ready. Settings with Delete, or Mod Hub (F8).");
	}

	private static void onTick(Minecraft mc) {
		if (mc.gui.screen() == null) {
			while (OPEN_MENU.consumeClick()) {
				if (mc.player != null) {
					mc.gui.setScreen(new SteedScopeScreen(null));
				}
			}
		} else {
			while (OPEN_MENU.consumeClick()) {
			}
		}
	}
}
