package dev.glchd.pearlkey;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class PearlKeyMod implements ClientModInitializer {
	public static final String MOD_ID = "pearl-key";
	public static final Logger LOG = LoggerFactory.getLogger("Pearl Key");
	private static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(Identifier.fromNamespaceAndPath(MOD_ID, "main"));
	public static KeyMapping THROW;

	@Override
	public void onInitializeClient() {
		PearlConfig.load();
		// Mouse side button 4 (the "back" thumb button). Not used by vanilla or any other mod of this author, and fine on a Mac.
		THROW = KeyMappingHelper.registerKeyMapping(
			new KeyMapping("key.pearl-key.throw", InputConstants.Type.MOUSE, InputConstants.MOUSE_BUTTON_4, CATEGORY));
		HudElementRegistry.addLast(Identifier.fromNamespaceAndPath(MOD_ID, "hud"), PearlHud::render);
		ClientTickEvents.END_CLIENT_TICK.register(PearlKeyMod::onTick);
		LOG.info("Pearl Key ready. Throw key: Mouse Button 4. Settings: Mod Hub (F8) or Mod Menu.");
	}

	private static void onTick(Minecraft mc) {
		PearlConfig c = PearlConfig.get();
		PearlThrower.tickRestore(mc);
		if (mc.gui.screen() == null && c.enabled && mc.player != null && mc.level != null) {
			if (c.holdToRepeat) {
				boolean down = THROW.isDown();
				while (THROW.consumeClick()) {
				}
				if (down && !PearlThrower.waiting()) {
					PearlThrower.tryThrow(mc, true);
				}
			} else {
				boolean pressed = false;
				while (THROW.consumeClick()) {
					pressed = true;
				}
				if (pressed) {
					PearlThrower.tryThrow(mc, false);
				}
			}
		} else {
			while (THROW.consumeClick()) {
			}
		}
	}
}
