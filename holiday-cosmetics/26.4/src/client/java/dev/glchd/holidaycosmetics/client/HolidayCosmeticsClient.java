package dev.glchd.holidaycosmetics.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import dev.glchd.holidaycosmetics.core.CosmeticMath;
import dev.glchd.holidaycosmetics.core.CosmeticsConfig;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelExtractionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

public final class HolidayCosmeticsClient implements ClientModInitializer {
	public static final String MOD_ID = "holiday_cosmetics";
	public static final org.slf4j.Logger LOGGER = org.slf4j.LoggerFactory.getLogger("Holiday Cosmetics");
	private static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(Identifier.fromNamespaceAndPath(MOD_ID, "main"));
	public static @Nullable KeyMapping OPEN;

	@Override
	public void onInitializeClient() {
		CosmeticsStore.load();
		// Unbound by default so it never clashes with another mod.
		OPEN = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.holiday_cosmetics.open", InputConstants.UNKNOWN.getValue(), CATEGORY));
		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			while (OPEN.consumeClick()) {
				if (mc.gui.screen() == null) {
					mc.gui.setScreen(new CosmeticsScreen(null));
				}
			}
			try {
				SnowflakeTrail.tick(mc);
			} catch (Throwable t) {
				LOGGER.debug("Trail tick failed: {}", t.toString());
			}
		});
		// Solid 3D cosmetics submitted in the opaque entity pass for proper depth-testing with the player model
		LevelRenderEvents.COLLECT_SUBMITS.register(context -> {
			try {
				CosmeticsRenderer.submitSolid(Minecraft.getInstance(), context.poseStack(), context.submitNodeCollector(), context.levelState());
			} catch (Throwable t) {
				LOGGER.warn("Cosmetic solid submit failed: {}", t.toString());
			}
		});
		// Glowing Frost Halo ring via Gizmos
		LevelExtractionEvents.END_EXTRACTION.register(context -> {
			try {
				CosmeticsRenderer.renderHalo(Minecraft.getInstance(), context.camera(), context.deltaTracker());
			} catch (Throwable t) {
				LOGGER.warn("Cosmetic halo render failed: {}", t.toString());
			}
		});
		ClientCommandRegistrationCallback.EVENT.register((dispatcher, ctx) -> {
			for (String name : new String[]{"cosmetics", "holidaycosmetics"}) {
				dispatcher.register(command(name));
			}
		});
		LOGGER.info("Holiday Cosmetics ready: /cosmetics or /holidaycosmetics, Mod Hub, Mod Menu.");
	}

	private static LiteralArgumentBuilder<FabricClientCommandSource> command(String name) {
		return ClientCommands.literal(name)
			.executes(c -> open())
			.then(ClientCommands.literal("toggle").executes(c -> {
				CosmeticsConfig cfg = CosmeticsStore.get();
				cfg.enabled = !cfg.enabled;
				CosmeticsStore.save();
				say("Holiday Cosmetics: " + (cfg.enabled ? "On" : "Off"));
				return 1;
			}))
			.then(ClientCommands.literal("trail").executes(c -> {
				CosmeticsConfig cfg = CosmeticsStore.get();
				cfg.snowTrail = !cfg.snowTrail;
				CosmeticsStore.save();
				say("Snowflake Trail: " + (cfg.snowTrail ? "On" : "Off") + (cfg.snowTrail && !cfg.enabled ? " (Holiday Cosmetics is off; /cosmetics toggle to turn it on)" : ""));
				return 1;
			}))
			.then(ClientCommands.literal("preset")
				.then(ClientCommands.argument("name", StringArgumentType.word())
					.suggests((c, b) -> {
						for (String p : CosmeticMath.PRESETS) {
							b.suggest(p);
						}
						return b.buildFuture();
					})
					.executes(c -> {
						String preset = StringArgumentType.getString(c, "name");
						CosmeticsConfig cfg = CosmeticsStore.get();
						if (!cfg.applyPreset(preset)) {
							say("Unknown preset '" + preset + "'. Try: santa, reindeer, angel, all, off");
							return 0;
						}
						CosmeticsStore.save();
						say("Preset " + preset.toLowerCase(java.util.Locale.ROOT) + ": " + CosmeticMath.describe(cfg.mask()));
						return 1;
					}))
				.executes(c -> {
					say("Usage: /cosmetics preset <santa|reindeer|angel|all|off>");
					return 0;
				}));
	}

	private static int open() {
		Minecraft mc = Minecraft.getInstance();
		mc.execute(() -> mc.gui.setScreen(new CosmeticsScreen(null)));
		return 1;
	}

	private static void say(String msg) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player != null) {
			mc.player.sendSystemMessage(Component.literal("[Cosmetics] " + msg));
		}
	}
}
