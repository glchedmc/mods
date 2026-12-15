package dev.glchd.spawntimer;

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

public class SpawnTimerMod implements ClientModInitializer {
	public static final String MOD_ID = "mob_spawn";
	public static final Logger LOGGER = LoggerFactory.getLogger("MobSpawnTimer");
	private static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(Identifier.fromNamespaceAndPath(MOD_ID, "main"));
	public static KeyMapping TOGGLE;

	@Override
	public void onInitializeClient() {
		SpawnTimerConfig.load();
		TOGGLE = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.mob_spawn.toggle", InputConstants.KEY_SEMICOLON, CATEGORY));
		HudElementRegistry.addLast(Identifier.fromNamespaceAndPath(MOD_ID, "overlay"), SpawnTimerHud::render);
		ClientTickEvents.END_CLIENT_TICK.register(SpawnTimerMod::onTick);
		LOGGER.info("Mob Spawn Timer ready. Toggle with semicolon; settings in Mod Hub (F8).");
	}

	private static void onTick(Minecraft mc) {
		if (mc.gui.screen() == null) {
			while (TOGGLE.consumeClick()) {
				SpawnTimerConfig cfg = SpawnTimerConfig.get();
				cfg.enabled = !cfg.enabled;
				SpawnTimerConfig.save();
				say(mc, "Mob Spawn Timer: " + (cfg.enabled ? "ON" : "OFF"), cfg.enabled);
			}
		} else {
			while (TOGGLE.consumeClick()) {
			}
		}
		SpawnTracker.tick(mc);
	}

	private static void say(Minecraft mc, String msg, boolean on) {
		if (mc.player != null) {
			mc.gui.hud.setOverlayMessage(Component.literal(msg).withStyle(on ? ChatFormatting.GREEN : ChatFormatting.GRAY), false);
		}
	}
}
