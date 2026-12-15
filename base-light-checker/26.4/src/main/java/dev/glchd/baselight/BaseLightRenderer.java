package dev.glchd.baselight;

import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap.Entry;
import it.unimi.dsi.fastutil.objects.ObjectIterator;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.Direction;
import net.minecraft.gizmos.GizmoProperties;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.world.phys.Vec3;

public final class BaseLightRenderer {
   private static final double INSET = 0.12;
   private static final double LIFT = 0.02;
   private static final double X_INSET = 0.22;
   private static final int FILL_ALPHA = 136;
   private static final int STROKE_ALPHA = 255;

   private BaseLightRenderer() {
   }

   public static void emit(double camX, double camY, double camZ) {
      BaseLightConfig cfg = BaseLightConfig.get();
      if (cfg.enabled) {
         LocalPlayer player = Minecraft.getInstance().player;
         if (player != null) {
            int radius = cfg.radius;
            int px = player.getBlockX();
            int py = player.getBlockY();
            int pz = player.getBlockZ();
            boolean showSky = cfg.showSkyLitSpots;
            boolean throughWalls = cfg.throughWalls;
            float width = cfg.strokeWidth;
            int dark = cfg.darkColor;
            int sky = cfg.skyLitColor;
            ObjectIterator var17 = BaseLightScanner.columns().long2ObjectEntrySet().iterator();

            while (var17.hasNext()) {
               Entry<IntArrayList> e = (Entry<IntArrayList>)var17.next();
               int x = BaseLightScanner.unpackX(e.getLongKey());
               int z = BaseLightScanner.unpackZ(e.getLongKey());
               IntArrayList list = (IntArrayList)e.getValue();
               if (list != null && !list.isEmpty()) {
                  int i = 0;

                  for (int s = list.size(); i < s; i++) {
                     int packed = list.getInt(i);
                     int y = packed >> 1;
                     boolean skyLit = (packed & 1) != 0;
                     if ((!skyLit || showSky) && BaseLightScanner.chebyshev(x, y, z, px, py, pz) <= radius) {
                        drawMark(x, y, z, skyLit ? sky : dark, width, throughWalls);
                     }
                  }
               }
            }
         }
      }
   }

   private static void drawMark(int x, int y, int z, int rgb, float width, boolean throughWalls) {
      double top = y + 1.0 + 0.02;
      double x0 = x + 0.12;
      double x1 = x + 1.0 - 0.12;
      double z0 = z + 0.12;
      double z1 = z + 1.0 - 0.12;
      int stroke = 0xFF000000 | rgb & 16777215;
      int fill = -2013265920 | rgb & 16777215;
      GizmoStyle style = GizmoStyle.strokeAndFill(stroke, width, fill);
      GizmoProperties rect = Gizmos.rect(new Vec3(x0, top, z0), new Vec3(x1, top, z1), Direction.UP, style);
      if (throughWalls) {
         rect.setAlwaysOnTop();
      }

      double xa = x + 0.22;
      double xb = x + 1.0 - 0.22;
      double za = z + 0.22;
      double zb = z + 1.0 - 0.22;
      GizmoProperties a = Gizmos.line(new Vec3(xa, top, za), new Vec3(xb, top, zb), stroke, width);
      GizmoProperties b = Gizmos.line(new Vec3(xb, top, za), new Vec3(xa, top, zb), stroke, width);
      if (throughWalls) {
         a.setAlwaysOnTop();
         b.setAlwaysOnTop();
      }
   }
}
