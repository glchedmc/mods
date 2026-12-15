package dev.glchd.baselight;

import dev.glchd.baselight.ui.ThemedScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;

public class BaseLightScreen extends ThemedScreen {
   public BaseLightScreen(Screen parent) {
      super("Base Light Checker", parent);
   }

   @Override
   protected String subtitle() {
      return "where hostiles can spawn";
   }

   @Override
   protected void build() {
      BaseLightConfig c = BaseLightConfig.get();
      this.master(() -> c.enabled, v -> {
         c.enabled = v;
         if (!v) {
            BaseLightScanner.clear();
         } else {
            BaseLightScanner.kick();
         }
      }, "Show spawn marks (" + BaseLightMod.TOGGLE.getTranslatedKeyMessage().getString() + ")");
      ThemedScreen.Section scan = this.section("SCAN");
      this.slider(scan, "Radius", 8.0, 48.0, 1.0, () -> c.radius, v -> {
         int next = (int)v;
         if (next != c.radius) {
            c.radius = next;
            BaseLightScanner.kick();
         }
      }, " blocks", "Cube around you. Larger values cost a little more, but the scan is incremental.");
      this.toggle(
         scan,
         "Show night-only spots",
         () -> c.showSkyLitSpots,
         v -> c.showSkyLitSpots = v,
         "Block light 0 but sky light above 0: dark enough at night, safe during the day"
      );
      this.toggle(
         scan,
         "Show through walls",
         () -> c.throughWalls,
         v -> c.throughWalls = v,
         "Draw marks on top of the world so you can find dark spots in caves or behind walls"
      );
      ThemedScreen.Section colors = this.section("COLORS");
      this.color(
         colors,
         "Always-dark color",
         () -> c.darkColor,
         v -> c.darkColor = v & 16777215,
         16726843,
         "Block light 0 and sky light 0: hostiles can spawn at any time"
      );
      this.color(colors, "Night-only color", () -> c.skyLitColor, v -> c.skyLitColor = v & 16777215, 16765514, "Block light 0, but open to the sky");
      this.slider(colors, "Line width", 0.5, 6.0, 0.5, () -> c.strokeWidth, v -> c.strokeWidth = (float)v, " px", null);
      ThemedScreen.Section keys = this.section("KEYS");
      this.keyInfo(keys, "Toggle marks", BaseLightMod.TOGGLE);
      this.keyInfo(keys, "Open this menu", BaseLightMod.OPEN_MENU);
      this.note(
         scan,
         "A surface is marked when block light is 0, the top face can hold a mob (not slabs, glass, leaves, carpets…), and there are two empty blocks of clearance."
      );
   }

   @Override
   protected void save() {
      BaseLightConfig.save();
   }

   @Override
   protected boolean isOpenKey(KeyEvent event) {
      return BaseLightMod.OPEN_MENU.matches(event);
   }

   @Override
   protected String footerLeft() {
      return BaseLightMod.OPEN_MENU.getTranslatedKeyMessage().getString() + " close   ·   Esc";
   }

   @Override
   protected String footerRight() {
      int n = BaseLightScanner.spotCount();
      return n == 0 ? "no spawn spots in range" : n + " spawn spot" + (n == 1 ? "" : "s") + " in range";
   }
}
