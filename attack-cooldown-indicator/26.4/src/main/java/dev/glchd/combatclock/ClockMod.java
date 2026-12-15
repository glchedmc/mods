package dev.glchd.combatclock;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class ClockMod implements ClientModInitializer {
	public static final String MOD_ID = "combat_clock";
	public static final Logger LOGGER = LoggerFactory.getLogger("CombatClock");
	private static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(Identifier.fromNamespaceAndPath(MOD_ID, "main"));
	public static KeyMapping TOGGLE;

	/** Set by HudMixin while the vanilla HUD is drawing the crosshair or hotbar. */
	public static boolean hidingVanillaIndicator;

	private static boolean wasReady = true;
	private static int readyFlashTicks;

	@Override
	public void onInitializeClient() {
		ClockConfig.load();
		TOGGLE = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.combat_clock.toggle", InputConstants.KEY_END, CATEGORY));
		HudElementRegistry.addLast(Identifier.fromNamespaceAndPath(MOD_ID, "hud"), ClockHud::render);
		ClientTickEvents.END_CLIENT_TICK.register(ClockMod::onTick);
		LOGGER.info("Attack Cooldown Indicator ready. Toggle with End; settings in Mod Hub (F8).");
	}

	public static int readyFlashTicks() {
		return readyFlashTicks;
	}

	public static boolean shouldHideVanillaIndicator() {
		ClockConfig cfg = ClockConfig.get();
		return cfg.enabled && cfg.hideVanilla;
	}

	private static void onTick(Minecraft mc) {
		if (mc.gui.screen() == null) {
			while (TOGGLE.consumeClick()) {
				ClockConfig cfg = ClockConfig.get();
				cfg.enabled = !cfg.enabled;
				ClockConfig.save();
				say(mc, "Attack Cooldown Indicator: " + (cfg.enabled ? "ON" : "OFF"), cfg.enabled);
			}
		} else {
			while (TOGGLE.consumeClick()) {
			}
		}

		if (readyFlashTicks > 0) {
			readyFlashTicks--;
		}

		if (mc.player == null || mc.level == null || !ClockConfig.get().enabled) {
			wasReady = true;
			return;
		}

		float scale = mc.player.getAttackStrengthScale(0.0F);
		boolean ready = scale >= 1.0F;
		if (ready && !wasReady) {
			readyFlashTicks = 12;
			if (ClockConfig.get().readySound && mc.gui.screen() == null && !mc.gui.hud.isHidden()) {
				mc.getSoundManager().play(SimpleSoundInstance.forUI(net.minecraft.core.Holder.direct(SoundEvents.EXPERIENCE_ORB_PICKUP), 1.8F, 0.18F));
			}
		}
		wasReady = ready;
	}

	private static void say(Minecraft mc, String msg, boolean on) {
		if (mc.player != null) {
			mc.gui.hud.setOverlayMessage(Component.literal(msg).withStyle(on ? ChatFormatting.GREEN : ChatFormatting.GRAY), false);
		}
	}
}
