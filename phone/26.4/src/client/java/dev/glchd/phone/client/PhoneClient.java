package dev.glchd.phone.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.glchd.phone.PhoneMod;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.client.KeyMapping;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.Identifier;

public class PhoneClient implements ClientModInitializer {
	private static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(Identifier.fromNamespaceAndPath(PhoneMod.MOD_ID, "main"));
	public static KeyMapping OPEN;

	public static String keyName() {
		return OPEN == null ? "G" : OPEN.getTranslatedKeyMessage().getString();
	}

	public static KeyMapping CURSOR, INTERACT, NAV_UP, NAV_DOWN, NAV_LEFT, NAV_RIGHT;

	@Override
	public void onInitializeClient() {
		PhoneData.load();
		SelfieCam.applySettings();
		// G: no other mod in the pack and no vanilla control uses it. Rebind in Options > Controls.
		OPEN = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.phone.open", InputConstants.KEY_G, CATEGORY));
		CURSOR = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.phone.cursor", InputConstants.KEY_LALT, CATEGORY));
		INTERACT = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.phone.interact", InputConstants.KEY_RETURN, CATEGORY));
		NAV_UP = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.phone.up", InputConstants.KEY_UP, CATEGORY));
		NAV_DOWN = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.phone.down", InputConstants.KEY_DOWN, CATEGORY));
		NAV_LEFT = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.phone.left", InputConstants.KEY_LEFT, CATEGORY));
		NAV_RIGHT = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.phone.right", InputConstants.KEY_RIGHT, CATEGORY));
		ClientReceiveMessageEvents.ALLOW_GAME.register((message, overlay) -> overlay || PhoneNet.allow(message, false));
		ClientReceiveMessageEvents.ALLOW_CHAT.register((message, signed, sender, params, time) -> {
			boolean whisper = params != null && params.chatType().unwrapKey().map(k -> k.identifier().getPath().contains("msg")).orElse(false);
			return PhoneNet.allow(message, true, whisper);
		});
		ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> {
			Feed.requestSync(false);
			Market.requestSync(false);
		});
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
			PhoneNet.reset();
			Call.end(false);
		});
		ClientTickEvents.END_CLIENT_TICK.register(PhoneClient::onTick);
		HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("phone", "banner"), (g) -> { net.minecraft.client.DeltaTracker dt = g.deltaTracker();
			Minecraft m = Minecraft.getInstance();
			Held.drawHud(g);
			FindMy.drawHud(g);
			if (!(m.gui.screen() instanceof PhoneScreen) && !Held.visible()) {
				Banner.draw(g, m.font, g.guiWidth());
			}
		});
		PhoneMod.LOGGER.info("Phone client ready. Open key: G (also Mod Hub F8 and Mod Menu).");
	}

	private static void onTick(Minecraft mc) {
		PhoneData.tickSave();
		PhoneNet.tick(mc);
		PhotoShare.tick();
		Feed.tick();
		Market.tick();
		FindMy.tick();
		Held.tick(mc);
		Call.tick(mc);
		PhoneScreen.tickShot(mc);
		boolean enabled = PhoneData.get().enabled;
		if (mc.gui.screen() == null) {
			while (OPEN.consumeClick()) {
				if (enabled && mc.level != null) {
					if (PhoneData.get().fullscreen) {
						mc.gui.setScreen(new PhoneScreen());
					} else {
						Held.toggle();
					}
				}
			}
		} else {
			while (OPEN.consumeClick()) {
			}
		}
	}
}
