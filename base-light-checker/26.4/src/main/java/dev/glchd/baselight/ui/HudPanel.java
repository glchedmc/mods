package dev.glchd.baselight.ui;

import java.util.List;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

public final class HudPanel {
   private HudPanel() {
   }

   public static int width(Font font, List<HudPanel.Line> lines) {
      int w = 0;

      for (HudPanel.Line l : lines) {
         w = Math.max(w, font.width(l.text()));
      }

      return w + 15;
   }

   public static int height(Font font, List<HudPanel.Line> lines) {
      int h = 8;

      for (HudPanel.Line l : lines) {
         h += l.title() ? 13 : 10;
      }

      return h - 1;
   }

   public static void draw(GuiGraphicsExtractor g, Font font, int x, int y, List<HudPanel.Line> lines, int accent, float opacity) {
      int w = width(font, lines);
      int h = height(font, lines);
      int bg = Ui.alpha(-233828330, opacity);
      int border = Ui.alpha(-13750722, opacity);
      Ui.rrb(g, x, y, w, h, 4, bg, border);
      Ui.rr(g, x + 3, y + 4, 2, h - 8, 1, accent);
      int ty = y + 4;

      for (HudPanel.Line l : lines) {
         g.text(font, l.text(), x + 9, ty, l.color(), false);
         if (l.title()) {
            g.fill(x + 9, ty + 10, x + w - 4, ty + 11, Ui.alpha(-13750722, opacity));
            ty += 13;
         } else {
            ty += 10;
         }
      }
   }

   public record Line(String text, int color, boolean title) {
      public static HudPanel.Line title(String t) {
         return new HudPanel.Line(t, -1513232, true);
      }

      public static HudPanel.Line of(String t, int color) {
         return new HudPanel.Line(t, color, false);
      }
   }
}
