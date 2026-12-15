package dev.glchd.phone.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.glchd.phone.PhoneMod;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;

public class PhoneClient implements ClientModInitializer {
	private static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(Identifier.fromNamespaceAndPath(PhoneMod.MOD_ID, "main"));
	public static KeyMapping OPEN;

	public static String keyName() {
		return OPEN == null ? "G" : OPEN.getTranslatedKeyMessage().getString();
	}

	@Override
	public void onInitializeClient() {
		PhoneData.load();
		// G: no other mod in the pack and no vanilla control uses it. Rebind in Options > Controls.
		OPEN = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.phone.open", InputConstants.KEY_G, CATEGORY));
		ClientReceiveMessageEvents.ALLOW_GAME.register((message, overlay) -> overlay || PhoneNet.allow(message, false));
		ClientReceiveMessageEvents.ALLOW_CHAT.register((message, signed, sender, params, time) -> PhoneNet.allow(message, true));
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
			PhoneNet.reset();
			Call.end(false);
		});
		ClientTickEvents.END_CLIENT_TICK.register(PhoneClient::onTick);
		PhoneMod.LOGGER.info("Phone client ready. Open key: G (also Mod Hub F8 and Mod Menu).");
	}

	private static void onTick(Minecraft mc) {
		PhoneData.tickSave();
		PhoneNet.tick(mc);
		Call.tick(mc);
		PhoneScreen.tickShot(mc);
		boolean enabled = PhoneData.get().enabled;
		if (mc.gui.screen() == null) {
			while (OPEN.consumeClick()) {
				if (enabled && mc.level != null) {
					mc.gui.setScreen(new PhoneScreen());
				}
			}
		} else {
			while (OPEN.consumeClick()) {
			}
		}
	}
}
