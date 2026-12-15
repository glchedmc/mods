package dev.glchd.mannequin;

import com.mojang.blaze3d.platform.InputConstants;
import dev.glchd.mannequin.client.MannequinScreen;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.resources.Identifier;

public class MannequinMakerClient implements ClientModInitializer {
	private static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(
		Identifier.fromNamespaceAndPath(MannequinMaker.MOD_ID, "main"));
	public static KeyMapping OPEN_MENU;

	@Override
	public void onInitializeClient() {
		OPEN_MENU = KeyMappingHelper.registerKeyMapping(new KeyMapping(
			"key.mannequin_maker.open", InputConstants.KEY_F6, CATEGORY));
		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			while (OPEN_MENU.consumeClick()) {
				if (!HubControl.isEnabled()) {
					if (client.player != null && client.gui.screen() == null) {
						client.gui.hud.setOverlayMessage(net.minecraft.network.chat.Component.literal("Mannequin Maker is off (turn it on in Mod Hub, F8)"), false);
					}
				} else if (client.gui.screen() == null) {
					client.gui.setScreen(new MannequinScreen(null));
				}
			}
		});
	}
}
