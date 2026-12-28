package dev.glchd.replaystudio;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import dev.glchd.replaystudio.capture.Capture;
import dev.glchd.replaystudio.replay.PathRenderer;
import dev.glchd.replaystudio.replay.Playback;
import dev.glchd.replaystudio.replay.Recorder;
import dev.glchd.replaystudio.screen.ConfigScreen;
import dev.glchd.replaystudio.screen.GalleryScreen;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelExtractionEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.InteractionResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class ReplayStudio implements ClientModInitializer {
	/** Minecraft version this jar targets (written to Saturn sidecars). */
	public static final String MC_VERSION = "26.3";
	public static final String MOD_ID = "replaystudio";
	public static final Logger LOG = LoggerFactory.getLogger("Replay and Clip Studio");
	private static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(Identifier.fromNamespaceAndPath(MOD_ID, "main"));
	public static KeyMapping SAVE_CLIP, VIDEO, REPLAY, STUDIO, MARKER, SETTINGS, PHOTO, POV_NEXT, POV_PREV;

	private static KeyMapping key(String name, int code) {
		return KeyMappingHelper.registerKeyMapping(new KeyMapping("key.replaystudio." + name, code, CATEGORY));
	}

	@Override
	public void onInitializeClient() {
		Config.load();
		dev.glchd.replaystudio.social.Accounts.setGameDir(net.fabricmc.loader.api.FabricLoader.getInstance().getGameDir());
		dev.glchd.replaystudio.social.UploadQueue.setEnv(new dev.glchd.replaystudio.social.UploadQueue.Env() {
			public java.nio.file.Path gameDir() {
				return net.fabricmc.loader.api.FabricLoader.getInstance().getGameDir();
			}

			public String ffmpeg() {
				return Studio.ffmpeg();
			}
		});
		int none = InputConstants.UNKNOWN.getValue();
		// F6, F10, ' and [ are not bound by vanilla or by this author's other mods (OBS Control, Laptop, Phone, Mod Hub).
		SAVE_CLIP = key("save_clip", InputConstants.KEY_F6);
		VIDEO = key("video", InputConstants.KEY_F10);
		REPLAY = key("replay", InputConstants.KEY_APOSTROPHE);
		STUDIO = key("studio", InputConstants.KEY_LBRACKET);
		MARKER = key("marker", none);
		SETTINGS = key("settings", none);
		PHOTO = key("photo", InputConstants.KEY_F7);
		POV_NEXT = key("pov_next", none);
		POV_PREV = key("pov_prev", none);
		dev.glchd.replaystudio.audio.AudioCapture.start();
		HudElementRegistry.addLast(Identifier.fromNamespaceAndPath(MOD_ID, "hud"), Hud::render);
		LevelExtractionEvents.END_EXTRACTION.register(context -> {
			try {
				PathRenderer.render();
			} catch (Throwable t) {
				LOG.debug("Replay path render skipped: {}", t.toString());
			}
		});
		ClientTickEvents.END_CLIENT_TICK.register(ReplayStudio::onTick);
		ClientPlayConnectionEvents.JOIN.register((handler, sender, mc) -> Recorder.onJoin());
		ClientPlayConnectionEvents.DISCONNECT.register((handler, mc) -> {
			Recorder.stop("left the world");
			Capture.stopVideo();
			Playback.close();
		});
		ClientReceiveMessageEvents.GAME.register((message, overlay) -> AutoClips.onGameMessage(message));
		AttackEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
			if (level.isClientSide()) {
				AutoClips.onAttack(entity);
			}
			return InteractionResult.PASS;
		});
		ClientLifecycleEvents.CLIENT_STOPPING.register(mc -> {
			Recorder.stop("game closing");
			Capture.stopVideo();
		});
		ScreenEvents.AFTER_INIT.register(ReplayStudio::onScreenInit);
		ClientCommandRegistrationCallback.EVENT.register((dispatcher, ctx) -> {
			for (String name : new String[] {"replay", "replaystudio", "clipstudio"}) {
				dispatcher.register(buildCommand(name));
			}
		});
		Thread t = new Thread(Studio::probe, "Replay Studio ffmpeg probe");
		t.setDaemon(true);
		t.start();
		LOG.info("Replay and Clip Studio 1.4.1 ready. /replay, Save clip: F6, video: F10, replay: ', studio: [");
	}

	private static LiteralArgumentBuilder<FabricClientCommandSource> buildCommand(String name) {
		return ClientCommands.literal(name)
			.executes(c -> {
				Minecraft mc = Minecraft.getInstance();
				mc.execute(() -> mc.gui.setScreen(new GalleryScreen(null, 1)));
				return 1;
			})
			.then(ClientCommands.literal("start").executes(c -> {
				Minecraft.getInstance().execute(Recorder::start);
				return 1;
			}))
			.then(ClientCommands.literal("stop").executes(c -> {
				Minecraft.getInstance().execute(() -> {
					if (Recorder.recording()) Recorder.stop("stopped via /replay");
					else Hud.toast("Not recording a replay", Hud.WARN);
				});
				return 1;
			}))
			.then(ClientCommands.literal("pause").executes(c -> {
				Minecraft.getInstance().execute(Recorder::togglePause);
				return 1;
			}))
			.then(ClientCommands.literal("marker")
				.executes(c -> {
					Minecraft.getInstance().execute(Recorder::marker);
					return 1;
				})
				.then(ClientCommands.argument("label", StringArgumentType.greedyString()).executes(c -> {
					String lbl = StringArgumentType.getString(c, "label");
					Minecraft.getInstance().execute(() -> Recorder.marker(lbl));
					return 1;
				})))
			.then(ClientCommands.literal("viewer").executes(c -> {
				Minecraft.getInstance().execute(() -> Playback.openLatest(null, true));
				return 1;
			}))
			.then(ClientCommands.literal("editor").executes(c -> {
				Minecraft.getInstance().execute(() -> Playback.openLatest(null, false));
				return 1;
			}))
			.then(ClientCommands.literal("photo").executes(c -> {
				Minecraft.getInstance().execute(dev.glchd.replaystudio.capture.PhotoCapture::request);
				return 1;
			}))
			.then(ClientCommands.literal("clip").executes(c -> {
				Minecraft.getInstance().execute(() -> Capture.saveClip("", true));
				return 1;
			}))
			.then(ClientCommands.literal("pov")
				.executes(c -> {
					Minecraft.getInstance().execute(() -> dev.glchd.replaystudio.pov.PovCamera.cycle(1));
					return 1;
				})
				.then(ClientCommands.argument("preset", StringArgumentType.word()).executes(c -> {
					String id = StringArgumentType.getString(c, "preset");
					Minecraft.getInstance().execute(() -> dev.glchd.replaystudio.pov.PovCamera.set(dev.glchd.replaystudio.core.Pov.indexOf(id)));
					return 1;
				})))
			.then(ClientCommands.literal("publish").executes(c -> {
				Minecraft mc = Minecraft.getInstance();
				mc.execute(() -> mc.gui.setScreen(new dev.glchd.replaystudio.screen.GalleryScreen(null, 0)));
				return 1;
			}))
			.then(ClientCommands.literal("accounts").executes(c -> {
				Minecraft mc = Minecraft.getInstance();
				mc.execute(() -> mc.gui.setScreen(new dev.glchd.replaystudio.screen.AccountsScreen(null)));
				return 1;
			}))
			.then(ClientCommands.literal("settings").executes(c -> {
				Minecraft mc = Minecraft.getInstance();
				mc.execute(() -> mc.gui.setScreen(new ConfigScreen(null)));
				return 1;
			}));
	}

	private static int freeX(Screen screen, int startX, int y, int bw, int bh) {
		int x = startX;
		boolean moved = true;
		while (moved) {
			moved = false;
			for (GuiEventListener l : Screens.getWidgets(screen)) {
				if (l instanceof AbstractWidget o
					&& o.getX() < x + bw && o.getX() + o.getWidth() > x
					&& o.getY() < y + bh && o.getY() + o.getHeight() > y) {
					x = o.getX() + o.getWidth() + 4;
					moved = true;
				}
			}
		}
		return x;
	}

	private static void onScreenInit(Minecraft client, Screen screen, int w, int h) {
		Config cfg = Config.get();
		if (!cfg.enabled) {
			return;
		}
		if (screen instanceof PauseScreen && cfg.pauseMenuButtons && client.level != null && !Playback.active()) {
			int y = 4, bh = 20;
			int bw1 = 88;
			int x1 = freeX(screen, 4, y, bw1, bh);
			String recLabel = Recorder.recording() ? "■ Stop Replay" : "● Start Replay";
			Screens.getWidgets(screen).add(Button.builder(Component.literal(recLabel), b -> {
					Recorder.toggle();
					b.setMessage(Component.literal(Recorder.recording() ? "■ Stop Replay" : "● Start Replay"));
				})
				.bounds(x1, y, bw1, bh)
				.tooltip(Tooltip.create(Component.literal("Start or stop recording a replay (hotkey: ' or /replay start)")))
				.build());
			int bw2 = 82;
			int x2 = freeX(screen, x1 + bw1 + 4, y, bw2, bh);
			Screens.getWidgets(screen).add(Button.builder(Component.literal("Replay Studio"), b -> client.gui.setScreen(new GalleryScreen(screen, 1)))
				.bounds(x2, y, bw2, bh)
				.tooltip(Tooltip.create(Component.literal("Open your Replay Library, Viewer & Editor (hotkey: [ or /replay)")))
				.build());
		} else if (screen instanceof TitleScreen && cfg.titleMenuButton) {
			int y = 4, bw = 82, bh = 20;
			int x = freeX(screen, 4, y, bw, bh);
			Screens.getWidgets(screen).add(Button.builder(Component.literal("Replay Studio"), b -> client.gui.setScreen(new GalleryScreen(screen, 1)))
				.bounds(x, y, bw, bh)
				.tooltip(Tooltip.create(Component.literal("Browse your saved replays, clips and renders")))
				.build());
		}
	}

	private static void drain(KeyMapping k) {
		while (k.consumeClick()) {
		}
	}

	private static void onTick(Minecraft mc) {
		Config c = Config.get();
		KeyMapping[] all = {SAVE_CLIP, VIDEO, REPLAY, STUDIO, MARKER, SETTINGS, PHOTO, POV_NEXT, POV_PREV};
		if (!c.enabled) {
			for (KeyMapping k : all) drain(k);
			Recorder.stop("mod turned off");
			Capture.stopVideo();
			Capture.tickDisabled();
			return;
		}
		if (mc.gui.screen() == null) {
			while (SAVE_CLIP.consumeClick()) Capture.saveClip("", true);
			while (VIDEO.consumeClick()) Capture.toggleVideo();
			while (REPLAY.consumeClick()) Recorder.toggle();
			while (MARKER.consumeClick()) Recorder.marker();
			while (STUDIO.consumeClick()) mc.gui.setScreen(new GalleryScreen(null, 1));
			while (SETTINGS.consumeClick()) mc.gui.setScreen(new ConfigScreen(null));
			while (PHOTO.consumeClick()) dev.glchd.replaystudio.capture.PhotoCapture.request();
			while (POV_NEXT.consumeClick()) dev.glchd.replaystudio.pov.PovCamera.cycle(1);
			while (POV_PREV.consumeClick()) dev.glchd.replaystudio.pov.PovCamera.cycle(-1);
		} else {
			for (KeyMapping k : all) drain(k);
		}
		Recorder.tick(mc);
		AutoClips.tick(mc);
		Capture.tick();
		dev.glchd.replaystudio.capture.PhotoCapture.tick();
		dev.glchd.replaystudio.pov.PovCamera.tick();
	}
}
