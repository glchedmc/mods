package dev.glchd.quickdraw;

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

public class QuickDrawMod implements ClientModInitializer {
	public static final String MOD_ID = "quick_draw";
	public static final Logger LOGGER = LoggerFactory.getLogger("QuickDraw");
	private static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(Identifier.fromNamespaceAndPath(MOD_ID, "main"));
	public static KeyMapping TOGGLE;

	@Override
	public void onInitializeClient() {
		QuickDrawConfig.load();
		TOGGLE = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.quick_draw.toggle", InputConstants.KEY_PAGEUP, CATEGORY));
		ClientTickEvents.START_CLIENT_TICK.register(QuickDrawMod::onStartTick);
		ClientTickEvents.END_CLIENT_TICK.register(QuickDrawMod::onEndTick);
		LOGGER.info("Hotbar Tool Switcher ready. Toggle with Page Up; settings in Mod Hub (F8).");
	}

	private static void onStartTick(Minecraft mc) {
		QuickDrawPicker.tick(mc);
	}

	private static void onEndTick(Minecraft mc) {
		if (mc.gui.screen() == null) {
			while (TOGGLE.consumeClick()) {
				QuickDrawConfig cfg = QuickDrawConfig.get();
				cfg.enabled = !cfg.enabled;
				QuickDrawConfig.save();
				say(mc, "Hotbar Tool Switcher: " + (cfg.enabled ? "ON" : "OFF"), cfg.enabled);
			}
		} else {
			while (TOGGLE.consumeClick()) {
			}
		}
	}

	private static void say(Minecraft mc, String msg, boolean on) {
		if (mc.player != null) {
			mc.gui.hud.setOverlayMessage(Component.literal(msg).withStyle(on ? ChatFormatting.GREEN : ChatFormatting.GRAY), false);
		}
	}
}
