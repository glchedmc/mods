package dev.glchd.laptop.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.glchd.laptop.LaptopMod;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.toasts.SystemToast;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;

public class LaptopClient implements ClientModInitializer {
	private static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(Identifier.fromNamespaceAndPath(LaptopMod.MOD_ID, "main"));
	public static KeyMapping OPEN;

	public static String keyName() {
		return OPEN == null ? "B" : OPEN.getTranslatedKeyMessage().getString();
	}

	@Override
	public void onInitializeClient() {
		LaptopData.load();
		// B: free in vanilla (only F3+B / Ctrl+B combos use it) and in every mod in the pack (Phone = G, Entity ESP = K, ...).
		OPEN = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.laptop.open", InputConstants.KEY_B, CATEGORY));
		if (!FabricLoader.getInstance().isModLoaded("phone")) {
			// Without the Phone mod the laptop reads phone messages itself. With Phone, Phone owns the chat hook.
			ClientReceiveMessageEvents.ALLOW_GAME.register((message, overlay) -> overlay || LaptopNet.allow(message, false));
			ClientReceiveMessageEvents.ALLOW_CHAT.register((message, signed, sender, params, time) -> LaptopNet.allow(message, true));
		} else {
			// Phone hides phone lines; Social packets are read in an earlier phase and always passed on to Phone.
			Identifier early = Identifier.fromNamespaceAndPath("laptop", "social");
			ClientReceiveMessageEvents.ALLOW_GAME.addPhaseOrdering(early, net.fabricmc.fabric.api.event.Event.DEFAULT_PHASE);
			ClientReceiveMessageEvents.ALLOW_CHAT.addPhaseOrdering(early, net.fabricmc.fabric.api.event.Event.DEFAULT_PHASE);
			ClientReceiveMessageEvents.ALLOW_GAME.register(early, (message, overlay) -> overlay || LaptopNet.observeSocial(message, false));
			ClientReceiveMessageEvents.ALLOW_CHAT.register(early, (message, signed, sender, params, time) -> LaptopNet.observeSocial(message, true));
		}
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
			LaptopNet.reset();
			LaptopCall.end(false);
			LaptopView.using = false;
		});
		ClientLifecycleEvents.CLIENT_STOPPING.register(mc -> {
			LaptopData.save();
			Feed.save();
		});
		ClientTickEvents.END_CLIENT_TICK.register(LaptopClient::onTick);
		LevelRenderEvents.COLLECT_SUBMITS.register(ctx -> LaptopRenderer.submit(ctx.levelState(), ctx.poseStack(), ctx.submitNodeCollector()));
		HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("laptop", "hint"), (g) -> { net.minecraft.client.DeltaTracker dt = g.deltaTracker();
			Hud.draw(g);
		});
		LaptopMod.LOGGER.info("Laptop ready. Look at a counter and press B.");
	}

	private static void onTick(Minecraft mc) {
		LaptopData.tickSave();
		if (!Messenger.phoneLinked()) {
			LaptopNet.tick(mc);
			LaptopCall.tick(mc);
		}
		Feed.tick();
		FindMy.tick();
		if (Messenger.phoneLinked()) {
			LaptopNet.tick(mc); // normally empty with Phone; carries Social packets if Phone's queue cannot be reached
		}
		LaptopView.tick(mc);
		if (mc.gui.screen() == null) {
			while (OPEN.consumeClick()) {
				if (mc.level != null) {
					LaptopView.key(mc.player != null && mc.player.isShiftKeyDown());
				}
			}
		} else {
			while (OPEN.consumeClick()) {
			}
		}
	}

	/** A notification: banner on the laptop desktop if it is open, otherwise a toast (Phone shows its own when installed). */
	public static void notify(String title, String body, float pitch) {
		LaptopData d = LaptopData.get();
		Minecraft mc = Minecraft.getInstance();
		if (d.banners) {
			if (mc.gui.screen() instanceof LaptopScreen) {
				LaptopScreen.banner(title, body);
			} else if (!Messenger.phoneLinked()) {
				SystemToast.addOrUpdate(mc.gui.toastManager(), SystemToast.SystemToastId.PERIODIC_NOTIFICATION, Component.literal(title), Component.literal(body));
			}
		}
		if (d.sounds && pitch > 0) {
			Ver.ui(SoundEvents.NOTE_BLOCK_CHIME, pitch);
		}
	}
}
