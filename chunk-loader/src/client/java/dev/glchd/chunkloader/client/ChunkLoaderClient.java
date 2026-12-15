package dev.glchd.chunkloader.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.glchd.chunkloader.ChunkLoaderMod;
import dev.glchd.chunkloader.net.Payloads;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;

public class ChunkLoaderClient implements ClientModInitializer {
	private static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(Identifier.fromNamespaceAndPath(ChunkLoaderMod.MOD_ID, "main"));
	public static KeyMapping MENU;
	private static int tick;
	private static String lastDimension = "";

	@Override
	public void onInitializeClient() {
		ClientCfg.load();
		// Left arrow: nothing else in GLCHD's mods or vanilla uses it. Rebind in Options > Controls.
		MENU = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.chunk_loader.menu", InputConstants.KEY_LEFT, CATEGORY));
		ClientPlayNetworking.registerGlobalReceiver(Payloads.State.TYPE, (payload, ctx) -> Link.receive(payload));
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> Link.reset());
		ClientTickEvents.END_CLIENT_TICK.register(ChunkLoaderClient::onTick);
		LevelRenderEvents.BEFORE_GIZMOS.register(ctx -> Outline.emit());
		ChunkLoaderMod.LOGGER.info("Chunk Loader client ready. Menu key: Left arrow (also Mod Hub F8 and Mod Menu).");
	}

	private static void onTick(Minecraft mc) {
		boolean enabled = ClientCfg.get().enabled;
		if (mc.gui.screen() == null) {
			while (MENU.consumeClick()) {
				if (enabled && mc.level != null) {
					mc.gui.setScreen(new ChunkLoaderScreen(null));
				}
			}
		} else {
			while (MENU.consumeClick()) {
			}
		}
		if (mc.level == null || mc.player == null) {
			lastDimension = "";
			return;
		}
		String dim = mc.level.dimension().identifier().toString();
		boolean changed = !dim.equals(lastDimension);
		lastDimension = dim;
		// the outline needs a fresh list even while the menu is closed
		if (enabled && ClientCfg.get().outline && (changed || ++tick % 40 == 0) && Link.mode() != Link.Mode.NONE) {
			Link.refresh();
		}
	}
}
