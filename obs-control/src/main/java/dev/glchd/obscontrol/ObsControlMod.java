package dev.glchd.obscontrol;

import com.mojang.blaze3d.platform.InputConstants;
import dev.glchd.obscontrol.ui.Ui;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;

public class ObsControlMod implements ClientModInitializer {
	public static final String MOD_ID = "obs_control";
	private static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(Identifier.fromNamespaceAndPath(MOD_ID, "main"));
	public static KeyMapping CLIP, RECORD, PAUSE, STREAM, NEXT_SCENE, PREV_SCENE, MIC, SHORTS, MENU;

	private static KeyMapping key(String name, int code) {
		return KeyMappingHelper.registerKeyMapping(new KeyMapping("key.obs_control." + name, code, CATEGORY));
	}

	@Override
	public void onInitializeClient() {
		ObsConfig.load();
		int none = InputConstants.UNKNOWN.getValue();
		// Backspace and F14 are not used by vanilla or any other mod of this author; everything else starts unbound.
		CLIP = key("clip", InputConstants.KEY_BACKSPACE);
		RECORD = key("record", InputConstants.KEY_F14);
		PAUSE = key("pause", none);
		STREAM = key("stream", none);
		NEXT_SCENE = key("next_scene", none);
		PREV_SCENE = key("prev_scene", none);
		MIC = key("mic", none);
		SHORTS = key("shorts_frame", none);
		MENU = key("menu", none);
		HudElementRegistry.addLast(Identifier.fromNamespaceAndPath(MOD_ID, "hud"), ObsHud::render);
		ClientTickEvents.END_CLIENT_TICK.register(ObsControlMod::onTick);
		ClientReceiveMessageEvents.GAME.register((message, overlay) -> Events.onGameMessage(message));
		ClientLifecycleEvents.CLIENT_STOPPING.register(mc -> LauncherLink.writeStatus(true));
		ObsClient.I.start();
		ObsClient.LOG.info("OBS Studio Control ready. Clip key: Backspace. Settings: Mod Hub (F8) or Mod Menu.");
	}

	private static void drain(KeyMapping k) {
		while (k.consumeClick()) {
		}
	}

	private static void onTick(Minecraft mc) {
		ObsConfig c = ObsConfig.get();
		KeyMapping[] all = {CLIP, RECORD, PAUSE, STREAM, NEXT_SCENE, PREV_SCENE, MIC, SHORTS, MENU};
		if (mc.gui.screen() == null && c.enabled) {
			ObsClient o = ObsClient.I;
			while (CLIP.consumeClick()) Clips.manual();
			while (RECORD.consumeClick()) o.toggleRecord();
			while (PAUSE.consumeClick()) o.pauseRecord();
			while (STREAM.consumeClick()) o.toggleStream();
			while (NEXT_SCENE.consumeClick()) o.sceneStep(1);
			while (PREV_SCENE.consumeClick()) o.sceneStep(-1);
			while (MIC.consumeClick()) o.toggleMic();
			while (SHORTS.consumeClick()) {
				c.shortsFrame = !c.shortsFrame;
				ObsConfig.save();
				ObsHud.toast(c.shortsFrame ? "Shorts frame on" : "Shorts frame off", Ui.C_GOOD);
			}
			while (MENU.consumeClick()) {
				mc.gui.setScreen(new ObsScreen(null));
			}
		} else {
			for (KeyMapping k : all) {
				drain(k);
			}
		}
		if (!c.enabled) {
			return;
		}
		Automation.tick(mc);
		Events.tick(mc);
		Clips.tick();
	}
}
