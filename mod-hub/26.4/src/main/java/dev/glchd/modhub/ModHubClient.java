package dev.glchd.modhub;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Optional standalone hub: one key opens a list of every installed mod that
 * exposes a settings screen. Other mods do not depend on this, and they keep
 * their own menu keys whether or not the hub is installed.
 *
 * Default key is F8. M is already used by Seed Map's open-map binding.
 */
public class ModHubClient implements ClientModInitializer {
	public static final String MOD_ID = "mod_hub";
	public static final Logger LOGGER = LoggerFactory.getLogger("ModHub");
	private static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(Identifier.fromNamespaceAndPath(MOD_ID, "main"));
	public static KeyMapping OPEN_HUB;

	@Override
	public void onInitializeClient() {
		OPEN_HUB = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.mod_hub.open", InputConstants.KEY_F8, CATEGORY));
		ClientTickEvents.END_CLIENT_TICK.register(ModHubClient::onTick);
		try {
			dev.glchd.modhub.getmods.Pending.startup();
		} catch (Throwable t) {
			LOGGER.warn("Get Mods: couldn't check pending changes", t);
		}
		LOGGER.info("Mod Hub ready. Default key is F8 (M is taken by Seed Map). Other mods keep their own menu keys.");
	}

	private static void onTick(Minecraft mc) {
		if (mc.gui.screen() != null) {
			while (OPEN_HUB.consumeClick()) {
				// swallow presses while another screen is open; the hub itself closes on this key
			}
			return;
		}
		while (OPEN_HUB.consumeClick()) {
			mc.gui.setScreen(new HubScreen(null));
		}
	}
}
