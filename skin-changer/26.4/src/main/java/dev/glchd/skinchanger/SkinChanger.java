package dev.glchd.skinchanger;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class SkinChanger implements ClientModInitializer {
	public static final String MOD_ID = "skin_changer";
	public static final Logger LOGGER = LoggerFactory.getLogger("Skin Changer");
	private static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(Identifier.fromNamespaceAndPath(MOD_ID, "main"));
	public static KeyMapping OPEN;
	private static boolean restored;

	@Override
	public void onInitializeClient() {
		Cfg.load();
		// Up arrow: no other mod of GLCHD's (or vanilla) uses it. Rebind in Options > Controls.
		OPEN = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.skin_changer.open", InputConstants.KEY_UP, CATEGORY));
		ClientTickEvents.END_CLIENT_TICK.register(SkinChanger::tick);
		ClientPlayConnectionEvents.DISCONNECT.register((h, c) -> SkinOverride.clearApplied());
		LOGGER.info("Skin Changer ready. Menu key: Up arrow (also Mod Hub F8 and Mod Menu).");
	}

	private static void tick(Minecraft mc) {
		if (!restored) {
			restored = true;
			restoreLocalPreview();
		}
		if (mc.gui.screen() == null) {
			while (OPEN.consumeClick()) {
				if (!HubControl.isEnabled()) {
					if (mc.player != null) {
						mc.gui.hud.setOverlayMessage(Component.literal("Skin Changer is off (turn it on in Mod Hub, F8)"), false);
					}
				} else {
					mc.gui.setScreen(new LibraryScreen(null));
				}
			}
		} else {
			while (OPEN.consumeClick()) {
			}
		}
	}

	private static void restoreLocalPreview() {
		Cfg c = Cfg.get();
		if (!c.localPreview || c.localFile.isEmpty()) {
			return;
		}
		try {
			SkinOverride.set(SkinImage.read(Cfg.skinsDir().resolve(c.localFile)), c.localSlim, SkinOverride.Kind.LOCAL);
		} catch (Exception e) {
			c.localPreview = false;
		}
	}
}
