package dev.glchd.winteraurora.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import dev.glchd.winteraurora.core.AuroraConfig;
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

public final class WinterAuroraClient implements ClientModInitializer {
	public static final String MOD_ID = "winter_sky_and_aurora";
	public static final org.slf4j.Logger LOGGER = org.slf4j.LoggerFactory.getLogger("Winter Sky and Aurora");
	private static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(Identifier.fromNamespaceAndPath(MOD_ID, "main"));
	public static @Nullable KeyMapping OPEN;

	private static final SuggestionProvider<FabricClientCommandSource> PALETTE_SUGGESTIONS = (ctx, builder) -> {
		for (String id : AuroraConfig.PALETTE_IDS) {
			builder.suggest(id);
		}
		return builder.buildFuture();
	};

	@Override
	public void onInitializeClient() {
		AuroraConfigStore.load();
		// Unbound by default so it never clashes with another mod.
		OPEN = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.winter_sky_and_aurora.open", InputConstants.UNKNOWN.getValue(), CATEGORY));
		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			while (OPEN.consumeClick()) {
				if (mc.gui.screen() == null) {
					mc.gui.setScreen(new AuroraSettingsScreen(null));
				}
			}
			try {
				BreathPuffs.tick(mc);
			} catch (Throwable t) {
				LOGGER.debug("Breath tick failed: {}", t.toString());
			}
		});
		LevelRenderEvents.COLLECT_SUBMITS.register(ctx -> {
			try {
				AuroraRenderer.submit(ctx.levelState(), ctx.poseStack(), ctx.submitNodeCollector());
			} catch (Throwable t) {
				LOGGER.debug("Aurora render failed: {}", t.toString());
			}
		});
		ClientCommandRegistrationCallback.EVENT.register((dispatcher, ctx) -> dispatcher.register(ClientCommands.literal("aurora")
			.executes(c -> open())
			.then(ClientCommands.literal("toggle").executes(c -> {
				AuroraConfig cfg = AuroraConfigStore.get();
				cfg.enabled = !cfg.enabled;
				AuroraConfigStore.save();
				say("Winter Sky and Aurora: " + onOff(cfg.enabled));
				return 1;
			}))
			.then(ClientCommands.literal("sky").executes(c -> {
				AuroraConfig cfg = AuroraConfigStore.get();
				cfg.aurora = !cfg.aurora;
				AuroraConfigStore.save();
				say("Aurora: " + onOff(cfg.aurora));
				return 1;
			}))
			.then(ClientCommands.literal("always").executes(c -> {
				AuroraConfig cfg = AuroraConfigStore.get();
				cfg.alwaysOn = !cfg.alwaysOn;
				AuroraConfigStore.save();
				say(cfg.alwaysOn ? "Aurora: always on (day and night)" : "Aurora: night only");
				return 1;
			}))
			.then(ClientCommands.literal("breath").executes(c -> {
				AuroraConfig cfg = AuroraConfigStore.get();
				cfg.breath = !cfg.breath;
				AuroraConfigStore.save();
				say("Frosty breath puffs: " + onOff(cfg.breath));
				return 1;
			}))
			.then(ClientCommands.literal("palette")
				.executes(c -> {
					AuroraConfig cfg = AuroraConfigStore.get();
					say("Palette: " + AuroraConfig.PALETTES[cfg.palette] + ". Choose emerald, holiday, arctic or custom.");
					return 1;
				})
				.then(ClientCommands.argument("name", StringArgumentType.word()).suggests(PALETTE_SUGGESTIONS).executes(c -> {
					String name = StringArgumentType.getString(c, "name");
					int idx = AuroraConfig.paletteIndex(name);
					if (idx < 0) {
						say("Unknown palette '" + name + "'. Choose emerald, holiday, arctic or custom.");
						return 0;
					}
					AuroraConfig cfg = AuroraConfigStore.get();
					cfg.palette = idx;
					AuroraConfigStore.save();
					say("Palette: " + AuroraConfig.PALETTES[idx]);
					return 1;
				})))));
		LOGGER.info("Winter Sky and Aurora ready: /aurora, Mod Hub, Mod Menu.");
	}

	private static String onOff(boolean b) {
		return b ? "On" : "Off";
	}

	private static int open() {
		Minecraft mc = Minecraft.getInstance();
		mc.execute(() -> mc.gui.setScreen(new AuroraSettingsScreen(null)));
		return 1;
	}

	private static void say(String msg) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player != null) {
			mc.player.sendSystemMessage(Component.literal("[Aurora] " + msg));
		}
	}
}
