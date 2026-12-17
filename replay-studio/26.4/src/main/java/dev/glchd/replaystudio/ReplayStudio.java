package dev.glchd.replaystudio;

import com.mojang.blaze3d.platform.InputConstants;
import dev.glchd.replaystudio.capture.Capture;
import dev.glchd.replaystudio.replay.Playback;
import dev.glchd.replaystudio.replay.Recorder;
import dev.glchd.replaystudio.screen.ConfigScreen;
import dev.glchd.replaystudio.screen.GalleryScreen;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import net.minecraft.world.InteractionResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class ReplayStudio implements ClientModInitializer {
	public static final String MOD_ID = "replaystudio";
	public static final Logger LOG = LoggerFactory.getLogger("Replay and Clip Studio");
	private static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(Identifier.fromNamespaceAndPath(MOD_ID, "main"));
	public static KeyMapping SAVE_CLIP, VIDEO, REPLAY, STUDIO, MARKER, SETTINGS;

	private static KeyMapping key(String name, int code) {
		return KeyMappingHelper.registerKeyMapping(new KeyMapping("key.replaystudio." + name, code, CATEGORY));
	}

	@Override
	public void onInitializeClient() {
		Config.load();
		int none = InputConstants.UNKNOWN.getValue();
		// F6, F10, ' and [ are not bound by vanilla or by this author's other mods (OBS Control, Laptop, Phone, Mod Hub).
		SAVE_CLIP = key("save_clip", InputConstants.KEY_F6);
		VIDEO = key("video", InputConstants.KEY_F10);
		REPLAY = key("replay", InputConstants.KEY_APOSTROPHE);
		STUDIO = key("studio", InputConstants.KEY_LBRACKET);
		MARKER = key("marker", none);
		SETTINGS = key("settings", none);
		HudElementRegistry.addLast(Identifier.fromNamespaceAndPath(MOD_ID, "hud"), Hud::render);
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
		Thread t = new Thread(Studio::probe, "Replay Studio ffmpeg probe");
		t.setDaemon(true);
		t.start();
		LOG.info("Replay and Clip Studio ready. Save clip: F6, video: F10, replay: ', studio: [");
	}

	private static void drain(KeyMapping k) {
		while (k.consumeClick()) {
		}
	}

	private static void onTick(Minecraft mc) {
		Config c = Config.get();
		KeyMapping[] all = {SAVE_CLIP, VIDEO, REPLAY, STUDIO, MARKER, SETTINGS};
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
			while (STUDIO.consumeClick()) mc.gui.setScreen(new GalleryScreen(null));
			while (SETTINGS.consumeClick()) mc.gui.setScreen(new ConfigScreen(null));
		} else {
			for (KeyMapping k : all) drain(k);
		}
		Recorder.tick(mc);
		AutoClips.tick(mc);
		Capture.tick();
	}
}
