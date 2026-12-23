package dev.glchd.spotifyvc.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import dev.glchd.spotifyvc.core.AudioHub;
import dev.glchd.spotifyvc.core.SpotifyBridge;
import dev.glchd.spotifyvc.core.SpotifyParse;
import dev.glchd.spotifyvc.core.SvcConfig;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class SpotifyVoiceChatClient implements ClientModInitializer {
	public static final String MOD_ID = "spotify_voice_chat";
	public static final Logger LOGGER = LoggerFactory.getLogger("Spotify Voice Chat");
	private static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(Identifier.fromNamespaceAndPath(MOD_ID, "main"));
	public static @Nullable KeyMapping OPEN;

	private static volatile AudioHub HUB;
	private static volatile SpotifyBridge SPOTIFY;
	private static String lastDevice = null;
	private static boolean lastWantCapture;

	public static AudioHub hub() {
		return HUB;
	}

	public static SpotifyBridge spotify() {
		return SPOTIFY;
	}

	@Override
	public void onInitializeClient() {
		SpotifyConfig.load();
		HUB = new AudioHub(SpotifyConfig::get, () -> SPOTIFY != null && SPOTIFY.pausedKnown(), msg -> LOGGER.info(msg));
		SPOTIFY = new SpotifyBridge(SpotifyConfig::get, SpotifyConfig::save, msg -> LOGGER.info(msg));
		OPEN = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.spotify_voice_chat.open", InputConstants.UNKNOWN.getValue(), CATEGORY));
		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			while (OPEN.consumeClick()) {
				if (mc.gui.screen() == null) {
					mc.gui.setScreen(new SpotifyScreen(null));
				}
			}
			try {
				tick(mc);
			} catch (Exception e) {
				LOGGER.debug("tick failed: {}", e.toString());
			}
		});
		HudElementRegistry.addLast(Identifier.fromNamespaceAndPath(MOD_ID, "hud"), SpotifyHud::render);
		ClientCommandRegistrationCallback.EVENT.register((dispatcher, ctx) -> {
			for (String name : new String[]{"spotifyvc", "svc"}) {
				dispatcher.register(ClientCommands.literal(name)
					.executes(c -> open())
					.then(ClientCommands.literal("toggle").executes(c -> toggle(c.getSource())))
					.then(ClientCommands.literal("play").executes(c -> {
						SPOTIFY.play();
						say(c.getSource(), "Play");
						return 1;
					}))
					.then(ClientCommands.literal("pause").executes(c -> {
						SPOTIFY.pause();
						say(c.getSource(), "Pause");
						return 1;
					}))
					.then(ClientCommands.literal("next").executes(c -> {
						SPOTIFY.next();
						say(c.getSource(), "Next track");
						return 1;
					}))
					.then(ClientCommands.literal("prev").executes(c -> {
						SPOTIFY.previous();
						say(c.getSource(), "Previous track");
						return 1;
					}))
					.then(ClientCommands.literal("vol").then(ClientCommands.argument("percent", IntegerArgumentType.integer(0, 200)).executes(c -> {
						int v = IntegerArgumentType.getInteger(c, "percent");
						SpotifyConfig.get().musicVolume = v;
						SpotifyConfig.save();
						say(c.getSource(), "Music volume " + v + "%");
						return 1;
					})))
					.then(ClientCommands.literal("status").executes(c -> status(c.getSource()))));
			}
		});
	}

	private static void say(FabricClientCommandSource src, String msg) {
		src.sendFeedback(Component.literal("[Spotify VC] " + msg));
	}

	private static int open() {
		Minecraft mc = Minecraft.getInstance();
		mc.execute(() -> mc.gui.setScreen(new SpotifyScreen(null)));
		return 1;
	}

	public static boolean toggleBroadcast() {
		SvcConfig c = SpotifyConfig.get();
		c.broadcast = !c.broadcast;
		SpotifyConfig.save();
		return c.broadcast;
	}

	private static int toggle(FabricClientCommandSource src) {
		say(src, "Broadcast to voice chat " + (toggleBroadcast() ? "ON" : "OFF"));
		return 1;
	}

	private static int status(FabricClientCommandSource src) {
		SvcConfig c = SpotifyConfig.get();
		SpotifyParse.Track t = SPOTIFY.now;
		say(src, "Track: " + t.label() + (t.known ? (t.playing ? " (playing)" : " (paused)") : "") + " via " + SPOTIFY.backendLabel());
		String vc = SvcBridge.installed() ? (HUB.svcActive() ? "Simple Voice Chat: Connected" : "Simple Voice Chat: Connected (not in a voice chat server)") : "Simple Voice Chat: Not detected";
		say(src, vc + " | Broadcast " + (c.broadcast && c.enabled ? "ON" : "OFF") + (HUB.pauseReason.isEmpty() ? "" : " (" + HUB.pauseReason + ")"));
		String dev = HUB.capture.currentDevice();
		say(src, "Audio device: " + (dev.isEmpty() ? (c.audioDevice.isEmpty() ? "auto (none captured)" : c.audioDevice) : dev) + " - " + HUB.capture.status() + " | Mode: " + SvcConfig.MODES[c.broadcastMode] + " | Volume " + (int) c.musicVolume + "%");
		return 1;
	}

	private static void tick(Minecraft mc) {
		SvcConfig c = SpotifyConfig.get();
		SPOTIFY.tickPoll();
		boolean inWorld = mc.level != null;
		boolean want = inWorld && c.enabled && SvcBridge.installed();
		if (want != lastWantCapture || (want && !c.audioDevice.equals(lastDevice))) {
			lastWantCapture = want;
			lastDevice = c.audioDevice;
			if (want) {
				HUB.capture.start(c.audioDevice);
			} else {
				HUB.capture.stop();
				HUB.music.clear();
			}
		}
	}

	/** Restarts capture after the device setting changes. */
	public static void restartCapture() {
		lastDevice = null;
	}
}
