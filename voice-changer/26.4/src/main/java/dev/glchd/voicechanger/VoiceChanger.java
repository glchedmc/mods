package dev.glchd.voicechanger;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class VoiceChanger implements ClientModInitializer {
	public static final String MOD_ID = "voice_changer";
	public static final Logger LOGGER = LoggerFactory.getLogger("VoiceChanger");
	private static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(Identifier.fromNamespaceAndPath(MOD_ID, "main"));
	public static KeyMapping MENU;
	public static KeyMapping TOGGLE;

	@Override
	public void onInitializeClient() {
		VcConfig.load();
		MENU = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.voice_changer.menu", InputConstants.KEY_RBRACKET, CATEGORY));
		TOGGLE = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.voice_changer.toggle", InputConstants.KEY_RIGHT, CATEGORY));
		ClientTickEvents.END_CLIENT_TICK.register(VoiceChanger::onTick);
		LOGGER.info("Voice Changer ready. Menu: ] , toggle: Right arrow , also in Mod Hub (F8). {}", SvcBridge.installed() ? "Simple Voice Chat " + SvcBridge.version() + " found." : "Simple Voice Chat is NOT installed: the changer has nothing to change.");
	}

	private static void onTick(Minecraft mc) {
		if (mc.gui.screen() == null) {
			while (MENU.consumeClick()) {
				mc.gui.setScreen(new VoiceChangerScreen(null));
			}
			while (TOGGLE.consumeClick()) {
				toggle(mc);
			}
		} else {
			while (MENU.consumeClick()) {
			}
			while (TOGGLE.consumeClick()) {
			}
		}
	}

	public static void toggle(Minecraft mc) {
		VcConfig c = VcConfig.get();
		c.enabled = !c.enabled;
		VcConfig.save();
		if (c.toggleMessage && mc.player != null) {
			String what = c.enabled ? "ON (" + c.preset + ")" : "OFF";
			mc.gui.hud.setOverlayMessage(Component.literal("Voice Changer: " + what).withStyle(c.enabled ? ChatFormatting.GREEN : ChatFormatting.RED), false);
		}
	}
}
