package dev.glchd.coordhider;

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

/** Hides or disguises coordinates on F3 (and other HUDs) for streaming. */
public class CoordHiderMod implements ClientModInitializer {
	public static final String MOD_ID = "coord_hider";
	public static final Logger LOGGER = LoggerFactory.getLogger("CoordHider");
	private static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(Identifier.fromNamespaceAndPath(MOD_ID, "main"));
	public static KeyMapping TOGGLE;
	/** True while the vanilla F3 overlay is being built and drawn, so other-HUD redaction does not double-offset those lines. */
	public static boolean drawingDebug;

	@Override
	public void onInitializeClient() {
		CoordHiderConfig.load();
		TOGGLE = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.coord_hider.toggle", InputConstants.KEY_X, CATEGORY));
		ClientTickEvents.END_CLIENT_TICK.register(CoordHiderMod::onTick);
		LOGGER.info("Coordinate Hider ready. Toggle with X; settings in Mod Hub (F8).");
	}

	public static boolean active() {
		return CoordHiderConfig.get().enabled;
	}

	public static boolean redactOtherHudText() {
		return active() && CoordHiderConfig.get().redactOtherHuds && !drawingDebug;
	}

	private static void onTick(Minecraft mc) {
		if (mc.gui.screen() == null) {
			while (TOGGLE.consumeClick()) {
				CoordHiderConfig cfg = CoordHiderConfig.get();
				cfg.enabled = !cfg.enabled;
				CoordHiderConfig.save();
				say(mc, "Coordinate Hider: " + (cfg.enabled ? "ON (" + pretty(cfg.mode()) + ")" : "OFF"), cfg.enabled);
			}
		} else {
			while (TOGGLE.consumeClick()) {
			}
		}
	}

	private static String pretty(CoordHiderConfig.Mode mode) {
		return switch (mode) {
			case HIDE -> "hidden";
			case OFFSET -> "offset";
			case Y_ONLY -> "Y only";
		};
	}

	private static void say(Minecraft mc, String msg, boolean on) {
		if (mc.player != null) {
			mc.gui.hud.setOverlayMessage(Component.literal(msg).withStyle(on ? ChatFormatting.GREEN : ChatFormatting.GRAY), false);
		}
	}
}
