package dev.glchd.fullchunkrender;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class FullChunkRender implements ClientModInitializer {
	public static final String MOD_ID = "full_chunk_render";
	public static final Logger LOGGER = LoggerFactory.getLogger("FullChunkRender");
	private static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(Identifier.fromNamespaceAndPath(MOD_ID, "main"));
	/** Default keys: see KEYS.md. Every comfortable key is used by another of the mods, so both start unbound. */
	public static final int DEFAULT_MENU_KEY = InputConstants.UNKNOWN.getValue();
	public static final int DEFAULT_STATUS_KEY = InputConstants.UNKNOWN.getValue();
	public static KeyMapping MENU;
	public static KeyMapping STATUS;
	private static int ticks;

	@Override
	public void onInitializeClient() {
		FcrConfig.load();
		MENU = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.full_chunk_render.menu", DEFAULT_MENU_KEY, CATEGORY));
		STATUS = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.full_chunk_render.status", DEFAULT_STATUS_KEY, CATEGORY));
		HudElementRegistry.addLast(Identifier.fromNamespaceAndPath(MOD_ID, "status"), StatusHud::render);
		ClientTickEvents.END_CLIENT_TICK.register(FullChunkRender::onTick);
		ClientPlayConnectionEvents.DISCONNECT.register((h, mc) -> {
			Stats.reset();
			Preload.reset();
		});
		LOGGER.info("Full Chunk Render ready ({} renderer). Menu in Mod Hub (F8) or Mod Menu.", sodiumLoaded() ? "Sodium" : "vanilla");
	}

	public static boolean on() {
		return FcrConfig.get().enabled;
	}

	public static boolean sodiumLoaded() {
		return FabricLoader.getInstance().isModLoaded("sodium");
	}

	public static boolean buildHiddenActive() {
		FcrConfig c = FcrConfig.get();
		return c.enabled && c.buildHidden;
	}

	private static void onTick(Minecraft mc) {
		if (mc.gui.screen() == null) {
			while (MENU.consumeClick()) {
				mc.gui.setScreen(new FcrScreen(null));
			}
			while (STATUS.consumeClick()) {
				FcrConfig c = FcrConfig.get();
				c.status = !c.status;
				FcrConfig.save();
				say(mc, "Chunk status: " + (c.status ? "ON" : "OFF"), c.status);
			}
		} else {
			while (MENU.consumeClick()) {
			}
			while (STATUS.consumeClick()) {
			}
		}
		ticks++;
		NearbySetting.sync(mc);
		if (ticks % 10 == 0) {
			Stats.scan(mc);
			if (FcrConfig.get().enabled && FcrConfig.get().repairMissing) {
				Backends.get().repair(Stats.pendingNodes());
			}
		}
		if (ticks % 20 == 0) {
			Preload.tick(mc);
		}
	}

	static void say(Minecraft mc, String msg, boolean good) {
		if (mc.player != null) {
			mc.gui.hud.setOverlayMessage(Component.literal(msg).withStyle(good ? ChatFormatting.GREEN : ChatFormatting.GRAY), false);
		}
	}
}
