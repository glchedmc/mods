package dev.glchd.baselight.ui;

import net.minecraft.client.gui.GuiGraphicsExtractor;

public final class Ui {
   public static final int C_DIM = -1728053248;
   public static final int C_PANEL = -233828330;
   public static final int C_PANEL_BORDER = -13750722;
   public static final int C_CARD = -15198175;
   public static final int C_CARD_BORDER = -14277069;
   public static final int C_TRACK = -13882309;
   public static final int C_OFF = -13092791;
   public static final int C_ACCENT = -11563777;
   public static final int C_TEXT = -1513232;
   public static final int C_SUB = -7500381;
   public static final int C_HOVER = 352321535;
   public static final int C_GOOD = -8528742;
   public static final int C_BAD = -38037;
   public static final int C_WARN = -11702;

   private Ui() {
   }

   public static void rr(GuiGraphicsExtractor g, int x, int y, int w, int h, int r, int color) {
      if (w > 0 && h > 0) {
         r = Math.max(0, Math.min(r, Math.min(w, h) / 2));
         if (r == 0) {
            g.fill(x, y, x + w, y + h, color);
         } else {
            g.fill(x, y + r, x + w, y + h - r, color);

            for (int i = 0; i < r; i++) {
               double dy = r - i - 0.5;
               int inset = r - (int)Math.floor(Math.sqrt(Math.max(0.0, (double)r * r - dy * dy)) + 0.15);
               g.fill(x + inset, y + i, x + w - inset, y + i + 1, color);
               g.fill(x + inset, y + h - 1 - i, x + w - inset, y + h - i, color);
            }
         }
      }
   }

   public static void rrb(GuiGraphicsExtractor g, int x, int y, int w, int h, int r, int fill, int border) {
      rr(g, x, y, w, h, r, border);
      rr(g, x + 1, y + 1, w - 2, h - 2, Math.max(0, r - 1), fill);
   }

   public static int alpha(int argb, float a) {
      int na = Math.max(0, Math.min(255, (int)((argb >>> 24) * a)));
      return na << 24 | argb & 16777215;
   }

   public static int withAlpha(int rgb, int a) {
      return a << 24 | rgb & 16777215;
   }

   public static int mix(int a, int b, float t) {
      int ar = a >> 16 & 0xFF;
      int ag = a >> 8 & 0xFF;
      int ab = a & 0xFF;
      int aa = a >>> 24;
      int br = b >> 16 & 0xFF;
      int bg = b >> 8 & 0xFF;
      int bb = b & 0xFF;
      int ba = b >>> 24;
      int r = (int)(ar + (br - ar) * t);
      int gg = (int)(ag + (bg - ag) * t);
      int bl = (int)(ab + (bb - ab) * t);
      int al = (int)(aa + (ba - aa) * t);
      return al << 24 | r << 16 | gg << 8 | bl;
   }

   public static int hsv(float h, float s, float v) {
      float hh = (h - (float)Math.floor(h)) * 6.0F;
      int i = (int)hh;
      float f = hh - i;
      float p = v * (1.0F - s);
      float q = v * (1.0F - s * f);
      float t = v * (1.0F - s * (1.0F - f));
      float r;
      float g;
      float b;
      switch (i) {
         case 0:
            r = v;
            g = t;
            b = p;
            break;
         case 1:
            r = q;
            g = v;
            b = p;
            break;
         case 2:
            r = p;
            g = v;
            b = t;
            break;
         case 3:
            r = p;
            g = q;
            b = v;
            break;
         case 4:
            r = t;
            g = p;
            b = v;
            break;
         default:
            r = v;
            g = p;
            b = q;
      }

      return (int)(r * 255.0F) << 16 | (int)(g * 255.0F) << 8 | (int)(b * 255.0F);
   }
}
