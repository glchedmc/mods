package dev.glchd.festivemobhats.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.brigadier.arguments.StringArgumentType;
import dev.glchd.festivemobhats.core.MobHatsConfig;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

public final class FestiveMobHatsClient implements ClientModInitializer {
	public static final String MOD_ID = "festivemobhats";
	public static final org.slf4j.Logger LOGGER = org.slf4j.LoggerFactory.getLogger("Festive Mob Hats");
	private static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(Identifier.fromNamespaceAndPath(MOD_ID, "main"));
	public static @Nullable KeyMapping OPEN;

	@Override
	public void onInitializeClient() {
		MobHatsStore.load();
		// Unbound by default so it never clashes with another mod.
		OPEN = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.festivemobhats.open", InputConstants.UNKNOWN.getValue(), CATEGORY));
		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			while (OPEN.consumeClick()) {
				if (mc.gui.screen() == null) {
					mc.gui.setScreen(new MobHatsScreen(null));
				}
			}
		});
		// Solid 3D hats submitted in the opaque entity pass for proper depth-testing
		LevelRenderEvents.COLLECT_SUBMITS.register(context -> {
			try {
				MobHatsRenderer.submitSolid(Minecraft.getInstance(), context.poseStack(), context.submitNodeCollector(), context.levelState());
			} catch (Throwable t) {
				LOGGER.warn("Hat submit failed: {}", t.toString());
			}
		});
		ClientCommandRegistrationCallback.EVENT.register((dispatcher, ctx) -> dispatcher.register(ClientCommands.literal("mobhats")
			.executes(c -> open())
			.then(ClientCommands.literal("toggle").executes(c -> {
				MobHatsConfig cfg = MobHatsStore.get();
				cfg.enabled = !cfg.enabled;
				MobHatsStore.save();
				say("Festive Mob Hats: " + (cfg.enabled ? "On" : "Off"));
				return 1;
			}))
			.then(ClientCommands.literal("style")
				.then(ClientCommands.argument("style", StringArgumentType.word())
					.suggests((c, b) -> {
						for (String p : new String[]{"mixed", "santa", "elf", "antlers"}) {
							b.suggest(p);
						}
						return b.buildFuture();
					})
					.executes(c -> {
						MobHatsConfig cfg = MobHatsStore.get();
						cfg.hatStyle = MobHatsConfig.HatStyle.parse(StringArgumentType.getString(c, "style"));
						MobHatsStore.save();
						say("Hat style: " + cfg.hatStyle.label);
						return 1;
					})))));
		LOGGER.info("Festive Mob Hats ready: /mobhats, Mod Hub, Mod Menu.");
	}

	private static int open() {
		Minecraft mc = Minecraft.getInstance();
		mc.execute(() -> mc.gui.setScreen(new MobHatsScreen(null)));
		return 1;
	}

	private static void say(String msg) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player != null) {
			mc.player.sendSystemMessage(Component.literal("[Mob Hats] " + msg));
		}
	}
}
