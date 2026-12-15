package mc.glched.arcmark;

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

public final class ArcMarkClient implements ClientModInitializer {
	public static final String MOD_ID = "arc-mark";
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	private static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(
		Identifier.fromNamespaceAndPath(MOD_ID, "main")
	);

	static KeyMapping toggleKey;
	static KeyMapping menuKey;

	@Override
	public void onInitializeClient() {
		ArcMarkConfig.load();
		toggleKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
			"key.arc-mark.toggle",
			InputConstants.Type.KEYBOARD,
			InputConstants.KEY_K,
			CATEGORY
		));
		menuKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
			"key.arc-mark.menu",
			InputConstants.Type.KEYBOARD,
			InputConstants.KEY_B,
			CATEGORY
		));
		ClientTickEvents.END_CLIENT_TICK.register(ArcMarkClient::onEndTick);
		LOGGER.info("[arc-mark] ready");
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
				minecraft.gui.setScreen(new ArcMarkScreen(null));
			}
		}
	}

	private static void toggle(Minecraft minecraft) {
		ArcMarkConfig.enabled = !ArcMarkConfig.enabled;
		ArcMarkConfig.save();
		LocalPlayer player = minecraft.player;
		if (player != null) {
			Component message = Component.translatable(
				ArcMarkConfig.enabled ? "arc-mark.toggled.on" : "arc-mark.toggled.off"
			).withStyle(ArcMarkConfig.enabled ? ChatFormatting.GOLD : ChatFormatting.GRAY);
			player.sendSystemMessage(message);
		}
	}
}
