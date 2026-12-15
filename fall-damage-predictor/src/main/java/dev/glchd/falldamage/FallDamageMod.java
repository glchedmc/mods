package dev.glchd.falldamage;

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

/** Client-side fall-damage HUD: hearts you would lose from here, or to the block you are looking at. */
public class FallDamageMod implements ClientModInitializer {
	public static final String MOD_ID = "fall_damage";
	public static final Logger LOGGER = LoggerFactory.getLogger("FallDamage");
	private static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(Identifier.fromNamespaceAndPath(MOD_ID, "main"));
	public static KeyMapping TOGGLE;

	@Override
	public void onInitializeClient() {
		FallDamageConfig.load();
		TOGGLE = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.fall_damage.toggle", InputConstants.KEY_Z, CATEGORY));
		HudElementRegistry.addLast(Identifier.fromNamespaceAndPath(MOD_ID, "panel"), FallDamageHud::render);
		ClientTickEvents.END_CLIENT_TICK.register(FallDamageMod::onTick);
		LOGGER.info("Fall Damage Predictor ready. Toggle with Z; settings in Mod Hub (F8).");
	}

	private static void onTick(Minecraft mc) {
		if (mc.gui.screen() == null) {
			while (TOGGLE.consumeClick()) {
				FallDamageConfig cfg = FallDamageConfig.get();
				cfg.enabled = !cfg.enabled;
				FallDamageConfig.save();
				say(mc, "Fall Damage Predictor: " + (cfg.enabled ? "ON" : "OFF"), cfg.enabled);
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
