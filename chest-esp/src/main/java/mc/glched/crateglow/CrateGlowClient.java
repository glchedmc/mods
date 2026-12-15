package mc.glched.crateglow;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class CrateGlowClient implements ClientModInitializer {
	public static final String MOD_ID = "crate-glow";
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	private static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(
		Identifier.fromNamespaceAndPath(MOD_ID, "main")
	);

	static KeyMapping toggleKey;
	static KeyMapping menuKey;

	@Override
	public void onInitializeClient() {
		CrateGlowConfig.load();
		toggleKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
			"key.crate-glow.toggle",
			InputConstants.Type.KEYBOARD,
			InputConstants.KEY_F9,
			CATEGORY
		));
		menuKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
			"key.crate-glow.menu",
			InputConstants.Type.KEYBOARD,
			InputConstants.KEY_F10,
			CATEGORY
		));
		ClientTickEvents.END_CLIENT_TICK.register(CrateGlowClient::onEndTick);
		LOGGER.info("Chest ESP ready. Toggle key defaults to F9; radius is {} blocks.", CrateGlowConfig.radius);
	}

	private static void onEndTick(Minecraft minecraft) {
		if (toggleKey == null) {
			return;
		}
		if (minecraft.gui.screen() != null) {
			while (toggleKey.consumeClick() || menuKey.consumeClick()) {
				// handled by the open screen
			}
			return;
		}
		while (toggleKey.consumeClick()) {
			toggle(minecraft);
		}
		while (menuKey.consumeClick()) {
			if (minecraft.player != null) {
				minecraft.gui.setScreen(new CrateGlowScreen(null));
			}
		}
	}

	private static void toggle(Minecraft minecraft) {
		CrateGlowConfig.enabled = !CrateGlowConfig.enabled;
		CrateGlowConfig.save();
		LocalPlayer player = minecraft.player;
		if (player != null) {
			Component message = Component.translatable(
				CrateGlowConfig.enabled ? "crate-glow.toggled.on" : "crate-glow.toggled.off"
			).withStyle(CrateGlowConfig.enabled ? ChatFormatting.GOLD : ChatFormatting.GRAY);
			player.sendSystemMessage(message);
		}
	}
}
