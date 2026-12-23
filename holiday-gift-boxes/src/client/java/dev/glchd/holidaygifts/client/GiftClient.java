package dev.glchd.holidaygifts.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import dev.glchd.holidaygifts.core.GiftConfig;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelExtractionEvents;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

public final class GiftClient implements ClientModInitializer {
	public static final String MOD_ID = "holiday_gift_boxes";
	public static final org.slf4j.Logger LOGGER = org.slf4j.LoggerFactory.getLogger("Holiday Gift Boxes");
	private static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(Identifier.fromNamespaceAndPath(MOD_ID, "main"));
	public static @Nullable KeyMapping OPEN;

	private static final SuggestionProvider<FabricClientCommandSource> PRESET_SUGGESTIONS = (ctx, builder) -> {
		for (String k : GiftConfig.PRESET_KEYS) {
			builder.suggest(k);
		}
		return builder.buildFuture();
	};

	@Override
	public void onInitializeClient() {
		GiftConfigStore.load();
		// Unbound by default so it never clashes with another mod.
		OPEN = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.holiday_gift_boxes.open", InputConstants.UNKNOWN.getValue(), CATEGORY));
		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			while (OPEN.consumeClick()) {
				if (mc.gui.screen() == null) {
					mc.gui.setScreen(new GiftSettingsScreen(null));
				}
			}
			try {
				GiftBoxRenderer.tick(mc);
			} catch (Throwable t) {
				LOGGER.debug("Gift tick failed: {}", t.toString());
			}
		});
		LevelExtractionEvents.END_EXTRACTION.register(context -> {
			try {
				GiftBoxRenderer.render();
			} catch (Throwable t) {
				LOGGER.warn("Gift render failed: {}", t.toString());
			}
		});
		ClientCommandRegistrationCallback.EVENT.register((dispatcher, ctx) -> dispatcher.register(ClientCommands.literal("holidaygifts")
			.executes(c -> open())
			.then(ClientCommands.literal("toggle").executes(c -> {
				GiftConfig cfg = GiftConfigStore.get();
				cfg.enabled = !cfg.enabled;
				GiftConfigStore.save();
				say("Holiday Gift Boxes: " + (cfg.enabled ? "On" : "Off"));
				return 1;
			}))
			.then(ClientCommands.literal("sparkles").executes(c -> {
				GiftConfig cfg = GiftConfigStore.get();
				cfg.sparkles = !cfg.sparkles;
				GiftConfigStore.save();
				say("Sparkles when opening: " + (cfg.sparkles ? "On" : "Off"));
				return 1;
			}))
			.then(ClientCommands.literal("preset")
				.then(ClientCommands.argument("name", StringArgumentType.word()).suggests(PRESET_SUGGESTIONS).executes(GiftClient::preset)))
			.then(ClientCommands.literal("settings").executes(c -> open()))));
		LOGGER.info("Holiday Gift Boxes ready: /holidaygifts, Mod Hub, Mod Menu.");
	}

	private static int preset(CommandContext<FabricClientCommandSource> c) {
		String name = StringArgumentType.getString(c, "name");
		int p = GiftConfig.findPreset(name);
		if (p < 0) {
			say("Unknown preset '" + name + "'. Try classic, pine, icy or rainbow.");
			return 0;
		}
		GiftConfig cfg = GiftConfigStore.get();
		cfg.preset = p;
		GiftConfigStore.save();
		say("Gift colors: " + GiftConfig.PRESETS[p]);
		return 1;
	}

	private static int open() {
		Minecraft mc = Minecraft.getInstance();
		mc.execute(() -> mc.gui.setScreen(new GiftSettingsScreen(null)));
		return 1;
	}

	private static void say(String msg) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player != null) {
			mc.player.sendSystemMessage(Component.literal("[Gift Boxes] " + msg));
		}
	}
}
