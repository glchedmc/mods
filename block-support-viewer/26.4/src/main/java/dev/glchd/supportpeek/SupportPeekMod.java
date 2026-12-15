package dev.glchd.supportpeek;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Block Support Viewer: look at a block to see what is under it and what is holding it (and its column) up. */
public class SupportPeekMod implements ClientModInitializer {
	public static final String MOD_ID = "support_peek";
	public static final Logger LOGGER = LoggerFactory.getLogger("SupportPeek");
	private static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(Identifier.fromNamespaceAndPath(MOD_ID, "main"));
	public static KeyMapping TOGGLE_HUD;
	public static KeyMapping TOGGLE_TAGS;
	public static KeyMapping TOGGLE_OUTLINE;
	public static KeyMapping OPEN_MENU;

	/** Latest analysis of the block under the crosshair (refreshed every tick). */
	public static SupportProbe.@Nullable Reading reading;

	@Override
	public void onInitializeClient() {
		SupportConfig.load();
		TOGGLE_HUD = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.support_peek.toggle_hud", InputConstants.KEY_J, CATEGORY));
		TOGGLE_TAGS = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.support_peek.toggle_tags", InputConstants.KEY_U, CATEGORY));
		TOGGLE_OUTLINE = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.support_peek.toggle_outline", InputConstants.UNKNOWN.getValue(), CATEGORY));
		OPEN_MENU = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.support_peek.open_menu", InputConstants.KEY_O, CATEGORY));
		HudElementRegistry.addLast(Identifier.fromNamespaceAndPath(MOD_ID, "outlines"), SupportOutline::render);
		HudElementRegistry.addLast(Identifier.fromNamespaceAndPath(MOD_ID, "panel"), SupportHud::render);
		ClientTickEvents.END_CLIENT_TICK.register(SupportPeekMod::onTick);
	}

	private static void onTick(Minecraft mc) {
		SupportConfig cfg = SupportConfig.get();
		if (mc.gui.screen() == null) {
			while (OPEN_MENU.consumeClick()) {
				if (mc.player != null) {
					mc.gui.setScreen(new SupportPeekScreen(null));
				}
			}
			while (TOGGLE_HUD.consumeClick()) {
				cfg.hudEnabled = !cfg.hudEnabled;
				SupportConfig.save();
				say(mc, "Block Support Viewer: " + (cfg.hudEnabled ? "ON" : "OFF"), cfg.hudEnabled);
			}
			while (TOGGLE_TAGS.consumeClick()) {
				cfg.showTags = !cfg.showTags;
				SupportConfig.save();
				say(mc, "Block Support Viewer tags & blockstate: " + (cfg.showTags ? "shown" : "hidden"), cfg.showTags);
			}
			while (TOGGLE_OUTLINE.consumeClick()) {
				cfg.outlines = !cfg.outlines;
				SupportConfig.save();
				say(mc, "Block Support Viewer outlines: " + (cfg.outlines ? "ON" : "OFF"), cfg.outlines);
			}
		} else {
			while (TOGGLE_HUD.consumeClick() || TOGGLE_TAGS.consumeClick() || TOGGLE_OUTLINE.consumeClick() || OPEN_MENU.consumeClick()) {
				// ignore presses made while a screen is open
			}
		}

		reading = null;
		if (!cfg.hudEnabled || mc.level == null || mc.player == null) {
			return;
		}
		HitResult hit = mc.hitResult;
		if (hit == null || hit.getType() != HitResult.Type.BLOCK) {
			return;
		}
		BlockPos pos = ((BlockHitResult) hit).getBlockPos();
		if (!mc.level.isLoaded(pos)) {
			return;
		}
		BlockState state = mc.level.getBlockState(pos);
		if (state.isAir()) {
			return;
		}
		try {
			reading = SupportProbe.probe(mc.level, pos, state, cfg.maxColumnDepth);
		} catch (RuntimeException e) {
			LOGGER.debug("probe failed at {}: {}", pos, e.toString());
		}
	}

	private static void say(Minecraft mc, String msg, boolean on) {
		if (mc.player != null) {
			mc.gui.hud.setOverlayMessage(Component.literal(msg).withStyle(on ? ChatFormatting.GREEN : ChatFormatting.GRAY), false);
		}
	}
}
