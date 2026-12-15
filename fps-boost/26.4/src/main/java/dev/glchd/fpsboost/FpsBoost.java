package dev.glchd.fpsboost;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class FpsBoost implements ClientModInitializer {
	public static final String MOD_ID = "fps_boost";
	public static final Logger LOGGER = LoggerFactory.getLogger("FpsBoost");
	private static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(Identifier.fromNamespaceAndPath(MOD_ID, "main"));
	public static KeyMapping MENU;
	public static KeyMapping OVERLAY;

	// counters the game test (and the menu's "status" rows) read
	public static long culledParticles, culledEntities, culledBlockEntities, hiddenWeatherFrames, cappedUnfocused, occludedEntities, occludedBlockEntities;
	/** Test hook: pretend the window is unfocused. */
	public static boolean testForceUnfocused;

	private static int secondTicks, powerTicks = 95;
	private static int lowSeconds, highSeconds;

	@Override
	public void onInitializeClient() {
		FpsConfig.load();
		MENU = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.fps_boost.menu", InputConstants.UNKNOWN.getValue(), CATEGORY));
		OVERLAY = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.fps_boost.overlay", InputConstants.KEY_0, CATEGORY));
		HudElementRegistry.addLast(Identifier.fromNamespaceAndPath(MOD_ID, "overlay"), FpsOverlay::render);
		ClientTickEvents.END_CLIENT_TICK.register(FpsBoost::onTick);
		net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents.CLIENT_STOPPING.register(mc -> MaxPower.shutdown());
		LOGGER.info("FPS Boost ready. Overlay: 0 , menu in Mod Hub (F8) or Mod Menu (menu key unbound by default).");
	}

	public static boolean on() {
		return FpsConfig.get().enabled;
	}

	public static boolean dynamicFpsLoaded() {
		return FabricLoader.getInstance().isModLoaded("dynamic_fps");
	}

	public static boolean sodiumLoaded() {
		return FabricLoader.getInstance().isModLoaded("sodium");
	}

	private static void onTick(Minecraft mc) {
		if (mc.gui.screen() == null) {
			while (MENU.consumeClick()) {
				mc.gui.setScreen(new FpsBoostScreen(null));
			}
			while (OVERLAY.consumeClick()) {
				FpsConfig c = FpsConfig.get();
				c.overlay = !c.overlay;
				if (c.overlay && !c.enabled) {
					c.enabled = true;
				}
				FpsConfig.save();
				say(mc, "FPS overlay: " + (c.overlay ? "ON" : "OFF"), c.overlay);
			}
		} else {
			while (MENU.consumeClick()) {
			}
			while (OVERLAY.consumeClick()) {
			}
		}
		if (++secondTicks >= 20) {
			secondTicks = 0;
			autoDistance(mc);
		}
		if (++powerTicks >= 100) {
			powerTicks = 0;
			MaxPower.sync();
		}
	}

	/** Once a second: lower render distance after 3 slow seconds, raise it back after 10 fast seconds. */
	private static void autoDistance(Minecraft mc) {
		FpsConfig c = FpsConfig.get();
		if (!c.enabled || !c.autoDistance || mc.level == null) {
			lowSeconds = highSeconds = 0;
			return;
		}
		int fps = mc.getFps();
		int rd = mc.options.renderDistance().get();
		if (fps < c.autoTarget) {
			highSeconds = 0;
			if (++lowSeconds >= 3 && rd > c.autoMin) {
				int nv = Math.max(c.autoMin, rd - 2);
				mc.options.renderDistance().set(nv);
				lowSeconds = 0;
				LOGGER.info("Auto distance: {} FPS < {} target, render distance {} -> {}", fps, c.autoTarget, rd, nv);
			}
		} else if (fps > c.autoTarget * 1.35) {
			lowSeconds = 0;
			if (++highSeconds >= 10 && rd < c.autoMax) {
				mc.options.renderDistance().set(rd + 1);
				highSeconds = 0;
				LOGGER.info("Auto distance: {} FPS, render distance {} -> {}", fps, rd, rd + 1);
			}
		} else {
			lowSeconds = highSeconds = 0;
		}
	}

	/** Called when auto distance is switched on/off from the menu. */
	public static void autoDistanceChanged(boolean on) {
		Minecraft mc = Minecraft.getInstance();
		FpsConfig c = FpsConfig.get();
		if (on) {
			c.autoMax = Math.max(c.autoMin, mc.options.renderDistance().get());
		} else if (mc.options.renderDistance().get() != c.autoMax) {
			mc.options.renderDistance().set(c.autoMax);
			mc.options.save();
		}
		lowSeconds = highSeconds = 0;
	}

	static void say(Minecraft mc, String msg, boolean good) {
		if (mc.player != null) {
			mc.gui.hud.setOverlayMessage(Component.literal(msg).withStyle(good ? ChatFormatting.GREEN : ChatFormatting.GRAY), false);
		}
	}
}
