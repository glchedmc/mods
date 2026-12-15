package dev.glchd.swifthand;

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
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class SwiftHandMod implements ClientModInitializer {
	public static final String MOD_ID = "swift_hand";
	public static final Logger LOGGER = LoggerFactory.getLogger("SwiftHand");
	private static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(Identifier.fromNamespaceAndPath(MOD_ID, "main"));
	public static KeyMapping TOGGLE;
	public static KeyMapping OPEN_MENU;

	@Override
	public void onInitializeClient() {
		SwiftHandConfig.load();
		TOGGLE = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.swift_hand.toggle", InputConstants.KEY_F12, CATEGORY));
		OPEN_MENU = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.swift_hand.open_menu", InputConstants.KEY_INSERT, CATEGORY));
		HudElementRegistry.addLast(Identifier.fromNamespaceAndPath(MOD_ID, "hud"), SwiftHandHud::render);
		ClientTickEvents.END_CLIENT_TICK.register(SwiftHandMod::onTick);
		LOGGER.info("Fast Place ready. Toggle with F12; settings with Insert, or Mod Hub (F8).");
	}

	/**
	 * Whether the right-click delay should be shortened for this use.
	 * Never starts a use on its own: it only adjusts vanilla's hold-to-use delay.
	 */
	public static boolean shouldAdjustDelay(Minecraft mc) {
		SwiftHandConfig cfg = SwiftHandConfig.get();
		if (!cfg.enabled || mc.player == null || mc.level == null) {
			return false;
		}
		if (!cfg.blocksOnly) {
			return true;
		}
		return isBlockItem(mc.player.getMainHandItem()) || isBlockItem(mc.player.getOffhandItem());
	}

	public static int delayTicks() {
		return SwiftHandConfig.get().delayTicks;
	}

	private static boolean isBlockItem(ItemStack stack) {
		return !stack.isEmpty() && stack.getItem() instanceof BlockItem;
	}

	private static void onTick(Minecraft mc) {
		if (mc.gui.screen() == null) {
			while (OPEN_MENU.consumeClick()) {
				if (mc.player != null) {
					mc.gui.setScreen(new SwiftHandScreen(null));
				}
			}
			while (TOGGLE.consumeClick()) {
				SwiftHandConfig cfg = SwiftHandConfig.get();
				cfg.enabled = !cfg.enabled;
				SwiftHandConfig.save();
				say(mc, "Fast Place: " + (cfg.enabled ? "ON" : "OFF"), cfg.enabled);
			}
		} else {
			while (TOGGLE.consumeClick() || OPEN_MENU.consumeClick()) {
			}
		}
	}

	private static void say(Minecraft mc, String msg, boolean on) {
		if (mc.player != null) {
			mc.gui.hud.setOverlayMessage(Component.literal(msg).withStyle(on ? ChatFormatting.GREEN : ChatFormatting.GRAY), false);
		}
	}
}
