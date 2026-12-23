package dev.glchd.christmascountdown.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.glchd.christmascountdown.core.CountdownConfig;
import dev.glchd.christmascountdown.core.CountdownMath;
import java.time.LocalDate;
import java.time.LocalDateTime;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.toasts.SystemToast;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class ChristmasCountdownClient implements ClientModInitializer {
	public static final String MOD_ID = "christmascountdown";
	public static final Logger LOGGER = LoggerFactory.getLogger("Christmas Countdown HUD");
	private static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(Identifier.fromNamespaceAndPath(MOD_ID, "main"));
	public static KeyMapping SETTINGS;
	private static CountdownConfig config;

	/** Ticks left in the celebration burst animation (0 = idle). */
	public static int burstTicks;
	public static final int BURST_LENGTH = 90;
	private static int joinDelay = -1;
	private static int chimeStep = -1;

	public static CountdownConfig config() {
		if (config == null) {
			config = CountdownConfig.load(file());
		}
		return config;
	}

	private static java.nio.file.Path file() {
		return FabricLoader.getInstance().getConfigDir().resolve("christmascountdown.json");
	}

	public static void saveConfig() {
		try {
			config().save(file());
		} catch (Exception e) {
			LOGGER.warn("Could not save config/christmascountdown.json", e);
		}
	}

	@Override
	public void onInitializeClient() {
		config();
		SETTINGS = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.christmascountdown.settings", InputConstants.UNKNOWN.getValue(), CATEGORY));
		HudElementRegistry.addLast(Identifier.fromNamespaceAndPath(MOD_ID, "hud"), CountdownHud::render);
		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			while (SETTINGS.consumeClick()) {
				if (mc.gui.screen() == null) {
					mc.gui.setScreen(new SettingsScreen(null));
				}
			}
			try {
				tick(mc);
			} catch (Exception e) {
				LOGGER.debug("Tick failed: {}", e.toString());
			}
		});
		ClientPlayConnectionEvents.JOIN.register((handler, sender, mc) -> joinDelay = 40);
		ClientPlayConnectionEvents.DISCONNECT.register((handler, mc) -> {
			joinDelay = -1;
			burstTicks = 0;
			saveConfig();
		});
		ClientLifecycleEvents.CLIENT_STOPPING.register(mc -> saveConfig());
		ClientCommandRegistrationCallback.EVENT.register((dispatcher, ctx) -> dispatcher.register(ClientCommands.literal("xmascountdown")
			.executes(c -> open())
			.then(ClientCommands.literal("burst").executes(c -> {
				celebrate(Minecraft.getInstance(), false);
				return 1;
			}))
			.then(ClientCommands.literal("toggle").executes(c -> {
				CountdownConfig cfg = config();
				cfg.hudEnabled = !cfg.hudEnabled;
				saveConfig();
				c.getSource().sendFeedback(Component.literal("Christmas Countdown HUD " + (cfg.hudEnabled ? "shown" : "hidden")));
				return 1;
			}))));
		LOGGER.info("Christmas Countdown HUD ready. /xmascountdown opens settings.");
	}

	private static void tick(Minecraft mc) {
		if (burstTicks > 0) {
			burstTicks--;
		}
		if (chimeStep >= 0) {
			chime(chimeStep++);
			if (chimeStep > 2) {
				chimeStep = -1;
			}
		}
		if (joinDelay >= 0 && mc.level != null && mc.player != null) {
			if (joinDelay-- == 0) {
				joinDelay = -1;
				CountdownConfig c = config();
				LocalDate today = LocalDate.now();
				if (c.enabled && c.burstDue(today)) {
					c.markBurst(today);
					saveConfig();
					celebrate(mc, true);
				}
			}
		}
	}

	private static void chime(int step) {
		if (!config().chime) {
			return;
		}
		float[] pitches = {1.0f, 1.26f, 1.5f};
		Ver.ui(SoundEvents.NOTE_BLOCK_BELL.value(), pitches[Math.min(step, 2)], 0.6f);
	}

	/** Plays the festive burst animation, greeting (chat + toast) and optional bell chime. */
	public static void celebrate(Minecraft mc, boolean daily) {
		burstTicks = BURST_LENGTH;
		chimeStep = 0;
		if (mc.player == null) {
			return;
		}
		String greeting = CountdownMath.greeting(LocalDateTime.now(), config().targetMode());
		mc.player.sendSystemMessage(Component.literal("\u2744 ").withStyle(ChatFormatting.AQUA)
			.append(Component.literal("[Christmas Countdown] ").withStyle(ChatFormatting.RED))
			.append(Component.literal(greeting).withStyle(ChatFormatting.GREEN)));
		try {
			SystemToast.addOrUpdate(mc.gui.toastManager(), SystemToast.SystemToastId.PERIODIC_NOTIFICATION,
				Component.literal("\u2744 Christmas Countdown"), Component.literal(greeting));
		} catch (Exception e) {
			LOGGER.debug("Toast failed: {}", e.toString());
		}
	}

	/** Starts only the animation (used by the Test Celebration button, which closes the screen first). */
	public static void testCelebration() {
		Minecraft mc = Minecraft.getInstance();
		mc.gui.setScreen(null);
		celebrate(mc, false);
	}

	private static int open() {
		Minecraft mc = Minecraft.getInstance();
		mc.execute(() -> mc.gui.setScreen(new SettingsScreen(null)));
		return 1;
	}
}
