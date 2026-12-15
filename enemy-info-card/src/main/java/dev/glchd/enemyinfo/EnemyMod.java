package dev.glchd.enemyinfo;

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

public class EnemyMod implements ClientModInitializer {
	public static final String MOD_ID = "enemy_info";
	public static final Logger LOGGER = LoggerFactory.getLogger("EnemyInfo");
	private static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(Identifier.fromNamespaceAndPath(MOD_ID, "main"));
	public static KeyMapping TOGGLE;

	@Override
	public void onInitializeClient() {
		EnemyConfig.load();
		TOGGLE = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.enemy_info.toggle", InputConstants.KEY_PERIOD, CATEGORY));
		HudElementRegistry.addLast(Identifier.fromNamespaceAndPath(MOD_ID, "card"), EnemyHud::render);
		ClientTickEvents.END_CLIENT_TICK.register(EnemyMod::onTick);
		LOGGER.info("Enemy Info Card ready. Toggle with period; settings in Mod Hub (F8).");
	}

	private static void onTick(Minecraft mc) {
		if (mc.gui.screen() == null) {
			while (TOGGLE.consumeClick()) {
				EnemyConfig cfg = EnemyConfig.get();
				cfg.enabled = !cfg.enabled;
				EnemyConfig.save();
				say(mc, "Enemy Info Card: " + (cfg.enabled ? "ON" : "OFF"), cfg.enabled);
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
