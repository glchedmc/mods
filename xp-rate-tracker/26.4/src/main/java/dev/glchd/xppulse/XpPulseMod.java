package dev.glchd.xppulse;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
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

public class XpPulseMod implements ClientModInitializer {
	public static final String MOD_ID = "xp_pulse";
	public static final Logger LOGGER = LoggerFactory.getLogger("XpPulse");
	private static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(Identifier.fromNamespaceAndPath(MOD_ID, "main"));
	public static KeyMapping TOGGLE;

	@Override
	public void onInitializeClient() {
		XpPulseConfig.load();
		TOGGLE = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.xp_pulse.toggle", InputConstants.KEY_PAGEDOWN, CATEGORY));
		HudElementRegistry.addLast(Identifier.fromNamespaceAndPath(MOD_ID, "hud"), XpPulseHud::render);
		ClientTickEvents.END_CLIENT_TICK.register(XpPulseMod::onTick);
		LOGGER.info("XP Rate Tracker ready. Toggle with Page Down; settings in Mod Hub (F8).");
	}

	private static void onTick(Minecraft mc) {
		if (mc.gui.screen() == null) {
			while (TOGGLE.consumeClick()) {
				XpPulseConfig cfg = XpPulseConfig.get();
				cfg.enabled = !cfg.enabled;
				XpPulseConfig.save();
				say(mc, "XP Rate Tracker: " + (cfg.enabled ? "ON" : "OFF"), cfg.enabled);
			}
		} else {
			while (TOGGLE.consumeClick()) {
			}
		}
		XpPulseTracker.tick(mc);
	}

	private static void say(Minecraft mc, String msg, boolean on) {
		if (mc.player != null) {
			mc.gui.hud.setOverlayMessage(Component.literal(msg).withStyle(on ? ChatFormatting.GREEN : ChatFormatting.GRAY), false);
		}
	}
}
