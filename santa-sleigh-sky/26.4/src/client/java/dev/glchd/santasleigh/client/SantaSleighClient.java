package dev.glchd.santasleigh.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import dev.glchd.santasleigh.core.SleighConfig;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

public final class SantaSleighClient implements ClientModInitializer {
	public static final String MOD_ID = "santasleigh";
	public static final org.slf4j.Logger LOGGER = org.slf4j.LoggerFactory.getLogger("Santa Sleigh Sky");
	private static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(Identifier.fromNamespaceAndPath(MOD_ID, "main"));
	public static @Nullable KeyMapping OPEN;
	public static @Nullable KeyMapping FLY;

	@Override
	public void onInitializeClient() {
		SleighStore.load();
		// Unbound by default so they never clash with another mod.
		OPEN = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.santasleigh.open", InputConstants.UNKNOWN.getValue(), CATEGORY));
		FLY = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.santasleigh.fly", InputConstants.UNKNOWN.getValue(), CATEGORY));
		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			while (OPEN.consumeClick()) {
				if (mc.gui.screen() == null) {
					mc.gui.setScreen(new SleighScreen(null));
				}
			}
			while (FLY.consumeClick()) {
				SleighCommands.say(SleighRenderer.flyNow(mc));
			}
			SleighRenderer.tick(mc);
		});
		// Solid 3D sleigh + reindeer submitted in the opaque entity pass for proper depth testing
		LevelRenderEvents.COLLECT_SUBMITS.register(context -> {
			try {
				SleighRenderer.submitSolid(Minecraft.getInstance(), context.poseStack(), context.submitNodeCollector(), context.levelState());
			} catch (Throwable t) {
				LOGGER.warn("Sleigh submit failed: {}", t.toString());
			}
		});
		ClientCommandRegistrationCallback.EVENT.register((dispatcher, ctx) -> dispatcher.register(SleighCommands.command("santasleigh")));
		LOGGER.info("Santa Sleigh Sky ready: /santasleigh opens settings, /santasleigh fly sends Santa across the sky.");
	}

}
