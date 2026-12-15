package dev.glchd.baselight;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientChunkEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.KeyMapping.Category;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class BaseLightMod implements ClientModInitializer {
   public static final String MOD_ID = "base_light";
   public static final Logger LOGGER = LoggerFactory.getLogger("BaseLightChecker");
   private static final Category CATEGORY = Category.register(Identifier.fromNamespaceAndPath("base_light", "main"));
   public static KeyMapping TOGGLE;
   public static KeyMapping OPEN_MENU;

   public void onInitializeClient() {
      BaseLightConfig.load();
      TOGGLE = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.base_light.toggle", 15, CATEGORY));
      OPEN_MENU = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.base_light.open_menu", 47, CATEGORY));
      ClientTickEvents.END_CLIENT_TICK.register(BaseLightMod::onTick);
      ClientChunkEvents.CHUNK_UNLOAD.register((level, chunk) -> {
         if (chunk != null) {
            BaseLightScanner.onChunkUnloaded(chunk.getPos().x(), chunk.getPos().z());
         }
      });
      LOGGER.info("Base Light Checker ready. Toggle key defaults to L; radius is {} blocks.", BaseLightConfig.get().radius);
   }

   private static void onTick(Minecraft mc) {
      if (mc.gui.screen() != null) {
         do {
            while (TOGGLE.consumeClick()) {
            }
         } while (OPEN_MENU.consumeClick());
      } else {
         while (OPEN_MENU.consumeClick()) {
            if (mc.player != null) {
               mc.gui.setScreen(new BaseLightScreen(null));
            }
         }

         while (TOGGLE.consumeClick()) {
            BaseLightConfig cfg = BaseLightConfig.get();
            cfg.enabled = !cfg.enabled;
            BaseLightConfig.save();
            if (!cfg.enabled) {
               BaseLightScanner.clear();
            } else {
               BaseLightScanner.kick();
            }

            if (mc.player != null) {
               mc.gui
                  .hud
                  .setOverlayMessage(
                     Component.translatable(cfg.enabled ? "base_light.toggled.on" : "base_light.toggled.off")
                        .withStyle(cfg.enabled ? ChatFormatting.GREEN : ChatFormatting.GRAY),
                     false
                  );
            }
         }
      }

      BaseLightScanner.tick(mc);
   }
}
