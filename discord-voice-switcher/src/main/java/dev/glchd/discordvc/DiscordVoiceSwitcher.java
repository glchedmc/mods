package dev.glchd.discordvc;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.brigadier.arguments.StringArgumentType;
import dev.glchd.discordvc.core.Ducking;
import dev.glchd.discordvc.core.DvcConfig;
import dev.glchd.discordvc.core.MicMode;
import dev.glchd.discordvc.core.SwitchMachine;
import dev.glchd.discordvc.discord.DiscordRpc;
import java.nio.file.Path;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class DiscordVoiceSwitcher implements ClientModInitializer {
	public static final String MOD_ID = "discordvc";
	public static final Logger LOGGER = LoggerFactory.getLogger("Discord Voice Chat Switcher");
	private static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(Identifier.fromNamespaceAndPath(MOD_ID, "main"));

	public static KeyMapping CYCLE;
	public static KeyMapping HOLD;
	public static KeyMapping DISCORD_ONLY;
	public static KeyMapping VC_ONLY;
	public static KeyMapping QUICK_MUTE;
	public static KeyMapping MENU;

	private static DvcConfig CONFIG;
	private static Path configPath;
	private static final SwitchMachine MACHINE = new SwitchMachine();
	private static DiscordRpc RPC;
	private static DiscordControl DISCORD;
	public static final MicMonitor MIC_MONITOR = new MicMonitor();
	private static final Ducking DUCK_DISCORD = new Ducking();
	private static final Ducking DUCK_SVC = new Ducking();
	private static volatile float svcDuck = 1f;
	private static boolean applied;
	private static boolean wasEnabled = true;
	private static boolean holdWasDown;

	public static DvcConfig config() {
		return CONFIG;
	}

	public static DiscordRpc rpc() {
		return RPC;
	}

	public static DiscordControl discord() {
		return DISCORD;
	}

	public static SwitchMachine machine() {
		return MACHINE;
	}

	public static MicMode mode() {
		return MACHINE.mode();
	}

	/** Used by the SVC plugin from the audio thread. */
	public static boolean vcMicLive() {
		DvcConfig c = CONFIG;
		return c == null || !c.enabled || MACHINE.mode().vcLive;
	}

	public static float svcDuckGain() {
		return svcDuck;
	}

	public static Path configPath() {
		return FabricLoader.getInstance().getConfigDir().resolve("discord-voice-switcher.json");
	}

	public static void save() {
		if (CONFIG != null) {
			CONFIG.lastMode = MACHINE.mode().name();
			DvcConfig.save(configPath, CONFIG, LOGGER::warn);
		}
	}

	@Override
	public void onInitializeClient() {
		configPath = configPath();
		CONFIG = DvcConfig.load(configPath, LOGGER::warn);
		MACHINE.set(MicMode.parse(CONFIG.rememberMode ? CONFIG.lastMode : CONFIG.startMode, MicMode.BOTH));
		RPC = new DiscordRpc(() -> CONFIG, DiscordVoiceSwitcher::save, LOGGER::info);
		DISCORD = new DiscordControl(RPC);
		RPC.start();
		if (CONFIG.micMeter) {
			MIC_MONITOR.start();
		}

		CYCLE = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.discordvc.cycle", InputConstants.KEY_V, CATEGORY));
		HOLD = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.discordvc.push_to_switch", InputConstants.UNKNOWN.getValue(), CATEGORY));
		DISCORD_ONLY = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.discordvc.discord_only", InputConstants.UNKNOWN.getValue(), CATEGORY));
		VC_ONLY = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.discordvc.vc_only", InputConstants.UNKNOWN.getValue(), CATEGORY));
		QUICK_MUTE = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.discordvc.quick_mute", InputConstants.UNKNOWN.getValue(), CATEGORY));
		MENU = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.discordvc.menu", InputConstants.UNKNOWN.getValue(), CATEGORY));

		ClientTickEvents.END_CLIENT_TICK.register(DiscordVoiceSwitcher::onTick);
		HudElementRegistry.addLast(Identifier.fromNamespaceAndPath(MOD_ID, "hud"), SwitcherHud::render);
		ClientLifecycleEvents.CLIENT_STOPPING.register(mc -> {
			save();
			SvcBridge.release();
			RPC.stop();
			MIC_MONITOR.stop();
		});

		ClientCommandRegistrationCallback.EVENT.register((dispatcher, ctx) -> {
			for (String name : new String[]{"discordvc", "dvc"}) {
				dispatcher.register(ClientCommands.literal(name)
					.executes(c -> open())
					.then(ClientCommands.literal("switch").executes(c -> {
						cycle(Minecraft.getInstance());
						return 1;
					}))
					.then(ClientCommands.literal("discord").executes(c -> setMode(Minecraft.getInstance(), MicMode.DISCORD)))
					.then(ClientCommands.literal("vc").executes(c -> setMode(Minecraft.getInstance(), MicMode.VOICE_CHAT)))
					.then(ClientCommands.literal("both").executes(c -> setMode(Minecraft.getInstance(), MicMode.BOTH)))
					.then(ClientCommands.literal("mute").executes(c -> setMode(Minecraft.getInstance(), MicMode.MUTED)))
					.then(ClientCommands.literal("mode").then(ClientCommands.argument("mode", StringArgumentType.word()).executes(c -> {
						MicMode m = MicMode.parse(StringArgumentType.getString(c, "mode"), null);
						if (m == null) {
							c.getSource().sendFeedback(Component.literal("[Discord VC] Use discord, vc, both or muted"));
							return 0;
						}
						return setMode(Minecraft.getInstance(), m);
					})))
					.then(ClientCommands.literal("status").executes(c -> status(c.getSource()))));
			}
		});
		LOGGER.info("Discord Voice Chat Switcher ready. Switch mic: V. Settings: /discordvc or /dvc. {}", SvcBridge.installed() ? "Simple Voice Chat " + SvcBridge.version() + " found." : "Simple Voice Chat not installed (Discord switching still works).");
	}

	private static int open() {
		Minecraft mc = Minecraft.getInstance();
		mc.execute(() -> mc.gui.setScreen(new SwitcherScreen(null)));
		return 1;
	}

	private static int setMode(Minecraft mc, MicMode m) {
		set(mc, m);
		return 1;
	}

	private static int status(FabricClientCommandSource src) {
		src.sendFeedback(Component.literal("[Discord VC] Mic: " + MACHINE.mode().label + " | Discord: " + RPC.statusText() + " | " + SvcBridge.status()));
		return 1;
	}

	private static void onTick(Minecraft mc) {
		try {
			boolean screen = mc.gui.screen() != null;
			while (CYCLE.consumeClick()) {
				if (!screen) {
					cycle(mc);
				}
			}
			while (DISCORD_ONLY.consumeClick()) {
				if (!screen) {
					set(mc, MicMode.DISCORD);
				}
			}
			while (VC_ONLY.consumeClick()) {
				if (!screen) {
					set(mc, MicMode.VOICE_CHAT);
				}
			}
			while (QUICK_MUTE.consumeClick()) {
				if (!screen) {
					quickMute(mc);
				}
			}
			while (MENU.consumeClick()) {
				if (!screen) {
					mc.gui.setScreen(new SwitcherScreen(null));
				}
			}
			boolean hold = !screen && HOLD.isDown();
			if (hold && !holdWasDown) {
				MicMode target = CONFIG.holdTarget.equals("AUTO") ? null : MicMode.parse(CONFIG.holdTarget, null);
				MACHINE.holdStart(target);
				announce(mc);
			} else if (!hold && holdWasDown) {
				MACHINE.holdEnd();
				announce(mc);
			}
			holdWasDown = hold;
			tickLogic(mc);
		} catch (Exception e) {
			LOGGER.debug("tick failed: {}", e.toString());
		}
	}

	private static void tickLogic(Minecraft mc) {
		DvcConfig c = CONFIG;
		RPC.poll();
		if (c.micMeter && !MIC_MONITOR.running()) {
			MIC_MONITOR.start();
		} else if (!c.micMeter && MIC_MONITOR.running()) {
			MIC_MONITOR.stop();
		}
		if (!c.enabled) {
			if (wasEnabled) {
				SvcBridge.release();
				wasEnabled = false;
				applied = false;
			}
			svcDuck = 1f;
			return;
		}
		wasEnabled = true;
		MicMode m = MACHINE.mode();
		// re-apply every tick cheaply; the control classes skip no-op changes
		DISCORD.applyMic(c, m.discordLive);
		SvcBridge.applyMic(m.vcLive);
		applied = true;

		long now = System.currentTimeMillis();
		if (SvcBridge.svcTalking()) {
			DUCK_DISCORD.markActive(now);
		}
		if (RPC.anyoneSpeaking()) {
			DUCK_SVC.markActive(now);
		}
		float gd = DUCK_DISCORD.gain(now, c.duckDiscordOnVc, c.duckAmount, c.duckHoldMs);
		svcDuck = DUCK_SVC.gain(now, c.duckVcOnDiscord, c.duckAmount, c.duckHoldMs);
		DISCORD.applyOutput(c, c.discordOutputVolume, gd);
	}

	public static void cycle(Minecraft mc) {
		MicMode next = MACHINE.mode().next();
		if (!CONFIG.cycleIncludesMuted && next == MicMode.MUTED) {
			next = next.next();
		}
		MACHINE.set(next);
		changed(mc);
	}

	public static void set(Minecraft mc, MicMode m) {
		MACHINE.set(m);
		changed(mc);
	}

	public static void quickMute(Minecraft mc) {
		MACHINE.quickMute();
		changed(mc);
	}

	private static void changed(Minecraft mc) {
		DISCORD.resetTracking();
		save();
		announce(mc);
		tickLogic(mc);
	}

	private static void announce(Minecraft mc) {
		if (CONFIG.switchMessage && mc.player != null) {
			MicMode m = MACHINE.mode();
			mc.gui.hud.setOverlayMessage(Component.literal("Mic: " + m.label).withColor(m.color & 0xFFFFFF), false);
		}
	}

	public static boolean appliedOnce() {
		return applied;
	}
}
